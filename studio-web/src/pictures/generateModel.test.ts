import { describe, expect, it } from 'vitest'
import type { Asset, JobEvent, ProviderInfo } from '../api/types'
import {
  cannotMake,
  STAND_IN_CANNOT_MAKE_PRODUCT,
  cancelSentence,
  candidateLine,
  countRule,
  defaultProvider,
  addedWords,
  documentCount,
  earlierPicture,
  fixedPart,
  formatMs,
  generationRequest,
  generatedLayerName,
  jobDuration,
  jobHasPurpose,
  jobOutcome,
  jobStatusLabel,
  JOB_KIND_LABELS,
  jobTitle,
  matchesPurpose,
  pictureJobTitle,
  offersCurrentPicture,
  orderCandidates,
  producedTitle,
  purposeForLayer,
  generateButtonLabel,
  generateSheetTitle,
  hereWords,
  offersEveryFormat,
  everyFormatRequest,
  roleOfPurpose,
  takesReference,
  PURPOSE_NOUNS,
  produceResult,
  providerCalls,
  providerName,
  resultAssetIds,
  shapeForBox,
  startShape,
  savedCandidateIds,
  unavailableProviders,
  providerChoices,
  usableProviders
} from './generateModel'

const gemini: ProviderInfo = {
  id: 'gemini',
  available: true,
  usesReference: true,
  model: 'gemini-nano-banana-2.1',
  isPlaceholder: false,
  note: ''
}
const openai: ProviderInfo = {
  id: 'openai',
  available: false,
  usesReference: false,
  model: 'gpt-image-2.5-sunburst',
  isPlaceholder: false,
  note: 'Not available: set OPENAI_API_KEY in the .env file and restart the studio.'
}
const placeholder: ProviderInfo = {
  id: 'placeholder',
  available: true,
  usesReference: false,
  isPlaceholder: true,
  note: 'Draws a flat stand-in picture.'
}

let seq = 0
const ev = (type: string, message: string, data?: JobEvent['data']): JobEvent => ({
  seq: ++seq,
  at: '2026-12-05T06:00:00.000Z',
  type,
  message,
  data
})

function asset(over: Partial<Asset> & { id: string }): Asset {
  return {
    name: over.id,
    kind: 'hero',
    brandId: 'larkwell',
    tags: [],
    description: '',
    status: 'candidate',
    file: { name: 'a.png', mediaType: 'image/png', width: 1080, height: 1080, bytes: 10, sha256: 'x', hasAlpha: false },
    provenance: { origin: 'generated', derivedFrom: [], placeholder: false, createdAt: '2026-12-05T06:00:00.000Z' },
    createdAt: '2026-12-05T06:00:00.000Z',
    updatedAt: '2026-12-05T06:00:00.000Z',
    ...over
  }
}

describe('shape', () => {
  it('picks the shape closest to the box, the square on a tie', () => {
    expect(shapeForBox(1080, 1080)).toBe('1:1')
    expect(shapeForBox(1080, 1920)).toBe('9:16')
    expect(shapeForBox(1920, 1080)).toBe('16:9')
    expect(shapeForBox(300, 250)).toBe('1:1')
    expect(shapeForBox(728, 90)).toBe('16:9')
    expect(shapeForBox(160, 600)).toBe('9:16')
    expect(shapeForBox(0, 10)).toBe('1:1')
  })
})

describe('providers', () => {
  it('offers only the ones that are available, and says why the others are not', () => {
    const all = [gemini, openai, placeholder]
    expect(usableProviders(all).map((p) => p.id)).toEqual(['gemini', 'placeholder'])
    expect(unavailableProviders(all).map((p) => p.id)).toEqual(['openai'])
  })

  it('starts on a real provider when there is one, else on the placeholder, else on nothing', () => {
    expect(defaultProvider([placeholder, gemini])?.id).toBe('gemini')
    expect(defaultProvider([openai, placeholder])?.id).toBe('placeholder')
    expect(defaultProvider([openai])).toBeUndefined()
  })

  it('names providers', () => {
    expect(providerName('openai')).toBe('OpenAI')
    expect(providerName(gemini)).toBe('Gemini')
    expect(providerName(placeholder)).toBe('Placeholder')
  })

  it('lists the providers for the "Made with" menu: the ones that work first, then the ones that are not set up', () => {
    expect(providerChoices([gemini, openai, placeholder]).map((p) => p.id)).toEqual(['gemini', 'placeholder', 'openai'])
    expect(providerChoices([openai])).toEqual([openai])
    expect(providerChoices([])).toEqual([])
  })
})

