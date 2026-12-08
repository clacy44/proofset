import { describe, expect, it } from 'vitest'
import {
  clampCrop,
  clampZoom,
  cropGeometry,
  cropKey,
  dragCrop,
  sameCrop,
  toBoxPoint,
  toBoxVector,
  zoomCrop,
  DEFAULT_CROP
} from './crop'

const IMG = { width: 2000, height: 1000 }
const BOX = { width: 500, height: 500 }

describe('crop geometry (contract B.1)', () => {
  it('scales the picture to cover the box, then by the zoom', () => {
    const g = cropGeometry(BOX, IMG, DEFAULT_CROP)
    expect(g.scale).toBeCloseTo(0.5)
    expect(g.width).toBeCloseTo(1000)
    expect(g.height).toBeCloseTo(500)
    const z = cropGeometry(BOX, IMG, { focusX: 0.5, focusY: 0.5, zoom: 2 })
    expect(z.width).toBeCloseTo(2000)
    expect(z.height).toBeCloseTo(1000)
  })

  it('puts the focus at the center of the box and holds the offset so no part of the box is empty', () => {
    const centered = cropGeometry(BOX, IMG, DEFAULT_CROP)
    expect(centered.x).toBeCloseTo(-250)
    expect(centered.y).toBeCloseTo(0)
    // A focus near the left edge cannot pull the picture past the box's left edge.
    expect(cropGeometry(BOX, IMG, { focusX: 0, focusY: 0.5, zoom: 1 }).x).toBe(0)
    expect(cropGeometry(BOX, IMG, { focusX: 1, focusY: 0.5, zoom: 1 }).x).toBeCloseTo(-500)
  })

  it('keeps the zoom between 1 and 8', () => {
    expect(clampZoom(0.2)).toBe(1)
    expect(clampZoom(20)).toBe(8)
    expect(clampZoom(Number.NaN)).toBe(1)
    expect(clampZoom(2.5)).toBe(2.5)
  })

  it('clamps the focus to where the picture still covers the box', () => {
    const c = clampCrop(BOX, IMG, { focusX: 0, focusY: 0, zoom: 1 })
    expect(c.focusX).toBeCloseTo(0.25)
    expect(c.focusY).toBeCloseTo(0.5)
    const d = clampCrop(BOX, IMG, { focusX: 0.9, focusY: 0.9, zoom: 4 })
    expect(d.focusX).toBeCloseTo(0.9)
    expect(d.focusY).toBeCloseTo(0.875) // the picture is 2000 px tall at zoom 4: half the box over it, 250 / 2000, is the most the focus can move
    expect(clampCrop(BOX, IMG, { focusX: 2, focusY: 2, zoom: 4 }).focusX).toBeCloseTo(1 - 250 / 4000)
  })
})

