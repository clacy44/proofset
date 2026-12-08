import { describe, expect, it } from 'vitest'
import type { Layer, NotShownSlot } from '../../api/types'
import { actionOf, KIND_WORD, restoreReport } from '../layers/notShown'
import { briefHref, briefKeyOf, reachOf } from './reach'

const text = (over: Partial<Layer> = {}): Layer =>
  ({
    id: 'headline',
    type: 'text',
    name: 'Headline',
    slot: 'headline',
    link: 'headline',
    overrides: [],
    text: 'Make mornings golden',
    ...over
  }) as unknown as Layer

describe('briefKeyOf', () => {
  it('maps the slots of the copy to the fields of the brief', () => {
    expect(['headline', 'subheadline', 'eyebrow', 'cta', 'badge', 'legal'].map(briefKeyOf)).toEqual([
      'headline',
      'supporting',
      'eyebrow',
      'button',
      'badge',
      'legal'
    ])
  })
  it('has no field for a picture, a logo or a decoration', () => {
    expect(briefKeyOf('hero')).toBeUndefined()
    expect(briefKeyOf('logo')).toBeUndefined()
    expect(briefKeyOf('sun-halo')).toBeUndefined()
    expect(briefKeyOf(undefined)).toBeUndefined()
  })
})

describe('addresses', () => {
  it('opens the brief at a field in a language', () => {
    expect(briefHref('golden', 'subheadline', 'es-MX')).toBe('/campaigns/golden?focus=supporting&lang=es-MX')
    expect(briefHref('a b', 'cta', 'en')).toBe('/campaigns/a%20b?focus=button&lang=en')
  })
  it('opens the brief without a field for a slot that is not copy', () => {
    expect(briefHref('golden', 'hero', 'en')).toBe('/campaigns/golden')
  })
})

describe('reachOf', () => {
  it('is null for a layer that does not follow the campaign', () => {
    expect(reachOf(text({ link: undefined }), undefined)).toBeNull()
  })
  const logo = (over: Partial<Layer> = {}): Layer =>
    ({ id: 'logo', type: 'logo', link: 'logo', overrides: [], variant: 'primary', ...over }) as unknown as Layer
  it('gives an unedited logo no "Edit for all sizes" and not edited', () => {
    expect(reachOf(logo(), logo())).toMatchObject({ offerAll: false, edited: false, property: 'variant', link: 'logo' })
  })
  it('gives a logo with its version edited by hand the edited state', () => {
    expect(reachOf(logo({ overrides: ['variant'] }), logo({ overrides: ['variant'] }))).toMatchObject({
      offerAll: false,
      edited: true
    })
  })
  it('offers "Edit for all sizes" for the words and the picture', () => {
    expect(reachOf(text(), text())?.offerAll).toBe(true)
    expect(
      reachOf({ id: 'hero', type: 'image', link: 'hero', overrides: [] } as unknown as Layer, undefined)?.offerAll
    ).toBe(true)
  })
  it('is not edited while the layer follows the campaign', () => {
    expect(reachOf(text(), text())).toMatchObject({ edited: false, property: 'text', link: 'headline' })
  })
  it('is edited when the studio recorded the property as edited', () => {
    expect(reachOf(text({ overrides: ['text'] }), text({ overrides: ['text'] }))?.edited).toBe(true)
  })
  it('is edited while a change is not saved yet', () => {
    expect(reachOf(text({ text: 'Another' }), text())?.edited).toBe(true)
  })
  it('lets the backdrop and the product be reverted to the campaign, and sends neither to another screen', () => {
    const picture = (link: 'backdrop' | 'product', over: Partial<Layer> = {}): Layer =>
      ({ id: link, type: 'image', link, overrides: [], asset: 'ast_a', ...over }) as unknown as Layer
    for (const link of ['backdrop', 'product'] as const) {
      expect(reachOf(picture(link), picture(link))).toMatchObject({
        offerAll: false,
        edited: false,
        property: 'asset',
        link
      })
      expect(reachOf(picture(link, { overrides: ['asset'] }), picture(link, { overrides: ['asset'] }))).toMatchObject({
        offerAll: false,
        edited: true,
        property: 'asset',
        link
      })
      expect(reachOf(picture(link, { asset: 'ast_b' }), picture(link))?.edited).toBe(true)
    }
  })
  it('is not edited by another property', () => {
    expect(reachOf(text({ overrides: ['x'] }), text())?.edited).toBe(false)
  })
  it('reads the picture from the asset and a badge from its lines', () => {
    expect(
      reachOf({ id: 'hero', type: 'image', link: 'hero', overrides: ['asset'] } as unknown as Layer, undefined)
    ).toMatchObject({ edited: true, property: 'asset' })
    expect(
      reachOf({ id: 'badge', type: 'badge', link: 'badge', overrides: [] } as unknown as Layer, undefined)
    ).toMatchObject({ edited: false, property: 'lines' })
  })
})

describe('the Not shown rows', () => {
  const where = { campaignId: 'golden', productId: 'hot-cake-mix', locale: 'es-MX' }
  const row = (kind: NotShownSlot['kind'], slot = 'legal'): NotShownSlot => ({ slot, kind })
  it('words each reason in one or two words', () => {
    expect(KIND_WORD).toEqual({
      deleted: 'Deleted',
      noRoom: 'No room',
      notInLayout: 'Not in this design',
      noHero: 'No picture yet',
      tooLong: 'Too long'
    })
  })
  it('offers Restore only for a deleted layer', () => {
    expect(actionOf(row('deleted'), where)).toEqual({ kind: 'restore', label: 'Restore' })
  })
  it('sends a slot with no room, or no place in the layout, to the layouts', () => {
    expect(actionOf(row('noRoom'), where)).toEqual({ kind: 'layouts', label: 'Try designs' })
    expect(actionOf(row('notInLayout'), where)).toEqual({ kind: 'layouts', label: 'Try designs' })
  })
  it('sends a missing picture to the hero sheet of the product', () => {
    expect(actionOf(row('noHero', 'hero'), where)).toEqual({
      kind: 'link',
      label: 'Choose picture',
      href: '/campaigns/golden/generate?product=hot-cake-mix'
    })
  })
  it('sends a text that is too long to the brief, at its field and language', () => {
    expect(actionOf(row('tooLong', 'badge'), where)).toEqual({
      kind: 'link',
      label: 'Edit text',
      href: '/campaigns/golden?focus=badge&lang=es-MX'
    })
  })
})

describe('restoreReport', () => {
  it('claims success only when the layer is shown', () => {
    expect(restoreReport('legal', { slot: 'legal', shown: true })).toEqual({
      shown: true,
      message: 'Legal line is back.'
    })
  })
  it('says why when the layer is still not shown', () => {
    expect(restoreReport('legal', { slot: 'legal', shown: false, kind: 'noRoom' })).toEqual({
      shown: false,
      message: 'Legal line is still not shown: no room.'
    })
  })
  it('says so when the campaign has no text for the slot', () => {
    expect(restoreReport('legal', { slot: 'legal', shown: false }).message).toBe(
      'Legal line is still not shown: there is no text for it.'
    )
  })
  it('never claims success without an answer, and names no reason it does not know', () => {
    expect(restoreReport('legal', undefined).shown).toBe(false)
    expect(restoreReport('legal', undefined).message).toBe('Legal line is still not shown.')
  })
})
