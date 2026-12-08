/*
 * The creative review as data: what state each creative is in, what the filters show. The checks in plain words are in
 * outcomeWords.ts. Pure functions over what the studio reports (the matrix and each creative's review result);
 * nothing here fetches or renders. A creative whose review is out of date is never read as passed or blocked.
 */
import type { MatrixCell, ReviewResult, StaleReason, Status } from '../api/types'
import { creativeStateOfState, type CreativeStateKey } from '../shared/creativeState'

/** One state per created creative, so the counts of the states add up to the creatives. */
export type ReviewState = 'blocked' | 'warning' | 'notChecked' | 'passed' | 'approved' | 'notReviewed' | 'outOfDate'

/** In the order the summary lists them. */
export const REVIEW_STATES: readonly ReviewState[] = [
  'blocked',
  'warning',
  'notChecked',
  'passed',
  'approved',
  'notReviewed',
  'outOfDate'
]

/** The review state as the one word every screen uses for it ("To fix", "To look at", "Ready", "Approved", "Needs review"). */
export function stateKeyOf(state: StateOrUnknown): CreativeStateKey | undefined {
  return state === 'unknown' ? undefined : creativeStateOfState(state)
}

/** The states the segmented control of the review offers after "All", worst first. */
export const FILTER_STATES: readonly CreativeStateKey[] = ['toFix', 'toLookAt', 'ready', 'approved']

/** What the server has for a creative's review: undefined = not asked yet, null = it has none. */
export type ReviewLookup = ReviewResult | null | undefined

/** The state of a creative whose review result may not be known yet. */
export type StateOrUnknown = ReviewState | 'unknown'

function fromWorst(worst: Status): ReviewState {
  switch (worst) {
    case 'blocking':
      return 'blocked'
    case 'warning':
      return 'warning'
    case 'notChecked':
      return 'notChecked'
    default:
      return 'passed'
  }
}

/**
 * The state of a created creative. The matrix says "approved" only for an approval that counts, and gives a "worst"
 * only for a review that counts; a creative with neither either was never reviewed or has a review that no longer
 * counts: the review result (the studio's own stale flag) tells which. A result is never read as passed or blocked
 * once it is out of date.
 */
export function reviewState(cell: MatrixCell, result: ReviewLookup): StateOrUnknown | undefined {
  if (!cell.exists) return undefined
  if (cell.approved) return 'approved'
  if (cell.worst != null) return fromWorst(cell.worst)
  if (result === undefined) return 'unknown'
  if (result === null) return cell.approvalStale ? 'outOfDate' : 'notReviewed'
  return result.stale ? 'outOfDate' : fromWorst(result.worst)
}

/** Why a review stopped counting, in the studio's own words for the field it sent; never worked out here. */
export function staleSentence(reason: StaleReason | undefined): string {
  switch (reason) {
    case 'creativeChanged':
      return 'Out of date: the creative changed since this review'
    case 'brandKitChanged':
      return 'Out of date: the brand kit changed since this review'
    default:
      return 'Out of date since this review'
  }
}

/**
 * Why a creative needs a review, in the words of the screen ("Changed since the review."). The studio's reason decides
 * which words; an approval that no longer counts is said once, here. (staleSentence is the older wording other screens use.)
 */
export function needsReviewSentence(reason: StaleReason | undefined, hadApproval: boolean): string {
  const base =
    reason === 'creativeChanged'
      ? 'Changed since the review.'
      : reason === 'brandKitChanged'
        ? 'The brand kit changed since the review.'
        : 'Needs a new review.'
  return hadApproval ? base + ' The approval no longer counts.' : base
}

/** How many reviews are out of date, by the reason the studio gave. */
export function staleTally(results: readonly Pick<ReviewResult, 'stale' | 'staleReason'>[]): {
  total: number
  creative: number
  brandKit: number
  other: number
} {
  const tally = { total: 0, creative: 0, brandKit: 0, other: 0 }
  for (const r of results) {
    if (!r.stale) continue
    tally.total += 1
    if (r.staleReason === 'creativeChanged') tally.creative += 1
    else if (r.staleReason === 'brandKitChanged') tally.brandKit += 1
    else tally.other += 1
  }
  return tally
}

/** The reasons of a tally in a clause: "the brand kit changed", "the creative changed", or both with their numbers. */
export function staleBecause(t: ReturnType<typeof staleTally>): string {
  if (t.brandKit === 0 && t.other === 0) return 'the creative changed'
  if (t.creative === 0 && t.other === 0) return 'the brand kit changed'
  const parts = [
    t.creative > 0 ? t.creative + ' because the creative changed' : '',
    t.brandKit > 0 ? t.brandKit + ' because the brand kit changed' : ''
  ]
  return parts.filter(Boolean).join(', ')
}

export interface ReviewRow {
  cell: MatrixCell
  state: StateOrUnknown
  result: ReviewLookup
}

/** Most in need of a person first; the matrix's own order (product, format, language) within a state. */
const ATTENTION: Record<StateOrUnknown, number> = {
  blocked: 0,
  warning: 1,
  notChecked: 2,
  outOfDate: 3,
  notReviewed: 4,
  unknown: 5,
  passed: 6,
  approved: 7
}

