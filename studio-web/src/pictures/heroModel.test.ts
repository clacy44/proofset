import { describe, expect, it } from 'vitest'
import type { Asset } from '../api/types'
import {
  BACKDROP_FIRST,
  BACKDROP_ALONE,
  changeWellLabel,
  emptyWellLine,
  isCutOut,
  isPlainBackdrop,
  layersLine,
  libraryKindLabel,
  libraryOrder,
  pictureJobTitle,
  pictureOrigin,
  pictureSetOf,
  produceOutcomes,
  productsWith,
  sheetOf,
  sheetTitle,
  standInSentence,
  reviewAgainLine,
  FLAT_NOTE,
  SPLIT_DONE_TITLE,
  wellAssetId,
  wellChangedTitle,
  wellFacts,
  wellLibrary,
  wellOfCandidate,
  wellOpen,
  wellPurpose,
  wellRole
} from './heroModel'

describe('the address of a hero sheet', () => {
  it('reads the sheet from the address: the Generate tab by default, nothing for an unknown product', () => {
    const ids = ['citrus', 'choc']
    expect(sheetOf(new URLSearchParams(''), ids)).toBeUndefined()
    expect(sheetOf(new URLSearchParams('product=citrus'), ids)).toEqual({
      productId: 'citrus',
      well: 'product',
      tab: 'generate'
    })
    expect(sheetOf(new URLSearchParams('product=choc&tab=library'), ids)).toEqual({
      productId: 'choc',
      well: 'product',
      tab: 'library'
    })
    expect(sheetOf(new URLSearchParams('product=choc&tab=nonsense'), ids)).toEqual({
      productId: 'choc',
      well: 'product',
      tab: 'generate'
    })
    expect(sheetOf(new URLSearchParams('product=gone'), ids)).toBeUndefined()
  })
})

describe('the products of a hero state', () => {
  it("lists the products whose hero is in a state, in the brief's order", () => {
    expect(productsWith({ a: 'standIn', b: 'photo', c: 'standIn' }, ['c', 'b', 'a'], 'standIn')).toEqual(['c', 'a'])
    expect(productsWith({}, ['a'], 'none')).toEqual([])
  })
})

describe('the outcomes of a production, worst first', () => {
  it('puts what could not be laid out before what is blocked before what was created', () => {
    const out = produceOutcomes({ runId: 'r', built: 60, failed: 2, blocked: 30 }, ['Citrus Sparkling Water'])
    expect(out.map((o) => o.kind)).toEqual(['failed', 'blocked', 'created'])
    expect(out[1]).toEqual({ kind: 'blocked', count: 30, text: 'to fix: Citrus Sparkling Water uses a stand-in' })
    expect(out[2]).toEqual({ kind: 'created', count: 60, text: 'created' })
  })

  it('leaves out an outcome with a count of zero, and names no stand-in when there is none', () => {
    expect(produceOutcomes({ runId: 'r', built: 60, failed: 0, blocked: 0 }, [])).toEqual([
      { kind: 'created', count: 60, text: 'created' }
    ])
    expect(produceOutcomes({ runId: 'r', built: 60, failed: 0, blocked: 4 }, [])[0]).toEqual({
      kind: 'blocked',
      count: 4,
      text: 'to fix'
    })
    expect(produceOutcomes(undefined, [])).toEqual([])
  })

  it('says only that creatives could not be laid out when none was created and none blocked', () => {
    const out = produceOutcomes({ runId: 'r', built: 0, failed: 3, blocked: 0 }, ['Citrus'])
    expect(out).toEqual([{ kind: 'failed', count: 3, text: 'could not be laid out' }])
    expect(out.some((o) => o.kind === 'created')).toBe(false)
  })

  it('words one stand-in by its product and several by their number', () => {
    expect(standInSentence(['Citrus'])).toBe('Citrus uses a stand-in')
    expect(standInSentence(['Citrus', 'Choc'])).toBe('2 products use stand-ins')
  })
})

describe('the Library tab', () => {
  const asset = (id: string, productId?: string) => ({ id, productId }) as unknown as Asset
  it("lists the picture in use first, then this product's, then the rest, each as the studio sent them", () => {
    const list = [asset('o1'), asset('p1', 'citrus'), asset('h'), asset('o2'), asset('p2', 'citrus')]
    expect(libraryOrder(list, 'citrus', 'h').map((a) => a.id)).toEqual(['h', 'p1', 'p2', 'o1', 'o2'])
    expect(libraryOrder([], 'citrus', undefined)).toEqual([])
  })
})

