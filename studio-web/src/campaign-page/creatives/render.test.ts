import { describe, expect, it } from 'vitest'
import { fitWithin, pickScale, renderSrc } from './render'

describe('pickScale', () => {
  it('takes the smallest scale that fills the display', () => {
    expect(pickScale(1080, 200)).toBe(0.25)
    expect(pickScale(1080, 400)).toBe(0.5)
    expect(pickScale(300, 300)).toBe(1)
    expect(pickScale(1080, 200, 2)).toBe(0.5)
  })

  it("never asks for more than the creative's own size", () => {
    expect(pickScale(120, 600, 2)).toBe(1)
  })
})

describe('renderSrc', () => {
  const ref = { campaignId: 'golden', productId: 'hot-cake-mix', formatId: 'story', locale: 'es-MX' }
  it('addresses the render endpoint and adds the revision so a saved change shows at once', () => {
    expect(renderSrc(ref, 0.25)).toBe('/api/campaigns/golden/documents/hot-cake-mix/story/es-MX/render.png?scale=0.25')
    expect(renderSrc(ref, 0.5, 4)).toBe(
      '/api/campaigns/golden/documents/hot-cake-mix/story/es-MX/render.png?scale=0.5&v=4'
    )
  })
})

describe('fitWithin', () => {
  it('keeps the aspect ratio inside the box', () => {
    expect(fitWithin(1, 300, 120)).toEqual({ width: 120, height: 120 })
    expect(fitWithin(8, 300, 120)).toEqual({ width: 300, height: 38 })
    expect(fitWithin(0.5625, 300, 160)).toEqual({ width: 90, height: 160 })
  })
})
