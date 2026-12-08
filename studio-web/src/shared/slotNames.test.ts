import { describe, expect, it } from 'vitest'
import { slotName } from './slotNames'

describe('slotName', () => {
  it('gives the plain name of each slot the templates use', () => {
    expect(['legal', 'hero', 'eyebrow', 'subheadline', 'badge', 'cta', 'headline', 'logo'].map(slotName)).toEqual([
      'Legal line',
      'Flat picture',
      'Eyebrow',
      'Supporting line',
      'Badge',
      'Button',
      'Headline',
      'Logo',
    ])
  })
  it('names the two pictures of a product shown apart', () => {
    expect(['backdrop', 'product'].map(slotName)).toEqual(['Backdrop', 'Product'])
  })
  it('reads any other slot from its id', () => {
    expect(slotName('sun-halo')).toBe('Sun halo')
    expect(slotName('panel')).toBe('Panel')
    expect(slotName('')).toBe('Layer')
  })
})
