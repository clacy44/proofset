import { describe, expect, it } from 'vitest'
import type { BrandView } from '../../api/types'
import { campaign } from '../../shared/testing'
import { BASE_LANGUAGE } from '../../shared/languages'
import {
  addableLanguages,
  addLanguage,
  approvalsResetWords,
  chooseMarket,
  DEFAULT_AUDIENCE,
  emptyCopy,
  sameMarket,
  headlineOf,
  languageHasText,
  marketLanguage,
  newProduct,
  rebase,
  regionNamed,
  removeLanguage,
  searchByName,
  startingBrandId,
  startingDraft,
  typedLanguage,
  withHeadline,
  avoidedWords,
  avoidWordsLine,
  COPY_LIMITS,
  copyTexts,
  draftFromCampaign,
  canSave,
  emptyDraft,
  findProhibited,
  firstOpenPart,
  formLocales,
  lockForSave,
  partStates,
  productDraft,
  applyProducts,
  saveWords,
  savable,
  syncProductIds,
  toCampaign,
  toCreateRequest,
  unsavedProducts,
  wordsForLocale
} from './brief'

describe('mapping to the API shapes', () => {
  it('round-trips a campaign through the form and back without changing it', () => {
    // The studio always sends who designs; a direction is there only when one was given.
    const c = campaign({
      designMode: 'ai',
      designDirection: 'Big headline',
      objective: 'Launch it',
      copy: {
        en: { eyebrow: 'New', subheadline: 'Sub', cta: 'Shop', legal: 'Fiction', badge: ['New'], legalRequired: true }
      }
    })
    const back = toCampaign(c, draftFromCampaign(c))
    expect(back).toEqual(c)
  })

  it('leaves out an empty optional copy field and trims blank badge lines', () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    d.copy.en = {
      eyebrow: '',
      subheadline: '  ',
      cta: 'Shop now',
      legal: '',
      badge: ['New', ' ', ''],
      legalRequired: false
    }
    const out = toCampaign(c, d)
    expect(out.copy.en).toEqual({
      eyebrow: undefined,
      subheadline: undefined,
      cta: 'Shop now',
      legal: undefined,
      badge: ['New'],
      legalRequired: false
    })
    expect(JSON.parse(JSON.stringify(out.copy.en))).toEqual({ cta: 'Shop now', badge: ['New'], legalRequired: false })
  })

  it('drops an empty translation and the media of a product that is gone', () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    d.translations['es-MX'] = '   '
    d.products = d.products.filter((p) => p.id !== 'syrup')
    const out = toCampaign(c, d)
    expect(out.brief.translations).toEqual({})
    expect(out.brief.products.map((p) => p.id)).toEqual(['pancake'])
    expect(out.media).toEqual({ pancake: { heroAssetId: 'ast_a' } })
  })

  it('keeps the product and backdrop pictures of a split product on save, with the hero and reference ones, and still drops an empty id', () => {
    const media = {
      pancake: {
        heroAssetId: 'ast_a',
        referenceAssetId: 'ast_r',
        productAssetId: 'ast_cut',
        backdropAssetId: 'ast_back'
      },
      syrup: { productAssetId: 'ast_cut2', backdropAssetId: 'ast_back2', heroAssetId: '' }
    }
    const c = campaign({ media })
    const d = draftFromCampaign(c)
    expect(toCampaign(c, d).media).toEqual({
      pancake: media.pancake,
      syrup: { productAssetId: 'ast_cut2', backdropAssetId: 'ast_back2' }
    })
    // A brief edit that touches nothing of the media must send the same ids the server holds, in a new creative's request as well.
    d.name = 'Renamed'
    expect(toCampaign(c, d).media.pancake).toEqual(media.pancake)
    expect(toCreateRequest(d).media?.pancake).toEqual(media.pancake)
  })

  it('keeps the server-owned fields as the server sent them', () => {
    const c = campaign({ revision: 7, seeded: true, createdAt: 'then' })
    const d = draftFromCampaign(c)
    d.name = 'Renamed'
    expect(toCampaign(c, d)).toMatchObject({
      id: 'golden',
      revision: 7,
      seeded: true,
      archived: false,
      createdAt: 'then',
      name: 'Renamed'
    })
  })

  it('sends a cleared name as it is, so the server can refuse it, and never the old name in its place', () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    d.name = '   '
    expect(toCampaign(c, d).name).toBe('')
    d.name = ' Trimmed '
    expect(toCampaign(c, d).name).toBe('Trimmed')
  })

  it('builds the create request from a new draft', () => {
    const d = emptyDraft('migasol', 'arch', ['story'])
    d.region = 'Mexico'
    d.locale = 'es-MX'
    d.name = ' Golden Mornings '
    d.id = 'migasol-golden-mornings'
    d.audience = 'Adults'
    d.message = 'Make mornings golden'
    d.translations['es-MX'] = 'Dale un toque dorado'
    d.products = [productDraft({ id: 'a', name: 'A', description: 'd' }, false)]
    d.media = { a: { heroAssetId: 'ast_1', referenceAssetId: '' } }
    expect(toCreateRequest(d)).toEqual({
      id: 'migasol-golden-mornings',
      name: 'Golden Mornings',
      brandId: 'migasol',
      brief: {
        market: { region: 'Mexico', locale: 'es-MX' },
        audience: 'Adults',
        message: 'Make mornings golden',
        translations: { 'es-MX': 'Dale un toque dorado' },
        products: [{ id: 'a', name: 'A', description: 'd' }]
      },
      objective: '',
      templateId: 'arch',
      formatIds: ['story'],
      copy: {},
      media: { a: { heroAssetId: 'ast_1' } },
      designMode: 'standard'
    })
  })

  it('always sends who designs, and sends the direction only when it is not blank', () => {
    const d = emptyDraft('migasol', 'arch', ['story'])
    expect(toCreateRequest(d).designMode).toBe('standard')
    expect(JSON.stringify(toCreateRequest(d))).not.toContain('designDirection')
    expect(toCreateRequest({ ...d, designMode: 'ai', designDirection: '   ' })).toMatchObject({ designMode: 'ai' })
    expect(JSON.stringify(toCreateRequest({ ...d, designMode: 'ai', designDirection: '   ' }))).not.toContain(
      'designDirection'
    )
    expect(toCreateRequest({ ...d, designMode: 'ai', designDirection: ' Big headline ' })).toMatchObject({
      designMode: 'ai',
      designDirection: 'Big headline'
    })
  })

  it('reads who designs and the direction from a campaign (a campaign that says nothing is a standard one), and carries both back', () => {
    expect(draftFromCampaign(campaign())).toMatchObject({ designMode: 'standard', designDirection: '' })
    const c = campaign({ designMode: 'ai', designDirection: 'Big headline' })
    const d = draftFromCampaign(c)
    expect(d).toMatchObject({ designMode: 'ai', designDirection: 'Big headline' })
    expect(toCampaign(c, d)).toMatchObject({ designMode: 'ai', designDirection: 'Big headline' })
    expect(toCampaign(c, { ...d, designMode: 'standard', designDirection: '  ' })).toMatchObject({
      designMode: 'standard'
    })
    expect(toCampaign(c, { ...d, designDirection: '  ' }).designDirection).toBeUndefined()
  })
})

