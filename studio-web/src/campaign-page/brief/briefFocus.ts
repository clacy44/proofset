/*
 * Where /campaigns/:id?focus=<key>[&lang=<locale>] puts the person: which part opens, which language is selected and which
 * field takes the focus. Keys: problem (the first field with a problem), headline, supporting, eyebrow, button, badge,
 * legal, products, design (the Design part, at its first card or switch). Pure, so the map is tested without a browser.
 */
import { BASE_LANGUAGE } from '../../shared/languages'
import { type PartKey } from './brief'
import { orderKeys, partOfKey } from './problems'

export const FOCUS_KEYS = [
  'problem',
  'headline',
  'supporting',
  'eyebrow',
  'button',
  'badge',
  'legal',
  'products',
  'design'
] as const
export type FocusKey = (typeof FOCUS_KEYS)[number]

export interface FocusRequest {
  key: string
  lang?: string
}

export interface FocusTarget {
  part: PartKey
  /** The id of the element that takes the focus. */
  elementId: string
  /** The language of the copy to select, when the field is one of a language. */
  locale?: string
}

/** The ids the form gives its fields. */
export const FIELD_IDS = {
  name: 'bf-name',
  market: 'bf-market',
  audience: 'bf-audience',
  brand: 'bf-brand',
  headline: 'bf-headline',
  supporting: 'bf-supporting',
  eyebrow: 'bf-eyebrow',
  button: 'bf-button',
  badge: 'bf-badge',
  legal: 'bf-legal',
  addProduct: 'bf-add-product',
  template: 'bf-template-first',
  designDirection: 'bf-design-direction',
  size: 'bf-size-first'
} as const

export const productFieldId = (formKey: string, part: 'name' | 'description'): string => 'bf-p-' + formKey + '-' + part

const COPY_FIELD: Partial<Record<FocusKey, string>> = {
  headline: FIELD_IDS.headline,
  supporting: FIELD_IDS.supporting,
  eyebrow: FIELD_IDS.eyebrow,
  button: FIELD_IDS.button,
  badge: FIELD_IDS.badge,
  legal: FIELD_IDS.legal
}

export interface FocusContext {
  /** The languages of the copy, in the form's order. */
  locales: readonly string[]
  /** The form's keys of the products, in order. */
  productKeys: readonly string[]
  /** The field keys that have a problem (see problems.ts). */
  problemKeys: readonly string[]
}

/** The element of a field key that has a problem. */
function elementOfKey(key: string, productKeys: readonly string[]): FocusTarget {
  const part = partOfKey(key)
  if (key === 'name' || key === 'campaignId' || key === 'general') return { part, elementId: FIELD_IDS.name }
  if (key === 'region' || key === 'locale') return { part, elementId: FIELD_IDS.market }
  if (key === 'audience') return { part, elementId: FIELD_IDS.audience }
  if (key === 'brandId') return { part, elementId: FIELD_IDS.brand }
  if (key === 'products')
    return { part, elementId: productKeys[0] ? productFieldId(productKeys[0], 'name') : FIELD_IDS.addProduct }
  if (key.startsWith('product:')) {
    const [, formKey = '', kind = 'name'] = key.split(':')
    return { part, elementId: productFieldId(formKey, kind === 'description' ? 'description' : 'name') }
  }
  if (key === 'message') return { part, elementId: FIELD_IDS.headline, locale: BASE_LANGUAGE }
  if (key.startsWith('translation:'))
    return { part, elementId: FIELD_IDS.headline, locale: key.slice('translation:'.length) }
  if (key === 'templateId') return { part, elementId: FIELD_IDS.template }
  if (key === 'designDirection') return { part, elementId: FIELD_IDS.designDirection }
  return { part, elementId: FIELD_IDS.size }
}

/**
 * Where a request lands, or undefined when the key is not one the form knows (the parameter is then simply dropped) or
 * "problem" is asked for and nothing has a problem. A language that is not one of the campaign's is ignored.
 */
export function focusTarget(request: FocusRequest, ctx: FocusContext): FocusTarget | undefined {
  const lang = request.lang && ctx.locales.includes(request.lang) ? request.lang : undefined
  if (request.key === 'problem') {
    const first = orderKeys(ctx.problemKeys, ctx.productKeys, ctx.locales)[0]
    return first === undefined ? undefined : elementOfKey(first, ctx.productKeys)
  }
  if (request.key === 'products') {
    const withProblem = orderKeys(ctx.problemKeys, ctx.productKeys, ctx.locales).find((k) => k.startsWith('product:'))
    if (withProblem) return elementOfKey(withProblem, ctx.productKeys)
    return elementOfKey('products', ctx.productKeys)
  }
  if (request.key === 'design') return { part: 'template', elementId: FIELD_IDS.template }
  const id = COPY_FIELD[request.key as FocusKey]
  if (id === undefined) return undefined
  return { part: 'copy', elementId: id, ...(lang ? { locale: lang } : {}) }
}
