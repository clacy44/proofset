/*
 * What the export screen says about the delivery of one export, as pure functions of what the studio reports (GET .../delivery). The
 * sentences the studio wrote (a creative's reason) are shown as they arrive; every other sentence is here, so each can be tested.
 *
 * The studio never reports the address or the key: the host is the most a sentence here can name.
 */
import type { CreativeDelivery, DeliverySettingsView, DeliveryState, DeliveryView } from '../api/delivery'
import { plural } from '../shared/text'

export const DELIVERY_LINE_WORDS = {
  notDelivered: 'Not delivered.',
  deliver: 'Deliver',
  retry: 'Retry',
  held: 'held back: not approved, blocked by the review, or approval removed.',
  off: 'Delivery is off (Settings).',
  summaryFailed: 'The summary was not delivered.',
  summaryNotConfirmed: 'The summary was not confirmed.',
  summaryWaiting: 'The summary was not sent.',
  receipts: 'Receipts',
  retryTitle: 'Retry the delivery?',
  retryKeep: 'Cancel',
  reading: 'Reading the delivery\u2026',
  unreadable: 'The delivery could not be read.',
  tryAgain: 'Try again'
} as const

/**
 * "Approved creatives in this export will be delivered to {host}." Only while a webhook is set and the campaign has an approved creative
 * for the export to hold (an export of All with none approved delivers nothing, so it says nothing); nothing otherwise.
 */
export function deliveryNote(
  settings: Pick<DeliverySettingsView, 'configured' | 'host'> | undefined,
  approved: number
): string | undefined {
  return settings?.configured && settings.host && approved > 0
    ? 'Approved creatives in this export will be delivered to ' + settings.host + '.'
    : undefined
}

/** The card's title while a delivery runs; without a host (the webhook was removed while it ran) the title does not name one. */
export const runningTitle = (host: string | undefined): string => (host ? 'Delivering to ' + host : 'Delivering')

/**
 * What asking before a Retry says: how many creatives, and whether the summary, may already be in the scenario (a second summary writes a
 * second row at the receiver). Undefined when nothing is not confirmed.
 */
export function retryQuestion(notConfirmed: number, summary = false): string | undefined {
  if (notConfirmed === 0 && !summary) return undefined
  const what =
    notConfirmed === 0 ? 'The summary' : plural(notConfirmed, 'creative') + (summary ? ' and the summary' : '')
  const them = notConfirmed === 0 || (notConfirmed === 1 && !summary) ? 'it' : 'them'
  return what + ' may already be in the scenario. Retry sends ' + them + ' again.'
}

/** One creative that needs a look: its key and the studio's sentence about it. */
export interface DeliveryProblem {
  key: string
  state: 'failed' | 'notConfirmed'
  reason: string
}

/** What the screen draws for one export's delivery. */
export interface DeliveryLineFacts {
  /** A delivery of this export is running: its card is drawn, nothing else. */
  runningJobId: string | undefined
  /** The one sentence: where it stands. Undefined when there is nothing to say about what was sent. */
  headline: { tone: 'ok' | 'warn' | 'quiet'; text: string } | undefined
  /** The creatives that were delivered, with the webhook's receipt for each: listed in a disclosure. */
  receipts: { key: string; receipt: string }[]
  /** The creatives that failed or are not confirmed, and the summary's own sentence when it is the one that did not go. */
  problems: DeliveryProblem[]
  summaryProblem: string | undefined
  /** "2 held back: not approved, blocked by the review, or approval removed." */
  held: string | undefined
  /** The one button: Deliver for an export nothing was sent for, Retry for one that is part way. Never while the webhook is off. */
  action: 'deliver' | 'retry' | undefined
  /** Retry asks first when anything of the export, the summary included, is not confirmed: what the sheet says. */
  question: string | undefined
  /** The webhook is off and the export has been delivered to (all or in part). */
  off: boolean
}