const draftOf = (over: Partial<ReturnType<typeof emptyDraft>> = {}) => ({
  ...emptyDraft('migasol', 'arch', ['story']),
  region: 'United States',
  locale: 'en-US',
  ...over
})

describe('the languages of a brief', () => {
  it('is the base language alone when the market is in English and nothing else was added', () => {
    expect(formLocales(draftOf())).toEqual([BASE_LANGUAGE])
    expect(formLocales(draftOf({ locale: 'en-GB' }))).toEqual(['en'])
    expect(formLocales(draftOf({ locale: '' }))).toEqual(['en'])
  })

  it('lists the market language, then every translation, then every language with copy, none twice', () => {
    const d = draftOf({
      locale: 'es-MX',
      translations: { 'fr-CA': 'Bonjour', 'es-MX': 'Hola', de: 'Hallo' },
      copy: { en: { ...emptyCopyOf() }, ja: { ...emptyCopyOf() }, 'FR-ca': { ...emptyCopyOf() } }
    })
    expect(formLocales(d)).toEqual(['en', 'es-MX', 'fr-CA', 'de', 'ja'])
  })

  it('holds a language that has only an empty copy entry, so adding one is visible before anything is typed', () => {
    expect(formLocales(draftOf({ copy: { 'pt-BR': emptyCopyOf() } }))).toEqual(['en', 'pt-BR'])
  })

  it('treats an English variant as a language of its own when it is a translation, and the base tag alone as the base', () => {
    expect(formLocales(draftOf({ translations: { 'en-GB': 'Colour', EN: 'again' } }))).toEqual(['en', 'en-GB'])
  })

  it('reads the headline of the base language from the message and of another from its translation', () => {
    const d = draftOf({ message: 'Hello', translations: { 'en-GB': 'Cheers' } })
    expect(headlineOf(d, 'en')).toBe('Hello')
    expect(headlineOf(d, 'en-GB')).toBe('Cheers')
    expect(headlineOf(d, 'fr')).toBe('')
  })

  it('keeps a language when its headline is cleared, by giving it a copy entry', () => {
    const d = withHeadline(draftOf({ locale: 'es-MX', translations: { 'fr-FR': 'Bonjour' } }), 'fr-FR', '')
    expect(d.translations['fr-FR']).toBe('')
    expect(formLocales(d)).toContain('fr-FR')
    expect(toCreateRequest(d).copy?.['fr-FR']).toBeDefined()
    expect(toCreateRequest(d).brief.translations).toEqual({})
    expect(withHeadline(d, 'en', 'Hi').message).toBe('Hi')
  })

  it('saves and reloads every language it was given', () => {
    const c = campaign()
    let d = draftFromCampaign(c)
    d = addLanguage(d, 'fr-CA')
    d = addLanguage(d, 'de')
    d = withHeadline(d, 'fr-CA', 'Bonjour')
    const saved = toCampaign(c, d)
    expect(saved.brief.translations).toEqual({ 'es-MX': 'Dale un toque dorado', 'fr-CA': 'Bonjour' })
    expect(Object.keys(saved.copy).sort()).toEqual(['de', 'fr-CA'])
    expect(formLocales(draftFromCampaign(saved))).toEqual(['en', 'es-MX', 'fr-CA', 'de'])
  })
})

function emptyCopyOf() {
  return { eyebrow: '', subheadline: '', cta: '', legal: '', badge: [] as string[], legalRequired: false }
}

