/*
 * What a creative's review found, in plain words: the name of each check, the outcomes in groups, the causes that block an
 * approval, and the one-line reasons a row of the list shows. Pure functions over the review states of reviewModel.ts;
 * nothing here fetches or renders.
 */
import type { CheckOutcome, ReviewResult, Status } from '../api/types'
import { CREATIVE_STATE_ORDER, CREATIVE_STATES, needReviewWords, type CreativeStateKey } from '../shared/creativeState'
import { plural } from '../shared/text'
import {
  needsReviewSentence,
  stateKeyOf,
  tallyStates,
  type ReviewRow,
  type ReviewState,
  type StateTally
} from './reviewModel'

/** Each check's id as a person would name it. */
export const CHECK_NAMES: Record<string, string> = {
  legal_prohibited_word: 'Legal check',
  required_content: 'Required content',
  missing_image: 'Pictures load',
  placeholder_image: 'Stand-in picture',
  missing_glyphs: 'Characters in the font',
  text_overflow: 'Text fits its box',
  copy_spacing: 'Copy spacing',
  safe_area: 'Safe area',
  logo_present: 'Logo present',
  text_contrast: 'Text contrast',
  logo_min_size: 'Logo size',
  logo_readable: 'Logo readable',
  product_safe_area: "Product clear of the app's bands",
  brand_color_used: 'Brand color',
  font_fallback: 'Brand fonts',
  image_resolution: 'Picture sharpness',
  layout_dropped: 'Design left something out',
  text_squeezed: 'Text size',
  layout_finished: 'Layout adjustments',
  machine_translated: 'Machine translation',
  product_fidelity: 'Product accuracy',
  product_pieces: 'Things in the product picture',
  generated_lettering: 'Lettering in generated pictures'
}

/** The number on a small flag for a creative's state: its blocking outcomes when blocked, its warnings when it warns, else 0. */
export function flagCount(state: ReviewState | undefined, outcomes: readonly CheckOutcome[]): number {
  const wanted: Status | undefined = state === 'blocked' ? 'blocking' : state === 'warning' ? 'warning' : undefined
  return wanted ? outcomes.filter((o) => o.status === wanted).length : 0
}

/** The name of a check; an id the table does not know is made readable ("some_new_check" becomes "Some new check"). */
export function checkName(id: string): string {
  const known = CHECK_NAMES[id]
  if (known) return known
  const words = id.replace(/[_-]+/g, ' ').trim()
  return words.length === 0 ? id : words.charAt(0).toUpperCase() + words.slice(1)
}

/** The groups of a creative's outcomes, worst first. A warning and something the studio could not check are one group: both are "To look at". */
export type OutcomeGroupKey = 'blocking' | 'toLookAt' | 'info' | 'pass'

export const GROUP_ORDER: readonly OutcomeGroupKey[] = ['blocking', 'toLookAt', 'info', 'pass']

export const GROUP_TITLES: Record<OutcomeGroupKey, string> = {
  blocking: 'To fix',
  toLookAt: 'To look at',
  info: 'Notes',
  pass: 'Passed'
}

const GROUP_OF: Record<Status, OutcomeGroupKey> = {
  blocking: 'blocking',
  warning: 'toLookAt',
  notChecked: 'toLookAt',
  info: 'info',
  pass: 'pass'
}

export interface OutcomeGroup {
  status: OutcomeGroupKey
  title: string
  outcomes: CheckOutcome[]
}

/** The outcomes grouped, worst first; a group with none is left out. Within "To look at" a warning comes before something not checked. */
export function groupOutcomes(outcomes: readonly CheckOutcome[]): OutcomeGroup[] {
  const rank = (s: Status) => (s === 'notChecked' ? 1 : 0)
  return GROUP_ORDER.map((status) => ({
    status,
    title: GROUP_TITLES[status],
    outcomes: outcomes.filter((o) => GROUP_OF[o.status] === status).sort((a, b) => rank(a.status) - rank(b.status))
  })).filter((g) => g.outcomes.length > 0)
}

/** What a person can do about one thing that stops an approval. */
export type Cause =
  { id: string; kind: 'picture' } | { id: string; kind: 'layer'; layerId: string } | { id: string; kind: 'creative' }

