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
  it('is the name a restore report uses too', () => {
    expect(restoreReport('hero', { slot: 'hero', shown: true }).message).toBe('Flat picture is back.')
    expect(restoreReport('hero', undefined).message).toBe('Flat picture is still not shown.')
  })
})