describe('adding and removing a language', () => {
  it('adds an empty copy entry, and becomes the market language when there is none yet', () => {
    const d = addLanguage(draftOf(), 'es-MX')
    expect(d.copy['es-MX']).toEqual(emptyCopyOf())
    expect(d.locale).toBe('es-MX')
    expect(formLocales(d)).toEqual(['en', 'es-MX'])
  })

  it('leaves the market language alone when the campaign has one, and when the new language is English', () => {
    expect(addLanguage(draftOf({ locale: 'es-MX' }), 'fr-FR').locale).toBe('es-MX')
    expect(addLanguage(draftOf(), 'en-GB').locale).toBe('en-US')
    expect(formLocales(addLanguage(draftOf(), 'en-GB'))).toEqual(['en', 'en-GB'])
  })

  it('changes nothing for a language the campaign has, in any case, or for the base language', () => {
    const d = addLanguage(draftOf(), 'es-MX')
    expect(addLanguage(d, 'es-mx')).toBe(d)
    expect(addLanguage(d, 'en')).toBe(d)
    expect(addLanguage(d, ' ')).toBe(d)
  })

  it('removes the headline and the copy of a language, and keeps the others', () => {
    const d = {
      ...addLanguage(addLanguage(draftOf(), 'fr-CA'), 'de'),
      translations: { 'fr-CA': 'Bonjour', de: 'Hallo' }
    }
    const out = removeLanguage(d, 'fr-CA')
    expect(out.translations).toEqual({ de: 'Hallo' })
    expect(Object.keys(out.copy)).toEqual(['de'])
    expect(formLocales(out)).toEqual(['en', 'de'])
  })

  it('moves the market language to the next language that is not English, or back to the base language', () => {
    const d = draftOf({ locale: 'es-MX', translations: { 'es-MX': 'Hola', 'en-GB': 'Hi', fr: 'Salut' } })
    expect(removeLanguage(d, 'es-MX').locale).toBe('fr') // en-GB is English: it is a language, not the market's
    expect(removeLanguage(removeLanguage(d, 'es-MX'), 'fr').locale).toBe('en')
    expect(removeLanguage(draftOf({ locale: 'es-MX' }), 'es-MX').locale).toBe('en')
  })

  it('never removes the base language', () => {
    const d = draftOf({ message: 'Hello' })
    expect(removeLanguage(d, 'en')).toBe(d)
    expect(removeLanguage(d, 'EN')).toBe(d)
  })

  it('knows when a language holds words: its headline, or any line of its copy', () => {
    let d = addLanguage(draftOf(), 'fr')
    expect(languageHasText(d, 'fr')).toBe(false)
    expect(languageHasText(withHeadline(d, 'fr', 'Salut'), 'fr')).toBe(true)
    d = { ...d, copy: { fr: { ...emptyCopyOf(), badge: [' ', 'Nouveau'] } } }
    expect(languageHasText(d, 'fr')).toBe(true)
    expect(languageHasText({ ...d, copy: { fr: { ...emptyCopyOf(), legalRequired: true } } }, 'fr')).toBe(false)
    expect(languageHasText(draftOf({ message: 'Hello' }), 'en')).toBe(true)
  })
})

describe('the market', () => {
  it('is any text, and a country typed in full is worded as the platform names it', () => {
    expect(regionNamed('  mexico ')).toMatchObject({ code: 'MX', name: 'Mexico' })
    expect(regionNamed('Latin America')).toBeUndefined()
    expect(regionNamed('')).toBeUndefined()
  })

  it('proposes the language of a country when the campaign has none but the base language', () => {
    const d = chooseMarket(draftOf(), 'Mexico')
    expect(d).toMatchObject({ region: 'Mexico', locale: 'es-MX' })
    expect(formLocales(d)).toEqual(['en', 'es-MX'])
    expect(chooseMarket(draftOf(), 'brazil')).toMatchObject({ region: 'Brazil', locale: 'pt-BR' })
  })

  it('keeps the languages the campaign has: choosing another country does not replace them', () => {
    const d = chooseMarket(draftOf({ locale: 'es-MX' }), 'Japan')
    expect(d).toMatchObject({ region: 'Japan', locale: 'es-MX' })
    expect(chooseMarket(addLanguage(draftOf(), 'fr'), 'Japan').locale).toBe('fr')
  })

  it('replaces a language the market only proposed when the market changes again', () => {
    const d = chooseMarket(chooseMarket(draftOf(), 'Mexico'), 'France')
    expect(d).toMatchObject({ region: 'France', locale: 'fr-FR' })
    expect(formLocales(d)).toEqual(['en', 'fr-FR'])
  })

  it("keeps a proposed language that holds words and adds the new market's proposal", () => {
    const typed = withHeadline(chooseMarket(draftOf(), 'Mexico'), 'es-MX', 'Hola')
    const d = chooseMarket(typed, 'France')
    expect(formLocales(d)).toEqual(['en', 'es-MX', 'fr-FR'])
    expect(d.translations['es-MX']).toBe('Hola')
    expect(d.locale).toBe('es-MX')
  })

  it('keeps a language added by hand with no words when the market changes', () => {
    const d = chooseMarket(chooseMarket(addLanguage(draftOf(), 'de'), 'Mexico'), 'France')
    expect(formLocales(d)).toEqual(['en', 'de'])
  })

  it('leaves English only when the second market speaks English and nothing was typed', () => {
    const d = chooseMarket(chooseMarket(draftOf(), 'Mexico'), 'United States')
    expect(formLocales(d)).toEqual(['en'])
    expect(d.locale).toBe('en-US')
  })

  it('changes nothing when the same market is chosen twice', () => {
    const once = chooseMarket(draftOf(), 'Mexico')
    expect(chooseMarket(once, 'Mexico')).toEqual(once)
  })

  describe('when the box has been typed in', () => {
    const mx = chooseMarket(draftOf(), 'Mexico')

    it('replaces the proposal when a country is chosen after the box held a part of its name', () => {
      const d = chooseMarket({ ...mx, region: 'Fra' }, 'France', 'Mexico')
      expect(formLocales(d)).toEqual(['en', 'fr-FR'])
      expect(d.locale).toBe('fr-FR')
    })

    it('replaces the proposal when a country is typed in full', () => {
      expect(formLocales(chooseMarket({ ...mx, region: 'France' }, 'France', 'Mexico'))).toEqual(['en', 'fr-FR'])
    })

    it('drops the proposal of a country when free text is settled after it', () => {
      const d = chooseMarket({ ...mx, region: 'Latin America' }, 'Latin America', 'Mexico')
      expect(formLocales(d)).toEqual(['en'])
      expect(d.region).toBe('Latin America')
    })

    it('keeps a language added by hand after free text when a country is chosen', () => {
      const d0 = addLanguage(chooseMarket(draftOf(), 'Latin America'), 'es-MX')
      expect(formLocales(chooseMarket(d0, 'France'))).toEqual(['en', 'es-MX'])
    })

    it('moves from Mexico to Spain with nothing typed, and keeps the words when some were typed', () => {
      const d = chooseMarket(mx, 'Spain')
      expect(formLocales(d)).toEqual(['en', 'es-ES'])
      expect(d.locale).toBe('es-ES')
      const w = chooseMarket(withHeadline(mx, 'es-MX', 'Hola'), 'Spain')
      expect(formLocales(w)).toEqual(['en', 'es-MX', 'es-ES'])
      expect(w.translations['es-MX']).toBe('Hola')
    })

    it('treats a headline of whitespace only as no words', () => {
      expect(formLocales(chooseMarket(withHeadline(mx, 'es-MX', '   '), 'France'))).toEqual(['en', 'fr-FR'])
    })

    it('never drops an English language of the market', () => {
      const uk = regionNamed('united kingdom')!.name
      const d0 = addLanguage(chooseMarket(draftOf(), uk), 'en-GB')
      const d = chooseMarket(d0, 'France')
      expect(formLocales(d)).toContain('en-GB')
      expect(formLocales(d)).not.toContain('fr-FR')
    })

    it('drops the proposal of a campaign opened from the server with an empty copy entry', () => {
      const d0 = { ...draftOf(), region: 'Mexico', locale: 'es-MX', copy: { 'es-MX': emptyCopy() } }
      const d = chooseMarket(d0, 'France')
      expect(formLocales(d)).toEqual(['en', 'fr-FR'])
      expect(Object.keys(d.copy)).not.toContain('es-MX')
    })

    it('changes nothing when the same market is written in another case', () => {
      expect(sameMarket('mexico', 'Mexico')).toBe(true)
      expect(chooseMarket({ ...mx, region: 'mexico' }, 'Mexico', 'mexico')).toEqual(mx)
    })

    it('keeps words stored under a key of another case', () => {
      const d = chooseMarket({ ...mx, translations: { 'es-mx': 'Hola' } }, 'France', 'Mexico')
      expect(d.translations['es-mx']).toBe('Hola')
    })
  })

  it('takes a region that is not a country as it is, with no proposal', () => {
    expect(chooseMarket(draftOf(), 'Latin America')).toMatchObject({ region: 'Latin America', locale: 'en-US' })
    expect(marketLanguage({ region: 'Latin America' })).toBeUndefined()
    expect(marketLanguage({ region: 'France' })).toBe('fr-FR')
  })
})

