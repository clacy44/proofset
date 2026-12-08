import { describe, expect, it } from 'vitest'
import type { Format, Matrix, MatrixCell } from '../../api/types'
import { cell } from '../../shared/testing'
import type { ReviewLookup } from '../../review/reviewModel'
import {
  annotateCells,
  cellState,
  clickCell,
  countProducts,
  countStates,
  formatColumns,
  followLocale,
  pruneSelection,
  rangeKeys,
  selectAll,
  selectionFacts,
  shownCells,
  type SelectionState
} from './matrixModel'

const fmt = (id: string, group: Format['group']): Format => ({
  id,
  name: id,
  group,
  width: 100,
  height: 100,
  inDefaultSet: true
})
const mk = (product: string, format: string, locale: string, over: Partial<MatrixCell> = {}): MatrixCell =>
  cell({ key: product + '/' + format + '/' + locale, productId: product, formatId: format, locale, ...over })

function sample(): Matrix {
  const formats = [fmt('sq', 'social'), fmt('st', 'social'), fmt('lb', 'display')]
  const products = [
    { id: 'a', name: 'A', description: '' },
    { id: 'b', name: 'B', description: '' }
  ]
  const cells: MatrixCell[] = []
  for (const p of products)
    for (const f of formats) for (const l of ['en', 'es']) cells.push(mk(p.id, f.id, l, { exists: true, revision: 1 }))
  return { products, formats, locales: ['en', 'es'], cells }
}

describe('cellState', () => {
  it('reads each cell as one state', () => {
    expect(cellState(mk('a', 'sq', 'en', { exists: false }))).toBe('notCreated')
    expect(
      cellState(
        mk('a', 'sq', 'en', {
          exists: false,
          failure: { templateId: 't', formatId: 'sq', productId: 'a', locale: 'en', slot: 'cta', reason: 'too wide' }
        })
      )
    ).toBe('failed')
    expect(cellState(mk('a', 'sq', 'en'))).toBe('notReviewed')
    expect(cellState(mk('a', 'sq', 'en', { worst: 'notChecked' }))).toBe('notChecked')
    expect(cellState(mk('a', 'sq', 'en', { worst: 'pass' }))).toBe('passed')
    expect(cellState(mk('a', 'sq', 'en', { worst: 'info' }))).toBe('passed')
    expect(cellState(mk('a', 'sq', 'en', { worst: 'warning' }))).toBe('warning')
    expect(cellState(mk('a', 'sq', 'en', { worst: 'blocking' }))).toBe('blocked')
    expect(cellState(mk('a', 'sq', 'en', { worst: 'pass', approved: true }))).toBe('approved')
  })

  it('does not count an approval that is out of date', () => {
    // The studio says approved only for an approval that counts; one that no longer counts is "approvalStale" and not approved.
    expect(cellState(mk('a', 'sq', 'en', { approved: false, approvalStale: true, worst: null }))).toBe('outOfDate')
    // Reviewed again since: it is read by that review, and the old approval stays uncounted.
    expect(cellState(mk('a', 'sq', 'en', { approved: false, approvalStale: true, worst: 'warning' }))).toBe('warning')
  })

  it('reads a null worst as no review that counts, never as passed', () => {
    expect(cellState(mk('a', 'sq', 'en', { worst: null }))).toBe('notReviewed')
  })

  it('reads a review the studio calls stale as out of date, whatever the reason', () => {
    expect(
      cellState({ ...mk('a', 'sq', 'en', { worst: null }), reviewStale: true, staleReason: 'brandKitChanged' })
    ).toBe('outOfDate')
  })

  it('annotates the cells from the stored reviews and leaves the rest as they were', () => {
    const cells = [
      mk('a', 'sq', 'en', { worst: null }),
      mk('b', 'sq', 'en', { worst: null }),
      mk('c', 'sq', 'en', { exists: false })
    ]
    const lookup = (k: string): ReviewLookup =>
      k === 'a/sq/en'
        ? {
            key: k,
            revision: 1,
            reviewedAt: '',
            worst: 'pass',
            outcomes: [],
            stale: true,
            staleReason: 'creativeChanged'
          }
        : k === 'b/sq/en'
          ? null
          : undefined
    const out = annotateCells(cells, lookup)
    expect(out[0]).toMatchObject({ reviewStale: true, staleReason: 'creativeChanged' })
    expect(out[1]).toBe(cells[1])
    expect(out[2]).toBe(cells[2])
    expect(annotateCells(cells, () => undefined)).toEqual(cells)
    expect(countStates(out).outOfDate).toBe(1)
  })

  it('never reads something that could not be checked as passed, or as a fault', () => {
    const c = mk('a', 'sq', 'en', { worst: 'notChecked' })
    expect(cellState(c)).not.toBe('passed')
    expect(cellState(c)).not.toBe('warning')
    expect(cellState(c)).not.toBe('blocked')
  })
})

describe('counts', () => {
  it('add up to the cells counted, in every state', () => {
    const cells = [
      mk('a', 'sq', 'en'),
      mk('a', 'st', 'en', { exists: false }),
      mk('a', 'lb', 'en', { worst: 'blocking' }),
      mk('b', 'sq', 'en', { approved: true }),
      mk('b', 'st', 'en', { worst: 'warning' })
    ]
    const counts = countStates(cells)
    const { all, ...states } = counts
    expect(all).toBe(5)
    expect(Object.values(states).reduce((a, b) => a + b, 0)).toBe(all)
    expect(counts).toMatchObject({
      notReviewed: 1,
      notCreated: 1,
      blocked: 1,
      approved: 1,
      warning: 1,
      notChecked: 0,
      outOfDate: 0
    })
    expect([...countProducts(cells)]).toEqual([
      ['a', 3],
      ['b', 2]
    ])
  })
})

