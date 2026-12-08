/*
 * The creative matrix as data: which cell is in which state, what the filters show, how a click selects.
 * Pure functions over what GET /api/campaigns/{cid}/matrix reports; nothing here fetches or renders.
 */
import type { Format, FormatGroup, Matrix, MatrixCell, StaleReason } from '../../api/types'
import type { ReviewLookup } from '../../review/reviewModel'

/** A cell with what the studio's stored review adds: whether the review no longer counts, and why (its own field). */
export type ReviewedCell = MatrixCell & { reviewStale?: boolean; staleReason?: StaleReason }

/** Adds each creative's review staleness to its cell; a cell without a stored review, or before the reviews are read, is left as it is. */
export function annotateCells(cells: readonly MatrixCell[], lookup: (key: string) => ReviewLookup): ReviewedCell[] {
  return cells.map((c) => {
    const r = c.exists ? lookup(c.key) : undefined
    return r?.stale ? { ...c, reviewStale: true, ...(r.staleReason ? { staleReason: r.staleReason } : {}) } : c
  })
}

/** One state per cell, so the counts of the states add up to the cells shown. */
export type CellState =
  'notCreated' | 'failed' | 'blocked' | 'warning' | 'approved' | 'passed' | 'notChecked' | 'notReviewed' | 'outOfDate'

/** In the order the filter lists them. */
export const CELL_STATES: readonly CellState[] = [
  'notCreated',
  'failed',
  'notReviewed',
  'outOfDate',
  'passed',
  'notChecked',
  'warning',
  'blocked',
  'approved'
]

export const STATE_LABELS: Record<CellState, string> = {
  notCreated: 'Not created',
  failed: 'Does not fit',
  notReviewed: 'Not reviewed',
  outOfDate: 'Needs review',
  passed: 'Checks passed',
  notChecked: 'Not checked',
  warning: 'Warning',
  blocked: 'To fix',
  approved: 'Approved'
}

/**
 * The state a cell is in. A creative whose approval is out of date is read by its review again (the approval is
 * "shown, not counted"). Something the studio could not check is "Not checked": it is never read as passed, and
 * never as a fault. The matrix reports no "worst" (null) for a review that does not count, and "approved" only for an
 * approval that counts. A creative with a review that no longer counts, or an approval that no longer counts, is
 * "Out of date"; one with neither is "Not reviewed".
 */
export function cellState(c: ReviewedCell): CellState {
  if (!c.exists) return c.failure ? 'failed' : 'notCreated'
  if (c.approved) return 'approved'
  switch (c.worst) {
    case 'blocking':
      return 'blocked'
    case 'warning':
      return 'warning'
    case 'pass':
    case 'info':
      return 'passed'
    case 'notChecked':
      return 'notChecked'
    default:
      return c.approvalStale || c.reviewStale ? 'outOfDate' : 'notReviewed'
  }
}

export interface MatrixFilter {
  /** Show one product; undefined shows all. */
  productId?: string
  /** Show one state; undefined shows all. */
  state?: CellState
}

export const NO_FILTER: MatrixFilter = {}

/** The cells of one language (every product and format). */
export function cellsOfLocale<C extends MatrixCell>(matrix: { cells: readonly C[] }, locale: string): C[] {
  return matrix.cells.filter((c) => c.locale === locale)
}

export type StateCounts = Record<CellState, number> & { all: number }

export function countStates(cells: readonly ReviewedCell[]): StateCounts {
  const counts: StateCounts = {
    all: cells.length,
    notCreated: 0,
    failed: 0,
    notReviewed: 0,
    outOfDate: 0,
    passed: 0,
    notChecked: 0,
    warning: 0,
    blocked: 0,
    approved: 0
  }
  for (const c of cells) counts[cellState(c)] += 1
  return counts
}

/** How many cells each product has in these cells. */
export function countProducts(cells: readonly MatrixCell[]): Map<string, number> {
  const counts = new Map<string, number>()
  for (const c of cells) counts.set(c.productId, (counts.get(c.productId) ?? 0) + 1)
  return counts
}

export function matches(c: ReviewedCell, filter: MatrixFilter): boolean {
  if (filter.productId !== undefined && c.productId !== filter.productId) return false
  if (filter.state !== undefined && cellState(c) !== filter.state) return false
  return true
}

/** The cells shown, row by row (the matrix's product order, then its format order): the order a range selects in. */
export function shownCells<C extends ReviewedCell>(
  matrix: Pick<Matrix, 'products' | 'formats'> & { cells: readonly C[] },
  locale: string,
  filter: MatrixFilter
): C[] {
  const byKey = new Map(matrix.cells.map((c) => [c.key, c]))
  const out: C[] = []
  for (const p of matrix.products) {
    for (const f of matrix.formats) {
      const c = byKey.get(p.id + '/' + f.id + '/' + locale)
      if (c && matches(c, filter)) out.push(c)
    }
  }
  return out
}