describe('what a provider cannot make', () => {
  it("says the stand-in generator cannot make the product alone, in the studio's own sentence", () => {
    expect(cannotMake(placeholder, 'product')).toBe(
      'The placeholder draws a pattern, not a product, so it cannot make the product alone. Choose an image provider.'
    )
    expect(cannotMake(placeholder, 'product')).toBe(STAND_IN_CANNOT_MAKE_PRODUCT)
  })
  it('says nothing for the stand-in generator on the other purposes, nor for a real provider on any', () => {
    expect(cannotMake(placeholder, 'background')).toBeUndefined()
    expect(cannotMake(placeholder, 'hero')).toBeUndefined()
    expect(cannotMake(gemini, 'product')).toBeUndefined()
    expect(cannotMake(undefined, 'product')).toBeUndefined()
  })
  it("follows what the studio reports, not the provider's name", () => {
    expect(cannotMake({ ...gemini, isPlaceholder: true }, 'product')).toBe(STAND_IN_CANNOT_MAKE_PRODUCT)
    expect(cannotMake({ ...placeholder, isPlaceholder: false }, 'product')).toBeUndefined()
  })
})

describe('count', () => {
  it('holds a count between 1 and 4', () => {
    expect(countRule(gemini, 3)).toEqual({ count: 3, fixed: false })
    expect(countRule(gemini, 9).count).toBe(4)
    expect(countRule(gemini, 0).count).toBe(1)
    expect(countRule(gemini, Number.NaN).count).toBe(1)
  })

  it('makes one picture with the placeholder, and says why', () => {
    const rule = countRule(placeholder, 4)
    expect(rule.count).toBe(1)
    expect(rule.fixed).toBe(true)
    expect(rule.reason).toBe('The placeholder always makes one picture.')
  })
})

describe('prompt', () => {
  const suggestion = {
    creativePrompt: 'A can on a table.',
    fullPrompt: 'A can on a table. The product is small in the frame. No text anywhere.'
  }

  it('finds the part that is always added', () => {
    expect(fixedPart(suggestion)).toBe('The product is small in the frame. No text anywhere.')
    expect(fixedPart({ creativePrompt: 'x', fullPrompt: 'x' })).toBeUndefined()
    expect(fixedPart({ creativePrompt: 'one', fullPrompt: 'another thing' })).toBeUndefined()
  })

  const base = {
    productId: 'p',
    shape: '1:1' as const,
    count: 3,
    provider: gemini,
    edited: null,
    suggestion,
    referenceAssetId: undefined
  }

  it('leaves the creative prompt out while it is the suggestion', () => {
    expect(generationRequest(base)).toEqual({ productId: 'p', shape: '1:1', count: 3, provider: 'gemini' })
    expect(generationRequest({ ...base, edited: '  A can on a table.  ' }).creativePrompt).toBeUndefined()
  })

  it('sends what the person wrote', () => {
    expect(generationRequest({ ...base, edited: 'A can in the sun.' }).creativePrompt).toBe('A can in the sun.')
    expect(generationRequest({ ...base, edited: '   ' }).creativePrompt).toBeUndefined()
  })

  it('sends a reference photo only to a provider that takes one', () => {
    expect(generationRequest({ ...base, referenceAssetId: 'ast_ref' }).referenceAssetId).toBe('ast_ref')
    expect(
      generationRequest({ ...base, provider: openai, referenceAssetId: 'ast_ref' }).referenceAssetId
    ).toBeUndefined()
    expect(
      generationRequest({ ...base, provider: placeholder, referenceAssetId: 'ast_ref' }).referenceAssetId
    ).toBeUndefined()
  })

  it('asks the placeholder for one picture', () => {
    expect(generationRequest({ ...base, provider: placeholder, count: 4 }).count).toBe(1)
  })
})

