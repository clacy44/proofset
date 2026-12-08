/*
 * The brief's problems in a person's words. The server sends each problem with its field and kind (S3); this module words
 * them from that pair, places them beside the field they belong to, and nothing in it reads a sentence the server wrote
 * except as the last resort for a kind it does not know.
 */
import type { InputProblem, ProblemKind } from '../../api/types'
import { languageName } from '../../shared/languages'
import type { BriefDraft, PartKey } from './brief'

const KINDS: ReadonlySet<string> = new Set<ProblemKind>([
  'blank',
  'tooFew',
  'tooMany',
  'tooLong',
  'invalid',
  'reserved',
  'duplicate',
  'unknown'
])

const NUMBER_WORDS = ['zero', 'one', 'two', 'three', 'four', 'five', 'six', 'seven', 'eight', 'nine', 'ten']
const numberWord = (n: number): string => NUMBER_WORDS[n] ?? String(n)

/** The server's own sentence for a kind this page does not word: first letter capitalized, a quoted empty value dropped, a full stop at the end. */
export function tidyMessage(message: string): string {
  const text = message
    .replace(/,?\s+but\s+is\s+"\s*"/g, '')
    .replace(/\s+/g, ' ')
    .trim()
  if (text === '') return ''
  const sentence = text.charAt(0).toUpperCase() + text.slice(1)
  return /[.!?]$/.test(sentence) ? sentence : sentence + '.'
}

type Say = (p: InputProblem) => string

/** One sentence for each kind when nothing is more specific. */
const BY_KIND: Record<ProblemKind, Say> = {
  blank: () => 'Fill this in.',
  tooFew: (p) => (p.limit === undefined ? 'Add more.' : 'Add at least ' + numberWord(p.limit) + '.'),
  tooMany: (p) => (p.limit === undefined ? 'Too many.' : 'Too many: ' + p.limit + ' at most.'),
  tooLong: (p) => (p.limit === undefined ? 'Too long.' : 'Too long: ' + p.limit + ' at most.'),
  invalid: () => 'This does not look right.',
  reserved: () => 'This name is reserved. Choose another.',
  duplicate: () => 'This is used twice.',
  unknown: () => 'This is not available any more.'
}

const chooseMarket = () => 'Choose a market.'
const chooseBrand = () => 'Choose a brand kit.'
const identifier = () => 'Use lowercase letters, numbers and single hyphens.'
const anotherName = () => 'Choose another name.'

/** What each field says for a kind, where the sentence names the thing. The one map of the brief's wording. */
const BY_FIELD: Record<string, Partial<Record<ProblemKind, Say>>> = {
  name: { blank: () => 'Add a name.' },
  campaignId: { blank: identifier, invalid: identifier, reserved: anotherName },
  id: { blank: identifier, invalid: identifier, reserved: anotherName },
  brandId: { blank: chooseBrand, invalid: chooseBrand, unknown: chooseBrand },
  'market.region': { blank: chooseMarket },
  'market.locale': { blank: chooseMarket, invalid: chooseMarket, reserved: chooseMarket },
  audience: { blank: () => 'Describe the audience.' },
  message: { blank: () => 'Add a headline.' },
  translations: {
    blank: () => 'Add a headline.',
    invalid: () => 'This language is not valid.',
    reserved: () => 'This language is not valid.'
  },
  products: {
    tooFew: (p) =>
      p.limit === 1
        ? 'Add at least one product.'
        : p.limit === undefined
          ? 'Add more products.'
          : 'Add at least ' + numberWord(p.limit) + ' products.'
  },
  'products.id': {
    blank: () => 'Use letters or numbers in the name.',
    invalid: () => 'Use letters or numbers in the name.',
    reserved: anotherName,
    duplicate: () => 'Another product has this name.'
  },
  'products.name': { blank: () => 'Add a name.' },
  'products.description': { blank: () => 'Add a description.' },
  formatIds: {
    tooFew: () => 'Choose at least one size.',
    duplicate: () => 'A size is chosen twice.',
    unknown: () => 'A chosen size is not available.'
  },
  templateId: { unknown: () => 'Choose a design.' },
  designDirection: {
    tooLong: (p) => 'Keep it to ' + (p.limit ?? 200) + ' characters.',
    invalid: () => 'Use one line, with no key in it.'
  },
  media: { unknown: () => 'A chosen picture is not available.', invalid: () => 'A chosen picture is not available.' }
}

/** A problem in a person's words, from its field and kind. A kind this page does not know falls back to the server's sentence, tidied. */
export function describeProblem(p: InputProblem): string {
  if (!KINDS.has(p.kind)) return tidyMessage(p.message)
  return (BY_FIELD[p.field]?.[p.kind] ?? BY_KIND[p.kind])(p)
}

// ---------------------------------------------------------------- where a problem is shown

/** A key for a translation field. */
export const translationKey = (locale: string): string => 'translation:' + locale
/** A key for a part of one product, by the product's key in the form (not its identifier). */
export const productKey = (formKey: string, part: 'name' | 'description'): string => 'product:' + formKey + ':' + part

/**
 * Which field of the form a problem belongs to. [productKeys] are the form's keys of the products in the order the
 * server was sent them: a product is addressed by its position, never by an identifier that may be blank or doubled.
 */
