import { describe, expect, it } from 'vitest'
import { layerLabel, renameTo } from './layerName'

describe('the name shown for a seam device', () => {
  const swath = (n: number, rider = 2) => ({
    type: 'shape' as const,
    name: 'Rider ' + rider + ' swath ' + n,
    slot: 'rider-' + rider + '-swath-' + n
  })

  it('shows the kind, not the engine name, and counts the parts when it has the other layers', () => {
    const layers = [swath(1), swath(2), { type: 'shape' as const, name: 'Seam wedge top', slot: 'seam-wedge-top' }]
    expect(layers.map((l) => layerLabel(l, layers))).toEqual([
      'Corner stroke 1 of 2',
      'Corner stroke 2 of 2',
      'Seam panel, top'
    ])
  })

  it('reads the slot from the stored name when the layer has none', () => {
    expect(layerLabel({ type: 'shape', name: 'Rider 1 band' })).toBe('Seam band')
    expect(layerLabel({ type: 'shape', name: 'Rider 2 echo 3' })).toBe('Echo line 3')
  })

  it('keeps a name the person gave, even to a device, and a name that only looks like one', () => {
    expect(layerLabel({ type: 'shape', name: 'Corner flash', slot: 'rider-2-swath-1' })).toBe('Corner flash')
    expect(layerLabel({ type: 'shape', name: 'Rider 2 swath 1 copy' })).toBe('Rider 2 swath 1 copy')
    expect(layerLabel({ type: 'shape', name: 'Rider 9 flare' })).toBe('Rider 9 flare')
  })

  it('does not write the plain name back when a rename is committed unchanged', () => {
    const layers = [swath(1), swath(2)]
    expect(renameTo(layers[0]!, 'Corner stroke 1 of 2', layers)).toBeUndefined()
    expect(renameTo(layers[0]!, 'Corner flash', layers)).toBe('Corner flash')
  })
})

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