describe('the request for a backdrop', () => {
  const base = {
    productId: 'p',
    shape: '16:9' as const,
    count: 2,
    provider: gemini,
    edited: null,
    suggestion: undefined,
    referenceAssetId: undefined
  }

  it('leaves "purpose" out of a hero picture, so its body is exactly what it always was', () => {
    expect(generationRequest(base)).toEqual({ productId: 'p', shape: '16:9', count: 2, provider: 'gemini' })
    expect(generationRequest({ ...base, purpose: 'hero' })).toEqual({
      productId: 'p',
      shape: '16:9',
      count: 2,
      provider: 'gemini'
    })
    expect(Object.keys(generationRequest({ ...base, purpose: 'hero', referenceAssetId: 'ast_ref' }))).toEqual([
      'productId',
      'shape',
      'count',
      'provider',
      'referenceAssetId'
    ])
  })

  it('says "purpose" for a backdrop, and sends it no reference photo even from a provider that takes one', () => {
    expect(generationRequest({ ...base, purpose: 'background' })).toEqual({
      productId: 'p',
      shape: '16:9',
      count: 2,
      provider: 'gemini',
      purpose: 'background'
    })
    expect(
      generationRequest({ ...base, purpose: 'background', referenceAssetId: 'ast_ref' }).referenceAssetId
    ).toBeUndefined()
  })

  it('still sends what the person wrote for a backdrop', () => {
    expect(generationRequest({ ...base, purpose: 'background', edited: 'Soft teal wash.' }).creativePrompt).toBe(
      'Soft teal wash.'
    )
  })
})

describe('the request for the product alone', () => {
  const base = {
    productId: 'p',
    shape: '1:1' as const,
    count: 2,
    provider: gemini,
    edited: null,
    suggestion: undefined,
    referenceAssetId: undefined
  }

  it('says "purpose" product, and sends the reference photo to a provider that takes one', () => {
    expect(generationRequest({ ...base, purpose: 'product' })).toEqual({
      productId: 'p',
      shape: '1:1',
      count: 2,
      provider: 'gemini',
      purpose: 'product'
    })
    expect(generationRequest({ ...base, purpose: 'product', referenceAssetId: 'ast_ref' })).toEqual({
      productId: 'p',
      shape: '1:1',
      count: 2,
      provider: 'gemini',
      purpose: 'product',
      referenceAssetId: 'ast_ref'
    })
  })

  it('sends no reference photo to a provider that takes none, and still sends what the person wrote', () => {
    expect(
      generationRequest({ ...base, purpose: 'product', provider: openai, referenceAssetId: 'ast_ref' }).referenceAssetId
    ).toBeUndefined()
    expect(
      generationRequest({ ...base, purpose: 'product', provider: placeholder, referenceAssetId: 'ast_ref' })
    ).toMatchObject({ purpose: 'product', count: 1 })
    expect(generationRequest({ ...base, purpose: 'product', edited: 'A can, front on.' }).creativePrompt).toBe(
      'A can, front on.'
    )
  })

  it('sends a backdrop no reference photo, whatever the provider takes, while the studio refuses a reference with a backdrop (third cut taken)', () => {
    expect(generationRequest({ ...base, purpose: 'background', referenceAssetId: 'ast_ref' })).toEqual({
      productId: 'p',
      shape: '1:1',
      count: 2,
      provider: 'gemini',
      purpose: 'background'
    })
    expect([takesReference('hero'), takesReference('product'), takesReference('background')]).toEqual([
      true,
      true,
      false
    ])
  })
})

describe('the earlier picture offered after a picture is used for every format', () => {
  it('offers the hero photograph only for the hero, and the picture already in the role for a product or a backdrop', () => {
    expect(earlierPicture('product', 'ast_photo', undefined)).toBeUndefined()
    expect(earlierPicture('background', 'ast_photo', undefined)).toBeUndefined()
    expect(earlierPicture('hero', 'ast_photo', 'x')).toBe('ast_photo')
    expect(earlierPicture('product', 'ast_photo', 'ast_cut')).toBe('ast_cut')
  })
})

