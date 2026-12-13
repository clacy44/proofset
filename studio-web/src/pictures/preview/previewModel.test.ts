import { describe, expect, it } from 'vitest'
import { DEFAULT_CROP } from '../../editor/canvas/crop/crop'
import type { ImageLayer } from '../../api/types'
import {
  campaignSetup,
  closeThen,
  editorSetup,
  effectiveView,
  fnv1a,
  frameRatio,
  layoutCaption,
  NO_CREATIVES,
  NO_LAYOUT,
  patchedDocument,
  previewAssetId,
  previewKey,
  readView,
  sizeWords,
  stripFormats,
  VIEW_KEY,
  writeView,
  type EveryTarget,
  type HereTarget
} from './previewModel'
import { documentOf, fmt, HALF_PAGE, imageLayer, LANDSCAPE, matrixOf, SQUARE, STORY } from './testing'

const every = (over: Partial<EveryTarget> = {}): EveryTarget => ({
  kind: 'every',
  campaignId: 'c1',
  productId: 'hot-cake-mix',
  locale: 'en',
  role: 'backdrop',
  revision: 7,
  ...over
})
const here = (doc = documentOf(imageLayer('backdrop', 'old'), imageLayer('product', 'prod'))): HereTarget => ({
  kind: 'here',
  campaignId: 'c1',
  locale: 'en',
  document: doc,
  layerId: 'backdrop'
})

describe('the key of a preview', () => {
  it('for every format changes with the campaign revision, the picture, the size, the scale and the role', () => {
    const base = previewKey(every(), 'a1', SQUARE, 0.5)
    expect(previewKey(every(), 'a1', SQUARE, 0.5)).toBe(base)
    expect(previewKey(every({ revision: 8 }), 'a1', SQUARE, 0.5)).not.toBe(base)
    expect(previewKey(every(), 'a2', SQUARE, 0.5)).not.toBe(base)
    expect(previewKey(every(), 'a1', HALF_PAGE, 0.5)).not.toBe(base)
    expect(previewKey(every(), 'a1', SQUARE, 1)).not.toBe(base)
    expect(previewKey(every({ role: 'product' }), 'a1', SQUARE, 0.5)).not.toBe(base)
    expect(previewKey(every({ productId: 'other' }), 'a1', SQUARE, 0.5)).not.toBe(base)
  })

  it('for this creative is a hash of the document as it would be sent, so an edit changes it', () => {
    const base = previewKey(here(), 'a1', SQUARE, 0.5)
    expect(base).toContain(fnv1a(JSON.stringify(patchedDocument(here().document, 'backdrop', 'a1'))))
    expect(previewKey(here(), 'a1', SQUARE, 0.5)).toBe(base)
    expect(previewKey(here(), 'a2', SQUARE, 0.5)).not.toBe(base)
    const edited = documentOf(imageLayer('backdrop', 'old'), { ...imageLayer('product', 'prod'), x: 12 })
    expect(previewKey(here(edited), 'a1', SQUARE, 0.5)).not.toBe(base)
    expect(previewKey(here(), 'a1', SQUARE, 1)).not.toBe(base)
  })

  it('does not depend on the revision of the campaign for this creative (the document says what is drawn)', () => {
    expect(previewKey(here(), undefined, SQUARE, 1)).toBe(previewKey(here(), undefined, SQUARE, 1))
  })

  it('hashes with FNV-1a, 32 bits, as eight hex digits', () => {
    expect(fnv1a('')).toBe('811c9dc5')
    expect(fnv1a('a')).toBe('e40c292c')
  })
})

