import { describe, expect, it } from 'vitest'
import { contrast, isHex, luminance } from './color'

describe('luminance', () => {
  it('measures luminance from black to white', () => {
    expect(luminance('#000000')).toBeCloseTo(0, 3)
    expect(luminance('#FFFFFF')).toBeCloseTo(1, 3)
    expect(luminance('#0C3B49')).toBeLessThan(0.4)
  })
  it('reads the three channels with their own weights', () => {
    expect(luminance('#FF0000')).toBeCloseTo(0.2126, 4)
    expect(luminance('#00FF00')).toBeCloseTo(0.7152, 4)
    expect(luminance('#0000FF')).toBeCloseTo(0.0722, 4)
  })
  it('ignores an alpha pair after the six digits', () => {
    expect(luminance('#0C3B4980')).toBeCloseTo(luminance('#0C3B49'), 6)
  })
})

describe('contrast', () => {
  it('is 21 for black on white and 1 for a colour on itself', () => {
    expect(contrast('#000000', '#FFFFFF')).toBeCloseTo(21, 5)
    expect(contrast('#FFFFFF', '#FFFFFF')).toBeCloseTo(1, 5)
    expect(contrast('#777777', '#FFFFFF')).toBeCloseTo(4.48, 1)
  })
  it('is the same whichever colour comes first', () => {
    expect(contrast('#0C3B49', '#FFFFFF')).toBeCloseTo(contrast('#FFFFFF', '#0C3B49'), 8)
  })
  it('is NaN when either colour is not #RRGGBB', () => {
    expect(Number.isNaN(contrast('red', '#FFFFFF'))).toBe(true)
    expect(Number.isNaN(contrast('#FFF', '#FFFFFF'))).toBe(true)
  })
})

describe('isHex', () => {
  it('accepts six digits with a hash, in either case, and ignores spaces round it', () => {
    expect(isHex('#0c3b49')).toBe(true)
    expect(isHex(' #0C3B49 ')).toBe(true)
    expect(isHex('0C3B49')).toBe(false)
    expect(isHex('#abc')).toBe(false)
  })
})