describe('the words and reach of the sheet that follows the link of a layer', () => {
  it('words the button by the link: a backdrop, the product, or a picture', () => {
    expect(generateButtonLabel('backdrop')).toBe('Generate a backdrop')
    expect(generateButtonLabel('product')).toBe('Generate the product')
    expect(generateButtonLabel('hero')).toBe('Generate a picture')
    expect(generateButtonLabel(undefined)).toBe('Generate a picture')
    expect(generateButtonLabel('logo')).toBe('Generate a picture')
  })

  it('titles the sheet by what it makes', () => {
    expect(generateSheetTitle('background', 'Maple syrup')).toBe('Backdrops for Maple syrup')
    expect(generateSheetTitle('product', 'Maple syrup')).toBe('Maple syrup on its own')
    expect(generateSheetTitle('hero', 'Maple syrup')).toBe('Pictures for Maple syrup')
  })

  it('says what was used in this creative only', () => {
    expect([hereWords('background'), hereWords('product'), hereWords('hero')]).toEqual([
      'The backdrop is used in this creative only.',
      'The product is used in this creative only.',
      'The picture is used in this creative only.'
    ])
  })

  it('offers every format only when the picture is for the place the layer follows in the campaign', () => {
    expect(offersEveryFormat('hero', 'hero')).toBe(true)
    expect(offersEveryFormat('product', 'product')).toBe(true)
    expect(offersEveryFormat('backdrop', 'background')).toBe(true)
    expect(offersEveryFormat('hero', 'product')).toBe(false)
    expect(offersEveryFormat('backdrop', 'hero')).toBe(false)
    expect(offersEveryFormat(undefined, 'hero')).toBe(false)
    expect(offersEveryFormat(undefined, 'product')).toBe(false)
    expect(offersEveryFormat('logo', 'background')).toBe(false)
  })
})

describe('what "Use for every format" asks the studio', () => {
  it('asks for the hero exactly as it always did', () => {
    expect(everyFormatRequest('hero', 'golden', 'syrup')).toEqual({ campaignId: 'golden', useAsHeroFor: 'syrup' })
    expect(Object.keys(everyFormatRequest('hero', 'golden', 'syrup'))).toEqual(['campaignId', 'useAsHeroFor'])
  })

  it('says what the picture becomes and for which product, for the product and the backdrop, and never uses both forms', () => {
    expect(everyFormatRequest('product', 'golden', 'syrup')).toEqual({
      campaignId: 'golden',
      useAs: 'product',
      forProduct: 'syrup'
    })
    expect(everyFormatRequest('backdrop', 'golden', 'syrup')).toEqual({
      campaignId: 'golden',
      useAs: 'backdrop',
      forProduct: 'syrup'
    })
    for (const role of ['product', 'backdrop'] as const)
      expect(everyFormatRequest(role, 'golden', 'syrup')).not.toHaveProperty('useAsHeroFor')
  })

  it('takes the role from the purpose of the sheet', () => {
    expect(['hero', 'background', 'product'].map((p) => roleOfPurpose(p as 'hero' | 'background' | 'product'))).toEqual(
      ['hero', 'backdrop', 'product']
    )
  })
})

describe('what a layer makes, from its link and then its picture', () => {
  it('makes a backdrop for the Backdrop, the product alone for the Product and a picture for the Hero, whatever picture each shows', () => {
    for (const kind of ['background', 'cutout', 'hero', 'lifestyle'] as const) {
      expect(purposeForLayer({ link: 'backdrop' }, { kind })).toBe('background')
      expect(purposeForLayer({ link: 'product' }, { kind })).toBe('product')
      expect(purposeForLayer({ link: 'hero' }, { kind })).toBe('hero')
    }
    expect(purposeForLayer({ link: 'backdrop' }, undefined)).toBe('background')
    expect(purposeForLayer({ link: 'product' }, undefined)).toBe('product')
    expect(purposeForLayer({ link: 'hero' }, undefined)).toBe('hero')
  })

  it('reads any other layer from the kind of its picture: a backdrop for a background, the product for a cut-out, a picture for the rest', () => {
    expect(purposeForLayer({}, { kind: 'background' })).toBe('background')
    expect(purposeForLayer({}, { kind: 'cutout' })).toBe('product')
    expect(purposeForLayer({ link: 'logo' }, { kind: 'cutout' })).toBe('product')
    expect(purposeForLayer({}, { kind: 'lifestyle' })).toBe('hero')
    expect(purposeForLayer({}, { kind: 'packshot' })).toBe('hero')
    expect(purposeForLayer({}, undefined)).toBe('hero')
  })
})