/**
 * The checks that fail because of the picture itself: the remedy is another picture, not an edit of the layer. Only the
 * stand-in qualifies; "missing_image" is raised for any picture or logo layer that will not load and names that layer, so
 * it is a layer cause.
 */
const PICTURE_CHECKS: ReadonlySet<string> = new Set(['placeholder_image'])

/** The blocking outcomes as causes: one per picture, one per layer, one for the rest; each is one action. Empty when nothing blocks. */
export function blockingCauses(outcomes: readonly CheckOutcome[]): Cause[] {
  const causes: Cause[] = []
  const seen = new Set<string>()
  for (const o of outcomes) {
    if (o.status !== 'blocking') continue
    const cause: Cause = PICTURE_CHECKS.has(o.check)
      ? { id: 'picture', kind: 'picture' }
      : o.layerId
        ? { id: 'layer:' + o.layerId, kind: 'layer', layerId: o.layerId }
        : { id: 'creative', kind: 'creative' }
    if (seen.has(cause.id)) continue
    seen.add(cause.id)
    causes.push(cause)
  }
  return causes
}

/** What a review run found, in the words of the states: "1 to fix, 3 to look at, 2 ready, 4 approved". A result with an approval that still counts is "approved" whatever its checks found (approval wins, as in creativeStateOfWorst); the rest are counted by what the review found, a warning and a check not made together, as the top bar's tally counts them. */
export function tallyResults(results: readonly Pick<ReviewResult, 'worst' | 'approval'>[]): string {
  const open = results.filter((r) => !r.approval)
  const n = (s: Status[]) => open.filter((r) => s.includes(r.worst)).length
  const parts: [number, string][] = [
    [n(['blocking']), 'to fix'],
    [n(['warning', 'notChecked']), 'to look at'],
    [n(['pass', 'info']), 'ready'],
    [results.length - open.length, 'approved']
  ]
  return parts
    .filter(([c]) => c > 0)
    .map(([c, w]) => c + ' ' + w)
    .join(', ')
}

/** One line saying why a creative is in its state, from what the studio reported. */
export function reasonLine(row: Pick<ReviewRow, 'cell' | 'state' | 'result'>): string {
  const { cell, state, result } = row
  const first = (s: Status) => result?.outcomes.find((o) => o.status === s)
  const more = (s: Status) => {
    const n = result ? result.outcomes.filter((o) => o.status === s).length - 1 : 0
    return n > 0 ? ' (and ' + n + ' more)' : ''
  }
  switch (state) {
    case 'blocked': {
      const o = first('blocking')
      return o ? o.message + more('blocking') : 'A check failed.'
    }
    case 'warning': {
      const o = first('warning')
      return o ? o.message + more('warning') : 'A warning was found.'
    }
    case 'notChecked': {
      const o = first('notChecked')
      return o ? o.message + more('notChecked') : 'Something could not be checked.'
    }
    case 'passed':
      return cell.worst === 'info' ? 'Every check passed, with a note.' : 'Every check passed.'
    case 'approved': {
      const how =
        cell.worst === 'warning'
          ? 'with a warning'
          : cell.worst === 'notChecked'
            ? 'with something not checked'
            : cell.worst === 'blocking'
              ? 'with something to fix'
              : ''
      return how ? 'Approved ' + how + '.' : 'Approved.'
    }
    case 'outOfDate':
      return needsReviewSentence(result?.staleReason, cell.approvalStale)
    case 'notReviewed':
      return 'Not reviewed yet.'
    default:
      return ''
  }
}

/**
 * Why a creative is in its state in a few words, for a row of the list: the name of the first check that decides it
 * ("Stand-in picture"), with how many more there are. Empty when the state says it all (Ready, or a plain Approved);
 * the full sentence is reasonLine, which the detail panel shows.
 */
