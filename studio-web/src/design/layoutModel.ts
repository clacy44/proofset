/*
 * Layouts written by a model: what the maker shows, as pure functions (no fetching, no rendering).
 *
 * Everything is read from what the server reported: a job's events and result, a catalog, an error envelope. Nothing is
 * parsed out of a sentence (a refusal is told by its status and code, a slot by the event types and their data), no rule
 * the server owns is repeated here, and a sentence of the server is shown as it came. The words of the page itself are in
 * LAYOUT_WORDS, in one place.
 */
import { isApiError, urls } from '../api/http'
import type {
  Counts,
  Format,
  GenerateLayoutsRequest,
  Job,
  JobEvent,
  JobStatus,
  JsonObject,
  JsonValue,
  MadeLayoutView,
  ProviderInfo,
  RenderScale
} from '../api/types'
import { providerName } from '../pictures/generateModel'
import type { DesignChoices } from './choicesModel'
import { castFromEvents, castPending, type CastInfo } from './castModel'
import { mendShapes } from './mendedModel'

/** How many layouts one press asks for. */
export const LAYOUT_COUNT = 3

/** The words the page says itself (the studio's own sentences are never in here). */
export const LAYOUT_WORDS = {
  /** The maker's name (the button, the tile in the brief once a made design is the campaign's, and the dialog) where designs are asked for. */
  tile: 'New designs',
  /** What the tooltip of the button for three new designs says. */
  newDesignsTitle: 'Ask for ' + LAYOUT_COUNT + ' new designs.',
  /** The tooltip while designs are being made and the button reads "Working…". */
  followTitle: 'Designs are being made. Open to follow them.',
  /** Why designs cannot be revised while others are being made. */
  beingMade: 'Designs are being made. Wait until they are ready.',
  /** The button for one change to the current design, and what its tooltip says. */
  reviseThis: 'Revise this design',
  reviseThisTitle: 'Ask for one change to this design.',
  /** The maker's name in the brief before any made design is the campaign's. */
  designNow: 'Design now',
  /** The button: the maker always asks for LAYOUT_COUNT. */
  make: 'Make 3 designs',
  again: 'Try again',
  cancel: 'Cancel',
  use: 'Use',
  reject: 'Reject',
  why: 'Why',
  refused: 'Refused',
  notMade: 'Not made',
  stopped: 'Stopped',
  waiting: 'Waiting\u2026',
  asking: 'Asking\u2026',
  checking: 'Checking\u2026',
  retrying: '2nd try\u2026',
  ready: 'Ready',
  cancelled: 'Cancelled.',
  nonePassed: 'None passed the checks.',
  added: 'Design added.',
  rejected: 'Design rejected.',
  needsKey: 'Needs a Gemini key',
  needsOpenAiKey: 'Needs an OpenAI key',
  saveFirst: 'Create the campaign first',
  finishBrief: 'Finish the brief first',
  imported: 'Imported',
  direction: 'Direction',
  style: 'Style',
  density: 'Density',
  /** The first choice of a group of design choices: nothing is asked. */
  any: 'Any',
  directionHint: 'Big headline, picture on the right',
  revise: 'Revise',
  /** The line that asks for a revision: the one thing the studio needs, which is what to change. */
  whatShouldChange: 'What should change?',
  revising: 'Revising',
  remove: 'Remove',
  removeTitle: 'Remove design?',
  removeConfirm: 'Remove design',
  keepIt: 'Keep it',
  removed: 'Design removed.',
  current: 'Current',
  useHere: 'Use here',
  useForCampaign: 'Use for campaign',
  /** The notice the editor shows after a creative's design was changed (it clears the undo history). */
  layoutChanged: 'Design changed. Undo history cleared.',
  reviseHint: 'Bigger headline, softer colors',
  /** The editor's one section, and its two lists. */
  section: 'Design',
  designs: 'Designs',
  standardDesigns: 'Standard designs',
  /** The control under twelve standard designs that shows the rest ("Show all 12 standard designs") and puts them away again. */
  showAll: 'Show all',
  showFewer: 'Show fewer',
  standard: 'Standard design',
  /** On a creative that has a design of its own, so the campaign's design does not reach it. */
  thisCreativeOnly: 'This creative only',
  /** The brief's lead: who designs. "Designed by" is said only of a design a model made. */
  designedBy: 'Designed by',
  importedDesign: 'Imported design',
  fromBrief: 'From the brief and the brand kit',
  /** The wide and strip sizes follow a standard design, never the made one itself. */
  bannersStandard: 'Banners follow a standard design',
  bannersFollow: 'Banners follow',
  sizeFollows: 'This size follows',
  /** The switch under the cards. */
  useStandard: 'Use a standard design',
  /** The matrix's Design row. */
  otherDesigns: 'Other designs',
  nextStandard: 'Standard design next'
} as const