describe('"Add language"', () => {
  it('offers every language the campaign lacks, the language of the market first', () => {
    const d = draftOf({ region: 'France', locale: 'en-US' })
    const offered = addableLanguages(d)
    expect(offered[0]).toEqual({ tag: 'fr-FR', name: 'French (France)' })
    expect(offered.map((o) => o.tag)).not.toContain('en')
    expect(offered.map((o) => o.tag)).toContain('en-GB')
    expect(addableLanguages(addLanguage(d, 'fr-FR')).map((o) => o.tag)).not.toContain('fr-FR')
  })

  it('keeps the order of the list when the market names no language', () => {
    const offered = addableLanguages(draftOf({ region: 'Latin America' }))
    expect(offered.map((o) => o.name)).toEqual([...offered.map((o) => o.name)].sort((a, b) => a.localeCompare(b, 'en')))
  })

  it('searches names, ignoring case and accents, every word of the search', () => {
    const items = [
      { name: 'Spanish (Mexico)' },
      { name: 'Spanish (Spain)' },
      { name: 'Portuguese (Brazil)' },
      { name: 'Catalan' },
      { name: 'Mexican Spanish' }
    ]
    expect(searchByName(items, 'span mex').map((i) => i.name)).toEqual(['Spanish (Mexico)', 'Mexican Spanish'])
    expect(searchByName(items, 'span (mex').map((i) => i.name)).toEqual(['Spanish (Mexico)'])
    expect(searchByName(items, 'MEX').map((i) => i.name)).toEqual(['Mexican Spanish', 'Spanish (Mexico)'])
    expect(searchByName(items, '  ')).toHaveLength(5)
    // a search that is a tag comes first: "de" is German, not every name that has the letters in it
    const tagged = [
      { name: 'Bangla (Bangladesh)', tag: 'bn-BD' },
      { name: 'German', tag: 'de' },
      { name: 'Danish', tag: 'da' }
    ]
    expect(searchByName(tagged, 'de', (i) => i.tag).map((i) => i.name)).toEqual(['German', 'Bangla (Bangladesh)'])
    expect(searchByName(items, 'xyz')).toEqual([])
    expect(searchByName([{ name: 'Sao Tome' }, { name: 'Zimbabwe' }], 'S\u00e3o').map((i) => i.name)).toEqual([
      'Sao Tome'
    ])
    expect(searchByName([{ name: 'S\u00e3o Tom\u00e9' }], 'sao tome')).toHaveLength(1)
  })

  it('accepts a typed tag that the list lacks, when it is well formed, left to right and new', () => {
    expect(typedLanguage('fr-CA', ['en'])).toBe('fr-CA')
    expect(typedLanguage(' fr-ca ', ['en'])).toBe('fr-CA')
    expect(typedLanguage('es-MX', ['en'])).toBeUndefined() // the list has it
    expect(typedLanguage('xx', ['en'])).toBe('xx') // well formed, whatever the platform calls it
    expect(typedLanguage('ar-EG', ['en'])).toBeUndefined() // right to left
    expect(typedLanguage('not a tag', ['en'])).toBeUndefined()
    expect(typedLanguage('f', ['en'])).toBeUndefined()
    expect(typedLanguage('abcd-12', ['en'])).toBeUndefined()
    expect(typedLanguage('fr-CA', ['en', 'FR-ca'])).toBeUndefined() // the campaign has it
  })
})

