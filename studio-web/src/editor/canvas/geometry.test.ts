import { describe, expect, it } from 'vitest'
import {
  boundsOf,
  boxCorners,
  centerOf,
  cursorFor,
  normalizeAngle,
  resizeBox,
  rotatePoint,
  rotationFromPointer,
  unionRects,
  type BoxLike
} from './geometry'

const near = (a: number, b: number, digits = 6) => expect(a).toBeCloseTo(b, digits)

describe('rotation helpers', () => {
  it('turns clockwise with y down', () => {
    const p = rotatePoint({ x: 10, y: 0 }, { x: 0, y: 0 }, 90)
    near(p.x, 0)
    near(p.y, 10)
  })

  it('normalizes angles to (-180, 180]', () => {
    expect(normalizeAngle(190)).toBe(-170)
    expect(normalizeAngle(-190)).toBe(170)
    expect(normalizeAngle(180)).toBe(180)
    expect(normalizeAngle(-180)).toBe(180)
    expect(normalizeAngle(720)).toBe(0)
  })

  it('finds the outer rectangle of a rotated box', () => {
    const b = boundsOf({ x: 0, y: 0, width: 100, height: 50, rotation: 90 })
    near(b.x, 25)
    near(b.y, -25)
    near(b.width, 50)
    near(b.height, 100)
  })

  it('unions rectangles', () => {
    expect(unionRects([])).toBeNull()
    expect(
      unionRects([
        { x: 0, y: 0, width: 10, height: 10 },
        { x: 20, y: 5, width: 10, height: 10 }
      ])
    ).toEqual({ x: 0, y: 0, width: 30, height: 15 })
  })
})

describe('resizeBox', () => {
  const box: BoxLike = { x: 100, y: 100, width: 200, height: 100, rotation: 0 }

  it('drags the east edge and keeps the west edge', () => {
    const r = resizeBox(box, 'e', { x: 400, y: 150 })
    expect(r).toMatchObject({ x: 100, y: 100, width: 300, height: 100 })
  })

  it('drags the north-west corner and keeps the south-east corner', () => {
    const r = resizeBox(box, 'nw', { x: 50, y: 60 })
    near(r.x, 50)
    near(r.y, 60)
    near(r.x + r.width, 300)
    near(r.y + r.height, 200)
  })

  it('stops at the minimum size instead of flipping', () => {
    const r = resizeBox(box, 'e', { x: 0, y: 150 }, { minSize: 10 })
    near(r.width, 10)
    near(r.x, 100)
  })

  it('keeps the aspect ratio from a corner', () => {
    const r = resizeBox(box, 'se', { x: 500, y: 250 }, { keepAspect: true })
    near(r.width / r.height, 2)
    near(r.x, 100)
    near(r.y, 100)
  })

  it('keeps the aspect ratio from an edge, growing about the other axis center', () => {
    const r = resizeBox(box, 'e', { x: 500, y: 150 }, { keepAspect: true })
    near(r.width, 400)
    near(r.height, 200)
    near(r.y + r.height / 2, 150)
  })

  it('resizes about the center with fromCenter', () => {
    const r = resizeBox(box, 'e', { x: 400, y: 150 }, { fromCenter: true })
    near(r.width, 400)
    near(centerOf(r).x, 200)
  })

  it('keeps the opposite corner fixed in the world on a rotated box', () => {
    const rot: BoxLike = { x: 100, y: 100, width: 200, height: 100, rotation: 30 }
    const anchorBefore = boxCorners(rot)[0] // north-west, opposite to the south-east handle
    // Drag the south-east corner 40 px further along the box's own x axis.
    const se = boxCorners(rot)[2]
    const target = { x: se.x + 40 * Math.cos((30 * Math.PI) / 180), y: se.y + 40 * Math.sin((30 * Math.PI) / 180) }
    const r = resizeBox(rot, 'se', target)
    const anchorAfter = boxCorners(r)[0]
    near(anchorAfter.x, anchorBefore.x, 5)
    near(anchorAfter.y, anchorBefore.y, 5)
    near(r.width, 240, 5)
    near(r.height, 100, 5)
    expect(r.rotation).toBe(30)
  })

  it('keeps the opposite edge fixed on a box turned a quarter', () => {
    const rot: BoxLike = { x: 0, y: 0, width: 100, height: 40, rotation: 90 }
    // West edge (local) is the top edge in the world after a quarter turn. Drag the east handle 30 px down the screen.
    const east = boxCorners(rot)
    const before = { x: (east[0].x + east[3].x) / 2, y: (east[0].y + east[3].y) / 2 }
    const c = centerOf(rot)
    const target = { x: c.x, y: c.y + 50 + 30 }
    const r = resizeBox(rot, 'e', target)
    near(r.width, 130, 5)
    const after = boxCorners(r)
    near((after[0].x + after[3].x) / 2, before.x, 5)
    near((after[0].y + after[3].y) / 2, before.y, 5)
  })
})

describe('rotationFromPointer', () => {
  const c = { x: 0, y: 0 }
  it('is zero straight above the center', () => {
    near(rotationFromPointer(c, { x: 0, y: -100 }), 0)
  })
  it('is 90 degrees to the right', () => {
    near(rotationFromPointer(c, { x: 100, y: 0 }), 90)
  })
  it('rounds to a step with shift', () => {
    expect(rotationFromPointer(c, { x: 100, y: -80 }, { step: 15 })).toBe(45)
  })
  it('pulls to a multiple of 45 near it', () => {
    const a = rotationFromPointer(c, { x: 100, y: 3 }, { magnet: 3 })
    expect(a).toBe(90)
  })
  it('stays in range', () => {
    const a = rotationFromPointer(c, { x: -1, y: 100 })
    expect(a).toBeGreaterThan(-180)
    expect(a).toBeLessThanOrEqual(180)
  })
})

describe('cursorFor', () => {
  it('uses the plain resize cursors when unrotated', () => {
    expect(cursorFor('e', 0)).toBe('ew-resize')
    expect(cursorFor('n', 0)).toBe('ns-resize')
    expect(cursorFor('se', 0)).toBe('nwse-resize')
    expect(cursorFor('ne', 0)).toBe('nesw-resize')
  })
  it('turns with the box', () => {
    expect(cursorFor('e', 90)).toBe('ns-resize')
    expect(cursorFor('se', 90)).toBe('nesw-resize')
  })
})
