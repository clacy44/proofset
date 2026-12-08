import { describe, expect, it } from 'vitest'
import { fontName, weightWord } from './fonts'

describe('fonts in words', () => {
  it('names the weights', () => {
    expect([400, 500, 600, 700, 800, 900].map(weightWord)).toEqual([
      'Regular',
      'Medium',
      'Semibold',
      'Bold',
      'Extra bold',
      'Black'
    ])
    expect(weightWord(450)).toBe('Weight 450')
  })
  it("never shows the identifier of a brand's own font", () => {
    expect(fontName('brand:display')).toBe("This brand's font")
    expect(fontName('Outfit')).toBe('Outfit')
  })
})