describe("a new campaign's first values", () => {
  const brand = (over: { name?: string; approved?: string[] } = {}): BrandView =>
    ({
      id: 'migasol',
      brand: { name: over.name ?? 'MigaSol' },
      meta: { approvedMessaging: over.approved ?? [] }
    }) as unknown as BrandView
  const input = {
    templateId: 'arch',
    formatIds: ['story'],
    templateIds: ['arch', 'orbit'],
    knownFormatIds: ['story', 'social-square'],
    takenNames: [] as string[]
  }

  it('is complete without an earlier campaign: a name, a market in English, an audience, two products, a headline, the default design and sizes', () => {
    const { draft, from } = startingDraft({ ...input, brand: brand() })
    expect(from).toBeUndefined()
    expect(draft).toMatchObject({
      name: 'MigaSol campaign',
      brandId: 'migasol',
      region: 'United States',
      locale: 'en-US',
      audience: DEFAULT_AUDIENCE,
      message: 'Something new from MigaSol',
      templateId: 'arch',
      formatIds: ['story'],
      designDirection: ''
    })
    expect(formLocales(draft)).toEqual(['en'])
    expect(draft.products.map((p) => p.name)).toEqual(['MigaSol product 1', 'MigaSol product 2'])
    expect(draft.products.every((p) => p.description.endsWith('.') && p.description.includes('MigaSol'))).toBe(true)
    expect(draft.products.map((p) => p.id)).toEqual(['migasol-product-1', 'migasol-product-2'])
    expect(draft.copy).toEqual({})
    expect(draft.designMode).toBeUndefined()
    expect(partStates(draft, true).every((p) => p.done)).toBe(true)
  })

  it('creates as it stands: the request has no blank field the server asks for', () => {
    const request = toCreateRequest({
      ...startingDraft({ ...input, brand: brand() }).draft,
      id: 'migasol-migasol-campaign'
    })
    expect(request.brief.market).toEqual({ region: 'United States', locale: 'en-US' })
    expect(request.brief.audience).not.toBe('')
    expect(request.brief.message).not.toBe('')
    expect(request.brief.products).toHaveLength(2)
    expect(request.brief.products.every((p) => p.name !== '' && p.description !== '')).toBe(true)
    expect(request.copy).toEqual({})
    expect(request.media).toEqual({})
  })

  it('uses the first approved line of the kit that fits a headline, else a sentence of the brand', () => {
    expect(
      startingDraft({ ...input, brand: brand({ approved: ['', 'Golden mornings, every day'] }) }).draft.message
    ).toBe('Golden mornings, every day')
    expect(
      startingDraft({ ...input, brand: brand({ approved: ['x'.repeat(COPY_LIMITS.headline + 1), 'Short line'] }) })
        .draft.message
    ).toBe('Short line')
    expect(
      startingDraft({ ...input, brand: brand({ approved: ['x'.repeat(COPY_LIMITS.headline + 1)] }) }).draft.message
    ).toBe('Something new from MigaSol')
  })

  it('gives a fresh name, numbered when the name is taken', () => {
    expect(startingDraft({ ...input, brand: brand(), takenNames: ['MigaSol campaign'] }).draft.name).toBe(
      'MigaSol campaign 2'
    )
    expect(
      startingDraft({ ...input, brand: brand(), takenNames: ['migasol campaign ', 'MigaSol campaign 2'] }).draft.name
    ).toBe('MigaSol campaign 3')
  })

  it('starts from the earlier campaign of the brand: market, languages, audience, products with their pictures, copy, sizes', () => {
    const earlier = campaign({
      name: 'Golden Mornings',
      objective: 'Launch it',
      copy: {
        en: { eyebrow: 'New', subheadline: 'Sub', cta: 'Shop', legal: 'Fiction', badge: ['New'], legalRequired: true }
      },
      media: { pancake: { heroAssetId: 'ast_a', referenceAssetId: 'ast_r' }, syrup: { heroAssetId: 'ast_b' } },
      templateId: 'orbit',
      formatIds: ['story', 'gone', 'social-square'],
      designMode: 'standard',
      designDirection: 'Big headline'
    })
    const { draft, from } = startingDraft({ ...input, brand: brand(), earlier, takenNames: ['Golden Mornings'] })
    expect(from).toBe('Golden Mornings')
    expect(draft).toMatchObject({
      region: 'Mexico',
      locale: 'es-MX',
      audience: 'Adults',
      message: 'Make mornings golden',
      translations: { 'es-MX': 'Dale un toque dorado' },
      templateId: 'orbit',
      formatIds: ['story', 'social-square'],
      designDirection: 'Big headline',
      objective: ''
    })
    expect(draft.name).toBe('MigaSol campaign')
    expect(draft.products.map((p) => [p.id, p.name, p.description, p.idLocked])).toEqual([
      ['pancake-mix', 'Pancake Mix', 'A carton', false],
      ['syrup', 'Syrup', 'A bottle', false]
    ])
    expect(draft.media).toEqual({
      'pancake-mix': { heroAssetId: 'ast_a', referenceAssetId: 'ast_r' },
      syrup: { heroAssetId: 'ast_b' }
    })
    expect(draft.copy.en).toEqual({
      eyebrow: 'New',
      subheadline: 'Sub',
      cta: 'Shop',
      legal: 'Fiction',
      badge: ['New'],
      legalRequired: true
    })
    expect(draft.designMode).toBeUndefined()
    // the pictures reach the request, under the products' identifiers
    expect(toCreateRequest({ ...draft, id: 'x' }).media).toEqual(draft.media)
    // and nothing is shared with the earlier campaign
    draft.copy.en!.badge.push('x')
    expect(earlier.copy.en!.badge).toEqual(['New'])
  })

  it("fills what the earlier campaign lacks, and a design or size that is gone, from the studio's own", () => {
    const earlier = campaign({
      brief: { ...campaign().brief, audience: ' ', message: '', products: [{ id: 'a', name: 'A', description: '' }] },
      templateId: 'removed',
      formatIds: ['gone'],
      media: { a: { heroAssetId: 'ast_a' } }
    })
    const { draft } = startingDraft({ ...input, brand: brand(), earlier })
    expect(draft).toMatchObject({
      audience: DEFAULT_AUDIENCE,
      message: 'Something new from MigaSol',
      templateId: 'arch',
      formatIds: ['story']
    })
    expect(draft.products.map((p) => p.name)).toEqual(['MigaSol product 1', 'MigaSol product 2'])
    expect(draft.media).toEqual({})
  })

  it('starts with the kit of the most recently changed campaign, else the first kit', () => {
    expect(startingBrandId(['a', 'b', 'c'], ['c', 'a'])).toBe('c')
    expect(startingBrandId(['a', 'b'], ['gone', 'b'])).toBe('b')
    expect(startingBrandId(['a', 'b'], [])).toBe('a')
    expect(startingBrandId([], ['a'])).toBe('')
  })
})