describe('reviewAgainLine', () => {
  it('says nothing when no creative uses the picture', () => {
    expect(reviewAgainLine(0)).toBeUndefined()
    expect(reviewAgainLine(undefined)).toBeUndefined()
  })
  it('agrees with the number', () => {
    expect(reviewAgainLine(1)).toBe('1 creative needs review again.')
    expect(reviewAgainLine(30)).toBe('30 creatives need review again.')
  })
})

describe('the words of a flat picture', () => {
  it('offers the split first and the two pictures second, and names no hero', () => {
    expect(FLAT_NOTE).toBe(
      'The product and its scene are one picture here, so they move together in a creative. Split it, or make the two pictures.'
    )
    expect(SPLIT_DONE_TITLE).toBe('Split into two layers')
    expect(FLAT_NOTE.toLowerCase()).not.toContain('hero')
  })
})

describe('the address of a product picture or a backdrop', () => {
  const ids = ['citrus', 'choc']
  it('opens the Backdrop sheet only when the address says backdrop; any other word is the Product sheet', () => {
    expect(sheetOf(new URLSearchParams('product=citrus&well=backdrop'), ids)).toEqual({
      productId: 'citrus',
      well: 'backdrop',
      tab: 'generate'
    })
    expect(sheetOf(new URLSearchParams('product=citrus&well=backdrop&tab=library'), ids)).toEqual({
      productId: 'citrus',
      well: 'backdrop',
      tab: 'library'
    })
    expect(sheetOf(new URLSearchParams('product=citrus&well=product'), ids)?.well).toBe('product')
    expect(sheetOf(new URLSearchParams('product=citrus&well=hero'), ids)?.well).toBe('product')
    expect(sheetOf(new URLSearchParams('well=backdrop'), ids)).toBeUndefined()
  })

  it('makes a product picture for the product purpose and a backdrop for the background purpose, each taking its own role', () => {
    expect(wellPurpose('product')).toBe('product')
    expect(wellPurpose('backdrop')).toBe('background')
    expect(wellRole('product')).toBe('product')
    expect(wellRole('backdrop')).toBe('backdrop')
  })

  it('words the title of a sheet, the name of a well, and what a change is called, with no "hero" in them', () => {
    expect(sheetTitle('Citrus', 'product')).toBe('Citrus \u00b7 Product picture')
    expect(sheetTitle('Citrus', 'backdrop')).toBe('Citrus \u00b7 Backdrop')
    expect(changeWellLabel('product', 'Citrus')).toBe('Change the product picture of Citrus')
    expect(changeWellLabel('backdrop', 'Citrus')).toBe('Change the backdrop of Citrus')
    expect(wellChangedTitle('product')).toBe('Product picture changed')
    expect(wellChangedTitle('backdrop')).toBe('Backdrop changed')
    const words = [
      sheetTitle('X', 'product'),
      sheetTitle('X', 'backdrop'),
      changeWellLabel('product', 'X'),
      changeWellLabel('backdrop', 'X'),
      wellChangedTitle('product'),
      wellChangedTitle('backdrop')
    ]
    expect(words.some((w) => /hero/i.test(w))).toBe(false)
  })
})

