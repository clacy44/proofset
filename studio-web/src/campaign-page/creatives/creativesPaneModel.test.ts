import { describe, expect, it } from 'vitest'
import { cell } from '../../shared/testing'
import {
  cellsBySize,
  cellsThatDoNotFit,
  cellsToCreate,
  createSummary,
  downloadStem,
  languageControl,
  madeCount,
  SEGMENT_LIMIT,
  shownLocale,
  shownProduct
} from './creativesPaneModel'

const failure = {
  templateId: 'arch',
  formatId: 'story',
  productId: 'pancake',
  locale: 'en',
  slot: 'headline',
  reason: 'the headline needs 3 lines; this column allows 2'
}

describe('the language control', () => {
  it('is nothing for one language, segments up to three and a menu beyond, whatever the languages are', () => {
    expect(languageControl(0)).toBe('none')
    expect(languageControl(1)).toBe('none')
    expect(languageControl(2)).toBe('segments')
    expect(languageControl(SEGMENT_LIMIT)).toBe('segments')
    expect(languageControl(SEGMENT_LIMIT + 1)).toBe('menu')
    expect(languageControl(12)).toBe('menu')
  })
})

describe('shownLocale', () => {
  it('starts at the first language the campaign has, whatever it is', () => {
    expect(shownLocale(['fr-CA', 'en'], '')).toBe('fr-CA')
    expect(shownLocale(['ja', 'en', 'de'], '')).toBe('ja')
  })

  it('keeps the language picked while the campaign has it, and falls back to the first when it does not', () => {
    expect(shownLocale(['en', 'pt-BR', 'de'], 'pt-BR')).toBe('pt-BR')
    expect(shownLocale(['en', 'de'], 'pt-BR')).toBe('en')
  })

  it('has no language while the campaign has none', () => {
    expect(shownLocale([], 'en')).toBe('')
  })
})

describe('shownProduct', () => {
  it('keeps the product picked while the brief has it, else the first', () => {
    expect(shownProduct(['a', 'b'], 'b')).toBe('b')
    expect(shownProduct(['a', 'b'], 'gone')).toBe('a')
    expect(shownProduct([], 'a')).toBe('')
  })
})

describe('the creatives of one product in one language', () => {
  const cells = [
    cell({ key: 'p/story/en', productId: 'p', formatId: 'story', locale: 'en', exists: false }),
    cell({ key: 'p/square/en', productId: 'p', formatId: 'square', locale: 'en' }),
    cell({ key: 'p/wide/en', productId: 'p', formatId: 'wide', locale: 'en' }),
    cell({ key: 'p/square/de', productId: 'p', formatId: 'square', locale: 'de' }),
    cell({ key: 'q/square/en', productId: 'q', formatId: 'square', locale: 'en' })
  ]

  it('lists one product in one language by size', () => {
    expect([...cellsBySize(cells, 'p', 'en').keys()]).toEqual(['story', 'square', 'wide'])
    expect([...cellsBySize(cells, 'p', 'de').keys()]).toEqual(['square'])
    expect(cellsBySize(cells, 'zz', 'en').size).toBe(0)
  })

  it('names a downloaded file by product, size and language, with the extension of its kind', () => {
    expect(downloadStem(cells[1], 'png')).toBe('p-square-en.png')
    expect(downloadStem(cells[3], 'jpg')).toBe('p-square-de.jpg')
  })
})

describe('createSummary', () => {
  it("says what will be made from the studio's own counts", () => {
    expect(createSummary(60, 2, 15, 2)).toBe('Creates the 60 creatives: 2 products in 15 sizes and 2 languages.')
    expect(createSummary(1, 1, 1, 1)).toBe('Creates the 1 creative: 1 product in 1 size and 1 language.')
    expect(createSummary(24, 2, 3, 4)).toBe('Creates the 24 creatives: 2 products in 3 sizes and 4 languages.')
  })

  it('says nothing when the studio expects no creative', () => {
    expect(createSummary(0, 2, 15, 2)).toBeUndefined()
  })
})

describe('what is missing', () => {
  const cells = [
    cell({ key: 'a', exists: true }),
    cell({ key: 'b', exists: false }),
    cell({ key: 'c', exists: false, failure }),
    cell({ key: 'd', exists: false })
  ]

  it('counts the creatives that do not fit apart from those that are only not created yet', () => {
    expect(cellsThatDoNotFit(cells).map((c) => c.key)).toEqual(['c'])
    expect(cellsToCreate(cells).map((c) => c.key)).toEqual(['b', 'd'])
  })

  it('counts the creatives that exist', () => {
    expect(madeCount({ cells })).toBe(1)
    expect(madeCount(undefined)).toBe(0)
  })
})
