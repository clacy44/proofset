import { describe, expect, it } from 'vitest'
import { notShownName, restoreReport } from './notShown'

describe('the name a slot that is not shown is listed by', () => {
  it('is the name its row has in the layers list', () => {
    expect(notShownName('hero')).toBe('Flat picture')
    expect(notShownName('logo')).toBe('Logo lockup')
  })
  it('is the name of the layer of a product shown apart from its backdrop', () => {
    expect(notShownName('backdrop')).toBe('Backdrop')
    expect(notShownName('product')).toBe('Product')
  })
  it('is the plain name of any other slot', () => {
    expect(notShownName('legal')).toBe('Legal line')
    expect(notShownName('cta')).toBe('Button')
    expect(notShownName('subheadline')).toBe('Supporting line')
    expect(notShownName('sun-halo')).toBe('Sun halo')
  })

  it('names a decoration by the kind its sentence tells, and keeps the plain "Decoration N" where the sentence names none', () => {
    expect(notShownName('rider-1', "the seam's band was left out: it would lie over the badge or the logo")).toBe(
      'Seam band'
    )
    expect(
      notShownName('rider-2', "the seam's outline was left out: it has no room clear of the words and the product")
    ).toBe('Seam outline')
    expect(notShownName('rider-3', 'not enough room at 300 x 250 px')).toBe('Decoration 3')
    expect(notShownName('rider-3')).toBe('Decoration 3')
    expect(notShownName('hero', "the seam's band was left out")).toBe('Flat picture')
  })
  it('is the name a restore report uses too', () => {
    expect(restoreReport('hero', { slot: 'hero', shown: true }).message).toBe('Flat picture is back.')
    expect(restoreReport('hero', undefined).message).toBe('Flat picture is still not shown.')
  })
})