/** A revision makes one layout from one layout. */
export const REVISION_COUNT = 1

/** The layout a person is revising: its id (never shown) and its name. */
export interface Revision {
  layoutId: string
  name: string
}

/**
 * What one press of the maker's button asks of the studio. A revision always carries its line, blank or not: when it is blank the
 * studio says so in its own words and nothing is made (no rule the studio owns is repeated here). A style and a density go only
 * when chosen, and never with a revision. The provider goes only when a person picked one for this request (both keys are set).
 */
export function generateBody(
  direction: string,
  revising?: Revision,
  choices: DesignChoices = {},
  provider?: string
): GenerateLayoutsRequest {
  const wish = direction.trim()
  const writer = provider ? { provider } : {}
  // A revision keeps the style of the design it changes: the studio refuses either word with one.
  if (revising) return { count: REVISION_COUNT, fromLayoutId: revising.layoutId, direction: wish, ...writer }
  return {
    count: LAYOUT_COUNT,
    ...writer,
    ...(wish ? { direction: wish } : {}),
    ...(choices.style ? { style: choices.style } : {}),
    ...(choices.density ? { density: choices.density } : {})
  }
}

/** How many layouts a running job was asked for: its own request says (a job started elsewhere is followed by what it was asked). */
export function requestedOf(job: { request: JsonObject }): number {
  const n = num(job.request.count)
  return n !== undefined && n >= 1 ? Math.floor(n) : LAYOUT_COUNT
}

/** How many layouts a request made: what it asked for. */
export const countOf = (revising: Revision | undefined): number => (revising ? REVISION_COUNT : LAYOUT_COUNT)

// ---------------------------------------------------------------- the three previews

/** A format at least this far from square (2.2 to 1, either way) is a banner: a made layout is not drawn for those. */
export const BANNER_RATIO = 2.2

type Size = Pick<Format, 'id' | 'width' | 'height'>

/**
 * The formats a candidate is drawn at: the tallest, the squarest and the widest of the campaign's sizes that are not banners,
 * each once. A campaign with one such size gets one preview, none gets none (a preview is only ever a picture the server drew).
 */
export function previewFormats<F extends Size>(formats: readonly F[]): F[] {
  const usable = formats.filter(
    (f) => f.width > 0 && f.height > 0 && Math.max(f.width / f.height, f.height / f.width) < BANNER_RATIO
  )
  if (usable.length === 0) return []
  const ratio = (f: F) => f.width / f.height
  const best = (score: (f: F) => number): F =>
    usable.reduce((a, b) => {
      const d = score(a) - score(b)
      if (d !== 0) return d < 0 ? a : b
      const area = b.width * b.height - a.width * a.height // the larger one draws better
      return area !== 0 ? (area < 0 ? a : b) : a.id <= b.id ? a : b
    })
  const picks = [best((f) => ratio(f)), best((f) => Math.abs(Math.log(ratio(f)))), best((f) => -ratio(f))]
  return picks.filter((f, i) => picks.findIndex((g) => g.id === f.id) === i)
}

/** The campaign's squarest size that is not a banner: what a layout's card in the picker is drawn at. */
export function squarestFormat<F extends Size>(formats: readonly F[]): F | undefined {
  const usable = previewFormats(formats)
  return usable.length === 0
    ? undefined
    : usable.reduce((a, b) => (Math.abs(Math.log(b.width / b.height)) < Math.abs(Math.log(a.width / a.height)) ? b : a))
}