/** The created creatives with their state, in the order the list shows them. */
export function buildRows(cells: readonly MatrixCell[], lookup: (key: string) => ReviewLookup): ReviewRow[] {
  const rows: ReviewRow[] = []
  cells.forEach((cell) => {
    const result = lookup(cell.key)
    const state = reviewState(cell, result)
    if (state) rows.push({ cell, state, result })
  })
  const order = new Map(rows.map((r, i) => [r.cell.key, i]))
  return rows.sort(
    (a, b) => ATTENTION[a.state] - ATTENTION[b.state] || (order.get(a.cell.key) ?? 0) - (order.get(b.cell.key) ?? 0)
  )
}

/** The creatives of each state in the five words of the vocabulary; a result still being read is counted apart. */
export interface StateTally {
  total: number
  counts: Record<CreativeStateKey, number>
  unknown: number
}

export function tallyStates(rows: readonly ReviewRow[]): StateTally {
  const counts: Record<CreativeStateKey, number> = { toFix: 0, toLookAt: 0, ready: 0, approved: 0, needsReview: 0 }
  let unknown = 0
  for (const r of rows) {
    const key = stateKeyOf(r.state)
    if (key) counts[key] += 1
    else unknown += 1
  }
  return { total: rows.length, counts, unknown }
}

export interface ReviewFilter {
  /** One of the states in the vocabulary; absent shows every state. */
  state?: CreativeStateKey
  productId?: string
  locale?: string
}

export function applyFilter(rows: readonly ReviewRow[], f: ReviewFilter): ReviewRow[] {
  return rows.filter(
    (r) =>
      (f.state === undefined || stateKeyOf(r.state) === f.state) &&
      (f.productId === undefined || r.cell.productId === f.productId) &&
      (f.locale === undefined || r.cell.locale === f.locale)
  )
}

/** The creative a person approves after this one: the next row, in the order shown, that is Ready or To look at; after the last, the first before this one. Never the row itself. */
export function nextToApprove(shown: readonly ReviewRow[], key: string): ReviewRow | undefined {
  const at = shown.findIndex((r) => r.cell.key === key)
  if (at < 0) return undefined
  const waiting = (r: ReviewRow) => r.state === 'passed' || r.state === 'warning' || r.state === 'notChecked'
  return shown.slice(at + 1).find(waiting) ?? shown.slice(0, at).find(waiting)
}

/** What the foot of a creative's panel offers. */
export type FooterKind = 'approved' | 'needsReview' | 'hold' | 'toFix' | 'approvable'

/**
 * Which footer a creative gets. A hold (the editor has changes it has not saved) comes before everything but an approval
 * that stands: while it lasts nothing is offered that the studio would then undo. A review that does not count (out of
 * date, or for another revision) is "needsReview"; a current one is "toFix" when it blocks, else "approvable".
 * Undefined: nothing is known yet.
 */
export function footerKind(p: {
  approved: boolean
  result: { stale?: boolean; revision: number; worst: Status } | null | undefined
  revision: number | undefined
  hold?: string
}): FooterKind | undefined {
  const { approved, result, revision, hold } = p
  if (result === undefined && !approved) return undefined
  if (approved) return 'approved'
  if (hold !== undefined) return 'hold'
  if (result == null || result.stale || (revision !== undefined && result.revision !== revision)) return 'needsReview'
  return result.worst === 'blocking' ? 'toFix' : 'approvable'
}

/** The line above the note when the creative was approved before its last change, else undefined. */
export function approvedBeforeLine(approvalStale: boolean): string | undefined {
  return approvalStale ? 'Approved before its last change.' : undefined
}

/** Counts of the rows that pass the other two filters, so a pill says what choosing it would show. */
export function countBy<K extends string>(
  rows: readonly ReviewRow[],
  key: (r: ReviewRow) => K | undefined
): Map<K, number> {
  const out = new Map<K, number>()
  for (const r of rows) {
    const k = key(r)
    if (k !== undefined) out.set(k, (out.get(k) ?? 0) + 1)
  }
  return out
}

/** The creatives "Approve all that passed" would approve: a current review of pass or info, not approved. */
export function approvable(rows: readonly ReviewRow[]): ReviewRow[] {
  return rows.filter(
    (r) => r.state === 'passed' && (r.cell.worst === 'pass' || r.cell.worst === 'info') && r.cell.revision !== undefined
  )
}

/** The creatives that need a review: never reviewed, or changed since their review. "Review again" runs exactly these. */
export const needsReviewKeys = (rows: readonly ReviewRow[]): string[] =>
  rows.filter((r) => r.state === 'outOfDate' || r.state === 'notReviewed').map((r) => r.cell.key)

/** The one review button of the page: which run it starts, its words, and whether it is the page's filled button. */
export interface ReviewButton {
  mode: 'all' | 'again'
  label: string
  /** Filled only while something needs a review; when every review is current the approval is the page's one filled button. */
  primary: boolean
  /** The keys "Review again" runs; empty for "all". */
  keys: string[]
}

/** "Review again (N)" when some, but not all, creatives need a review; otherwise "Review all creatives". */
export function reviewButton(rows: readonly ReviewRow[]): ReviewButton {
  const keys = needsReviewKeys(rows)
  if (keys.length > 0 && keys.length < rows.length)
    return { mode: 'again', label: 'Review again (' + keys.length + ')', primary: true, keys }
  return { mode: 'all', label: 'Review all creatives', primary: keys.length > 0, keys: [] }
}