describe('what a generated picture is for', () => {
  it('words the toast and names the layer for a picture and for a backdrop', () => {
    expect(addedWords('hero')).toBe('Picture added.')
    expect(addedWords('background')).toBe('Backdrop added.')
    expect(generatedLayerName('hero')).toBe('Generated picture')
    expect(generatedLayerName('background')).toBe('Generated backdrop')
    expect(addedWords('product')).toBe('Product added.')
    expect(generatedLayerName('product')).toBe('Generated product')
    expect(PURPOSE_NOUNS.product).toEqual({ one: 'product picture', many: 'product pictures' })
  })

  it('lists backdrops with backdrops and every other kind with pictures', () => {
    expect(matchesPurpose({ kind: 'background' }, 'background')).toBe(true)
    expect(matchesPurpose({ kind: 'background' }, 'hero')).toBe(false)
    expect(matchesPurpose({ kind: 'hero' }, 'hero')).toBe(true)
    expect(matchesPurpose({ kind: 'hero' }, 'background')).toBe(false)
    expect(matchesPurpose({ kind: 'lifestyle' }, 'hero')).toBe(true)
  })

  it('lists cut-outs with product pictures and with nothing else', () => {
    expect(matchesPurpose({ kind: 'cutout' }, 'product')).toBe(true)
    expect(matchesPurpose({ kind: 'cutout' }, 'hero')).toBe(false)
    expect(matchesPurpose({ kind: 'cutout' }, 'background')).toBe(false)
    expect(matchesPurpose({ kind: 'hero' }, 'product')).toBe(false)
    expect(matchesPurpose({ kind: 'background' }, 'product')).toBe(false)
  })

  it('reads a job without a purpose as a hero picture', () => {
    expect(jobHasPurpose({ productId: 'p' }, 'hero')).toBe(true)
    expect(jobHasPurpose({ productId: 'p' }, 'background')).toBe(false)
    expect(jobHasPurpose({ productId: 'p', purpose: 'background' }, 'background')).toBe(true)
    expect(jobHasPurpose({ productId: 'p', purpose: 'background' }, 'hero')).toBe(false)
    expect(jobHasPurpose(undefined, 'hero')).toBe(true)
    expect(jobHasPurpose({ productId: 'p', purpose: 'product' }, 'product')).toBe(true)
    expect(jobHasPurpose({ productId: 'p', purpose: 'product' }, 'hero')).toBe(false)
    expect(jobHasPurpose({ productId: 'p', purpose: 'product' }, 'background')).toBe(false)
    expect(jobHasPurpose({ productId: 'p' }, 'product')).toBe(false)
  })

  it('offers the current picture only for a picture, only to a provider that takes a reference, and only when there is one', () => {
    expect(offersCurrentPicture(gemini, 'hero', 'ast_now')).toBe(true)
    expect(offersCurrentPicture(gemini, 'background', 'ast_now')).toBe(false)
    expect(offersCurrentPicture(gemini, 'hero', undefined)).toBe(false)
    expect(offersCurrentPicture(openai, 'hero', 'ast_now')).toBe(false)
    expect(offersCurrentPicture(placeholder, 'hero', 'ast_now')).toBe(false)
    expect(offersCurrentPicture(undefined, 'hero', 'ast_now')).toBe(false)
    expect(offersCurrentPicture(gemini, 'product', 'ast_now')).toBe(true)
    expect(offersCurrentPicture(openai, 'product', 'ast_now')).toBe(false)
    expect(offersCurrentPicture(gemini, 'product', undefined)).toBe(false)
  })

  it('starts a backdrop on the shape of the artboard it will fill and a picture on the square', () => {
    expect(startShape('hero', { width: 1080, height: 1920 })).toBe('1:1')
    expect(startShape('background', { width: 1080, height: 1920 })).toBe('9:16')
    expect(startShape('background', { width: 1920, height: 1080 })).toBe('16:9')
    expect(startShape('background', { width: 300, height: 250 })).toBe('1:1')
    expect(startShape('product', { width: 1080, height: 1920 })).toBe('1:1')
  })
})

