import { describe, expect, it } from 'vitest'
import type { InputProblem, ProblemKind } from '../../api/types'
import { campaign } from '../../shared/testing'
import { draftFromCampaign, productDraft } from './brief'
import {
  changedFields,
  describeImportProblem,
  describeProblem,
  dropChanged,
  fieldKeyOf,
  orderKeys,
  partOfKey,
  problemsByField,
  productKey,
  tidyMessage,
  translationKey
} from './problems'

const issue = (field: string, kind: ProblemKind, extra: Partial<InputProblem> = {}): InputProblem => ({
  field,
  kind,
  message: field + ' ' + kind + " (the server's sentence)",
  ...extra
})

describe('a problem in words, one test per kind', () => {
  it('blank: names what to add', () => {
    expect(describeProblem(issue('message', 'blank'))).toBe('Add a headline.')
    expect(describeProblem(issue('translations', 'blank', { key: 'es-MX' }))).toBe('Add a headline.')
    expect(describeProblem(issue('audience', 'blank'))).toBe('Describe the audience.')
    expect(describeProblem(issue('name', 'blank'))).toBe('Add a name.')
    expect(describeProblem(issue('products.name', 'blank', { index: 0 }))).toBe('Add a name.')
    expect(describeProblem(issue('products.description', 'blank', { index: 0 }))).toBe('Add a description.')
    expect(describeProblem(issue('market.region', 'blank'))).toBe('Choose a market.')
    expect(describeProblem(issue('brandId', 'blank'))).toBe('Choose a brand kit.')
  })

  it('tooFew: says how many are needed, in words', () => {
    expect(describeProblem(issue('products', 'tooFew', { limit: 2, actual: 0 }))).toBe('Add at least two products.')
    expect(describeProblem(issue('products', 'tooFew', { limit: 2, actual: 1 }))).toBe('Add at least two products.')
    expect(describeProblem(issue('products', 'tooFew', { limit: 1, actual: 0 }))).toBe('Add at least one product.')
    expect(describeProblem(issue('formatIds', 'tooFew', { limit: 1, actual: 0 }))).toBe('Choose at least one size.')
    expect(describeProblem(issue('something', 'tooFew', { limit: 3 }))).toBe('Add at least three.')
  })

  it('tooMany: says how many at most', () => {
    expect(describeProblem(issue('formatIds', 'tooMany', { limit: 20, actual: 21 }))).toBe('Too many: 20 at most.')
  })

  it('tooLong: says how long it may be', () => {
    expect(describeProblem(issue('name', 'tooLong', { limit: 40, actual: 61 }))).toBe('Too long: 40 at most.')
    expect(describeProblem(issue('name', 'tooLong', { limit: 120, actual: 121 }))).toBe('Too long: 120 at most.')
    expect(describeProblem(issue('name', 'tooLong'))).toBe('Too long.')
  })

  it('invalid: says what is wrong with the thing, not with a file', () => {
    expect(describeProblem(issue('campaignId', 'invalid'))).toBe('Use lowercase letters, numbers and single hyphens.')
    expect(describeProblem(issue('products.id', 'invalid', { index: 1 }))).toBe('Use letters or numbers in the name.')
    expect(describeProblem(issue('market.locale', 'invalid'))).toBe('Choose a market.')
    expect(describeProblem(issue('translations', 'invalid', { key: 'xx' }))).toBe('This language is not valid.')
    expect(describeProblem(issue('anything', 'invalid'))).toBe('This does not look right.')
  })

  it('reserved: asks for another name', () => {
    expect(describeProblem(issue('products.id', 'reserved', { index: 0 }))).toBe('Choose another name.')
    expect(describeProblem(issue('campaignId', 'reserved'))).toBe('Choose another name.')
    expect(describeProblem(issue('anything', 'reserved'))).toBe('This name is reserved. Choose another.')
  })

  it('duplicate: says what is used twice', () => {
    expect(describeProblem(issue('products.id', 'duplicate', { index: 1 }))).toBe('Another product has this name.')
    expect(describeProblem(issue('formatIds', 'duplicate'))).toBe('A size is chosen twice.')
    expect(describeProblem(issue('anything', 'duplicate'))).toBe('This is used twice.')
  })

  it('unknown: says the choice is gone', () => {
    expect(describeProblem(issue('formatIds', 'unknown', { key: 'story' }))).toBe('A chosen size is not available.')
    expect(describeProblem(issue('templateId', 'unknown'))).toBe('Choose a design.')
    expect(describeProblem(issue('media', 'unknown', { key: 'pancake' }))).toBe('A chosen picture is not available.')
    expect(describeProblem(issue('anything', 'unknown'))).toBe('This is not available any more.')
  })

  it('the design direction: too long says how many characters are allowed, an invalid one says one line and no key', () => {
    expect(describeProblem(issue('designDirection', 'tooLong', { limit: 200, actual: 201 }))).toBe(
      'Keep it to 200 characters.'
    )
    expect(describeProblem(issue('designDirection', 'invalid'))).toBe('Use one line, with no key in it.')
    expect(fieldKeyOf(issue('designDirection', 'tooLong', { limit: 200 }), [])).toBe('designDirection')
    expect(partOfKey('designDirection')).toBe('template')
    expect(orderKeys(['formatIds', 'templateId', 'designDirection'], [], ['en'])).toEqual([
      'designDirection',
      'templateId',
      'formatIds'
    ])
    const a = draftFromCampaign(campaign())
    expect(changedFields(a, { ...a, designDirection: 'Big headline' })).toEqual(['designDirection'])
    expect(changedFields(a, { ...a, designMode: 'ai' })).toEqual(['templateId'])
  })

  it("falls back to the server's sentence, capitalized, for a kind it does not know", () => {
    const odd = {
      field: 'message',
      kind: 'locked',
      message: 'message must not be blank, but is ""'
    } as unknown as InputProblem
    expect(describeProblem(odd)).toBe('Message must not be blank.')
    expect(describeProblem({ ...odd, message: 'translations[es-MX] must not be blank, but is "  "' })).toBe(
      'Translations[es-MX] must not be blank.'
    )
    expect(describeProblem({ ...odd, message: 'The campaign is frozen.' })).toBe('The campaign is frozen.')
    expect(describeProblem({ ...odd, message: 'it is frozen: "x"' })).toBe('It is frozen: "x".')
  })

  it('never shows a quoted empty string or a lower-case start in the fallback', () => {
    expect(tidyMessage('audience must not be blank, but is ""')).toBe('Audience must not be blank.')
    expect(tidyMessage('')).toBe('')
  })
})