// ---------------------------------------------------------------- columns

export const GROUP_LABELS: Record<FormatGroup, string> = {
  social: 'Social',
  display: 'Display',
  web: 'Web',
  email: 'Email',
  custom: 'Custom'
}

export interface FormatColumns {
  group: FormatGroup
  label: string
  formats: Format[]
}

/** The formats grouped by their group, a group staying together where its first format sits. */
export function formatColumns(formats: readonly Format[]): FormatColumns[] {
  const order: FormatGroup[] = []
  const by = new Map<FormatGroup, Format[]>()
  for (const f of formats) {
    if (!by.has(f.group)) {
      by.set(f.group, [])
      order.push(f.group)
    }
    by.get(f.group)?.push(f)
  }
  return order.map((group) => ({ group, label: GROUP_LABELS[group] ?? group, formats: by.get(group) ?? [] }))
}

// ---------------------------------------------------------------- selection

/** The keys from one to the other, both included, in the order given (a Shift-click range). The anchor missing from the order gives just the target. */
export function rangeKeys(order: readonly string[], anchor: string | undefined, to: string): string[] {
  const b = order.indexOf(to)
  if (b === -1) return []
  const a = anchor === undefined ? -1 : order.indexOf(anchor)
  if (a === -1) return [to]
  return order.slice(Math.min(a, b), Math.max(a, b) + 1)
}

export interface Click {
  key: string
  shift: boolean
}

export interface SelectionState {
  selected: ReadonlySet<string>
  /** The last cell clicked without Shift: where a range starts. */
  anchor?: string
}

/**
 * What a click does. A plain click toggles the cell and makes it the anchor. A Shift-click selects every
 * shown cell from the anchor to it (and does not move the anchor); with no anchor it acts as a plain click.
 */
export function clickCell(state: SelectionState, click: Click, order: readonly string[]): SelectionState {
  const next = new Set(state.selected)
  if (click.shift && state.anchor !== undefined && order.includes(state.anchor)) {
    for (const k of rangeKeys(order, state.anchor, click.key)) next.add(k)
    return { selected: next, anchor: state.anchor }
  }
  if (next.has(click.key)) next.delete(click.key)
  else next.add(click.key)
  return { selected: next, anchor: click.key }
}

/** Adds every shown cell to the selection. */
export function selectAll(state: SelectionState, order: readonly string[]): SelectionState {
  return { selected: new Set([...state.selected, ...order]), anchor: state.anchor }
}

export interface SelectionFacts {
  /** All selected keys, shown or not. */
  total: number
  /** Selected and shown now. */
  shown: number
  /** Selected but hidden by the language or the filters. */
  hidden: number
  /** Selected keys whose creative exists: what can be exported or opened. */
  existing: string[]
  /** Selected keys with no creative (including ones that did not fit before): what "Create missing" asks the server to make. */
  missing: string[]
}

export function selectionFacts(
  selected: ReadonlySet<string>,
  cells: readonly MatrixCell[],
  shownKeys: ReadonlySet<string>
): SelectionFacts {
  const byKey = new Map(cells.map((c) => [c.key, c]))
  const existing: string[] = []
  const missing: string[] = []
  let shown = 0
  for (const key of selected) {
    const c = byKey.get(key)
    if (shownKeys.has(key)) shown += 1
    if (!c) continue
    if (c.exists) existing.push(key)
    else missing.push(key)
  }
  return { total: selected.size, shown, hidden: selected.size - shown, existing, missing }
}

/** Selection keys that still name a cell of the matrix (a rebuilt matrix may no longer have one). */
export function pruneSelection(selected: ReadonlySet<string>, matrix: Matrix): Set<string> {
  const keys = new Set(matrix.cells.map((c) => c.key))
  return new Set([...selected].filter((k) => keys.has(k)))
}

/**
 * Where the detail card goes when the language changes: the same product and size in the new language when that creative exists,
 * else nowhere (the card closes). A creative that is not there is not a place to follow to.
 */
export function followLocale(
  focus: string | undefined,
  locale: string,
  cells: readonly MatrixCell[]
): string | undefined {
  if (focus === undefined) return undefined
  const from = cells.find((c) => c.key === focus)
  if (!from) return undefined
  return cells.find(
    (c) => c.productId === from.productId && c.formatId === from.formatId && c.locale === locale && c.exists
  )?.key
}

/** The cells that do not exist yet. */
export const missingCells = (cells: readonly MatrixCell[]): MatrixCell[] => cells.filter((c) => !c.exists)