describe('events of a generation', () => {
  const events = [
    ev('providerCall', 'Gemini answered in 21 s.', {
      provider: 'gemini',
      model: 'gemini-nano-banana-2.1',
      shape: '1:1',
      ms: 21000,
      withReference: true,
      placeholder: false,
      ok: true
    }),
    ev('candidateSaved', 'Picture 1 of 2 is saved.', { assetId: 'ast_a', index: 1 }),
    ev('providerCall', 'Gemini did not answer.', {
      provider: 'gemini',
      shape: '1:1',
      ms: 180000,
      placeholder: false,
      ok: false,
      error: 'No reply after three tries.'
    }),
    ev('candidateSaved', 'Picture 2 of 2 is saved.', { assetId: 'ast_b', index: 2 }),
    ev('candidateSaved', 'Picture 2 of 2 is saved.', { assetId: 'ast_b', index: 2 }),
    ev('warning', 'A call failed.')
  ]

  it('lists the saved candidates in the order announced, each once', () => {
    expect(savedCandidateIds(events)).toEqual(['ast_a', 'ast_b'])
    expect(savedCandidateIds([])).toEqual([])
  })

  it('reads each provider call with the numbers the server sent', () => {
    const calls = providerCalls(events)
    expect(calls).toHaveLength(2)
    expect(calls[0]).toMatchObject({
      provider: 'gemini',
      model: 'gemini-nano-banana-2.1',
      ms: 21000,
      ok: true,
      withReference: true
    })
    expect(calls[1]).toMatchObject({ ok: false, error: 'No reply after three tries.', model: undefined })
  })

  it('reads the assets of a result', () => {
    expect(resultAssetIds({ assetIds: ['a', 'b'] })).toEqual(['a', 'b'])
    expect(resultAssetIds({ assetIds: 'nope' })).toEqual([])
    expect(resultAssetIds(undefined)).toEqual([])
  })
})

describe('milliseconds', () => {
  it('shows what the server measured, in milliseconds under a second', () => {
    expect(formatMs(41)).toBe('41 ms')
    expect(formatMs(999.6)).toBe('1000 ms')
    expect(formatMs(1000)).toBe('1 s')
    expect(formatMs(21000)).toBe('21 s')
  })
})

describe('candidates', () => {
  it('describes a candidate from its provenance and nothing else', () => {
    const a = asset({
      id: 'a',
      provenance: {
        origin: 'generated',
        derivedFrom: [],
        placeholder: false,
        provider: 'gemini',
        model: 'm1',
        durationMs: 21000,
        createdAt: 'x'
      }
    })
    expect(candidateLine(a)).toBe('Gemini, m1')
    expect(candidateLine(asset({ id: 'b' }))).toBe('')
  })

  it("puts this job's candidates first, then earlier ones newest first, and hides what was decided", () => {
    const a = asset({ id: 'a', createdAt: '2026-12-05T06:03:00.000Z' })
    const b = asset({ id: 'b', createdAt: '2026-12-05T06:05:00.000Z' })
    const c = asset({ id: 'c', createdAt: '2026-12-05T06:01:00.000Z' })
    const d = asset({ id: 'd', status: 'active' })
    const out = orderCandidates(['c'], [a, b, c, d], new Set())
    expect(out.fresh.map((x) => x.id)).toEqual(['c'])
    expect(out.earlier.map((x) => x.id)).toEqual(['b', 'a'])
    expect(orderCandidates(['c', 'a'], [a, b, c], new Set(['a'])).fresh.map((x) => x.id)).toEqual(['c'])
    expect(orderCandidates(['zzz'], [a], new Set()).fresh).toEqual([])
  })

  it('counts the creatives a usage list names', () => {
    expect(documentCount([{ type: 'campaignHero' }, { type: 'document' }, { type: 'document' }])).toBe(2)
    expect(documentCount([])).toBe(0)
  })
})

