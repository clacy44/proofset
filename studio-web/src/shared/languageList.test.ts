import { describe, expect, it } from 'vitest'
import {
  LANGUAGE_TAGS,
  REGION_CODES,
  RTL_NOTE,
  isRightToLeft,
  languageOptions,
  likelyLocaleFor,
  regionName,
  regionOptions
} from './languageList'
import { LANGUAGE_TAG_PATTERN } from './languages'

describe('REGION_CODES', () => {
  it('lists every assigned code once, as two capital letters', () => {
    expect(REGION_CODES).toHaveLength(249)
    expect(new Set(REGION_CODES).size).toBe(REGION_CODES.length)
    for (const code of REGION_CODES) expect(code).toMatch(/^[A-Z]{2}$/)
    for (const code of ['MX', 'US', 'GB', 'BR', 'JP', 'AX', 'SS', 'XK'].filter((c) => c !== 'XK'))
      expect(REGION_CODES).toContain(code)
    expect(REGION_CODES).not.toContain('XK')
  })
})

describe('regionName', () => {
  it('names a region in English', () => {
    expect(regionName('MX')).toBe('Mexico')
    expect(regionName('US')).toBe('United States')
  })

  it('gives the code back when the platform has no name', () => {
    expect(regionName('12')).toBe('12')
    expect(regionName('not a region')).toBe('not a region')
  })
})

describe('regionOptions', () => {
  it('has one entry per region, sorted by name', () => {
    const options = regionOptions()
    expect(options).toHaveLength(REGION_CODES.length)
    const names = options.map((o) => o.name)
    expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b, 'en')))
    expect(options).toContainEqual({ code: 'MX', name: 'Mexico' })
  })
})

describe('likelyLocaleFor', () => {
  it('gives the language a region most likely speaks', () => {
    expect(likelyLocaleFor('MX')).toBe('es-MX')
    expect(likelyLocaleFor('US')).toBe('en-US')
    expect(likelyLocaleFor('BR')).toBe('pt-BR')
    expect(likelyLocaleFor('FR')).toBe('fr-FR')
  })

  it('gives undefined for a code the platform does not know or cannot read', () => {
    expect(likelyLocaleFor('ZZ')).toBeUndefined()
    expect(likelyLocaleFor('not a region')).toBeUndefined()
    expect(likelyLocaleFor('')).toBeUndefined()
  })
})

describe('isRightToLeft', () => {
  it('is true for languages written right to left', () => {
    for (const tag of ['ar', 'ar-EG', 'he', 'he-IL', 'fa', 'ur-PK', 'dv']) expect(isRightToLeft(tag)).toBe(true)
  })

  it('is false for the others and for a tag that is not a tag', () => {
    for (const tag of ['en', 'es-MX', 'ja-JP', 'ru', 'hi-IN', 'not a tag', '']) expect(isRightToLeft(tag)).toBe(false)
  })
})

describe('LANGUAGE_TAGS', () => {
  it('holds the likely locales and the bare languages', () => {
    for (const tag of ['en', 'en-US', 'es', 'es-MX', 'pt-BR', 'fr-FR', 'ja', 'ja-JP'])
      expect(LANGUAGE_TAGS).toContain(tag)
  })

  it('leaves out right-to-left languages', () => {
    for (const tag of ['ar', 'ar-EG', 'he', 'he-IL', 'fa-IR']) expect(LANGUAGE_TAGS).not.toContain(tag)
    for (const tag of LANGUAGE_TAGS) expect(isRightToLeft(tag)).toBe(false)
  })

  it('has no duplicate tags and only canonical ones', () => {
    expect(new Set(LANGUAGE_TAGS).size).toBe(LANGUAGE_TAGS.length)
    for (const tag of LANGUAGE_TAGS) expect(Intl.getCanonicalLocales(tag)[0]).toBe(tag)
  })

  it('has only tags the studio locale pattern accepts', () => {
    for (const tag of LANGUAGE_TAGS) expect(tag).toMatch(LANGUAGE_TAG_PATTERN)
  })
})

describe('languageOptions', () => {
  it('names every tag and sorts by name', () => {
    const options = languageOptions()
    expect(options).toHaveLength(LANGUAGE_TAGS.length)
    expect(options).toContainEqual({ tag: 'es-MX', name: 'Spanish (Mexico)' })
    const names = options.map((o) => o.name)
    expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b, 'en')))
  })

  it('leaves out the excluded tags whatever their case', () => {
    const tags = languageOptions(['EN', 'es-mx']).map((o) => o.tag)
    expect(tags).not.toContain('en')
    expect(tags).not.toContain('es-MX')
    expect(tags).toContain('en-US')
    expect(tags).toContain('es')
  })
})

describe('RTL_NOTE', () => {
  it('says the limit in one sentence', () => {
    expect(RTL_NOTE).toBe('Right-to-left languages are not offered: the layout engine sets text left to right.')
  })
})
