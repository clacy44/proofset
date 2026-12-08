import { describe, expect, it } from 'vitest'
import type { BrandInput } from '../../api/types'
import { applySuggestion } from './draft'
import { colorOf, contrastRows, COLOR_ROLES, grade, normalizeHex, ratioText, withColor } from './colors'

const brand: BrandInput = {
  name: 'MigaSol',
  textColor: '#FFFFFF',
  accentColor: '#E9A21E',
  imageStyle: '',
  promptTemplate: '',
  prohibitedWords: ['free'],
  prohibitedWordsByLocale: { 'es-MX': ['gratis'] },
  colors: { primary: '#4A2410', secondary: '#E9A21E', surface: '#FBF2E1', ink: '#2B1608', onAccent: '#2B1608' },
  template: 'orbit',
  formats: [],
  adCopy: {}
}

describe('colors', () => {
  it('grades a ratio', () => {
    expect([grade(12), grade(4.5), grade(3.2), grade(2), grade(NaN)]).toEqual([
      'good',
      'good',
      'large',
      'low',
      'unknown'
    ])
    expect(ratioText(12.138)).toBe('12.1:1')
    expect(ratioText(NaN)).toBe('n/a')
  })

  it('reads and writes a role, creating the palette when there is none', () => {
    expect(colorOf(brand, 'accent')).toBe('#E9A21E')
    expect(colorOf(brand, 'surface')).toBe('#FBF2E1')
    expect(withColor(brand, 'text', '#000000').textColor).toBe('#000000')
    expect(withColor(brand, 'ink', '#111111').colors?.ink).toBe('#111111')
    expect(withColor({ ...brand, colors: undefined }, 'primary', '#222222').colors).toEqual({
      primary: '#222222',
      secondary: '',
      surface: '',
      ink: '',
      onAccent: ''
    })
    expect(brand.colors?.ink).toBe('#2B1608')
  })

  it('lists the pairs that are used together', () => {
    const rows = contrastRows(brand)
    expect(rows.map((r) => r.label)).toEqual([
      'Text on background',
      'Text on brand',
      'Button text on button',
      'Brand on background'
    ])
    expect(rows[0]!.grade).toBe('good')
    expect(contrastRows({ ...brand, colors: { ...brand.colors!, onAccent: '#E9A21E' } })[2]!.grade).toBe('low')
  })

  it('normalizes what a person types', () => {
    expect(normalizeHex('abc')).toBe('#AABBCC')
    expect(normalizeHex('#e9a21e')).toBe('#E9A21E')
    expect(normalizeHex('orange')).toBe('orange')
  })

  it('applies a suggestion only to the roles that were chosen', () => {
    const out = applySuggestion(brand, ['#F6C453', '#b5561c', '#000000'], ['accent', '', 'surface'])
    expect(out.accentColor).toBe('#F6C453')
    expect(out.colors?.surface).toBe('#000000')
    expect(out.colors?.primary).toBe('#4A2410')
  })
})

describe('color words', () => {
  it("names the seven roles with the product's one set of color words", () => {
    expect(COLOR_ROLES.map((r) => r.label)).toEqual([
      'Brand',
      'Second',
      'Background',
      'Text',
      'Button',
      'Button text',
      'Text on brand'
    ])
    expect(COLOR_ROLES.map((r) => r.role)).toEqual([
      'primary',
      'secondary',
      'surface',
      'ink',
      'accent',
      'onAccent',
      'text'
    ])
  })
})
