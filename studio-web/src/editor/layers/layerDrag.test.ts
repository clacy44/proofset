import { describe, expect, it } from 'vitest'
import type { CreativeDocument } from '../../api/types'
import {
  arrangementChanged,
  awayFromList,
  edgeSpeed,
  edgeVelocity,
  GROUP_BAND,
  liftedIds,
  planDrag,
  sway,
  type RowBox
} from './layerDrag'
import { layerRows } from './ops/rows'
import { dropLayers } from './ops/order'
import { doc, group, shape } from '../testing'

const H = 38

/** The rows of the panel as measured: 38 px each, one under the other (a gap between them when asked). */
function boxes(d: CreativeDocument, collapsed: ReadonlySet<string> = new Set(), spacing = 0, top = 0): RowBox[] {
  return layerRows(d, collapsed).map((r, i) => ({
    id: r.layer.id,
    top: top + i * (H + spacing),
    height: H,
    depth: r.depth,
    group: r.layer.type === 'group',
    expanded: r.layer.type === 'group' && !collapsed.has(r.layer.id)
  }))
}
/** A place in the list as the pointer sees it: row i of the list as it is laid out (the lifted rows closed up for `pk`, where they were for `nat`). */
const pk = (i: number, frac: number, spacing = 0, top = 0) => top + i * (H + spacing) + H * frac
const nat = pk

/** Five layers; the panel lists them a b c d e, top of the stack first. */
const flat = () => doc(['e', 'd', 'c', 'b', 'a'].map((id) => shape(id, 0, 0, 10, 10)))
/** y x [g: m2 m1] bg, top first. */
const grouped = () =>
  doc([
    shape('bg', 0, 0, 10, 10),
    ...group('g', [shape('m1', 0, 0, 10, 10), shape('m2', 0, 0, 10, 10)]),
    shape('x', 0, 0, 10, 10),
    shape('y', 0, 0, 10, 10)
  ])
/** a [g1: p] [g2: q r] b, top first. */
const twoGroups = () =>
  doc([
    shape('b', 0, 0, 10, 10),
    ...group('g2', [shape('r', 0, 0, 10, 10), shape('q', 0, 0, 10, 10)]),
    ...group('g1', [shape('p', 0, 0, 10, 10)]),
    shape('a', 0, 0, 10, 10)
  ])

interface Opts {
  collapsed?: Set<string>
  spacing?: number
  pressed?: string
  outside?: boolean
  armed?: boolean
  home?: boolean
}
const plan = (d: CreativeDocument, ids: string[], y: number, o: Opts = {}) =>
  planDrag({
    doc: d,
    rows: boxes(d, o.collapsed, o.spacing),
    ids,
    pressedId: o.pressed ?? (ids[0] as string),
    y,
    outside: o.outside,
    armed: o.armed,
    home: o.home
  })