describe('a new campaign when its brand kit changes', () => {
  const brand = (id: string, name: string): BrandView =>
    ({ id, brand: { name }, meta: { approvedMessaging: [] } }) as unknown as BrandView
  const input = {
    templateId: 'arch',
    formatIds: ['story'],
    templateIds: ['arch'],
    knownFormatIds: ['story'],
    takenNames: [] as string[]
  }
  const a = startingDraft({ ...input, brand: brand('a', 'Alpha') }).draft
  const b = startingDraft({ ...input, brand: brand('b', 'Beta') }).draft

  it("takes the new kit's values for everything the person left alone", () => {
    const out = rebase({ ...a, brandId: 'b' }, a, b)
    expect(out).toMatchObject({ brandId: 'b', name: 'Beta campaign', message: 'Something new from Beta' })
    expect(out.products.map((p) => p.name)).toEqual(['Beta product 1', 'Beta product 2'])
  })

  it('keeps what the person changed, and takes the rest', () => {
    const typed = { ...a, brandId: 'b', name: 'Spring launch', audience: 'Gardeners', region: 'Peru', locale: 'es-PE' }
    const out = rebase(typed, a, b)
    expect(out).toMatchObject({
      name: 'Spring launch',
      audience: 'Gardeners',
      region: 'Peru',
      locale: 'es-PE',
      message: 'Something new from Beta'
    })
    expect(out.products.map((p) => p.name)).toEqual(['Beta product 1', 'Beta product 2'])
  })

  it('keeps products the person changed but not their pictures, which belong to the old kit', () => {
    const typed = {
      ...a,
      brandId: 'b',
      products: a.products.map((p, n) => (n === 0 ? { ...p, name: 'Oat milk' } : p)),
      media: { 'oat-milk': { heroAssetId: 'ast_1' } }
    }
    const out = rebase(typed, a, b)
    expect(out.products.map((p) => p.name)).toEqual(['Oat milk', 'Alpha product 2'])
    expect(out.media).toEqual({})
  })

  it('takes a picture the person chose as a change to the products too', () => {
    const typed = { ...a, brandId: 'b', media: { 'alpha-product-1': { heroAssetId: 'ast_1' } } }
    const out = rebase(typed, a, b)
    expect(out.products.map((p) => p.name)).toEqual(['Alpha product 1', 'Alpha product 2'])
    expect(out.media).toEqual({})
  })

  it('keeps a language the person added', () => {
    const typed = addLanguage({ ...a, brandId: 'b' }, 'fr')
    const out = rebase(typed, a, b)
    expect(formLocales(out)).toEqual(['en', 'fr'])
    expect(out.message).toBe('Something new from Alpha')
  })
})

describe('a product added to the brief', () => {
  it('starts with a name and a sentence, and no picture', () => {
    const p = newProduct([], 'MigaSol')
    expect(p).toMatchObject({ name: 'New product', description: 'A new product from MigaSol.', idLocked: false })
    expect(newProduct([], undefined).description).toBe('A new product.')
    expect(newProduct([], '  ').description).toBe('A new product.')
  })

  it('numbers the name when the brief already has one', () => {
    const first = newProduct([], 'MigaSol')
    const second = newProduct([first], 'MigaSol')
    expect(second.name).toBe('New product 2')
    expect(newProduct([first, second], 'MigaSol').name).toBe('New product 3')
    expect(newProduct([{ ...first, name: ' new PRODUCT ' }], 'MigaSol').name).toBe('New product 2')
  })

  it('gets its own identifier from its name, with no picture', () => {
    const d = draftOf()
    const out = applyProducts(applyProducts(d, [newProduct([], 'X')]), [
      newProduct([], 'X'),
      newProduct([newProduct([], 'X')], 'X')
    ])
    expect(out.products.map((p) => p.id)).toEqual(['new-product', 'new-product-2'])
    expect(out.media).toEqual({})
  })
})

