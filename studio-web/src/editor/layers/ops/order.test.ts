import { describe, expect, it } from 'vitest'
import { layerRows } from './rows'
import { dropLayers, reorderLayers, slotFor } from './order'
import { groupLayers } from './groups'
import { doc, ids, shape, text } from '../../testing'

const base = () =>
  doc([
    shape('bg', 0, 0, 1000, 1000),
    shape('a', 100, 100, 100, 100),
    text('b', 300, 100, 100, 50),
    shape('c', 500, 100, 100, 100)
  ])

describe('reorderLayers', () => {
  it('moves forward and backward one step', () => {
    expect(ids(reorderLayers(base(), ['a'], 'forward'))).toEqual(['bg', 'b', 'a', 'c'])
    expect(ids(reorderLayers(base(), ['c'], 'backward'))).toEqual(['bg', 'a', 'c', 'b'])
  })
  it('does nothing at the ends', () => {
    const d = base()
    expect(reorderLayers(d, ['c'], 'forward')).toBe(d)
    expect(reorderLayers(d, ['bg'], 'backward')).toBe(d)
  })
  it('brings to front and sends to back', () => {
    expect(ids(reorderLayers(base(), ['a'], 'front'))).toEqual(['bg', 'b', 'c', 'a'])
    expect(ids(reorderLayers(base(), ['c'], 'back'))).toEqual(['c', 'bg', 'a', 'b'])
  })
  it('moves a group as one block', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc // bg b g a c
    expect(ids(reorderLayers(g, ['g'], 'backward'))).toEqual(['bg', 'g', 'a', 'c', 'b'])
    expect(ids(reorderLayers(g, ['b'], 'forward'))).toEqual(['bg', 'g', 'a', 'c', 'b'])
  })
  it('moves a member within its group only', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc
    const r = reorderLayers(g, ['a'], 'forward')
    expect(ids(r)).toEqual(['bg', 'b', 'g', 'c', 'a'])
    expect(reorderLayers(r, ['a'], 'forward')).toBe(r)
  })
})

describe('layerRows and dropLayers', () => {
  it('lists the stack top first with group members under their group', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc // bg b g a c
    expect(layerRows(g).map((r) => r.layer.id + ':' + r.depth)).toEqual(['g:0', 'c:1', 'a:1', 'b:0', 'bg:0'])
    expect(layerRows(g, new Set(['g'])).map((r) => r.layer.id)).toEqual(['g', 'b', 'bg'])
  })
  it('drops a layer above another at the top level', () => {
    // top first: c, b, a, bg. Drop a at the top.
    const r = dropLayers(base(), ['a'], { parent: null, index: 0 })
    expect(ids(r)).toEqual(['bg', 'b', 'c', 'a'])
  })
  it('drops a layer to the bottom', () => {
    const r = dropLayers(base(), ['c'], { parent: null, index: 3 })
    expect(ids(r)).toEqual(['c', 'bg', 'a', 'b'])
  })
  it('drops a layer into a group and out again', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc // bg b g a c ; top first: g(c a) b bg
    const into = dropLayers(g, ['b'], { parent: 'g', index: 1 })
    expect(ids(into)).toEqual(['bg', 'g', 'a', 'b', 'c'])
    expect(into.layers.find((l) => l.id === 'b')?.groupId).toBe('g')
    const out = dropLayers(into, ['b'], { parent: null, index: 0 })
    expect(out.layers.find((l) => l.id === 'b')?.groupId).toBeUndefined()
    expect(ids(out)).toEqual(['bg', 'g', 'a', 'c', 'b'])
  })
  it('does not nest groups', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc
    const g2 = groupLayers(g, ['b', 'bg'], 'h')
    expect(g2).not.toBeNull()
    const d = dropLayers(g2!.doc, ['h'], { parent: 'g', index: 0 })
    expect(d).toBe(g2!.doc)
  })
  it('removes a group that a drag leaves empty', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc
    const r = dropLayers(g, ['a', 'c'], { parent: null, index: 0 })
    expect(r.layers.some((l) => l.type === 'group')).toBe(false)
    expect(ids(r)).toEqual(['bg', 'b', 'a', 'c'])
  })
  it('computes the slot for a pointer over a row', () => {
    const d = base() // top first: c b a bg
    expect(slotFor(d, ['a'], 'c', 'before')).toEqual({ parent: null, index: 0 })
    expect(slotFor(d, ['a'], 'bg', 'after')).toEqual({ parent: null, index: 3 })
    // Over b, with a being moved: the list without a is c b bg.
    expect(slotFor(d, ['a'], 'b', 'after')).toEqual({ parent: null, index: 2 })
    const g = groupLayers(d, ['a', 'c'], 'g')!.doc
    expect(slotFor(g, ['b'], 'g', 'after', true)).toEqual({ parent: 'g', index: 0 })
    expect(slotFor(g, ['b'], 'g', 'after', false)).toEqual({ parent: null, index: 1 })
    expect(slotFor(g, ['b'], 'a', 'before')).toEqual({ parent: 'g', index: 1 })
  })
})