describe('a plain row: the gap opens in its place', () => {
  it('keeps the gap at home while the pointer has not left the place of the lifted row, and nothing moves', () => {
    const p = plan(flat(), ['c'], nat(2, 0.5), { armed: false })
    expect(p.kind).toBe('home')
    expect(p.slot).toBeNull()
    expect(p.gap).toEqual({ index: 2, top: 2 * H, height: H, depth: 0 })
    expect(p.offsets.size).toBe(0)
  })
  it('opens the gap where the pointer is: the row under it gives way by one row height, whatever part of the row it is over', () => {
    for (const frac of [0.05, 0.5, 0.95]) {
      const p = plan(flat(), ['c'], pk(1, frac))
      expect(p.kind).toBe('drop')
      expect(p.slot).toEqual({ parent: null, index: 1 })
      expect(p.overId).toBe('b')
      expect(p.gap).toEqual({ index: 1, top: H, height: H, depth: 0 })
      expect([...p.offsets]).toEqual([['b', H]])
    }
  })
  it('moves the gap down when the pointer leaves it, closing the rows up behind', () => {
    const p = plan(flat(), ['c'], pk(3, 0.3)) // over e (the third row of a b d e)
    expect(p.slot).toEqual({ parent: null, index: 3 })
    expect(p.gap).toMatchObject({ index: 3, top: 3 * H })
    expect([...p.offsets]).toEqual([['d', -H]]) // d moves up into the old place of c
  })
  it('is the same as home where the layer would not change places (over the row below it)', () => {
    const d = flat()
    const p = plan(d, ['c'], pk(2, 0.5))
    expect(p.kind).toBe('home')
    expect(p.slot).toBeNull()
    expect(p.gap?.index).toBe(2)
    expect(p.offsets.size).toBe(0)
    expect(arrangementChanged(d, dropLayers(d, ['c'], { parent: null, index: 2 }))).toBe(false)
  })
  it('lands first over the first row, and above the list', () => {
    for (const y of [pk(0, 0.2), -20]) {
      const p = plan(flat(), ['c'], y)
      expect(p.slot).toEqual({ parent: null, index: 0 })
      expect(p.gap?.index).toBe(0)
      expect([...p.offsets]).toEqual([
        ['a', H],
        ['b', H]
      ])
    }
  })
  it('lands last below the last row, and below the list', () => {
    for (const y of [pk(4, 0), pk(6, 2)]) {
      const p = plan(flat(), ['c'], y)
      expect(p.slot).toEqual({ parent: null, index: 4 })
      expect(p.gap).toEqual({ index: 4, top: 4 * H, height: H, depth: 0 })
      expect([...p.offsets]).toEqual([
        ['d', -H],
        ['e', -H]
      ])
    }
  })
  it('depends on the pointer alone: down past several rows and back gives the same plans', () => {
    const d = flat()
    const ys = [pk(1, 0.5), pk(2, 0.5), pk(3, 0.5), pk(4, 0.2)]
    const down = ys.map((y) => plan(d, ['c'], y).key)
    const up = [...ys].reverse().map((y) => plan(d, ['c'], y).key)
    expect(up).toEqual([...down].reverse())
    expect(new Set(down).size).toBe(4)
    expect(plan(d, ['c'], pk(4, 0.2)).slot).toEqual({ parent: null, index: 4 })
  })
  it('puts the gap under the pointer in a list that has spaces between the rows and an offset from the top', () => {
    const d = flat()
    const rows = boxes(d, new Set(), 2, 6)
    const p = planDrag({ doc: d, rows, ids: ['c'], pressedId: 'c', y: pk(3, 0.5, 2, 6) })
    expect(p.slot).toEqual({ parent: null, index: 3 })
    expect(p.gap).toEqual({ index: 3, top: 6 + 3 * (H + 2), height: H + 2, depth: 0 })
    expect([...p.offsets]).toEqual([['d', -(H + 2)]])
  })
  it('closes up over a lifted row at the top: the rows below it move up and the gap opens at the pointer', () => {
    const p = plan(flat(), ['a'], pk(2, 0.5)) // remaining b c d e: over d
    expect(p.gap).toEqual({ index: 2, top: 2 * H, height: H, depth: 0 })
    expect([...p.offsets]).toEqual([
      ['b', -H],
      ['c', -H]
    ])
  })
  it('is no target while the pointer is away from the list: the gap stays at home, so the list does not move', () => {
    const p = plan(flat(), ['c'], pk(1, 0.25), { outside: true })
    expect(p.kind).toBe('refused')
    expect(p.gap).toEqual({ index: 2, top: 2 * H, height: H, depth: 0 })
    expect(p.slot).toBeNull()
    expect(p.offsets.size).toBe(0)
  })
  it('goes home when asked, wherever the pointer is', () => {
    const p = plan(flat(), ['c'], pk(0, 0.5), { home: true })
    expect(p.kind).toBe('home')
    expect(p.gap).toEqual({ index: 2, top: 2 * H, height: H, depth: 0 })
    expect(p.offsets.size).toBe(0)
  })
})

