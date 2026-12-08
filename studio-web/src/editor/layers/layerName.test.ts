import { describe, expect, it } from 'vitest'
import { layerLabel, renameTo } from './layerName'

describe('the name shown for a layer', () => {
  it('says Button for a button layer that still has the studio default name', () => {
    expect(layerLabel({ type: 'cta', name: 'CTA' })).toBe('Button')
  })

  it('shows a name the person gave as given, even one that says CTA in other letters or words', () => {
    expect(layerLabel({ type: 'cta', name: 'Shop button' })).toBe('Shop button')
    expect(layerLabel({ type: 'cta', name: 'cta' })).toBe('cta')
    expect(layerLabel({ type: 'cta', name: 'CTA ' })).toBe('CTA ')
    expect(layerLabel({ type: 'cta', name: 'Button' })).toBe('Button')
  })

  it('says Supporting line and Badge for the studio default names of those layers', () => {
    expect(layerLabel({ type: 'text', name: 'Subheadline' })).toBe('Supporting line')
    expect(layerLabel({ type: 'badge', name: 'Promotional badge' })).toBe('Badge')
  })

  it('says Flat picture for the picture layer the studio calls Hero, and keeps any other name of a picture', () => {
    expect(layerLabel({ type: 'image', name: 'Hero' })).toBe('Flat picture')
    expect(layerLabel({ type: 'image', name: 'Product' })).toBe('Product')
    expect(layerLabel({ type: 'image', name: 'hero' })).toBe('hero')
    expect(layerLabel({ type: 'text', name: 'Hero' })).toBe('Hero')
  })

  it('keeps a name the person gave to those layers, and names that only look like a default', () => {
    expect(layerLabel({ type: 'text', name: 'Strapline' })).toBe('Strapline')
    expect(layerLabel({ type: 'text', name: 'subheadline' })).toBe('subheadline')
    expect(layerLabel({ type: 'badge', name: 'Sale badge' })).toBe('Sale badge')
    expect(layerLabel({ type: 'badge', name: 'Subheadline' })).toBe('Subheadline')
    expect(layerLabel({ type: 'shape', name: 'Promotional badge' })).toBe('Promotional badge')
  })

  it('leaves every other layer alone, whatever it is called', () => {
    expect(layerLabel({ type: 'text', name: 'CTA' })).toBe('CTA')
    expect(layerLabel({ type: 'text', name: 'Headline' })).toBe('Headline')
    expect(layerLabel({ type: 'group', name: 'Group' })).toBe('Group')
  })
})

describe('what committing the rename field writes', () => {
  const button = { type: 'cta', name: 'CTA' } as const

  it('writes nothing when the field is left as it started (the shown name, not the stored one)', () => {
    expect(renameTo(button, 'Button')).toBeUndefined()
    expect(renameTo({ type: 'text', name: 'Subheadline' }, 'Supporting line')).toBeUndefined()
    expect(renameTo({ type: 'text', name: 'Strapline' }, 'Strapline')).toBeUndefined()
  })

  it('writes nothing for the stored name either, or for spaces around the shown name', () => {
    expect(renameTo(button, 'CTA')).toBeUndefined()
    expect(renameTo(button, '  Button  ')).toBeUndefined()
  })

  it('writes nothing for a blank field', () => {
    expect(renameTo(button, '')).toBeUndefined()
    expect(renameTo(button, '   ')).toBeUndefined()
  })

  it('writes a changed name, trimmed, and that name is then what is shown', () => {
    expect(renameTo(button, ' Shop now ')).toBe('Shop now')
    expect(renameTo({ type: 'text', name: 'Strapline' }, 'Tagline')).toBe('Tagline')
    expect(layerLabel({ type: 'cta', name: renameTo(button, 'Shop now')! })).toBe('Shop now')
  })

  it('writes "Button" over a name the person gave, because then it is a change', () => {
    expect(renameTo({ type: 'cta', name: 'Shop button' }, 'Button')).toBe('Button')
  })
})