export interface PreviewSubject {
  campaignId: string
  /** A product of the campaign. */
  productId: string
  locale: string
}

/** The smallest scale the studio draws (0.25, 0.5, 1, 2) at which the longer side of a format has at least `px` pixels: sharp enough to look at, and no larger. */
export function previewScale(format: Pick<Format, 'width' | 'height'>, px: number): RenderScale {
  const longest = Math.max(format.width, format.height)
  return ([0.25, 0.5, 1] as const).find((s) => longest * s >= px) ?? 2
}

/** The address of one server-drawn preview of a layout on this campaign's content; `px` is how large it will be looked at. */
export const layoutPreviewUrl = (
  s: PreviewSubject,
  format: Pick<Format, 'id' | 'width' | 'height'>,
  templateId: string,
  px = 360
): string =>
  urls.preview(s.campaignId, {
    productId: s.productId,
    formatId: format.id,
    locale: s.locale,
    templateId,
    scale: previewScale(format, px)
  })

/**
 * How three previews sit in a card: the tallest on the left at the full height of the other two, which are stacked (the
 * squarest above the widest). The columns are in the proportion that makes the three the same height. One or two previews
 * sit in a row, each as wide as its own shape asks.
 */
export function previewLayout(
  formats: readonly Pick<Format, 'width' | 'height'>[]
): { kind: 'row' } | { kind: 'collage'; columns: string } {
  const [tall, square, wide] = formats
  if (formats.length !== 3 || !tall || !square || !wide) return { kind: 'row' }
  const r = (f: Pick<Format, 'width' | 'height'>) => f.width / f.height
  const left = (1 / r(square) + 1 / r(wide)) * r(tall)
  return { kind: 'collage', columns: left.toFixed(3) + 'fr 1fr' }
}

// ---------------------------------------------------------------- what is asked of the maker

export type MakerAvailability =
  | {
      ready: true
      /** The model that would write layouts, when the studio says. */ model?: string
      /** The provider that writes them ("gemini" or "openai"). */ provider?: string
    }
  | {
      ready: false
      /** What the tile says under its name; '' while that is not known yet. */ reason: string
      /** The studio's own note about the provider, for a tooltip. */ note?: string
    }

export interface MakerInput {
  /** False on the page of a campaign that does not exist yet. */
  hasCampaign: boolean
  /** The providers as the studio listed them; undefined while they are being read. */
  providers: readonly ProviderInfo[] | undefined
  /** The providers could not be read: the studio itself will say no, so the tile does not. */
  providersFailed?: boolean
  /** The brief still has problems the studio named. */
  briefOpen: boolean
}

/**
 * Whether a person can ask for a design now, and if not, the one reason to show. The key comes first: with no Gemini key nothing
 * else a person does helps, so a campaign that does not exist yet says that, not "Create the campaign first".
 */
export function makerAvailability(i: MakerInput): MakerAvailability {
  const writer = layoutProvider(i.providers)
  if (i.providers !== undefined && !writer?.available)
    return {
      ready: false,
      reason: writer?.id === 'openai' ? LAYOUT_WORDS.needsOpenAiKey : LAYOUT_WORDS.needsKey,
      note: writer?.note
    }
  if (!i.hasCampaign) return { ready: false, reason: LAYOUT_WORDS.saveFirst }
  if (i.providers === undefined && !i.providersFailed) return { ready: false, reason: '' }
  if (i.briefOpen) return { ready: false, reason: LAYOUT_WORDS.finishBrief }
  return { ready: true, model: writer?.layoutModel, provider: writer?.id }
}

/** The provider that writes layouts, as the studio lists it: the entry that says so, else gemini (a studio that says nothing writes with Gemini). */
export const layoutProvider = (providers: readonly ProviderInfo[] | undefined): ProviderInfo | undefined =>
  providers?.find((p) => p.writesLayouts) ?? providers?.find((p) => p.id === 'gemini')