const KNOWN_STATES: ReadonlySet<string> = new Set<DeliveryState>([
  'waiting',
  'sending',
  'delivered',
  'held',
  'failed',
  'notConfirmed'
])

/** A state word the page does not know is read as failed: the creative is shown with its reason, as a failed one is. */
const known = (state: string): DeliveryState => (KNOWN_STATES.has(state) ? (state as DeliveryState) : 'failed')

const isProblem = (c: CreativeDelivery): boolean => c.state === 'failed' || c.state === 'notConfirmed'

/** Where the delivered creatives went, as recorded; the webhook set now when none was delivered. */
function hostsOf(delivered: readonly CreativeDelivery[], now: string | undefined): string | undefined {
  const recorded = [...new Set(delivered.map((c) => c.host).filter((h): h is string => !!h))]
  return recorded.length > 0 ? recorded.join(', ') : now
}

function summaryProblemOf(view: DeliveryView): string | undefined {
  switch (view.summary) {
    case 'failed':
      return DELIVERY_LINE_WORDS.summaryFailed
    case 'notConfirmed':
      return DELIVERY_LINE_WORDS.summaryNotConfirmed
    case 'waiting':
    case 'sending':
      return DELIVERY_LINE_WORDS.summaryWaiting
    default:
      return undefined
  }
}

/** Decides what the line says, from the studio's report. */
export function lineOf(raw: DeliveryView): DeliveryLineFacts {
  const view: DeliveryView = {
    ...raw,
    creatives: raw.creatives.map((c) => ({ ...c, state: known(c.state) })),
    summary: known(raw.summary)
  }
  const held = view.creatives.filter((c) => c.state === 'held')
  const deliverable = view.creatives.filter((c) => c.state !== 'held')
  const delivered = deliverable.filter((c) => c.state === 'delivered')
  const problems = deliverable.filter(isProblem)
  const notConfirmed = problems.filter((c) => c.state === 'notConfirmed').length
  const heldLine = held.length > 0 ? held.length + ' ' + DELIVERY_LINE_WORDS.held : undefined
  const none: DeliveryLineFacts = {
    runningJobId: undefined,
    headline: undefined,
    receipts: [],
    problems: [],
    summaryProblem: undefined,
    held: heldLine,
    action: undefined,
    question: undefined,
    off: false
  }
  if (view.jobId) return { ...none, runningJobId: view.jobId }
  if (deliverable.length === 0) return none
  const tried = delivered.length > 0 || problems.length > 0 || view.summary !== 'waiting'
  const receipts = delivered.flatMap((c) => (c.receipt ? [{ key: c.key, receipt: c.receipt }] : []))
  const host = hostsOf(delivered, view.host)
  const to = host ? ' to ' + host : ''
  const off = !view.configured && tried
  if (!tried) {
    return view.configured
      ? { ...none, headline: { tone: 'quiet', text: DELIVERY_LINE_WORDS.notDelivered }, action: 'deliver' }
      : none
  }
  const action = view.configured ? 'retry' : undefined
  const question = action ? retryQuestion(notConfirmed, view.summary === 'notConfirmed') : undefined
  if (delivered.length === deliverable.length && view.summary === 'delivered') {
    return {
      ...none,
      headline: {
        tone: 'ok',
        text: 'Delivered' + to + ': ' + plural(delivered.length, 'creative') + ' and the summary.'
      },
      receipts,
      off
    }
  }
  const summaryProblem = delivered.length === deliverable.length ? summaryProblemOf(view) : undefined
  return {
    ...none,
    headline: { tone: 'warn', text: delivered.length + ' of ' + deliverable.length + ' delivered' + to + '.' },
    receipts,
    problems: problems.map((c) => ({
      key: c.key,
      state: c.state === 'failed' ? 'failed' : 'notConfirmed',
      reason: c.reason ?? ''
    })),
    summaryProblem,
    action,
    question,
    off
  }
}