describe('putting the picture on the layer', () => {
  it('sets the asset and the default crop on that layer only', () => {
    const doc = documentOf(imageLayer('backdrop', 'old'), imageLayer('product', 'prod'))
    const out = patchedDocument(doc, 'backdrop', 'new')
    const [backdrop, product] = out.layers as ImageLayer[]
    expect(backdrop?.asset).toBe('new')
    expect(backdrop?.crop).toEqual(DEFAULT_CROP)
    expect(product).toBe(doc.layers[1])
    expect(doc.layers[0]).toMatchObject({ asset: 'old', crop: { zoom: 3 } })
  })

  it('leaves the document as it is when there is no picture (the creative as it is now)', () => {
    const doc = documentOf(imageLayer('backdrop', 'old'))
    expect(patchedDocument(doc, 'backdrop', undefined)).toBe(doc)
  })

  it('draws the Current tile of this creative as it is, and every other tile with its own picture', () => {
    expect(previewAssetId(here(), 'now', true)).toBeUndefined()
    expect(previewAssetId(here(), 'cand', false)).toBe('cand')
    expect(previewAssetId(every(), 'now', true)).toBe('now')
  })
})

describe('the frame and the other sizes', () => {
  it('has the shape of the creative, never thinner than 3 to 5', () => {
    expect(frameRatio(SQUARE)).toBe(1)
    expect(frameRatio(LANDSCAPE)).toBeCloseTo(1200 / 628)
    expect(frameRatio(HALF_PAGE)).toBe(0.6)
    expect(frameRatio(STORY)).toBe(0.6)
  })

  it('leaves out the size already shown, and takes no more than three', () => {
    const formats = [SQUARE, HALF_PAGE, LANDSCAPE, STORY, fmt('portrait', 1080, 1350)]
    const out = stripFormats(formats, 'social-square').map((f) => f.id)
    expect(out).toEqual(['half-page', 'social-landscape'])
    expect(stripFormats([SQUARE], 'social-square')).toEqual([])
  })
})

describe('the words', () => {
  it('names a size with its pixels', () => {
    expect(sizeWords(HALF_PAGE)).toBe('Half page 300 \u00d7 600')
  })

  it('says where this creative is drawn', () => {
    expect(layoutCaption({ target: here(), where: 'editor', creatives: true, format: SQUARE })).toBe(
      'In this creative, Social square 1080 \u00d7 1080. Nothing is saved until you use one.'
    )
  })

  it('says how every format would show it, in the editor', () => {
    expect(layoutCaption({ target: every(), where: 'editor', creatives: true, format: HALF_PAGE })).toBe(
      'As every format would show it. Half page 300 \u00d7 600. Nothing is saved until you use one.'
    )
  })

  it('says the size on the campaign page, and that there are no creatives yet when there are none', () => {
    expect(layoutCaption({ target: every(), where: 'campaign', creatives: true, format: HALF_PAGE })).toBe(
      'In Half page 300 \u00d7 600. Nothing is saved until you use one.'
    )
    expect(layoutCaption({ target: every(), where: 'campaign', creatives: false, format: HALF_PAGE })).toBe(
      'No creatives yet. Shown in the layout the campaign uses, built from the brief now.'
    )
    expect(NO_CREATIVES).toBe('No creatives yet. Shown in the layout the campaign uses, built from the brief now.')
    expect(NO_LAYOUT).toBe('The layout can be shown once the brief is complete.')
  })
})

describe('the choice of view', () => {
  const fake = (value: string | null) => ({ getItem: (k: string) => (k === VIEW_KEY ? value : null) })

  it('is the layout unless the person chose the picture alone, and the picture alone when no layout can be drawn', () => {
    expect(effectiveView(undefined, undefined)).toBe('layout')
    expect(effectiveView('alone', undefined)).toBe('alone')
    expect(effectiveView('layout', undefined)).toBe('layout')
    expect(effectiveView('layout', NO_LAYOUT)).toBe('alone')
  })

  it('is remembered under one key, and a stored word that is not a view is ignored', () => {
    expect(VIEW_KEY).toBe('proofset.pictureView')
    expect(readView(fake('alone'))).toBe('alone')
    expect(readView(fake('layout'))).toBe('layout')
    expect(readView(fake('wide'))).toBeUndefined()
    expect(readView(undefined)).toBeUndefined()
    const seen: string[] = []
    writeView({ setItem: (k, v) => void seen.push(k + '=' + v) }, 'alone')
    expect(seen).toEqual([VIEW_KEY + '=alone'])
    expect(() =>
      writeView(
        {
          setItem: () => {
            throw new Error('full')
          }
        },
        'alone'
      )
    ).not.toThrow()
  })
})

