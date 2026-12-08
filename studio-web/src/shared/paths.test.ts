import { describe, expect, it } from 'vitest'
import {
  assetsPath,
  briefPath,
  campaignPath,
  CAMPAIGNS_PATH,
  editorPath,
  editorPathOfKey,
  exportPath,
  NEW_CAMPAIGN_PATH,
  picturesPath,
  reviewPath
} from './paths'

describe('the campaign page', () => {
  it('has the list and the new-campaign addresses', () => {
    expect(CAMPAIGNS_PATH).toBe('/campaigns')
    expect(NEW_CAMPAIGN_PATH).toBe('/campaigns/new')
  })
  it('encodes the campaign id', () => {
    expect(campaignPath('golden')).toBe('/campaigns/golden')
    expect(campaignPath('a b/c')).toBe('/campaigns/a%20b%2Fc')
  })
})

describe('briefPath', () => {
  it('opens the brief at a field, exactly as the next-step band writes it', () => {
    expect(briefPath('golden', 'problem')).toBe('/campaigns/golden?focus=problem')
    expect(briefPath('golden')).toBe('/campaigns/golden')
    expect(briefPath('a b/c', 'problem')).toBe('/campaigns/a%20b%2Fc?focus=problem')
  })
  it('selects a language with the field, and only with a field', () => {
    expect(briefPath('golden', 'supporting', 'es-MX')).toBe('/campaigns/golden?focus=supporting&lang=es-MX')
    expect(briefPath('a b', 'button', 'en')).toBe('/campaigns/a%20b?focus=button&lang=en')
    expect(briefPath('golden', undefined, 'en')).toBe('/campaigns/golden')
  })
})

describe('assetsPath, reviewPath and exportPath', () => {
  it('address the other screens of a campaign', () => {
    expect(assetsPath('golden')).toBe('/campaigns/golden/assets')
    expect(exportPath('a b')).toBe('/campaigns/a%20b/export')
  })
  it('opens the review screen, on one creative when given', () => {
    expect(reviewPath('golden')).toBe('/campaigns/golden/review')
    expect(reviewPath('golden', 'hot-cake-mix/story/es-MX')).toBe(
      '/campaigns/golden/review?creative=hot-cake-mix%2Fstory%2Fes-MX'
    )
  })
})

describe('picturesPath', () => {
  it("opens the screen, or one product's sheet, or its Library tab", () => {
    expect(picturesPath('summer')).toBe('/campaigns/summer/generate')
    expect(picturesPath('summer', undefined)).toBe('/campaigns/summer/generate')
    expect(picturesPath('summer', 'citrus')).toBe('/campaigns/summer/generate?product=citrus')
    expect(picturesPath('summer', 'citrus', 'generate')).toBe('/campaigns/summer/generate?product=citrus')
    expect(picturesPath('summer', 'citrus', 'library')).toBe('/campaigns/summer/generate?product=citrus&tab=library')
    expect(picturesPath('a b', 'p/1')).toBe('/campaigns/a%20b/generate?product=p%2F1')
    expect(picturesPath('golden', 'hot-cake-mix')).toBe('/campaigns/golden/generate?product=hot-cake-mix')
  })
  it('names the well, and leaves it out when none is asked for', () => {
    expect(picturesPath('summer', 'citrus', undefined, 'backdrop')).toBe(
      '/campaigns/summer/generate?product=citrus&well=backdrop'
    )
    expect(picturesPath('summer', 'citrus', 'library', 'product')).toBe(
      '/campaigns/summer/generate?product=citrus&well=product&tab=library'
    )
    expect(picturesPath('summer', 'citrus', 'library')).toBe('/campaigns/summer/generate?product=citrus&tab=library')
  })
})

describe('the editor address', () => {
  it('addresses the editor route with each part encoded', () => {
    expect(editorPath('golden', { productId: 'hot-cake-mix', formatId: 'social-square', locale: 'es-MX' })).toBe(
      '/campaigns/golden/editor/hot-cake-mix/social-square/es-MX'
    )
    expect(editorPath('a b', { productId: 'p', formatId: 'f', locale: 'en' })).toBe('/campaigns/a%20b/editor/p/f/en')
  })
  it("encodes a slash inside a part as part of that piece when built from parts, and keeps the key's own slashes when built from a key", () => {
    expect(editorPath('golden', { productId: 'a/b', formatId: 'f', locale: 'en' })).toBe(
      '/campaigns/golden/editor/a%2Fb/f/en'
    )
    expect(editorPathOfKey('golden', 'a/b/c')).toBe('/campaigns/golden/editor/a/b/c')
    expect(editorPathOfKey('a b', 'p q/f/es-MX')).toBe('/campaigns/a%20b/editor/p%20q/f/es-MX')
  })
})