describe('where a problem is shown', () => {
  const keys = ['k1', 'k2']

  it('places each field of the brief and of the campaign', () => {
    const cases: [InputProblem, string][] = [
      [issue('campaignId', 'invalid'), 'campaignId'],
      [issue('market.region', 'blank'), 'region'],
      [issue('market.locale', 'blank'), 'locale'],
      [issue('audience', 'blank'), 'audience'],
      [issue('message', 'blank'), 'message'],
      [issue('translations', 'blank', { key: 'es-MX' }), translationKey('es-MX')],
      [issue('products', 'tooFew', { limit: 2, actual: 1 }), 'products'],
      [issue('products.id', 'invalid', { index: 1 }), productKey('k2', 'name')],
      [issue('products.name', 'blank', { index: 0 }), productKey('k1', 'name')],
      [issue('products.description', 'blank', { index: 1 }), productKey('k2', 'description')],
      [issue('products.id', 'duplicate', { index: 1 }), productKey('k2', 'name')],
      [issue('name', 'blank'), 'name'],
      [issue('brandId', 'unknown'), 'brandId'],
      [issue('formatIds', 'tooFew'), 'formatIds'],
      [issue('templateId', 'unknown'), 'templateId'],
      [issue('media', 'unknown', { key: 'pancake' }), 'products'],
      [issue('aspectRatios', 'tooFew'), 'general'],
      [issue('translations', 'invalid'), 'general']
    ]
    for (const [p, key] of cases) expect(fieldKeyOf(p, keys), p.field + ' ' + p.kind).toBe(key)
  })

  it('puts a product problem on the products when its position is not known', () => {
    expect(fieldKeyOf(issue('products.name', 'blank', { index: 5 }), keys)).toBe('products')
    expect(fieldKeyOf(issue('products.name', 'blank'), keys)).toBe('products')
  })

  it('groups the words by field, each sentence once', () => {
    const by = problemsByField(
      [issue('audience', 'blank'), issue('products', 'tooFew', { limit: 2, actual: 1 }), issue('audience', 'blank')],
      keys
    )
    expect(by.audience).toEqual(['Describe the audience.'])
    expect(by.products).toEqual(['Add at least two products.'])
  })

  it('knows the part of each key and the order the form shows them', () => {
    expect(
      [
        'name',
        'audience',
        'brandId',
        'products',
        productKey('k1', 'name'),
        'message',
        translationKey('es-MX'),
        'formatIds',
        'templateId',
        'general'
      ].map(partOfKey)
    ).toEqual([
      'campaign',
      'campaign',
      'brand',
      'products',
      'products',
      'copy',
      'copy',
      'template',
      'template',
      'campaign'
    ])
    expect(
      orderKeys(
        [
          'formatIds',
          translationKey('es-MX'),
          productKey('k2', 'name'),
          productKey('k1', 'description'),
          productKey('k1', 'name'),
          'message',
          'products',
          'audience',
          'brandId'
        ],
        keys,
        ['en', 'es-MX']
      )
    ).toEqual([
      'audience',
      'brandId',
      'products',
      productKey('k1', 'name'),
      productKey('k1', 'description'),
      productKey('k2', 'name'),
      'message',
      translationKey('es-MX'),
      'formatIds'
    ])
  })
})