export function fieldKeyOf(p: InputProblem, productKeys: readonly string[]): string {
  const product = (part: 'name' | 'description') => {
    const key = p.index === undefined ? undefined : productKeys[p.index]
    return key === undefined ? 'products' : productKey(key, part)
  }
  switch (p.field) {
    case 'campaignId':
    case 'id':
      return 'campaignId'
    case 'name':
    case 'audience':
    case 'message':
    case 'brandId':
    case 'formatIds':
    case 'templateId':
    case 'designDirection':
      return p.field
    case 'market.region':
      return 'region'
    case 'market.locale':
      return 'locale'
    case 'translations':
      return p.key ? translationKey(p.key) : 'general'
    case 'products':
    case 'media':
      return 'products'
    case 'products.name':
    case 'products.id':
      return product('name')
    case 'products.description':
      return product('description')
    default:
      return 'general'
  }
}

/** The problems in words, by field key, each sentence once per field. */
export function problemsByField(
  issues: readonly InputProblem[],
  productKeys: readonly string[]
): Record<string, string[]> {
  const out: Record<string, string[]> = {}
  for (const issue of issues) {
    const words = describeProblem(issue)
    const list = (out[fieldKeyOf(issue, productKeys)] ??= [])
    if (words && !list.includes(words)) list.push(words)
  }
  return out
}

/** The problems without the fields in [changedKeys]: what was said about a field the person has since changed is out of date. Returns the same object when nothing is dropped. */
export function dropChanged(
  problems: Record<string, string[]>,
  changedKeys: readonly string[]
): Record<string, string[]> {
  if (!changedKeys.some((k) => k in problems)) return problems
  const gone = new Set(changedKeys)
  return Object.fromEntries(Object.entries(problems).filter(([key]) => !gone.has(key)))
}

/** The word a problem's field goes by in a list that has no form beside it. */
const IMPORT_FIELD: Record<string, string> = {
  message: 'Headline',
  audience: 'Audience',
  'market.region': 'Market',
  'market.locale': 'Market',
  products: 'Products',
  campaignId: 'Campaign'
}

/** One problem of an imported file as a line of a list: it says which product or which field it concerns. */
export function describeImportProblem(p: InputProblem): string {
  const words = describeProblem(p)
  if (p.field.startsWith('products.') && p.index !== undefined) return 'Product ' + (p.index + 1) + ': ' + words
  const field =
    p.field === 'translations' ? (p.key ? 'Headline in ' + languageName(p.key) : undefined) : IMPORT_FIELD[p.field]
  return field ? field + ': ' + words : words
}

/** The part of the form a field key sits in. */
export function partOfKey(key: string): PartKey {
  if (key === 'brandId') return 'brand'
  if (key === 'products' || key.startsWith('product:')) return 'products'
  if (key === 'message' || key.startsWith('translation:')) return 'copy'
  if (key === 'formatIds' || key === 'templateId' || key === 'designDirection') return 'template'
  return 'campaign'
}

const FIXED_ORDER = ['name', 'campaignId', 'region', 'locale', 'audience', 'general', 'brandId', 'products', 'message']

/** Field keys in the order the form shows them: the campaign, the brand kit, the products, the copy, then the design and sizes. */
export function orderKeys(
  keys: readonly string[],
  productKeys: readonly string[],
  locales: readonly string[]
): string[] {
  const rank = (key: string): number => {
    const fixed = FIXED_ORDER.indexOf(key)
    if (fixed >= 0) return fixed
    if (key.startsWith('product:')) {
      const at = productKeys.indexOf(key.split(':')[1] ?? '')
      return 7.5 + (at < 0 ? 0.49 : at / 1000) + (key.endsWith(':description') ? 0.0005 : 0)
    }
    if (key.startsWith('translation:')) {
      const at = locales.indexOf(key.slice('translation:'.length))
      return 9 + (at < 0 ? 0.9 : at / 100)
    }
    return key === 'designDirection' ? 9.9 : key === 'templateId' ? 10 : key === 'formatIds' ? 11 : 12
  }
  return [...keys].sort((a, b) => rank(a) - rank(b))
}

/** The field keys whose value differs between two drafts: a problem the server reported for one of them is out of date. */
export function changedFields(a: BriefDraft, b: BriefDraft): string[] {
  const out: string[] = []
  if (a.name !== b.name) out.push('name')
  if (a.audience !== b.audience) out.push('audience')
  if (a.region !== b.region) out.push('region')
  if (a.locale !== b.locale) out.push('locale')
  if (a.brandId !== b.brandId) out.push('brandId')
  if (a.message !== b.message) out.push('message')
  for (const loc of new Set([...Object.keys(a.translations), ...Object.keys(b.translations)]))
    if ((a.translations[loc] ?? '') !== (b.translations[loc] ?? '')) out.push(translationKey(loc))
  if (a.designDirection !== b.designDirection) out.push('designDirection')
  if (a.templateId !== b.templateId || a.designMode !== b.designMode) out.push('templateId')
  if (a.formatIds.join('|') !== b.formatIds.join('|')) out.push('formatIds')
  if (a.products.length !== b.products.length || a.products.some((p, i) => p.key !== b.products[i]?.key))
    out.push('products')
  for (const p of b.products) {
    const before = a.products.find((x) => x.key === p.key)
    if (!before) continue
    if (before.name !== p.name) out.push(productKey(p.key, 'name'))
    if (before.description !== p.description) out.push(productKey(p.key, 'description'))
  }
  return out
}
