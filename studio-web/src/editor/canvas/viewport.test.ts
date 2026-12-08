import { describe, expect, it } from 'vitest'
import {
  affordableScale,
  centeredViewport,
  clampZoom,
  fitViewport,
  revealViewport,
  screenToDoc,
  spriteScale,
  stepZoom,
  wheelFactor,
  zoomAround
} from './viewport'

describe('viewport', () => {
  it('fits the artboard with padding and centers it', () => {
    const vp = fitViewport({ width: 1000, height: 800 }, { width: 1080, height: 1080 }, 40)
    expect(vp.zoom).toBeCloseTo(720 / 1080, 6)
    expect(vp.panX).toBeCloseTo((1000 - 1080 * vp.zoom) / 2, 6)
    expect(vp.panY).toBeCloseTo(40, 6)
  })

  it('keeps the point under the pointer fixed when zooming', () => {
    const vp = { zoom: 0.5, panX: 100, panY: 60 }
    const anchor = { x: 300, y: 250 }
    const before = screenToDoc(vp, anchor)
    const next = zoomAround(vp, 1.5, anchor)
    const after = screenToDoc(next, anchor)
    expect(after.x).toBeCloseTo(before.x, 6)
    expect(after.y).toBeCloseTo(before.y, 6)
  })

  it('leaves the view alone when the box is already in sight, else centers it', () => {
    const stage = { width: 800, height: 600 }
    const vp = { zoom: 0.5, panX: 100, panY: 50 }
    expect(revealViewport(vp, stage, { x: 200, y: 200, width: 100, height: 100 })).toBe(vp)
    const moved = revealViewport(vp, stage, { x: 1400, y: 900, width: 100, height: 100 })
    expect(moved.zoom).toBe(0.5)
    // the middle of the box, 1450 across and 950 down in the document, lands in the middle of the stage
    expect({ x: moved.panX + 1450 * moved.zoom, y: moved.panY + 950 * moved.zoom }).toEqual({ x: 400, y: 300 })
    // a box touching the stage edge is not "in sight": it gets centered
    expect(revealViewport(vp, stage, { x: -190, y: 200, width: 100, height: 100 })).not.toBe(vp)
  })

  it('clamps the zoom', () => {
    expect(clampZoom(100)).toBe(8)
    expect(clampZoom(0)).toBe(0.05)
  })

  it('centers at a given zoom', () => {
    const vp = centeredViewport({ width: 1000, height: 800 }, { width: 400, height: 400 }, 1)
    expect(vp).toEqual({ zoom: 1, panX: 300, panY: 200 })
  })

  it('zooms in on wheel up and out on wheel down', () => {
    expect(wheelFactor(-100)).toBeGreaterThan(1)
    expect(wheelFactor(100)).toBeLessThan(1)
    expect(wheelFactor(0)).toBe(1)
  })

  it('steps through the presets', () => {
    expect(stepZoom(1, 1)).toBe(1.5)
    expect(stepZoom(1, -1)).toBeCloseTo(0.75, 6)
    expect(stepZoom(0.4, 1)).toBeCloseTo(0.5, 6)
    expect(stepZoom(8, 1)).toBe(8)
  })
})

describe('spriteScale', () => {
  it('rounds the zoom times the pixel ratio up to 0.25, 0.5, 1 or 2', () => {
    expect(spriteScale(0.1, 1)).toBe(0.25)
    expect(spriteScale(0.25, 1)).toBe(0.25)
    expect(spriteScale(0.26, 1)).toBe(0.5)
    expect(spriteScale(0.5, 1)).toBe(0.5)
    expect(spriteScale(0.51, 1)).toBe(1)
    expect(spriteScale(0.6, 2)).toBe(2)
    expect(spriteScale(1, 2)).toBe(2)
    expect(spriteScale(4, 2)).toBe(2)
  })

  it('never asks for more than 16 megapixels', () => {
    expect(affordableScale(2, 1080, 1080)).toBe(2)
    expect(affordableScale(2, 3000, 3000)).toBe(1)
    expect(affordableScale(2, 4096, 4096)).toBe(0.5)
  })
})
