import { describe, expect, it } from 'vitest'
import { groupLayers, ungroupLayers } from './groups'
import { moveLayers, recomputeGroupBoxes, topLevelSelection } from './basics'
import { doc, ids, shape, text } from '../../testing'

const base = () =>
  doc([
    shape('bg', 0, 0, 1000, 1000),
    shape('a', 100, 100, 100, 100),
    text('b', 300, 100, 100, 50),
    shape('c', 500, 100, 100, 100)
  ])

describe('groups', () => {
  it('groups two layers where the higher one was, with a box that covers them', () => {
    const r = groupLayers(base(), ['a', 'c'], 'g')!
    expect(ids(r.doc)).toEqual(['bg', 'b', 'g', 'a', 'c'])
    const g = r.doc.layers.find((l) => l.id === 'g')!
    expect([g.x, g.y, g.width, g.height]).toEqual([100, 100, 500, 100])
    expect(r.doc.layers.filter((l) => l.groupId === 'g').map((l) => l.id)).toEqual(['a', 'c'])
  })
  it('needs two layers', () => {
    expect(groupLayers(base(), ['a'])).toBeNull()
  })
  it('ungroups, leaving the members in place', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc
    const r = ungroupLayers(g, ['g'])
    expect(ids(r.doc)).toEqual(['bg', 'b', 'a', 'c'])
    expect(r.doc.layers.some((l) => l.groupId)).toBe(false)
    expect(r.ids).toEqual(['a', 'c'])
  })
  it('keeps the group box equal to the union of its members', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc
    const moved = recomputeGroupBoxes(moveLayers(g, ['a'], -50, 0))
    const box = moved.layers.find((l) => l.id === 'g')!
    expect(box.x).toBe(50)
    expect(box.width).toBe(550)
  })
  it('collapses a selection of a group and its member to the group', () => {
    const g = groupLayers(base(), ['a', 'c'], 'g')!.doc
    expect(topLevelSelection(g, ['a', 'g', 'b'])).toEqual(['b', 'g'])
  })
})
