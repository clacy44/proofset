import { describe, expect, it } from 'vitest'
import { FOCUS_KEYS, focusTarget, productFieldId, type FocusContext } from './briefFocus'
import { productKey, translationKey } from './problems'

const ctx = (over: Partial<FocusContext> = {}): FocusContext => ({
  locales: ['en', 'es-MX'],
  productKeys: ['k1', 'k2'],
  problemKeys: [],
  ...over
})

describe('?focus=<key>: the key to the field', () => {
  it('maps every key of the contract to a part and an element', () => {
    const expected: Record<string, string> = {
      headline: 'bf-headline',
      supporting: 'bf-supporting',
      eyebrow: 'bf-eyebrow',
      button: 'bf-button',
      badge: 'bf-badge',
      legal: 'bf-legal'
    }
    for (const [key, id] of Object.entries(expected))
      expect(focusTarget({ key }, ctx()), key).toEqual({ part: 'copy', elementId: id })
    expect(focusTarget({ key: 'products' }, ctx())).toEqual({
      part: 'products',
      elementId: productFieldId('k1', 'name')
    })
  })

  it('lists exactly the keys the contract names', () => {
    expect([...FOCUS_KEYS]).toEqual([
      'problem',
      'headline',
      'supporting',
      'eyebrow',
      'button',
      'badge',
      'legal',
      'products',
      'design'
    ])
  })

  it('"design" goes to the Design part, at its first card (or the switch when there is no card); a direction problem goes to the direction line', () => {
    expect(focusTarget({ key: 'design' }, ctx())).toEqual({ part: 'template', elementId: 'bf-template-first' })
    expect(focusTarget({ key: 'problem' }, ctx({ problemKeys: ['designDirection'] }))).toEqual({
      part: 'template',
      elementId: 'bf-design-direction'
    })
    expect(focusTarget({ key: 'problem' }, ctx({ problemKeys: ['designDirection', 'templateId'] }))).toEqual({
      part: 'template',
      elementId: 'bf-design-direction'
    })
  })

  it("selects the language when it is one of the campaign's, and ignores one that is not", () => {
    expect(focusTarget({ key: 'headline', lang: 'es-MX' }, ctx())).toEqual({
      part: 'copy',
      elementId: 'bf-headline',
      locale: 'es-MX'
    })
    expect(focusTarget({ key: 'legal', lang: 'fr-FR' }, ctx())).toEqual({ part: 'copy', elementId: 'bf-legal' })
    expect(focusTarget({ key: 'headline', lang: 'es-MX' }, ctx({ locales: ['en'] }))).toEqual({
      part: 'copy',
      elementId: 'bf-headline'
    })
  })

  it('"problem" goes to the first field with a problem, in the order the form shows them', () => {
    const p = (...problemKeys: string[]) => focusTarget({ key: 'problem' }, ctx({ problemKeys }))
    expect(p('formatIds', translationKey('es-MX'), 'message')).toEqual({
      part: 'copy',
      elementId: 'bf-headline',
      locale: 'en'
    })
    expect(p(translationKey('es-MX'), 'formatIds')).toEqual({ part: 'copy', elementId: 'bf-headline', locale: 'es-MX' })
    expect(p('formatIds', 'audience', 'message')).toEqual({ part: 'campaign', elementId: 'bf-audience' })
    expect(p('products', 'message')).toEqual({ part: 'products', elementId: productFieldId('k1', 'name') })
    expect(p(productKey('k2', 'description'), productKey('k1', 'name'))).toEqual({
      part: 'products',
      elementId: productFieldId('k1', 'name')
    })
    expect(p(productKey('k2', 'description'))).toEqual({
      part: 'products',
      elementId: productFieldId('k2', 'description')
    })
    expect(p('formatIds')).toEqual({ part: 'template', elementId: 'bf-size-first' })
    expect(p('templateId')).toEqual({ part: 'template', elementId: 'bf-template-first' })
    expect(p('region')).toEqual({ part: 'campaign', elementId: 'bf-market' })
    expect(p('brandId')).toEqual({ part: 'brand', elementId: 'bf-brand' })
    expect(p('name')).toEqual({ part: 'campaign', elementId: 'bf-name' })
  })

  it('"problem" with no problem goes nowhere', () => {
    expect(focusTarget({ key: 'problem' }, ctx())).toBeUndefined()
  })

  it('"products" with no product goes to the button that adds one, and to a product with a problem first', () => {
    expect(focusTarget({ key: 'products' }, ctx({ productKeys: [] }))).toEqual({
      part: 'products',
      elementId: 'bf-add-product'
    })
    expect(focusTarget({ key: 'products' }, ctx({ problemKeys: [productKey('k2', 'name')] }))).toEqual({
      part: 'products',
      elementId: productFieldId('k2', 'name')
    })
  })

  it('ignores a key it does not know', () => {
    expect(focusTarget({ key: 'nonsense' }, ctx())).toBeUndefined()
    expect(focusTarget({ key: '' }, ctx())).toBeUndefined()
  })
})