describe('jobs', () => {
  const times = {
    createdAt: '2026-12-05T06:00:00.000Z',
    startedAt: '2026-12-05T06:00:01.000Z',
    finishedAt: '2026-12-05T06:00:08.000Z'
  }

  it('titles a job by its kind, and by its product for a generation', () => {
    expect(jobTitle({ kind: 'produce', request: {} })).toBe('Creatives created')
    expect(jobTitle({ kind: 'export', request: {} })).toBe('Export')
    expect(jobTitle({ kind: 'generateHero', request: { productId: 'citrus' } }, () => 'Citrus Water')).toBe(
      'Flat picture for Citrus Water'
    )
    expect(jobTitle({ kind: 'generateHero', request: {} })).toBe('Flat picture')
  })

  it('names a picture job in the words of the Product pictures history: the product picture, the backdrop or a flat picture', () => {
    const named = (purpose: 'product' | 'background' | undefined) =>
      jobTitle(
        { kind: 'generateHero', request: { productId: 'citrus', ...(purpose ? { purpose } : {}) } },
        () => 'Citrus Water'
      )
    expect(named('product')).toBe('Product picture for Citrus Water')
    expect(named('background')).toBe('Backdrop for Citrus Water')
    expect(named(undefined)).toBe('Flat picture for Citrus Water')
    for (const purpose of ['product', 'background', undefined] as const) {
      expect(named(purpose)).toBe(
        pictureJobTitle({ productId: 'citrus', ...(purpose ? { purpose } : {}) }, 'Citrus Water')
      )
    }
    expect(JSON.stringify(Object.values(JOB_KIND_LABELS))).not.toMatch(/hero/i)
    expect(JOB_KIND_LABELS.deliver).toBe('Delivery')
    expect(jobTitle({ kind: 'deliver', request: {} })).toBe('Delivery')
  })

  it('names a production by its status: it is never "created" while it runs, or when it failed or was cancelled with nothing counted', () => {
    expect(jobTitle({ kind: 'produce', request: {}, status: 'running' })).toBe('Creating creatives')
    expect(jobTitle({ kind: 'produce', request: {}, status: 'queued' })).toBe('Creating creatives')
    expect(jobTitle({ kind: 'produce', request: {}, status: 'failed' })).toBe('Create creatives')
    expect(jobTitle({ kind: 'produce', request: {}, status: 'cancelled' })).toBe('Create creatives')
    expect(jobTitle({ kind: 'produce', request: {}, status: 'failed', result: {} })).toBe('Create creatives')
    expect(jobTitle({ kind: 'produce', request: {}, status: 'failed', result: { built: 0, failed: 3 } })).toBe(
      'No creatives created'
    )
    expect(jobTitle({ kind: 'produce', request: {}, status: 'cancelled', result: { built: 4 } })).toBe(
      'Creatives created'
    )
    expect(jobTitle({ kind: 'produce', request: {}, status: 'succeeded', result: { built: 0, failed: 3 } })).toBe(
      'No creatives created'
    )
    expect(jobTitle({ kind: 'produce', request: {}, status: 'succeeded', result: { built: 2 } })).toBe(
      'Creatives created'
    )
    expect(jobTitle({ kind: 'produce', request: {}, status: 'succeeded' })).toBe('Creatives created')
    expect(jobTitle({ kind: 'generateHero', request: {}, status: 'running' })).toBe('Flat picture')
  })

  it('titles a production by what it made: "No creatives created" for none', () => {
    expect(jobTitle({ kind: 'produce', request: {}, result: { built: 0, failed: 3 } })).toBe('No creatives created')
    expect(jobTitle({ kind: 'produce', request: {}, result: { built: 0, blocked: 2 } })).toBe('No creatives created')
    expect(jobTitle({ kind: 'produce', request: {}, result: { built: 2 } })).toBe('Creatives created')
    expect(jobTitle({ kind: 'produce', request: {}, result: { built: 2, failed: 1, blocked: 1 } })).toBe(
      'Creatives created'
    )
    expect(jobTitle({ kind: 'produce', request: {} })).toBe('Creatives created')
    expect(jobTitle({ kind: 'produce', request: {}, result: {} })).toBe('Creatives created')
    // the card's title once it ended reads the same job result
    expect(producedTitle({ built: 0, failed: 3 })).toBe('No creatives created')
    expect(producedTitle({ built: 0, blocked: 2 })).toBe('No creatives created')
    expect(producedTitle({ built: 2 })).toBe('Creatives created')
    expect(producedTitle(undefined)).toBe('Creatives created')
  })

  it('names a picture job of an unknown product by nothing (never "Flat picture for ")', () => {
    expect(jobTitle({ kind: 'generateHero', request: { productId: 'x' } }, () => '')).toBe('Flat picture')
    expect(jobTitle({ kind: 'generateHero', request: { productId: 'x' } }, () => ' Citrus ')).toBe(
      'Flat picture for Citrus'
    )
  })

  it('never names a product by its identifier: without a name lookup the title names none', () => {
    expect(jobTitle({ kind: 'generateHero', request: { productId: 'citrus-sparkling-water' } })).toBe('Flat picture')
  })

  it("says a job's state in one word, the same everywhere", () => {
    expect((['queued', 'running', 'succeeded', 'failed', 'cancelled'] as const).map(jobStatusLabel)).toEqual([
      'Waiting',
      'Working',
      'Finished',
      'Failed',
      'Cancelled'
    ])
  })

  it('reports an outcome only from the result the server sent', () => {
    expect(
      jobOutcome({ kind: 'produce', status: 'succeeded', result: { runId: 'r', built: 60, failed: 0, blocked: 0 } })
    ).toBe('60 created')
    expect(
      jobOutcome({ kind: 'produce', status: 'succeeded', result: { runId: 'r', built: 58, failed: 2, blocked: 30 } })
    ).toBe('58 created, 2 failed, 30 to fix')
    expect(jobOutcome({ kind: 'generateHero', status: 'succeeded', result: { assetIds: ['a'] } })).toBe('1 picture')
    expect(jobOutcome({ kind: 'generateHero', status: 'succeeded', result: { assetIds: ['a', 'b'] } })).toBe(
      '2 pictures'
    )
    expect(jobOutcome({ kind: 'produce', status: 'running', result: { built: 3 } })).toBeUndefined()
    expect(jobOutcome({ kind: 'produce', status: 'cancelled', result: undefined })).toBeUndefined()
    expect(jobOutcome({ kind: 'export', status: 'succeeded', result: { exportId: 'e' } })).toBeUndefined()
  })

  it("takes the duration from the job's own stamps once it is over", () => {
    expect(jobDuration(times)).toBe('7 s')
    expect(jobDuration({ createdAt: times.createdAt, startedAt: times.startedAt })).toBeUndefined()
    expect(jobDuration({ ...times, finishedAt: 'later' })).toBeUndefined()
  })

  it('says what a cancel leaves with the provider, from the provider the job used', () => {
    expect(cancelSentence({ status: 'cancelled', request: { provider: 'gemini' } })).toBe(
      'Cancelled. A request already sent to the provider may still finish and be billed; its image is discarded.'
    )
    expect(cancelSentence({ status: 'cancelled', request: { provider: 'placeholder' } })).toContain(
      'nothing was billed'
    )
    expect(cancelSentence({ status: 'cancelled', request: {} })).toBeUndefined()
    expect(cancelSentence({ status: 'running', request: { provider: 'gemini' } })).toBeUndefined()
  })
})

describe('production', () => {
  it('reads the result of a production', () => {
    expect(produceResult({ runId: 'r', built: 58, failed: 2, blocked: 1 })).toEqual({
      built: 58,
      failed: 2,
      blocked: 1
    })
    expect(produceResult({ built: 4 })).toEqual({ built: 4, failed: 0, blocked: 0 }) // a job recorded before the studio counted blocked creatives
    expect(produceResult(undefined)).toBeUndefined()
  })
})