/** The name of the provider that writes layouts as a person says it ("Gemini", "OpenAI"); Gemini while the list is not loaded. */
export const layoutWriterName = (providers: readonly ProviderInfo[] | undefined): string =>
  providerName(layoutProvider(providers)) || 'Gemini'

/** The words that name who designs: the brief's lead, the closed row, the switch under the cards and the matrix's next line. */
export const designerWords = (writerName: string = 'Gemini') => ({
  willDesign: writerName + ' will design',
  letModel: 'Let ' + writerName + ' design',
  nextDesign: writerName + ' designs next'
})

/** "Gemini · gemini-3.8-flash": who writes the layouts, quietly. */
export const writerLine = (provider: string, model: string | undefined): string =>
  [providerName(provider), model].filter(Boolean).join(' \u00b7 ')

// ---------------------------------------------------------------- a refusal before any job

export type RefusalKind =
  | 'unavailable'
  | 'briefIncomplete'
  | 'legalRequired'
  | 'running'
  | 'full'
  | 'studioBusy'
  | 'invalidRequest'
  | 'gone'
  | 'offline'
  | 'failed'

export interface Refusal {
  kind: RefusalKind
  /** The studio's own sentence, as it came. */
  message: string
  /** Asking again can succeed without anything else changing. */
  retry: boolean
}

/** What a refusal of POST .../layouts/generate is, by its status and code: 409 provider_unavailable, 422 invalid (the brief) and legal_required, 409 conflict and layout_limit, 429 busy, and the rest. */
export function refusalOf(e: unknown): Refusal {
  if (!isApiError(e))
    return { kind: 'failed', message: e instanceof Error ? e.message : 'Something went wrong.', retry: true }
  const message = e.message
  if (e.code === 'network') return { kind: 'offline', message, retry: true }
  switch (e.status + ' ' + e.code) {
    case '409 provider_unavailable':
      return { kind: 'unavailable', message, retry: false }
    case '422 invalid':
      return { kind: 'briefIncomplete', message, retry: false }
    case '422 legal_required':
      return { kind: 'legalRequired', message, retry: false }
    case '409 layout_limit':
      return { kind: 'full', message, retry: false }
    case '409 conflict':
      return { kind: 'running', message, retry: true }
    case '429 busy':
      return { kind: 'studioBusy', message, retry: true }
    case '400 bad_request':
      return { kind: 'invalidRequest', message, retry: false }
    case '404 not_found':
      return { kind: 'gone', message, retry: false }
    default:
      return { kind: 'failed', message, retry: true }
  }
}

// ---------------------------------------------------------------- the events of a job

const str = (v: JsonValue | undefined): string | undefined => (typeof v === 'string' && v.length > 0 ? v : undefined)
const num = (v: JsonValue | undefined): number | undefined =>
  typeof v === 'number' && Number.isFinite(v) ? v : undefined
const strings = (v: JsonValue | undefined): string[] =>
  Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string' && x.length > 0) : []

/** 'stopped': the job ended (cancelled, failed or finished) before this layout did. */
export type SlotState = 'waiting' | 'asking' | 'checking' | 'retrying' | 'ready' | 'refused' | 'notMade' | 'stopped'

/** One of the layouts being made: what it is doing now, or how it ended. */
export interface Slot {
  /** 1 to count: the candidate's number in the job's events. */
  index: number
  state: SlotState
  /** The layout's identifier once it is saved (never shown). */
  layoutId?: string
  name?: string
  /** A refused layout's reasons, the studio's sentences, the first one first. */
  reasons: string[]
  /** A call that failed: the studio's sentence. */
  error?: string
  /** What the studio's look at the finished design came to (its own sentence, as the layoutLooked event said it); shown on a ready slot. */
  look?: string
  /**
   * What the studio corrected in the model's answer before it judged it: the sentences of the layoutMended events of this candidate, as the server said them, in
   * the order they came. Absent when nothing was corrected. Kept when the layout is then saved or refused.
   */
  mended?: string[]
  /** The shape each sentence of [mended] was made in, in the same order, where the server said so (null for the whole design; absent when it said so of none). */
  mendShapes?: (string | null | undefined)[]
  /** The server's lead of its first layoutMended event of this candidate, without 'Layout N: '. */
  mendedLead?: string
  /** Who chose this design's system and why, when the job was cast; absent otherwise. */
  cast?: CastInfo
  /** The cast call is out, so this design waits for its system: shown in place of "Asking". */
  casting?: boolean
}