describe('product identifiers', () => {
  it('follow the name until they are fixed, and stay unique', () => {
    const list = [
      productDraft({ id: 'old', name: 'Old', description: '' }, true),
      productDraft({ id: '', name: 'Maple Syrup', description: '' }, false),
      productDraft({ id: '', name: 'Maple Syrup', description: '' }, false),
      productDraft({ id: '', name: '', description: '' }, false)
    ]
    expect(syncProductIds(list).map((p) => p.id)).toEqual(['old', 'maple-syrup', 'maple-syrup-2', 'product'])
  })

  it('never renames a locked product, even to avoid a clash', () => {
    const list = [
      productDraft({ id: 'maple-syrup', name: 'Renamed', description: '' }, true),
      productDraft({ id: '', name: 'Maple Syrup', description: '' }, false)
    ]
    expect(syncProductIds(list).map((p) => p.id)).toEqual(['maple-syrup', 'maple-syrup-2'])
  })
})

describe('what an autosave sends', () => {
  it('sends a product as soon as it has a name', () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    d.products = [...d.products, productDraft({ id: 'ma', name: 'Ma', description: '' }, false)]
    const out = toCampaign(c, savable(d))
    expect(out.brief.products.map((p) => p.id)).toEqual(['pancake', 'syrup', 'ma'])
    expect(d.products).toHaveLength(3)
  })

  it('leaves out a product with no name yet, and says so', () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    d.products = [...d.products, productDraft({ id: '', name: '  ', description: 'A drink' }, false)]
    expect(canSave(d.products[2]!)).toBe(false)
    expect(toCampaign(c, savable(d)).brief.products.map((p) => p.id)).toEqual(['pancake', 'syrup'])
    expect(unsavedProducts(d)).toHaveLength(1)
    expect(unsavedProducts(draftFromCampaign(c))).toHaveLength(0)
  })

  it('keeps sending a saved product whose name was cleared: the server reports the missing name', () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    d.products = d.products.map((p) => (p.id === 'syrup' ? { ...p, name: '' } : p))
    expect(canSave(d.products[1]!)).toBe(true)
    expect(savable(d).products).toHaveLength(2)
  })

  it('fixes the identifier of a named product when it is first saved, and leaves the rest as they are', () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    d.products = applyProducts(d, [
      ...d.products,
      productDraft({ id: '', name: 'Maple Syrup', description: '' }, false),
      productDraft({ id: '', name: '', description: '' }, false)
    ]).products
    const locked = lockForSave(d)
    expect(locked.products.map((p) => [p.id, p.idLocked])).toEqual([
      ['pancake', true],
      ['syrup', true],
      ['maple-syrup', true],
      ['product', false]
    ])
    // renaming it afterwards no longer moves the identifier
    const renamed = applyProducts(
      locked,
      locked.products.map((p) => (p.id === 'maple-syrup' ? { ...p, name: 'Maple Syrup Gold' } : p))
    )
    expect(renamed.products[2]!.id).toBe('maple-syrup')
    expect(lockForSave(locked)).toBe(locked)
  })

  it('says "Not saved yet" while a product cannot be saved, and never "saved" over it', () => {
    expect(saveWords('saved', 0)).toBe('All changes saved')
    expect(saveWords('saved', 1)).toBe('Not saved yet')
    expect(saveWords('dirty', 0)).toBe('Changes not saved yet')
    expect(saveWords('dirty', 2)).toBe('Not saved yet')
    expect(saveWords('saving', 1)).toBe('Saving')
    expect(saveWords('failed', 0)).toBe('Not saved')
    expect(saveWords('conflict', 1)).toBe('Not saved')
  })
})

describe('the identifier of a product that still has its starting name', () => {
  const withNewProduct = () => {
    const d = draftFromCampaign(campaign())
    return { ...d, products: applyProducts(d, [...d.products, newProduct(d.products, undefined)]).products }
  }

  it('keeps a "New product" with no picture unlocked, so its identifier can still follow the name', () => {
    const locked = lockForSave(withNewProduct())
    expect(locked.products.map((p) => [p.id, p.idLocked])).toEqual([
      ['pancake', true],
      ['syrup', true],
      ['new-product', false]
    ])
  })

  it('locks it as "cold-brew" once it is renamed', () => {
    const d = withNewProduct()
    const renamed = applyProducts(
      d,
      d.products.map((p) => (p.id === 'new-product' ? { ...p, name: 'Cold Brew' } : p))
    )
    const locked = lockForSave({ ...d, products: renamed.products })
    expect(locked.products.map((p) => [p.id, p.idLocked])).toEqual([
      ['pancake', true],
      ['syrup', true],
      ['cold-brew', true]
    ])
  })

  it('locks a "New product" that already has a picture', () => {
    const d = withNewProduct()
    const locked = lockForSave({ ...d, media: { ...d.media, 'new-product': { heroAssetId: 'ast_aaaaaaaaaaaa' } } })
    expect(locked.products.map((p) => [p.id, p.idLocked])).toEqual([
      ['pancake', true],
      ['syrup', true],
      ['new-product', true]
    ])
  })
})