describe('shownCells', () => {
  it('lists the language row by row, in the matrix order', () => {
    const m = sample()
    expect(shownCells(m, 'en', {}).map((c) => c.key)).toEqual([
      'a/sq/en',
      'a/st/en',
      'a/lb/en',
      'b/sq/en',
      'b/st/en',
      'b/lb/en'
    ])
  })

  it('filters by product and by state together', () => {
    const m = sample()
    const i = m.cells.findIndex((c) => c.key === 'b/st/en')
    m.cells[i] = { ...m.cells[i]!, worst: 'blocking' }
    expect(shownCells(m, 'en', { productId: 'b' }).map((c) => c.key)).toEqual(['b/sq/en', 'b/st/en', 'b/lb/en'])
    expect(shownCells(m, 'en', { state: 'blocked' }).map((c) => c.key)).toEqual(['b/st/en'])
    expect(shownCells(m, 'en', { productId: 'a', state: 'blocked' })).toEqual([])
  })
})

describe('formatColumns', () => {
  it('groups the formats and keeps their order', () => {
    const cols = formatColumns([fmt('sq', 'social'), fmt('lb', 'display'), fmt('st', 'social')])
    expect(cols.map((c) => [c.label, c.formats.map((f) => f.id)])).toEqual([
      ['Social', ['sq', 'st']],
      ['Display', ['lb']]
    ])
  })
})

describe('selecting', () => {
  const order = ['k1', 'k2', 'k3', 'k4', 'k5']
  const empty: SelectionState = { selected: new Set() }

  it('selects a range from the anchor in either direction', () => {
    expect(rangeKeys(order, 'k2', 'k4')).toEqual(['k2', 'k3', 'k4'])
    expect(rangeKeys(order, 'k4', 'k2')).toEqual(['k2', 'k3', 'k4'])
    expect(rangeKeys(order, undefined, 'k3')).toEqual(['k3'])
    expect(rangeKeys(order, 'gone', 'k3')).toEqual(['k3'])
    expect(rangeKeys(order, 'k1', 'gone')).toEqual([])
  })

  it('toggles on a plain click and sets the anchor', () => {
    const one = clickCell(empty, { key: 'k2', shift: false }, order)
    expect([...one.selected]).toEqual(['k2'])
    expect(one.anchor).toBe('k2')
    const off = clickCell(one, { key: 'k2', shift: false }, order)
    expect(off.selected.size).toBe(0)
  })

  it('adds the range on a Shift-click and keeps the anchor', () => {
    const one = clickCell(empty, { key: 'k2', shift: false }, order)
    const range = clickCell(one, { key: 'k4', shift: true }, order)
    expect([...range.selected].sort()).toEqual(['k2', 'k3', 'k4'])
    expect(range.anchor).toBe('k2')
    const wider = clickCell(range, { key: 'k5', shift: true }, order)
    expect([...wider.selected].sort()).toEqual(['k2', 'k3', 'k4', 'k5'])
  })

  it('acts as a plain click when there is no anchor in view', () => {
    const r = clickCell(empty, { key: 'k3', shift: true }, order)
    expect([...r.selected]).toEqual(['k3'])
    const hidden = clickCell({ selected: new Set(['x']), anchor: 'x' }, { key: 'k3', shift: true }, order)
    expect([...hidden.selected].sort()).toEqual(['k3', 'x'])
  })

  it('selects all that are shown and keeps what was already selected', () => {
    const r = selectAll({ selected: new Set(['other']) }, order)
    expect(r.selected.size).toBe(6)
  })
})

describe('selectionFacts', () => {
  it('separates the creatives that exist, the missing ones and the ones the filters hide', () => {
    const cells = [
      mk('a', 'sq', 'en'),
      mk('a', 'st', 'en', { exists: false }),
      mk('a', 'lb', 'en', {
        exists: false,
        failure: { templateId: 't', formatId: 'lb', productId: 'a', locale: 'en', slot: 's', reason: 'r' }
      }),
      mk('a', 'sq', 'es')
    ]
    const facts = selectionFacts(
      new Set(['a/sq/en', 'a/st/en', 'a/sq/es', 'gone/x/en']),
      cells,
      new Set(['a/sq/en', 'a/st/en'])
    )
    expect(facts).toEqual({ total: 4, shown: 2, hidden: 2, existing: ['a/sq/en', 'a/sq/es'], missing: ['a/st/en'] })
  })

  it('prunes keys the matrix no longer has', () => {
    const m = sample()
    expect([...pruneSelection(new Set(['a/sq/en', 'zzz']), m)]).toEqual(['a/sq/en'])
  })
})

describe('followLocale', () => {
  const cells = [
    mk('a', 'sq', 'en', { exists: true }),
    mk('a', 'sq', 'es', { exists: true }),
    mk('a', 'st', 'en', { exists: true }),
    mk('a', 'st', 'es', { exists: false }),
    mk('b', 'sq', 'en', { exists: true })
  ]
  it('moves to the same product and size in the new language', () => {
    expect(followLocale('a/sq/en', 'es', cells)).toBe('a/sq/es')
    expect(followLocale('a/sq/es', 'en', cells)).toBe('a/sq/en')
  })
  it('closes when that creative does not exist, or is not known, or nothing was open', () => {
    expect(followLocale('a/st/en', 'es', cells)).toBeUndefined()
    expect(followLocale('b/sq/en', 'es', cells)).toBeUndefined()
    expect(followLocale('gone/sq/en', 'es', cells)).toBeUndefined()
    expect(followLocale(undefined, 'es', cells)).toBeUndefined()
  })
})