describe('what a product holds', () => {
  it('holds two layers when it has a product picture or a backdrop, one flat picture when it has only that, and nothing otherwise', () => {
    expect(pictureSetOf(undefined)).toBe('empty')
    expect(pictureSetOf({})).toBe('empty')
    expect(pictureSetOf({ heroAssetId: 'h' })).toBe('flat')
    expect(pictureSetOf({ heroAssetId: 'h', productAssetId: 'p', backdropAssetId: 'b' })).toBe('layers')
    expect(pictureSetOf({ productAssetId: 'p', backdropAssetId: 'b' })).toBe('layers')
    expect(pictureSetOf({ productAssetId: 'p' })).toBe('layers')
    expect(pictureSetOf({ referenceAssetId: 'r' })).toBe('empty')
  })

  it('reads the picture of each well from the campaign', () => {
    const media = { heroAssetId: 'h', productAssetId: 'p', backdropAssetId: 'b' }
    expect(wellAssetId(media, 'product')).toBe('p')
    expect(wellAssetId(media, 'backdrop')).toBe('b')
    expect(wellAssetId({ heroAssetId: 'h' }, 'product')).toBeUndefined()
    expect(wellAssetId(undefined, 'backdrop')).toBeUndefined()
  })

  it('says two layers only when the product has both pictures', () => {
    expect(layersLine({ productAssetId: 'p', backdropAssetId: 'b' })).toBe('Two layers in every creative')
    expect(layersLine({ productAssetId: 'p' })).toBeUndefined()
    expect(layersLine({ heroAssetId: 'h' })).toBeUndefined()
  })

  it('takes a backdrop only behind a product picture, because the studio refuses one for a product that has none', () => {
    expect(wellOpen('product', undefined)).toBe(true)
    expect(wellOpen('backdrop', undefined)).toBe(false)
    expect(wellOpen('backdrop', { heroAssetId: 'h' })).toBe(false)
    expect(wellOpen('backdrop', { productAssetId: 'p', backdropAssetId: 'b' })).toBe(true)
  })

  it('says in an empty well what is true of it', () => {
    expect(emptyWellLine('product', undefined)).toBe('No product picture yet.')
    expect(emptyWellLine('backdrop', undefined)).toBe('No backdrop yet. ' + BACKDROP_FIRST)
    expect(emptyWellLine('backdrop', { heroAssetId: 'h' })).toBe('No backdrop yet. ' + BACKDROP_FIRST)
    expect(emptyWellLine('backdrop', { productAssetId: 'p' })).toBe(BACKDROP_ALONE)
  })
})

describe('how a picture came to be', () => {
  const provenance = (origin: string, extra: object = {}) =>
    ({ origin, derivedFrom: [], placeholder: false, createdAt: '', ...extra }) as unknown as Asset['provenance']
  const cutout = { canvasWidth: 1, canvasHeight: 1, x: 0, y: 0, pieces: 1 }

  it('names the provider of a generated picture, and says uploaded and cut from a photo as the stored origin says them', () => {
    expect(pictureOrigin({ kind: 'cutout', provenance: provenance('generated', { provider: 'gemini' }), cutout })).toBe(
      'Generated with Gemini'
    )
    expect(pictureOrigin({ kind: 'cutout', provenance: provenance('generated', { provider: 'openai' }), cutout })).toBe(
      'Generated with OpenAI'
    )
    expect(pictureOrigin({ kind: 'background', provenance: provenance('generated') })).toBe('Generated')
    expect(pictureOrigin({ kind: 'packshot', provenance: provenance('uploaded') })).toBe('Uploaded')
    expect(pictureOrigin({ kind: 'cutout', provenance: provenance('derived'), cutout })).toBe('Cut from a photo')
    const byPhotoroom = provenance('derived', { provider: 'photoroom' })
    expect(pictureOrigin({ kind: 'cutout', provenance: byPhotoroom, cutout })).toBe('Cut out by Photoroom')
    expect(pictureOrigin({ kind: 'cutout', provenance: provenance('edited', { provider: 'photoroom' }), cutout })).toBe(
      'Cut out by Photoroom'
    )
    expect(pictureOrigin({ kind: 'background', provenance: provenance('derived') })).toBe('Made from a photo')
    expect(pictureOrigin({ kind: 'lifestyle', provenance: provenance('derived') })).toBeUndefined()
  })

  it('recognizes the plain backdrop the studio made, also after the product picture changed', () => {
    const picture = (kind: Asset['kind'], origin: string, name: string, derivedFrom: string[] = []) =>
      ({ kind, provenance: provenance(origin, { derivedFrom }), file: { name } }) as unknown as Pick<
        Asset,
        'kind' | 'provenance' | 'file'
      >
    // Made from the first cut-out ('old-cut'); the product picture in use now is another one, which the picture does not mention.
    expect(isPlainBackdrop(picture('background', 'derived', 'plain-backdrop.png', ['old-cut']))).toBe(true)
    // A separated backdrop is derived too, under another name.
    expect(isPlainBackdrop(picture('background', 'derived', 'reference-backdrop.png', ['old-cut']))).toBe(false)
    expect(isPlainBackdrop(picture('background', 'generated', 'plain-backdrop.png'))).toBe(false)
    expect(isPlainBackdrop(picture('background', 'uploaded', 'plain-backdrop.png'))).toBe(false)
    expect(isPlainBackdrop(picture('hero', 'derived', 'plain-backdrop.png', ['old-cut']))).toBe(false)
  })

  it('says the plain ground instead of an origin for it', () => {
    expect(wellFacts({ kind: 'background', provenance: provenance('derived'), cutout: undefined }, true)).toBe(
      "Plain, in the brand's color"
    )
    expect(wellFacts({ kind: 'packshot', provenance: provenance('uploaded'), cutout: undefined }, false)).toBe(
      'Uploaded'
    )
  })
})