describe('editing the product list', () => {
  it("moves a product's chosen images with its identifier when the name changes", () => {
    const d = emptyDraft('migasol', 'arch', [])
    d.products = [productDraft({ id: 'maple-syrup', name: 'Maple syrup', description: 'd' }, false)]
    d.media = { 'maple-syrup': { heroAssetId: 'ast_1' } }
    const renamed = applyProducts(d, [{ ...d.products[0]!, name: 'Maple Syrup Gold' }])
    expect(renamed.products[0]!.id).toBe('maple-syrup-gold')
    expect(renamed.media).toEqual({ 'maple-syrup-gold': { heroAssetId: 'ast_1' } })
  })

  it("keeps a saved product's identifier and images when its name changes", () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    const renamed = applyProducts(
      d,
      d.products.map((p) => (p.id === 'syrup' ? { ...p, name: 'Syrup deluxe' } : p))
    )
    expect(renamed.products.map((p) => p.id)).toEqual(['pancake', 'syrup'])
    expect(renamed.media).toEqual(d.media)
  })

  it('drops the images of a removed product', () => {
    const c = campaign()
    const d = draftFromCampaign(c)
    expect(
      applyProducts(
        d,
        d.products.filter((p) => p.id !== 'pancake')
      ).media
    ).toEqual({ syrup: { heroAssetId: 'ast_b' } })
  })
})

describe('the legal pre-check', () => {
  it('finds whole words only, ignoring case and accents of the list', () => {
    expect(findProhibited('Guaranteed to be FREE of fuss', ['guaranteed', 'free', 'cure'])).toEqual([
      'guaranteed',
      'free'
    ])
    expect(findProhibited('Carefree mornings, secure breakfast', ['free', 'cure'])).toEqual([])
    expect(findProhibited('Sabor gratis, \u00a1garantizado!', ['garantizado', 'gratis'])).toEqual([
      'garantizado',
      'gratis'
    ])
    expect(findProhibited('anything', ['', '  '])).toEqual([])
  })

  it('treats a word with a regular expression character literally', () => {
    expect(findProhibited('Only $5 (today)', ['(today)'])).toEqual(['(today)'])
    expect(findProhibited('abc', ['a.c'])).toEqual([])
  })

  it("reads the general list and the locale's own", () => {
    const brand = { prohibitedWords: ['free'], prohibitedWordsByLocale: { 'es-MX': ['gratis'] } }
    expect(wordsForLocale(brand, 'es-MX')).toEqual(['free', 'gratis'])
    expect(wordsForLocale(brand, 'en')).toEqual(['free'])
  })
})

describe("a new brief's progress", () => {
  it('counts a part done when its fields are filled', () => {
    const d = emptyDraft('migasol', 'arch', [])
    expect(partStates(d, false).map((p) => p.done)).toEqual([false, true, false, false, false])
    expect(firstOpenPart(partStates(d, false))).toBe('campaign')
    d.name = 'Golden'
    d.audience = 'Adults'
    d.region = 'United States'
    d.message = 'Make mornings golden'
    d.products = [
      productDraft({ id: 'a', name: 'A', description: 'd' }, false),
      productDraft({ id: 'b', name: 'B', description: 'd' }, false)
    ]
    expect(partStates(d, true).every((p) => p.done)).toBe(true)
    expect(firstOpenPart(partStates(d, true))).toBeUndefined()
    d.products[1]!.description = ''
    expect(firstOpenPart(partStates(d, true))).toBe('products')
  })

  it('publishes the advisory limits the counts use', () => {
    expect(COPY_LIMITS.headline).toBe(40)
  })
})
describe('words to avoid in the copy', () => {
  const brand = { prohibitedWords: ['guaranteed', 'free'], prohibitedWordsByLocale: { 'es-MX': ['garantizado'] } }
  const base = () => {
    const d = emptyDraft('b', 't', [])
    d.message = 'Calm tonight'
    return d
  }

  it('words the line the same way for one word or several', () => {
    expect(avoidWordsLine(['guaranteed', 'free'])).toBe('Words to avoid: guaranteed, free')
    expect(avoidWordsLine(['free'])).toBe('Words to avoid: free')
  })

  it('reads every text of the copy of a language', () => {
    const d = base()
    d.copy.en = { eyebrow: 'E', subheadline: 'S', cta: 'C', legal: 'L', badge: ['B1', 'B2'], legalRequired: false }
    expect(copyTexts(d, 'en')).toEqual(['Calm tonight', 'S', 'E', 'C', 'B1\nB2', 'L'])
    expect(copyTexts(d, 'es-MX')).toEqual(['', '', '', '', '', ''])
  })

  it('finds each avoided word once, over every language of the brief', () => {
    const d = base()
    d.locale = 'es-MX'
    d.message = 'Guaranteed calm, free tonight'
    d.translations['es-MX'] = 'Calma garantizada y garantizado'
    d.copy.en = { eyebrow: '', subheadline: 'Free for all', cta: '', legal: '', badge: [], legalRequired: false }
    expect(avoidedWords(d, brand)).toEqual(['guaranteed', 'free', 'garantizado'])
  })

  it('finds nothing in a clean brief, or without a brand kit to read the words from', () => {
    expect(avoidedWords(base(), brand)).toEqual([])
    const d = base()
    d.message = 'Guaranteed calm'
    expect(avoidedWords(d, undefined)).toEqual([])
    expect(avoidedWords(d, { prohibitedWords: [], prohibitedWordsByLocale: {} })).toEqual([])
  })
})

describe('what a saved brief took away', () => {
  it('says how many approvals the studio no longer counts', () => {
    expect(approvalsResetWords(15, 0)).toBe('15 approvals reset')
    expect(approvalsResetWords(15, 14)).toBe('1 approval reset')
  })
  it('says nothing when none went, or when more count than before', () => {
    expect(approvalsResetWords(0, 0)).toBeUndefined()
    expect(approvalsResetWords(15, 15)).toBeUndefined()
    expect(approvalsResetWords(3, 5)).toBeUndefined()
  })
})