describe('what a sheet tells the preview', () => {
  const ref = { campaignId: 'c1', productId: 'hot-cake-mix', formatId: 'social-square', locale: 'en' }
  const doc = documentOf(imageLayer('backdrop', 'old'))
  const editor = (over: Partial<Parameters<typeof editorSetup>[0]> = {}) =>
    editorSetup({
      ref,
      revision: 7,
      document: doc,
      layerId: 'backdrop',
      role: 'backdrop',
      format: SQUARE,
      matrix: matrixOf([SQUARE, HALF_PAGE, LANDSCAPE]),
      current: 'old',
      hereOffered: true,
      everyOffered: true,
      media: { heroAssetId: 'h', productAssetId: 'p', backdropAssetId: 'old' },
      ...over
    })

  it('draws this creative when "Use in this creative" is offered, and the other sizes as every format', () => {
    const s = editor()
    expect(s.target).toMatchObject({ kind: 'here', layerId: 'backdrop', locale: 'en' })
    expect(s.strip?.target).toMatchObject({ kind: 'every', role: 'backdrop', revision: 7 })
    expect(s.strip?.formats.map((f) => f.id)).not.toContain('social-square')
    expect(s.strip?.formats.length).toBeGreaterThan(0)
    expect(s.noLayout).toBeUndefined()
  })

  it('draws every format at the size being edited when only that is offered (the product alone)', () => {
    const s = editor({ hereOffered: false, role: 'product', current: undefined, media: { heroAssetId: 'h' } })
    expect(s.target).toMatchObject({ kind: 'every', role: 'product', productId: 'hot-cake-mix' })
    expect(s.plainBackdrop).toBe(true)
    expect(s.strip).toBeDefined()
  })

  it('offers no other sizes when every format is not offered', () => {
    expect(editor({ everyOffered: false }).strip).toBeUndefined()
  })

  it('cannot show the layout when the creative has no size', () => {
    expect(editor({ format: undefined }).noLayout).toBe(NO_LAYOUT)
  })

  it('on the campaign page shows the first usual size in the tile and up to two more in the focus view', () => {
    const matrix = matrixOf([SQUARE, HALF_PAGE, LANDSCAPE, STORY])
    const s = campaignSetup({
      campaignId: 'c1',
      revision: 3,
      productId: 'hot-cake-mix',
      role: 'product',
      matrix,
      current: 'x',
      media: undefined
    })
    expect(s.format?.id).toBe('half-page')
    expect(s.strip?.formats.map((f) => f.id)).toEqual(['social-square', 'social-landscape'])
    expect(s.target).toMatchObject({ kind: 'every', locale: 'en', revision: 3, role: 'product' })
    expect(s.creatives).toBe(true)
    expect(s.plainBackdrop).toBe(true)
  })

  it('on the campaign page says there are no creatives yet, and that the layout waits for the brief when there is no matrix', () => {
    const none = campaignSetup({
      campaignId: 'c1',
      revision: 3,
      productId: 'hot-cake-mix',
      role: 'backdrop',
      matrix: matrixOf([SQUARE], false),
      current: undefined,
      media: undefined
    })
    expect(none.creatives).toBe(false)
    expect(none.noLayout).toBeUndefined()
    const nothing = campaignSetup({
      campaignId: 'c1',
      revision: 3,
      productId: 'hot-cake-mix',
      role: 'backdrop',
      matrix: undefined,
      current: undefined,
      media: undefined
    })
    expect(nothing.noLayout).toBe(NO_LAYOUT)
    expect(nothing.format).toBeUndefined()
  })
})

describe('using a picture from the focus view', () => {
  it('closes the view first, then does what the tile does, once', () => {
    const calls: string[] = []
    closeThen(
      () => calls.push('close'),
      () => calls.push('use')
    )()
    expect(calls).toEqual(['close', 'use'])
  })
})