export function shortReason(row: Pick<ReviewRow, 'cell' | 'state' | 'result'>): string {
  const { cell, state, result } = row
  const named = (s: Status, suffix = '') => {
    const found = result ? result.outcomes.filter((o) => o.status === s) : []
    const first = found[0]
    if (!first) return undefined
    return checkName(first.check) + (found.length > 1 ? ' and ' + (found.length - 1) + ' more' : '') + suffix
  }
  switch (state) {
    case 'blocked':
      return named('blocking') ?? 'A check failed'
    case 'warning':
      return named('warning') ?? 'A warning was found'
    case 'notChecked':
      return named('notChecked', ' not checked') ?? 'Something was not checked'
    case 'approved': {
      const how =
        cell.worst === 'warning'
          ? 'with a warning'
          : cell.worst === 'notChecked'
            ? 'with something not checked'
            : cell.worst === 'blocking'
              ? 'with something to fix'
              : ''
      return how ? 'Approved ' + how : ''
    }
    case 'outOfDate':
      return result?.staleReason === 'creativeChanged'
        ? 'Changed since the review'
        : result?.staleReason === 'brandKitChanged'
          ? 'Brand kit changed'
          : 'Needs a new review'
    case 'notReviewed':
      return 'Not reviewed yet'
    default:
      return ''
  }
}

/** A reason that several of the rows shown have in common, said once above the list instead of on each row. */
export interface SharedReason {
  /** The few words each of those rows would have shown. */
  words: string
  /** The studio's full sentence when it is the same on every one of those rows; otherwise absent. */
  sentence?: string
  count: number
  /** The state those rows are in, for the color of the line. */
  state: CreativeStateKey | undefined
}

/** The reasons two or more of the rows have in common, in the order the rows first show them. */
export function sharedReasons(rows: readonly ReviewRow[]): SharedReason[] {
  const found = new Map<string, { sentences: Set<string>; count: number; state: CreativeStateKey | undefined }>()
  for (const r of rows) {
    const words = shortReason(r)
    if (words === '') continue
    const entry = found.get(words) ?? { sentences: new Set<string>(), count: 0, state: stateKeyOf(r.state) }
    entry.count += 1
    entry.sentences.add(reasonLine(r))
    found.set(words, entry)
  }
  return [...found]
    .filter(([, e]) => e.count >= 2)
    .map(([words, e]) => ({
      words,
      count: e.count,
      state: e.state,
      ...(e.sentences.size === 1 ? { sentence: [...e.sentences][0] } : {})
    }))
}

/** One product's rows of the list, with the states they are in. */
export interface ProductGroup {
  productId: string
  rows: ReviewRow[]
  tally: StateTally
}

/**
 * The rows grouped by product, the products in the order the campaign lists them (a product the order does not name
 * comes last, in the order its rows appear); inside a group the rows keep the order they came in, most in need of a person first.
 */
export function groupByProduct(rows: readonly ReviewRow[], productOrder: readonly string[]): ProductGroup[] {
  const by = new Map<string, ReviewRow[]>()
  for (const r of rows) by.set(r.cell.productId, [...(by.get(r.cell.productId) ?? []), r])
  const rank = (id: string) => {
    const at = productOrder.indexOf(id)
    return at < 0 ? productOrder.length : at
  }
  return [...by]
    .map(([productId, list], i) => ({ productId, rows: list, i }))
    .sort((a, b) => rank(a.productId) - rank(b.productId) || a.i - b.i)
    .map(({ productId, rows: list }) => ({ productId, rows: list, tally: tallyStates(list) }))
}

/** "30 to fix, 2 ready": what a group's rows are in, worst first; states nobody is in are left out. */
export function groupCounts(tally: StateTally): string {
  return CREATIVE_STATE_ORDER.filter((k) => tally.counts[k] > 0)
    .map((k) =>
      k === 'needsReview'
        ? needReviewWords(tally.counts[k])
        : tally.counts[k] + ' ' + CREATIVE_STATES[k].label.toLowerCase()
    )
    .join(', ')
}

/** The one closed line of the checks that passed: "15 checks passed", or "All 15 checks passed" when nothing else was found. */
export function passedLine(count: number, everything: boolean): string {
  return (everything ? 'All ' : '') + count + ' ' + (count === 1 ? 'check' : 'checks') + ' passed'
}

/** The sentence for the summary's note about the creatives that are not part of it. */
export function missingNote(expected: number, created: number): string | undefined {
  const n = expected - created
  return n > 0
    ? plural(n, 'creative') +
        (n === 1 ? ' is' : ' are') +
        ' not created yet, so ' +
        (n === 1 ? 'it is' : 'they are') +
        ' not part of the review.'
    : undefined
}
