import { describe, expect, it } from 'vitest'
import { BASE_LANGUAGE, canonicalTag, LANGUAGE_TAG_PATTERN, languageName, languageShort } from './languages'

const MARKET_SAMPLES = [
  { region: 'Mexico', locale: 'es-MX' },
  { region: 'United States', locale: 'en-US' },
  { region: 'United Kingdom', locale: 'en-GB' },
  { region: 'Canada', locale: 'en-CA' },
  { region: 'Spain', locale: 'es-ES' },
  { region: 'France', locale: 'fr-FR' },
  { region: 'Germany', locale: 'de-DE' },
  { region: 'Italy', locale: 'it-IT' },
  { region: 'Brazil', locale: 'pt-BR' }
]

describe('languageName', () => {
  it('names the language of every market the product ships, with its market in brackets', () => {
    expect(languageName('es-MX')).toBe('Spanish (Mexico)')
    expect(languageName('en-US')).toBe('English (United States)')
    expect(languageName('en-GB')).toBe('English (United Kingdom)')
    expect(languageName('en-CA')).toBe('English (Canada)')
    expect(languageName('es-ES')).toBe('Spanish (Spain)')
    expect(languageName('fr-FR')).toBe('French (France)')
    expect(languageName('de-DE')).toBe('German (Germany)')
    expect(languageName('it-IT')).toBe('Italian (Italy)')
    expect(languageName('pt-BR')).toBe('Portuguese (Brazil)')
  })

  it('agrees with the brief market list for every market in it, so the two cannot drift', () => {
    for (const m of MARKET_SAMPLES) expect(languageName(m.locale)).toMatch(new RegExp('\\(' + m.region + '\\)$'))
    // and with what the browser's own data says for the same tags, so a renamed market is noticed here
    const standard = new Intl.DisplayNames(['en'], { type: 'language', languageDisplay: 'standard' })
    for (const m of MARKET_SAMPLES) expect(languageName(m.locale)).toBe(standard.of(m.locale))
  })

  it('gives a bare language its bare name', () => {
    expect(languageName('en')).toBe('English')
    expect(languageName('es')).toBe('Spanish')
    expect(languageName('pt')).toBe('Portuguese')
  })

  it('names a market the list does not have from the browser data', () => {
    expect(languageName('es-AR')).toBe('Spanish (Argentina)')
    expect(languageName('fr-CA')).toBe('French (Canada)')
  })

  it('accepts a tag in the wrong case', () => {
    expect(languageName('es-mx')).toBe('Spanish (Mexico)')
    expect(languageName('EN')).toBe('English')
  })

  it('gives an unknown or malformed tag back unchanged', () => {
    expect(languageName('xx')).toBe('xx')
    expect(languageName('es-XX')).toBe('es-XX')
    expect(languageName('Not a locale')).toBe('Not a locale')
    expect(languageName('es_MX')).toBe('es_MX')
    expect(languageName('')).toBe('')
    expect(languageName('French')).toBe('French')
  })
})

describe('languageShort', () => {
  it('drops the market', () => {
    expect(languageShort('en')).toBe('English')
    expect(languageShort('es-MX')).toBe('Spanish')
    expect(languageShort('pt-BR')).toBe('Portuguese')
    expect(languageShort('fr-FR')).toBe('French')
  })

  it('gives an unknown or malformed tag back unchanged', () => {
    expect(languageShort('xx')).toBe('xx')
    expect(languageShort('???')).toBe('???')
    expect(languageShort('')).toBe('')
  })
})

describe('canonicalTag', () => {
  it('writes a tag in its canonical casing and ignores spaces round it', () => {
    expect(canonicalTag('es-mx')).toBe('es-MX')
    expect(canonicalTag(' zh-hant-tw ')).toBe('zh-Hant-TW')
    expect(canonicalTag('EN')).toBe('en')
  })
  it('is undefined for text that is not a language tag', () => {
    expect(canonicalTag('???')).toBeUndefined()
    expect(canonicalTag('')).toBeUndefined()
  })
})

describe('LANGUAGE_TAG_PATTERN', () => {
  it('accepts a language with up to two more parts', () => {
    for (const tag of ['en', 'fr', 'fr-CA', 'zh-Hant-TW', 'yue']) expect(LANGUAGE_TAG_PATTERN.test(tag)).toBe(true)
  })
  it('refuses anything else', () => {
    for (const tag of ['', 'e', 'english', 'fr_CA', 'fr-C', 'a-b-c-d', 'fr CA'])
      expect(LANGUAGE_TAG_PATTERN.test(tag)).toBe(false)
  })
})

describe('BASE_LANGUAGE', () => {
  it('is English', () => {
    expect(BASE_LANGUAGE).toBe('en')
  })
})
