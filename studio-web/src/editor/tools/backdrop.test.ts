import { describe, expect, it } from 'vitest'
import { backdropFill } from './newLayers'
import { applyBackdrop, backgroundLayerOf, coveredShare, isMostlyCovered } from './backdrop'
import { doc, shape, text } from '../testing'
import type { Layer } from '../../api/types'

describe('Background colour and Gradient', () => {
  const withBg = () =>
    doc([
      shape('background', 0, 0, 1000, 1000, { slot: 'background', fill: { type: 'solid', color: 'brand:primary' } }),
      shape('halo', 100, 100, 300, 300),
      text('h', 100, 500, 400, 100, { slot: 'headline', link: 'headline' })
    ])

  it('finds the background slot, or a bottom shape that covers the artboard', () => {
    expect(backgroundLayerOf(withBg())?.id).toBe('background')
    expect(backgroundLayerOf(doc([shape('floor', 0, 0, 1000, 1000), text('h', 0, 0, 10, 10)]))?.id).toBe('floor')
  })

  it('finds none when the bottom layer is small, a picture, or there are no layers', () => {
    expect(backgroundLayerOf(doc([shape('small', 0, 0, 100, 100)]))).toBeUndefined()
    expect(backgroundLayerOf(doc([{ ...text('pic', 0, 0, 1000, 1000), type: 'image' } as never]))).toBeUndefined()
    expect(backgroundLayerOf(doc([]))).toBeUndefined()
  })

  it('changes the fill of the background and adds no layer', () => {
    const d = withBg()
    const r = applyBackdrop(d, 'background')
    expect(r.added).toBe(false)
    expect(r.id).toBe('background')
    expect(r.doc.layers.map((l) => l.id)).toEqual(['background', 'halo', 'h'])
    expect((r.doc.layers[0] as { fill: unknown }).fill).toEqual(backdropFill('background'))
    expect(r.doc.layers[1]).toBe(d.layers[1]) // the others are untouched
  })

  it('makes the gradient of the brand colours the background fill', () => {
    const r = applyBackdrop(withBg(), 'gradient')
    expect(r.id).toBe('background')
    expect((r.doc.layers[0] as { fill: { type: string } }).fill.type).toBe('linear')
  })

  it('shows a hidden background it changes, and does nothing when the fill is already that', () => {
    const hidden = doc([shape('background', 0, 0, 1000, 1000, { slot: 'background', visible: false })])
    expect(applyBackdrop(hidden, 'background').doc.layers[0]?.visible).toBe(true)
    const same = applyBackdrop(withBg(), 'background').doc
    expect(applyBackdrop(same, 'background').doc).toBe(same)
  })

  it('adds a layer, above whatever covers the artboard, only when there is no background layer', () => {
    const d = doc([shape('halo', 100, 100, 300, 300), text('h', 100, 500, 400, 100)])
    const r = applyBackdrop(d, 'gradient')
    expect(r.added).toBe(true)
    expect(r.doc.layers.map((l) => l.id)).toEqual([r.id, 'halo', 'h'])
  })
})

describe('how much of a new backdrop shows', () => {
  const picture = (id: string, x: number, y: number, w: number, h: number) =>
    ({
      ...text(id, x, y, w, h),
      type: 'image',
      asset: 'a',
      fit: 'cover',
      crop: { focusX: 0.5, focusY: 0.5, zoom: 1 }
    }) as unknown as Layer
  const full = (id: string) => shape(id, 0, 0, 1000, 1000, { fill: { type: 'solid', color: 'brand:primary' } })

  it('is fully covered under a picture and a panel that fill the artboard', () => {
    const d = doc([shape('background', 0, 0, 1000, 1000), full('backdrop'), picture('hero', 0, 0, 1000, 1000)])
    expect(coveredShare(d, 'backdrop')).toBe(1)
    expect(isMostlyCovered(d, 'backdrop')).toBe(true)
  })

  it('is partly covered under half the artboard, and not mostly', () => {
    const d = doc([shape('background', 0, 0, 1000, 1000), full('backdrop'), picture('hero', 500, 0, 500, 1000)])
    expect(coveredShare(d, 'backdrop')).toBeCloseTo(0.5, 1)
    expect(isMostlyCovered(d, 'backdrop')).toBe(false)
  })

  it('is mostly covered once Gradient is applied under a picture that fills the artboard, and not under half of one', () => {
    const under = (hero: Layer) => {
      const r = applyBackdrop(doc([shape('background', 0, 0, 1000, 1000, { slot: 'background' }), hero]), 'gradient')
      return isMostlyCovered(r.doc, r.id)
    }
    expect(under(picture('hero', 0, 0, 1000, 1000))).toBe(true)
    expect(under(picture('hero', 500, 0, 500, 1000))).toBe(false)
  })

  it('is not covered by type, a hidden layer, a faint one, or a layer below it', () => {
    const d = doc([
      picture('under', 0, 0, 1000, 1000),
      full('backdrop'),
      text('h', 0, 0, 1000, 1000),
      { ...picture('gone', 0, 0, 1000, 1000), visible: false },
      { ...picture('faint', 0, 0, 1000, 1000), opacity: 0.2 }
    ])
    expect(coveredShare(d, 'backdrop')).toBe(0)
  })

  it('follows a polygon panel, and is 0 for a layer that is not there', () => {
    const panel = shape('panel', 0, 0, 1000, 1000, {
      shape: 'polygon',
      points: [
        { x: 0, y: 0 },
        { x: 0.5, y: 0 },
        { x: 0.5, y: 1 },
        { x: 0, y: 1 }
      ],
      fill: { type: 'solid', color: 'brand:primary' }
    })
    const d = doc([full('backdrop'), panel])
    expect(coveredShare(d, 'backdrop')).toBeCloseTo(0.5, 1)
    expect(coveredShare(d, 'nope')).toBe(0)
  })
})