describe('a group row: before, into, after', () => {
  /** The grouped list without y: x g m2 m1 bg is the list of rows that stay. */
  it('has a middle band for the group and an upper and a lower band for before and after', () => {
    expect(GROUP_BAND.from).toBeGreaterThan(0.2)
    expect(GROUP_BAND.to).toBeLessThan(0.8)
    const d = grouped()
    const before = plan(d, ['y'], pk(1, 0.1))
    expect(before.kind).toBe('drop')
    expect(before.slot).toEqual({ parent: null, index: 1 })
    expect(before.gap).toMatchObject({ index: 1, depth: 0 })
    const into = plan(d, ['y'], pk(1, 0.5))
    expect(into.kind).toBe('into')
    expect(into.slot).toEqual({ parent: 'g', index: 0 })
    expect(into.ring).toBe('g')
    expect(into.gap).toBeNull() // no gap: the group is the target
    expect(into.ringBox).toEqual({ top: H, height: H }) // where the ring is drawn: the group row's place in the closed-up list
    const after = plan(d, ['y'], pk(1, 0.9))
    expect(after.kind).toBe('drop')
    expect(after.slot).toEqual({ parent: 'g', index: 0 }) // an open group: after it is at the top of its members
    expect(after.gap).toMatchObject({ index: 2, depth: 1 })
  })
  it('puts the gap after a collapsed group at the top level', () => {
    const closed = plan(grouped(), ['y'], pk(1, 0.9), { collapsed: new Set(['g']) })
    expect(closed.slot).toEqual({ parent: null, index: 2 })
    expect(closed.gap).toMatchObject({ index: 2, depth: 0 })
  })
  it('closes the rows up when the group is the target', () => {
    const p = plan(grouped(), ['y'], pk(1, 0.5))
    expect(p.offsets.get('x')).toBe(-H)
    expect(p.offsets.get('g')).toBe(-H)
  })
  it('reads a member row as a place inside the group, and the row after the group as the top level', () => {
    const d = grouped()
    // the rows that stay: x g m2 m1 bg
    expect(plan(d, ['y'], pk(2, 0.2)).slot).toEqual({ parent: 'g', index: 0 }) // over m2: before it, first in the group
    expect(plan(d, ['y'], pk(3, 0.2)).slot).toEqual({ parent: 'g', index: 1 })
    expect(plan(d, ['y'], pk(3, 0.2)).gap).toMatchObject({ index: 3, depth: 1 })
    expect(plan(d, ['y'], pk(2, 0.8)).slot).toEqual({ parent: 'g', index: 0 }) // a member that is not the last: the gap opens in its place
    expect(plan(d, ['y'], pk(4, 0.2)).slot).toEqual({ parent: null, index: 2 }) // over bg: before bg, outside the group
    expect(plan(d, ['y'], pk(4, 0.2)).gap).toMatchObject({ index: 4, depth: 0 })
  })
  it('lets a layer be put last in an open group: over the lower half of its last member the gap opens below it', () => {
    const p = plan(grouped(), ['y'], pk(3, 0.8))
    expect(p.slot).toEqual({ parent: 'g', index: 2 })
    expect(p.gap).toMatchObject({ index: 4, depth: 1 })
    expect(p.offsets.has('bg')).toBe(false) // y was above it: it closed up and the gap opened in the same place
  })
  it('leaves a member out of its group when it is dragged to the top level', () => {
    const d = grouped()
    const p = plan(d, ['m2'], pk(1, 0.5)) // the rows that stay: y x g m1 bg; over x
    expect(p.slot).toEqual({ parent: null, index: 1 })
    expect(p.gap?.depth).toBe(0)
    expect(arrangementChanged(d, dropLayers(d, ['m2'], p.slot!))).toBe(true)
  })
  it('keeps the gap of a member at home, indented', () => {
    const p = plan(grouped(), ['m2'], nat(3, 0.5), { armed: false })
    expect(p.kind).toBe('home')
    expect(p.gap?.depth).toBe(1)
  })
  it('lifts the members with a dragged group', () => {
    const d = grouped()
    expect([...liftedIds(d, ['g'])].sort()).toEqual(['g', 'm1', 'm2'])
    const p = plan(d, ['g'], pk(1, 0.5)) // the rows that stay: y x bg; over x
    expect(p.gap?.height).toBe(3 * H)
    expect(p.slot).toEqual({ parent: null, index: 1 })
    expect(p.gap).toMatchObject({ index: 1, top: H })
    expect(p.offsets.get('x')).toBe(3 * H)
    expect(p.offsets.has('bg')).toBe(false) // the group was above it: it closed up and the gap opened in the same place
    const home = plan(d, ['g'], nat(3, 0.5), { armed: false })
    expect(home.kind).toBe('home')
    expect(home.gap).toEqual({ index: 2, top: 2 * H, height: 3 * H, depth: 0 })
  })
  it('is not the group that closed up into the place of the lifted row until the pointer has left that place', () => {
    // r G m x: r is lifted and G closes up into its place
    const d = doc([shape('x', 0, 0, 10, 10), ...group('G', [shape('m', 0, 0, 10, 10)]), shape('r', 0, 0, 10, 10)])
    const unarmed = plan(d, ['r'], nat(0, 0.5), { armed: false })
    expect(unarmed.kind).toBe('home')
    expect(unarmed.ring).toBeNull()
    const armed = plan(d, ['r'], nat(0, 0.5))
    expect(armed.kind).toBe('into')
    expect(armed.ring).toBe('G')
  })
})

