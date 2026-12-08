import { describe, expect, it } from 'vitest'
import type { ImageLayer } from '../../../api/types'
import { coversArtboard, moveLayers, patchLayers } from './basics'
import { doc, group, shape, text } from '../../testing'

const base = () =>
  doc([
    shape('bg', 0, 0, 1000, 1000),
    shape('a', 100, 100, 100, 100),
    text('b', 300, 100, 100, 50),
    shape('c', 500, 100, 100, 100)
  ])

describe('moveLayers', () => {
  it('moves the selected layers and nothing else', () => {
    const d = moveLayers(base(), ['a', 'c'], 10, 5)
    expect(d.layers.map((l) => [l.id, l.x, l.y])).toEqual([
      ['bg', 0, 0],
      ['a', 110, 105],
      ['b', 300, 100],
      ['c', 510, 105]
    ])
  })
  it('returns the same document for a zero move', () => {
    const d = base()
    expect(moveLayers(d, ['a'], 0, 0)).toBe(d)
  })
  it('leaves locked layers where they are', () => {
    const d0 = base()
    d0.layers[1] = { ...d0.layers[1]!, locked: true }
    const d = moveLayers(d0, ['a'], 10, 10)
    expect(d).toBe(d0)
  })
  it('moves a group with its members', () => {
    const d0 = doc([
      shape('bg', 0, 0, 1000, 1000),
      ...group('g', [shape('m1', 100, 100, 50, 50), shape('m2', 200, 100, 50, 50)])
    ])
    const d = moveLayers(d0, ['g'], 20, 0)
    expect(d.layers.map((l) => l.x)).toEqual([0, 120, 120, 220])
  })
  it('does not move a layer twice when its group is selected too', () => {
    const d0 = doc([...group('g', [shape('m1', 100, 100, 50, 50), shape('m2', 200, 100, 50, 50)])])
    const d = moveLayers(d0, ['g', 'm1'], 20, 0)
    expect(d.layers.map((l) => l.x)).toEqual([120, 120, 220])
  })
})

describe('a toned picture', () => {
  // Saving sends the layers as they are in the document: an edit of the box or the crop must not drop the tone.
  const toned: ImageLayer = {
    type: 'image',
    id: 'hero',
    name: 'Hero',
    x: 0,
    y: 0,
    width: 400,
    height: 400,
    rotation: 0,
    opacity: 1,
    visible: true,
    locked: false,
    overrides: [],
    asset: 'a1',
    fit: 'cover',
    crop: { focusX: 0.5, focusY: 0.5, zoom: 1 },
    tone: { mode: 'tinted', tint: 'brand:surface', amount: 55 }
  }

  it('keeps its tone when it is moved and when its crop is patched', () => {
    const moved = moveLayers(doc([toned]), ['hero'], 10, 5)
    expect((moved.layers[0] as ImageLayer).tone).toEqual(toned.tone)
    const cropped = patchLayers(moved, ['hero'], () => ({ crop: { focusX: 0.3, focusY: 0.5, zoom: 2 } }))
    expect((cropped.layers[0] as ImageLayer).tone).toEqual(toned.tone)
    expect((cropped.layers[0] as ImageLayer).crop.zoom).toBe(2)
  })
})

describe('coversArtboard', () => {
  // The one definition both the pointer code (a backdrop drags as a marquee) and the new-layer code (where a backdrop goes in the stack) use.
  it("is true from 90 percent of the artboard's area, and false below it", () => {
    const d = doc([], 1000, 1000)
    expect(coversArtboard(d, shape('a', 0, 0, 1000, 1000))).toBe(true)
    expect(coversArtboard(d, shape('b', 0, 0, 1000, 900))).toBe(true)
    expect(coversArtboard(d, shape('c', 0, 0, 1000, 899))).toBe(false)
    expect(coversArtboard(d, shape('d', 100, 100, 100, 100))).toBe(false)
  })
  it('measures the outer box of a turned layer', () => {
    const d = doc([], 1000, 1000)
    const turned = { ...shape('t', 150, 150, 700, 700), rotation: 45 }
    expect(coversArtboard(d, turned)).toBe(true)
    expect(coversArtboard(d, shape('t2', 150, 150, 700, 700))).toBe(false)
  })
})
