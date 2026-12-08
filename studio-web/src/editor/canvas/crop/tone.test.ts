import { describe, expect, it } from 'vitest'
import { DEFAULT_TONE_AMOUNT, toneFilter, toneTint } from './tone'

const tokens = { surface: '#f3efe7', accent: '#ff7a1a' }

describe('toneFilter', () => {
  it('turns a mono and a tinted picture to greys, a deep one to darker greys, and leaves any other alone', () => {
    expect(toneFilter({ mode: 'mono' })).toBe('grayscale(1)')
    expect(toneFilter({ mode: 'tinted', tint: '#FF0000' })).toBe('grayscale(1)')
    expect(toneFilter({ mode: 'deep' })).toBe('grayscale(1) brightness(0.8) contrast(1.4)')
    expect(toneFilter({ mode: 'none' })).toBeUndefined()
    expect(toneFilter(undefined)).toBeUndefined()
  })
})

describe('toneTint', () => {
  it("lays a tinted picture's colour over it at its amount, 70 in 100 when it says none", () => {
    expect(DEFAULT_TONE_AMOUNT).toBe(70)
    expect(toneTint({ mode: 'tinted', tint: '#FF0000', amount: 40 }, tokens)).toEqual({
      color: '#FF0000',
      opacity: 0.4
    })
    expect(toneTint({ mode: 'tinted', tint: '#FF0000' }, tokens)).toEqual({ color: '#FF0000', opacity: 0.7 })
  })

  it("reads a brand colour through the brand's own colours, as the server does", () => {
    expect(toneTint({ mode: 'tinted', tint: 'brand:surface' }, tokens)).toEqual({ color: '#F3EFE7', opacity: 0.7 })
    expect(toneTint({ mode: 'tinted', tint: 'brand:ink' }, tokens)).toBeNull()
    expect(toneTint({ mode: 'tinted', tint: 'brand:surface' }, undefined)).toBeNull()
  })

  it('has no tint for a mono or a plain picture, and keeps the amount between 0 and 100', () => {
    expect(toneTint({ mode: 'mono', tint: '#FF0000' }, tokens)).toBeNull()
    expect(toneTint(undefined, tokens)).toBeNull()
    expect(toneTint({ mode: 'tinted', tint: '#FF0000', amount: 250 }, tokens)?.opacity).toBe(1)
    expect(toneTint({ mode: 'tinted', tint: '#FF0000', amount: -5 }, tokens)?.opacity).toBe(0)
  })
})
