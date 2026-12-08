import { describe, expect, it } from 'vitest'
import { collectTargets, snapRect } from './snapping'

const sources = {
  artboard: { width: 1000, height: 800 },
  safeArea: { top: 50, right: 50, bottom: 50, left: 50 },
  layers: [{ x: 300, y: 200, width: 100, height: 60 }]
}

describe('collectTargets', () => {
  it('has the edges and centre lines of the artboard', () => {
    const t = collectTargets({ ...sources, safeArea: undefined, layers: [] })
    expect(t.filter((x) => x.axis === 'x').map((x) => x.value)).toEqual([0, 500, 1000])
    expect(t.filter((x) => x.axis === 'y').map((x) => x.value)).toEqual([0, 400, 800])
  })
  it('adds the safe-area edges only when given', () => {
    const t = collectTargets({ ...sources, layers: [] })
    expect(
      t
        .filter((x) => x.kind === 'safe')
        .map((x) => x.value)
        .sort((a, b) => a - b)
    ).toEqual([50, 50, 750, 950])
  })
  it('adds the edges and centres of other layers', () => {
    const t = collectTargets({ ...sources, safeArea: undefined })
    expect(t.filter((x) => x.kind === 'layer' && x.axis === 'x').map((x) => x.value)).toEqual([300, 350, 400])
  })
})

describe('snapRect', () => {
  const targets = collectTargets(sources)

  it('pulls a near edge onto the artboard edge', () => {
    const r = snapRect({ x: 4, y: 100, width: 80, height: 40 }, targets, 6)
    expect(r.dx).toBe(-4)
    expect(r.lines.some((l) => l.axis === 'x' && l.value === 0 && l.kind === 'artboard')).toBe(true)
  })

  it('snaps the centre to the centre line', () => {
    const r = snapRect({ x: 458, y: 100, width: 80, height: 40 }, targets, 6)
    expect(r.dx).toBe(2)
    expect(r.lines.some((l) => l.value === 500)).toBe(true)
  })

  it('does nothing outside the threshold', () => {
    const r = snapRect({ x: 120, y: 520, width: 80, height: 40 }, targets, 6)
    expect(r).toEqual({ dx: 0, dy: 0, lines: [] })
  })

  it('snaps each axis on its own', () => {
    const r = snapRect({ x: 296, y: 600, width: 80, height: 40 }, targets, 6)
    expect(r.dx).toBe(4)
    expect(r.dy).toBe(0)
  })

  it('prefers the nearer of two targets', () => {
    const r = snapRect({ x: 47, y: 100, width: 80, height: 40 }, targets, 6)
    // The safe edge at 50 is 3 away; the artboard edge at 0 is 47 away.
    expect(r.dx).toBe(3)
    expect(r.lines[0]?.kind).toBe('safe')
  })

  it('takes the bottom edge to another layer', () => {
    const r = snapRect({ x: 600, y: 222, width: 80, height: 40 }, targets, 6)
    // Bottom 262 is 2 below the layer's bottom edge at 260.
    expect(r.dy).toBe(-2)
  })

  it('limits which anchors take part', () => {
    const r = snapRect({ x: 4, y: 100, width: 80, height: 40 }, targets, 6, { x: ['end'] })
    expect(r.dx).toBe(0)
  })

  it('draws guides that reach the target', () => {
    const r = snapRect({ x: 0, y: 500, width: 80, height: 40 }, targets, 6)
    const line = r.lines.find((l) => l.axis === 'x' && l.value === 0)
    expect(line?.from).toBe(0)
    expect(line?.to).toBe(800)
  })
})