/** The words a slot shows while it is not finished. */
export const slotWords = (s: SlotState): string =>
  s === 'waiting'
    ? LAYOUT_WORDS.waiting
    : s === 'asking'
      ? LAYOUT_WORDS.asking
      : s === 'checking'
        ? LAYOUT_WORDS.checking
        : s === 'retrying'
          ? LAYOUT_WORDS.retrying
          : s === 'ready'
            ? LAYOUT_WORDS.ready
            : s === 'refused'
              ? LAYOUT_WORDS.refused
              : s === 'stopped'
                ? LAYOUT_WORDS.stopped
                : LAYOUT_WORDS.notMade

/** How many layouts the job was asked for, as its first stage said (else what was requested). */
export function countFromEvents(events: readonly JobEvent[], requested: number): number {
  const ask = events.find((e) => e.type === 'stageStarted' && e.stage === 'ask')
  const n = num(ask?.data?.count)
  return n !== undefined && n >= 1 ? Math.floor(n) : requested
}

/** The provider and model that were asked, from the job's first stage. */
export function writerFromEvents(
  events: readonly JobEvent[]
): { provider: string; model: string | undefined } | undefined {
  const ask = events.find((e) => e.type === 'stageStarted' && e.stage === 'ask')
  const provider = str(ask?.data?.provider)
  return provider ? { provider, model: str(ask?.data?.model) } : undefined
}

/**
 * One slot per layout asked for, from the events in order of sequence. A slot starts waiting (before the job started) or
 * asking; a call that came back or a stage that began its proof makes it checking; a refusal that a second call follows makes
 * it retrying; a saved layout, a final refusal and a failed call end it. The end of the job (cancelled, failed, finished)
 * stops every slot that was still waiting, asking, checking or retrying. A layoutMended event adds what the studio corrected to its candidate's slot and changes no state. Events of different layouts interleave and are told
 * apart by data.index.
 */