describe("a problem in the import dialog's list", () => {
  it('names the product by its position, so two blanks are two lines', () => {
    const lines = [
      issue('products.description', 'blank', { index: 0 }),
      issue('products.description', 'blank', { index: 1 })
    ].map(describeImportProblem)
    expect(lines).toEqual(['Product 1: Add a description.', 'Product 2: Add a description.'])
    expect(new Set(lines).size).toBe(2)
    expect(describeImportProblem(issue('products.name', 'blank', { index: 2 }))).toBe('Product 3: Add a name.')
    expect(describeImportProblem(issue('products.id', 'duplicate', { index: 1 }))).toBe(
      'Product 2: Another product has this name.'
    )
  })

  it('names a translation by its language', () => {
    expect(describeImportProblem(issue('translations', 'blank', { key: 'es-MX' }))).toBe(
      'Headline in Spanish (Mexico): Add a headline.'
    )
  })

  it('gives the other fields a field word', () => {
    expect(describeImportProblem(issue('message', 'blank'))).toBe('Headline: Add a headline.')
    expect(describeImportProblem(issue('audience', 'blank'))).toBe('Audience: Describe the audience.')
    expect(describeImportProblem(issue('market.region', 'blank'))).toBe('Market: Choose a market.')
    expect(describeImportProblem(issue('market.locale', 'invalid'))).toBe('Market: Choose a market.')
    expect(describeImportProblem(issue('products', 'tooFew', { limit: 2, actual: 1 }))).toBe(
      'Products: Add at least two products.'
    )
    expect(describeImportProblem(issue('campaignId', 'invalid'))).toBe(
      'Campaign: Use lowercase letters, numbers and single hyphens.'
    )
  })

  it('leaves a field it does not know with the plain sentence', () => {
    expect(describeImportProblem(issue('anything', 'blank'))).toBe('Fill this in.')
    expect(describeImportProblem(issue('translations', 'invalid'))).toBe('This language is not valid.')
    expect(describeImportProblem(issue('products.name', 'blank'))).toBe('Add a name.')
  })
})

describe('dropping what an edit made out of date', () => {
  const by = {
    name: ['Add a name.'],
    formatIds: ['Choose at least one size.'],
    [productKey('k1', 'name')]: ['Add a name.']
  }

  it('removes the keys that changed and keeps the rest', () => {
    expect(dropChanged(by, ['formatIds'])).toEqual({
      name: ['Add a name.'],
      [productKey('k1', 'name')]: ['Add a name.']
    })
    expect(dropChanged(by, ['name', productKey('k1', 'name')])).toEqual({ formatIds: ['Choose at least one size.'] })
  })

  it('does not touch the original, and returns it as it is when nothing it holds changed', () => {
    const out = dropChanged(by, ['formatIds'])
    expect(out).not.toBe(by)
    expect(by.formatIds).toEqual(['Choose at least one size.'])
    expect(dropChanged(by, [])).toBe(by)
    expect(dropChanged(by, ['audience'])).toBe(by)
  })

  it('works with what changedFields finds', () => {
    const a = draftFromCampaign(campaign())
    const b = { ...a, formatIds: [] }
    expect(
      dropChanged(
        { formatIds: ['Choose at least one size.'], audience: ['Describe the audience.'] },
        changedFields(a, b)
      )
    ).toEqual({ audience: ['Describe the audience.'] })
  })
})

describe('what an edit makes out of date', () => {
  it('names the fields whose value changed', () => {
    const a = draftFromCampaign(campaign())
    expect(changedFields(a, a)).toEqual([])
    const b = { ...a, message: 'Something new', audience: 'Everyone', translations: { 'es-MX': 'Hola' } }
    expect(changedFields(a, b).sort()).toEqual(['audience', 'message', translationKey('es-MX')].sort())
    const c = {
      ...a,
      products: a.products.map((p, i) => (i === 0 ? { ...p, name: 'Renamed', description: 'New words' } : p))
    }
    expect(changedFields(a, c).sort()).toEqual(
      [productKey(a.products[0]!.key, 'description'), productKey(a.products[0]!.key, 'name')].sort()
    )
    const added = { ...a, products: [...a.products, productDraft({ id: '', name: '', description: '' }, false)] }
    expect(changedFields(a, added)).toEqual(['products'])
    expect(
      changedFields(a, {
        ...a,
        formatIds: [],
        templateId: 'other',
        brandId: 'x',
        name: 'N',
        region: 'Peru',
        locale: 'es-PE'
      }).sort()
    ).toEqual(['brandId', 'formatIds', 'locale', 'name', 'region', 'templateId'])
  })
})