describe('the pictures waiting and the jobs that made them', () => {
  it('sends a waiting cut-out to the Product, a background to the Backdrop and any other picture to the flat pictures', () => {
    expect(wellOfCandidate({ kind: 'cutout' })).toBe('product')
    expect(wellOfCandidate({ kind: 'background' })).toBe('backdrop')
    expect(wellOfCandidate({ kind: 'hero' })).toBe('flat')
    expect(wellOfCandidate({ kind: 'lifestyle' })).toBe('flat')
  })

  it('titles a job by what it made, and a job from before the two pictures as a flat picture', () => {
    expect(pictureJobTitle({ purpose: 'product' }, 'Citrus')).toBe('Product picture for Citrus')
    expect(pictureJobTitle({ purpose: 'background' }, 'Citrus')).toBe('Backdrop for Citrus')
    expect(pictureJobTitle({}, 'Citrus')).toBe('Flat picture for Citrus')
    expect(pictureJobTitle(undefined, '  ')).toBe('Flat picture')
    expect(pictureJobTitle({ purpose: 'background' }, '')).toBe('Backdrop')
  })
})

describe('the Library part of a well', () => {
  const asset = (id: string, kind: Asset['kind'], productId?: string, cut = false) =>
    ({
      id,
      kind,
      productId,
      cutout: cut ? { canvasWidth: 1, canvasHeight: 1, x: 0, y: 0, pieces: 1 } : undefined
    }) as unknown as Asset

  it('lists for the product the pictures already cut out first, then the others, each group in the library order', () => {
    const list = [
      asset('photo', 'packshot', 'choc'),
      asset('mine', 'cutout', 'citrus', true),
      asset('cut', 'cutout', 'choc', true),
      asset('flat', 'hero', 'citrus'),
      asset('scene', 'background', 'citrus'),
      asset('logo', 'logo')
    ]
    // A background is a backdrop and a logo is neither: only the pictures of a product can be cut out.
    expect(wellLibrary(list, 'product', 'citrus', undefined).map((a) => a.id)).toEqual(['mine', 'cut', 'flat', 'photo'])
    expect(wellLibrary(list, 'product', 'citrus', 'cut').map((a) => a.id)).toEqual(['cut', 'mine', 'flat', 'photo'])
  })

  it('lists for the backdrop the pictures that are not cut-outs and that the studio accepts there, the one in use first', () => {
    const list = [
      asset('cut', 'cutout', 'citrus', true),
      asset('scene', 'background', 'choc'),
      asset('mine', 'background', 'citrus'),
      asset('flat', 'hero', 'citrus'),
      asset('ref', 'reference', 'citrus'),
      asset('icon', 'icon')
    ]
    expect(wellLibrary(list, 'backdrop', 'citrus', undefined).map((a) => a.id)).toEqual(['mine', 'flat', 'scene'])
    expect(wellLibrary(list, 'backdrop', 'citrus', 'scene').map((a) => a.id)).toEqual(['scene', 'mine', 'flat'])
  })

  it('counts a picture as cut out only when it is a cut-out the studio kept the facts of', () => {
    expect(isCutOut(asset('a', 'cutout', undefined, true))).toBe(true)
    expect(isCutOut(asset('b', 'cutout'))).toBe(false)
    expect(isCutOut(asset('c', 'packshot', undefined, true))).toBe(false)
  })

  it('calls the hero kind a flat picture, and never says hero', () => {
    expect(libraryKindLabel('hero')).toBe('Flat picture')
    expect(libraryKindLabel('cutout')).toBe('Cut-out')
    expect(libraryKindLabel('background')).toBe('Background')
    expect(
      (['packshot', 'cutout', 'hero', 'lifestyle', 'background', 'reference'] as const).some((k) =>
        /hero/i.test(libraryKindLabel(k))
      )
    ).toBe(false)
  })
})