export function slotsFromEvents(events: readonly JobEvent[], requested: number = LAYOUT_COUNT): Slot[] {
  const ordered = [...events].sort((a, b) => a.seq - b.seq)
  const count = countFromEvents(ordered, requested)
  const started = ordered.some((e) => e.type === 'started')
  const slots: Slot[] = Array.from({ length: count }, (_, i) => ({
    index: i + 1,
    state: started ? 'asking' : 'waiting',
    reasons: []
  }))
  const open = (index: number | undefined): Slot | undefined => {
    const s = index === undefined ? undefined : slots[index - 1]
    return s && s.state !== 'ready' && s.state !== 'refused' && s.state !== 'notMade' && s.state !== 'stopped'
      ? s
      : undefined
  }
  for (const e of ordered) {
    const d = e.data
    const index = num(d?.index)
    if (e.type === 'started') {
      for (const s of slots) if (s.state === 'waiting') s.state = 'asking'
    } else if (e.type === 'cancelled' || e.type === 'failed' || e.type === 'finished') {
      for (const s of slots)
        if (s.state === 'waiting' || s.state === 'asking' || s.state === 'checking' || s.state === 'retrying')
          s.state = 'stopped'
    } else if (e.type === 'providerCall') {
      const s = open(index)
      if (!s) continue
      if (d?.ok === false) {
        s.state = 'notMade'
        s.error = str(d.error)
      } else s.state = 'checking'
    } else if (e.type === 'stageStarted' && e.stage === 'prove') {
      const s = open(index)
      if (s) s.state = 'checking'
    } else if (e.type === 'layoutRefused') {
      const s = open(index)
      if (!s) continue
      s.reasons = strings(d?.problems)
      s.state = d?.final === false ? 'retrying' : 'refused'
    } else if (e.type === 'layoutMended') {
      const s = open(index)
      if (!s) continue
      // The lead is the server's own words: its message without the sentences it ends with and without the layout's number. An event that carries no sentences (or whose message
      // does not end with them) gives its whole message as the lead and adds nothing to the list.
      const said = strings(d?.sentences)
      const tail = said.join(' ')
      let lead = e.message
      if (said.length > 0 && e.message.endsWith(tail)) {
        lead = e.message
          .slice(0, e.message.length - tail.length)
          .trim()
          .replace(/^Layout \d+: /, '')
        lead = lead.charAt(0).toUpperCase() + lead.slice(1)
        const shapes = mendShapes(d?.mends, said)
        if (s.mendShapes || shapes.some((shape) => shape !== undefined))
          s.mendShapes = [...(s.mendShapes ?? (s.mended ?? []).map(() => undefined)), ...shapes]
        s.mended = [...(s.mended ?? []), ...said]
      }
      if (lead) s.mendedLead ??= lead
    } else if (e.type === 'layoutLooked') {
      const s = index === undefined ? undefined : slots[index - 1]
      if (s) s.look = str(e.message)
    } else if (e.type === 'layoutSaved') {
      const s = index === undefined ? undefined : slots[index - 1]
      if (!s) continue
      s.state = 'ready'
      s.layoutId = str(d?.layoutId)
      s.name = str(d?.name)
      s.reasons = []
    }
  }
  const cast = castFromEvents(ordered)
  const choosing = castPending(ordered)
  for (const s of slots) {
    const info = cast.get(s.index)
    if (info) s.cast = info
    if (choosing && s.state === 'asking') s.casting = true
  }
  return slots
}

/** The layouts a finished job saved, from its result. */
export function layoutIdsOf(result: Job['result']): string[] {
  return strings(result?.layoutIds)
}

export type Outcome =
  | { kind: 'working' }
  /** `refused` is the job's own count, as its result says (absent only if the result does not carry it). */
  | { kind: 'made'; saved: number; refused: number | undefined }
  | { kind: 'cancelled' }
  /** Answers came and none passed: the refused cards say why. */
  | { kind: 'nonePassed' }
  /** Nothing was saved and no answer was refused: the studio's sentence (the job's own error). */
  | { kind: 'failed'; message: string | undefined }

/** How a job ended, as the studio reported it: its status, its events and its error. */
export function outcomeOf(
  job: Pick<Job, 'status' | 'error' | 'result'> | undefined,
  events: readonly JobEvent[]
): Outcome {
  const status: JobStatus | undefined = job?.status
  if (!job || status === 'queued' || status === 'running') return { kind: 'working' }
  if (status === 'cancelled') return { kind: 'cancelled' }
  if (status === 'succeeded') {
    return { kind: 'made', saved: layoutIdsOf(job.result).length, refused: num(job.result?.refused) }
  }
  const refusedFinal = events.some((e) => e.type === 'layoutRefused' && e.data?.final === true)
  return refusedFinal ? { kind: 'nonePassed' } : { kind: 'failed', message: str(job.error) }
}

/** The title of a maker dialog: the maker's own name ("New designs") while it asks for new designs, and "Revise <name>" while it revises one. */
export const makerDialogTitle = (revisingName: string | undefined, asking: string = LAYOUT_WORDS.tile): string =>
  revisingName === undefined ? asking : LAYOUT_WORDS.revise + ' ' + revisingName

/**
 * The design a maker's title names: while a job runs it is the design that job revises (undefined for a job that makes new designs),
 * and when no job runs it is the design the maker is set to revise.
 */
export const revisionName = (
  running: boolean,
  ofJob: string | undefined,
  ofMode: string | undefined
): string | undefined => (running ? ofJob : ofMode)

/** What a press of "New designs" leaves of a revision set before: nothing, unless a job runs (the maker then shows that job). */
export const revisionAfterNew = (revising: Revision | undefined, running: boolean): Revision | undefined =>
  running ? revising : undefined