describe('moving and zooming the crop', () => {
  it('moves the focus against the drag: the picture follows the pointer', () => {
    const start = { focusX: 0.5, focusY: 0.5, zoom: 2 }
    const g = cropGeometry(BOX, IMG, start)
    const moved = dragCrop(BOX, IMG, start, 100, 0)
    expect(moved.focusX).toBeCloseTo(0.5 - 100 / g.width)
    const after = cropGeometry(BOX, IMG, moved)
    expect(after.x - g.x).toBeCloseTo(100)
  })

  it('stops at the edges of the picture', () => {
    const start = { focusX: 0.5, focusY: 0.5, zoom: 2 }
    const far = dragCrop(BOX, IMG, start, 100000, -100000)
    const g = cropGeometry(BOX, IMG, far)
    expect(g.x).toBeCloseTo(0)
    expect(g.y).toBeCloseTo(BOX.height - g.height)
  })

  it('zooms about a point and keeps the picture point under it where it was', () => {
    const start = { focusX: 0.5, focusY: 0.5, zoom: 2 }
    const anchor = { x: 400, y: 100 }
    const before = cropGeometry(BOX, IMG, start)
    const next = zoomCrop(BOX, IMG, start, 3, anchor)
    const after = cropGeometry(BOX, IMG, next)
    expect((anchor.x - before.x) / before.width).toBeCloseTo((anchor.x - after.x) / after.width, 3)
    expect((anchor.y - before.y) / before.height).toBeCloseTo((anchor.y - after.y) / after.height, 3)
    expect(next.zoom).toBe(3)
  })

  it('zooms about the center by default, and never past the limits', () => {
    const start = { focusX: 0.3, focusY: 0.4, zoom: 2 }
    const next = zoomCrop(BOX, IMG, start, 4)
    expect(next.focusX).toBeCloseTo(0.3)
    expect(next.focusY).toBeCloseTo(0.4)
    expect(zoomCrop(BOX, IMG, start, 99).zoom).toBe(8)
    expect(zoomCrop(BOX, IMG, start, 0).zoom).toBe(1)
  })

  it('zooming out pulls a focus that no longer fits back inside', () => {
    const start = { focusX: 0.95, focusY: 0.5, zoom: 8 }
    const out = zoomCrop(BOX, IMG, start, 1)
    expect(out.focusX).toBeLessThanOrEqual(0.75 + 1e-6)
  })

  it('tells equal crops apart', () => {
    expect(sameCrop(DEFAULT_CROP, { ...DEFAULT_CROP })).toBe(true)
    expect(sameCrop(DEFAULT_CROP, { ...DEFAULT_CROP, zoom: 1.01 })).toBe(false)
  })
})

describe('a rotated layer', () => {
  it('turns a drag on the artboard into a drag in the layer', () => {
    const v = toBoxVector(10, 0, 90)
    expect(v.x).toBeCloseTo(0)
    expect(v.y).toBeCloseTo(-10)
    expect(toBoxVector(10, 5, 0)).toEqual({ x: 10, y: 5 })
  })

  it('finds a point in the layer box', () => {
    const box = { x: 100, y: 100, width: 200, height: 100, rotation: 0 }
    expect(toBoxPoint(box, { x: 150, y: 120 })).toEqual({ x: 50, y: 20 })
    const turned = toBoxPoint({ ...box, rotation: 180 }, { x: 150, y: 120 })
    expect(turned.x).toBeCloseTo(150)
    expect(turned.y).toBeCloseTo(80)
  })
})

describe('crop mode keys', () => {
  const menu = { tag: 'SELECT' }
  const slider = { tag: 'INPUT', type: 'range' }
  const field = { tag: 'INPUT', type: 'text' }
  const button = { tag: 'BUTTON' }

  it('puts the crop back on Esc and keeps it on Enter when nothing in particular has the focus', () => {
    for (const t of [null, { tag: 'BODY' }, { tag: 'DIV' }]) {
      expect(cropKey(t, 'Escape')).toBe('cancel')
      expect(cropKey(t, 'Enter')).toBe('commit')
    }
  })

  it('lets Esc and Enter through when a slider had the focus (the crop zoom slider)', () => {
    expect(cropKey(slider, 'Escape')).toBe('cancel')
    expect(cropKey(slider, 'Enter')).toBe('commit')
    // the slider keeps the keys it moves with
    expect(cropKey(slider, 'ArrowLeft')).toBeNull()
  })

  it('lets Esc through when a menu had the focus, and leaves the menu its own Enter and arrows', () => {
    expect(cropKey(menu, 'Escape')).toBe('cancel')
    expect(cropKey(menu, 'Enter')).toBeNull()
    expect(cropKey(menu, 'ArrowDown')).toBeNull()
  })

  it('leaves a text field every key, and a button its Enter', () => {
    expect(cropKey(field, 'Escape')).toBeNull()
    expect(cropKey(field, 'Enter')).toBeNull()
    expect(cropKey(button, 'Enter')).toBeNull()
    expect(cropKey(button, 'Escape')).toBe('cancel')
  })

  it('does nothing for the other keys', () => {
    expect(cropKey(null, 'v')).toBeNull()
    expect(cropKey(null, 'Delete')).toBeNull()
  })
})