describe('where a drop is not possible', () => {
  it('refuses a group over the middle of another group and over its members: the gap stays at home, nothing to commit', () => {
    const d = twoGroups()
    // the rows that stay: a g2 r q b
    const into = plan(d, ['g1'], pk(1, 0.5))
    expect(into.kind).toBe('refused')
    expect(into.gap).toEqual({ index: 1, top: H, height: 2 * H, depth: 0 }) // g1 and its member p: the well stays where they were
    expect(into.offsets.size).toBe(0)
    expect(into.ring).toBeNull()
    expect(into.slot).toBeNull()
    const member = plan(d, ['g1'], pk(2, 0.3))
    expect(member.kind).toBe('refused')
    expect(member.gap).toEqual(into.gap)
    expect(member.overId).toBe('q')
  })
  it('lets the group go before and after the other group, at the top level', () => {
    const d = twoGroups()
    expect(plan(d, ['g1'], pk(1, 0.1)).kind).toBe('home') // before g2 is where it is
    expect(plan(d, ['g1'], pk(4, 0.5)).slot).toEqual({ parent: null, index: 2 }) // before b: below the other group
    expect(plan(d, ['g1'], pk(4, 0.5)).kind).toBe('drop')
    expect(plan(d, ['g1'], pk(5, 0)).slot).toEqual({ parent: null, index: 3 }) // below the list
  })
  it('refuses a group below the last member of another group (its own place would be inside it)', () => {
    const d = twoGroups()
    expect(plan(d, ['g1'], pk(3, 0.9)).kind).toBe('refused')
  })
  it('refuses the only member of a group dropped into that group', () => {
    const d = twoGroups()
    expect(plan(d, ['p'], pk(1, 0.5)).kind).toBe('refused') // the rows that stay: a g1 g2 r q b; over g1
  })
  it('lets a layer into a group, and closes the other rows up while it hovers', () => {
    const d = twoGroups()
    const p = plan(d, ['a'], pk(2, 0.5)) // the rows that stay: g1 p g2 r q b; over g2
    expect(p.kind).toBe('into')
    expect(p.offsets.get('g1')).toBe(-H) // a is gone from the top: the rows below it close up
    expect(p.offsets.get('b')).toBe(-H)
  })
})

describe('several rows together', () => {
  it('lifts them all and opens a gap of their total height', () => {
    const d = flat()
    const p = plan(d, ['a', 'c'], pk(1, 0.25), { pressed: 'c' }) // the rows that stay: b d e; over d
    expect(p.gap?.height).toBe(2 * H)
    expect(p.slot).toEqual({ parent: null, index: 1 })
    expect(p.gap).toMatchObject({ index: 1, top: H })
    expect([...p.offsets]).toEqual([['b', -H]]) // b closes up over a; d and e are where the gap's far edge leaves them
  })
  it('keeps the gap at the pressed row while the pointer is over any of the lifted rows', () => {
    const d = flat()
    for (const y of [nat(0, 0.5), nat(2, 0.5)]) {
      const p = plan(d, ['a', 'c'], y, { pressed: 'c', armed: false })
      expect(p.kind).toBe('home')
      expect(p.gap).toMatchObject({ index: 1, height: 2 * H })
    }
  })
  it('refuses a mix with a group where a group cannot go', () => {
    const d = twoGroups()
    expect(plan(d, ['a', 'g1'], pk(1, 0.5), { pressed: 'g1' }).kind).toBe('refused') // the rows that stay: g2 r q b; over g2
  })
})