/** Why a design cannot be revised now (the studio's own reason, else that designs are being made); undefined when it can be. */
export const reviseOff = (
  available: MakerAvailability,
  working: boolean
): { reason: string; note?: string } | undefined => {
  if (!available.ready) return { reason: available.reason, note: available.note }
  return working ? { reason: LAYOUT_WORDS.beingMade } : undefined
}

/** The tooltip of the button for new designs: the studio's note when it is off, how to follow the designs being made, else what it asks for. */
export const newDesignsTip = (available: MakerAvailability, working: boolean, open: boolean): string | undefined => {
  if (!available.ready && !working) return available.note
  return working && !open ? LAYOUT_WORDS.followTitle : LAYOUT_WORDS.newDesignsTitle
}

/** The tooltip of the button for new designs in the creatives row: the reason it is off (an open brief, say), else what `newDesignsTip` says. */
export const rowNewDesignsTip = (available: MakerAvailability, working: boolean, open: boolean): string | undefined =>
  !available.ready && !working ? available.reason || undefined : newDesignsTip(available, working, open)

/** The button's words: it only says "Try again" where asking again can succeed; for a revision the ask itself says "Revise". */
export function actionWords(last: Outcome | Refusal | undefined, revising?: Revision): string {
  const ask = revising ? LAYOUT_WORDS.revise : LAYOUT_WORDS.make
  if (!last) return ask
  if ('retry' in last) return last.retry ? LAYOUT_WORDS.again : ask
  return last.kind === 'nonePassed' || last.kind === 'failed' ? LAYOUT_WORDS.again : ask
}

// ---------------------------------------------------------------- in the editor: this creative first

/**
 * The sizes a candidate is drawn at in the editor: this creative's own size first (its product, size and language, so it can be
 * compared with the creative open beside it), then the other sizes the brief draws, at most three drawings in all. When the
 * creative's size is not known (the campaign no longer lists it) the brief's own sizes are used.
 */
export function creativeFirst<F extends Size>(formats: readonly F[], here: F | undefined): F[] {
  const others = previewFormats(formats).filter((f) => f.id !== here?.id)
  return (here ? [here, ...others] : others).slice(0, 3)
}

/** What a person is told before a layout becomes the whole campaign's: the studio's own counts, never a number made here. */
export interface CampaignSheet {
  title: string
  body: string
  consequences: { label: string; detail: string }[]
}

/**
 * The words of the "Use for campaign" sheet. The counts are the studio's own (a campaign's creatives made and approved, as its
 * view reports them); the studio does not say how many approvals a new layout takes away, so none is claimed.
 */
export function campaignSheet(layoutName: string, counts: Pick<Counts, 'documents' | 'approved'>): CampaignSheet {
  return {
    title: 'Use ' + layoutName + ' for the campaign?',
    body:
      counts.documents === 0
        ? 'No creative is made yet, so nothing is laid out again.'
        : 'Every creative that follows the campaign\u2019s design is laid out again, and its approval is asked for again where the creative changes.',
    consequences:
      counts.documents === 0
        ? []
        : [
            { label: 'Creatives', detail: String(counts.documents) },
            { label: 'Approved now', detail: String(counts.approved) }
          ]
  }
}

/**
 * What the editor says after "Use for campaign": the creative follows the campaign's layout, or (when it was given a layout of its own,
 * which a campaign's layout never takes away) it stays as it was and says so, so a person is not told it changed when it did not.
 */
export function campaignUsedNotice(layoutName: string, creativeFollows: boolean): string {
  return creativeFollows
    ? LAYOUT_WORDS.layoutChanged
    : 'The campaign uses ' + layoutName + ' now. This creative has a design of its own, so it stays as it was.'
}

// ---------------------------------------------------------------- a candidate

/** Where it came from, in a word: the provider that wrote it, or "Imported" for a file. */
export const sourceWords = (l: Pick<MadeLayoutView, 'source' | 'provider'>): string =>
  l.source === 'file' ? LAYOUT_WORDS.imported : providerName(l.provider)
