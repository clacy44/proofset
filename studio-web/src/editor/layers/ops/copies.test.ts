import { describe, expect, it } from 'vitest'
import { deleteLayers, duplicateLayers } from './copies'
import { doc, group, ids, shape, text } from '../../testing'

const base = () =>
  doc([
    shape('bg', 0, 0, 1000, 1000),
    shape('a', 100, 100, 100, 100),
    text('b', 300, 100, 100, 50),
    shape('c', 500, 100, 100, 100)
  ])

describe('delete and duplicate', () => {
  it('deletes layers', () => {
    expect(ids(deleteLayers(base(), ['a', 'b']))).toEqual(['bg', 'c'])
  })
  it('deletes a group with its members, and a group left empty', () => {
    const d0 = doc([shape('bg', 0, 0, 10, 10), ...group('g', [shape('m1', 1, 1, 5, 5), shape('m2', 2, 2, 5, 5)])])
    expect(ids(deleteLayers(d0, ['g']))).toEqual(['bg'])
    expect(ids(deleteLayers(d0, ['m1', 'm2']))).toEqual(['bg'])
    expect(ids(deleteLayers(d0, ['m1']))).toEqual(['bg', 'g', 'm2'])
  })
  it('makes free copies with new ids, no slot, no link and no overrides', () => {
    const d0 = base()
    d0.layers[2] = { ...d0.layers[2]!, slot: 'headline', link: 'headline', overrides: ['x'] }
    const { doc: d, ids: made } = duplicateLayers(d0, ['b'])
    expect(ids(d)).toEqual(['bg', 'a', 'b', made[0], 'c'])
    const copy = d.layers[3]!
    expect(copy.id).not.toBe('b')
    expect(copy.slot).toBeUndefined()
    expect(copy.link).toBeUndefined()
    expect(copy.overrides).toEqual([])
    expect(copy.x).toBe(316)
    expect(copy.name).toBe('b copy')
  })
  it('names the copy of a button that has the default name by the name shown, never "CTA copy"', () => {
    const d0 = base()
    d0.layers[2] = { ...d0.layers[2]!, type: 'cta', name: 'CTA' } as unknown as (typeof d0.layers)[number]
    const { doc: d, ids: made } = duplicateLayers(d0, ['b'])
    expect(d.layers.find((l) => l.id === made[0])!.name).toBe('Button copy')
  })
  it('duplicates a group with new member ids pointing at the new group', () => {
    const d0 = doc([...group('g', [shape('m1', 1, 1, 5, 5), shape('m2', 2, 2, 5, 5)])])
    const { doc: d, ids: made } = duplicateLayers(d0, ['g'])
    expect(d.layers.length).toBe(6)
    const g2 = d.layers.find((l) => l.id === made[0])!
    expect(g2.type).toBe('group')
    const kids = d.layers.filter((l) => l.groupId === g2.id)
    expect(kids.length).toBe(2)
    expect(new Set(d.layers.map((l) => l.id)).size).toBe(6)
  })
})