describe('arrangementChanged', () => {
  it('is false for the same document and for the same order, true for a move or a regroup', () => {
    const d = grouped()
    expect(arrangementChanged(d, d)).toBe(false)
    expect(arrangementChanged(d, { ...d, layers: [...d.layers] })).toBe(false)
    expect(arrangementChanged(d, dropLayers(d, ['y'], { parent: null, index: 2 }))).toBe(true)
    expect(arrangementChanged(d, dropLayers(d, ['y'], { parent: 'g', index: 0 }))).toBe(true)
  })
})

describe('edgeSpeed', () => {
  it('is zero beyond the zone and fastest on the edge and past it', () => {
    expect(edgeSpeed(40)).toBe(0)
    expect(edgeSpeed(28)).toBe(0)
    expect(edgeSpeed(0)).toBe(edgeSpeed(-30))
    expect(edgeSpeed(0)).toBeCloseTo(720)
  })
  it('grows as the pointer comes closer to the edge', () => {
    const v = [27, 20, 14, 8, 3, 0].map((d) => edgeSpeed(d))
    for (let i = 1; i < v.length; i++) expect(v[i]).toBeGreaterThan(v[i - 1] as number)
    expect(v[0]).toBeGreaterThan(0)
  })
  it('follows the zone and the top speed it is given', () => {
    expect(edgeSpeed(10, 10, 100)).toBe(0)
    expect(edgeSpeed(0, 10, 100)).toBeCloseTo(100)
    expect(edgeSpeed(5, 10, 100)).toBeLessThan(100)
  })
})

describe('edgeVelocity', () => {
  it('scrolls up near the top edge, down near the bottom edge, and not in between', () => {
    expect(edgeVelocity(300, 100, 500)).toBe(0)
    expect(edgeVelocity(110, 100, 500)).toBeLessThan(0)
    expect(edgeVelocity(490, 100, 500)).toBeGreaterThan(0)
  })
  it('is fastest on the edge and past it, and grows towards it', () => {
    expect(edgeVelocity(100, 100, 500)).toBeCloseTo(-720)
    expect(edgeVelocity(40, 100, 500)).toBe(edgeVelocity(100, 100, 500))
    expect(Math.abs(edgeVelocity(105, 100, 500))).toBeGreaterThan(Math.abs(edgeVelocity(120, 100, 500)))
  })
  it('does not pick a side for a list too short to have both zones', () => {
    expect(edgeVelocity(110, 100, 130)).toBe(0)
  })
})

describe('sway', () => {
  it('follows the pointer sideways a little, with the same sign', () => {
    expect(sway(0)).toBe(0)
    expect(sway(20)).toBeGreaterThan(0)
    expect(sway(20)).toBeLessThan(20)
    expect(sway(-20)).toBe(-sway(20))
  })
  it('is clamped to a few pixels', () => {
    expect(sway(400)).toBe(6)
    expect(sway(-400)).toBe(-6)
    expect(sway(400, 0.5, 3)).toBe(3)
  })
})

describe('awayFromList', () => {
  const box = { left: 100, right: 360, top: 200, bottom: 600 }
  it('is false over the list and a little beyond its edges', () => {
    expect(awayFromList(box, 200, 400)).toBe(false)
    expect(awayFromList(box, 90, 400)).toBe(false)
    expect(awayFromList(box, 200, 650)).toBe(false) // below the list: the end of the stack, and the edge scrolls
    expect(awayFromList(box, 200, 150)).toBe(false)
  })
  it('is true when the pointer has left sideways or is far above or below', () => {
    expect(awayFromList(box, 20, 400)).toBe(true)
    expect(awayFromList(box, 420, 400)).toBe(true)
    expect(awayFromList(box, 200, 100)).toBe(true)
    expect(awayFromList(box, 200, 700)).toBe(true)
  })
})
