import { describe, expect, it } from 'vitest'
import type { BrandView, FontFamilyInfo } from '../../api/types'
import { familyOptions, resolveFamily, shownWeight, weightLabel, weightName } from './FontControls'

const brand = {
  display: { family: 'Outfit', weight: 800, italic: false },
  text: { family: 'Outfit', weight: 500, italic: false }
} as BrandView
const fonts: FontFamilyInfo[] = [
  { family: 'Inter', weights: [400, 500, 600], source: 'bundled' },
  { family: 'Outfit', weights: [500, 700, 800], source: 'bundled' }
]

describe('weight names', () => {
  it('names a weight for a button without its number, and for a menu with it', () => {
    expect(weightLabel(800)).toBe('Extra bold')
    expect(weightName(800)).toBe('Extra bold (800)')
  })
  it('falls back to the number for a weight with no name', () => {
    expect(weightLabel(450)).toBe('450')
    expect(weightName(450)).toBe('450')
  })
})

describe('shownWeight', () => {
  it('keeps a weight the family has', () => expect(shownWeight(700, [500, 700, 800])).toBe(700))
  it('shows the nearest weight the family has when its own is missing', () => {
    expect(shownWeight(400, [500, 700, 800])).toBe(500)
    expect(shownWeight(900, [500, 700, 800])).toBe(800)
  })
  it('gives a tie to the heavier weight', () => {
    expect(shownWeight(600, [500, 700, 800])).toBe(700)
    expect(shownWeight(450, [400, 500])).toBe(500)
  })
  it('has nothing to choose among when no weights are known', () => expect(shownWeight(640, [])).toBe(640))
})

describe('resolveFamily', () => {
  it('names the brand kit family for a brand token and the family itself otherwise', () => {
    expect(resolveFamily('brand:display', brand)).toBe('Outfit')
    expect(resolveFamily('brand:text', brand)).toBe('Outfit')
    expect(resolveFamily('Inter', brand)).toBe('Inter')
    expect(resolveFamily('brand:display', undefined)).toBeUndefined()
  })
})

describe('familyOptions with added fonts', () => {
  it('offers a font added to the studio and one added to the brand kit, beside the bundled ones', () => {
    const all: FontFamilyInfo[] = [
      ...fonts,
      { family: 'Fraunces', weights: [700], source: 'studio' },
      { family: 'Kit Serif', weights: [400], source: 'kit' }
    ]
    const o = familyOptions(all, brand, 'Inter').map((x) => x.value)
    expect(o).toEqual(['brand:display', 'brand:text', 'Inter', 'Outfit', 'Fraunces', 'Kit Serif'])
  })
})

describe('familyOptions', () => {
  it('lists the brand fonts first, named by their family', () => {
    const o = familyOptions(fonts, brand, 'brand:display')
    expect(o.slice(0, 2).map((x) => x.value)).toEqual(['brand:display', 'brand:text'])
    expect(o[0]?.label).toBe('Brand headline font (Outfit)')
    expect(o.map((x) => x.value)).toContain('Inter')
  })
  it('keeps a family the studio does not list, so the layer still shows its own', () => {
    expect(familyOptions(fonts, brand, 'Gone Sans').some((x) => x.value === 'Gone Sans')).toBe(true)
  })
})
