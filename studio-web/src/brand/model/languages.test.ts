import { describe, expect, it } from 'vitest'
import type { BrandInput } from '../../api/types'
import { languageName } from '../../shared/languages'
import {
  addableLanguages,
  addOptions,
  languageChoices,
  typedLanguage,
  brandLanguages,
  copyOf,
  withCopy,
  withLanguage,
  withoutLanguage,
  withWords,
  wordsOf
} from './languages'

const brand: BrandInput = {
  name: 'MigaSol',
  textColor: '#FFFFFF',
  accentColor: '#E9A21E',
  imageStyle: '',
  promptTemplate: '',
  prohibitedWords: ['free'],
  prohibitedWordsByLocale: { 'es-MX': ['gratis'] },
  colors: { primary: '#4A2410', secondary: '#E9A21E', surface: '#FBF2E1', ink: '#2B1608', onAccent: '#2B1608' },
  template: 'orbit',
  formats: [],
  adCopy: {}
}

describe('languages', () => {
  const b: BrandInput = {
    ...brand,
    prohibitedWords: ['free'],
    prohibitedWordsByLocale: { 'es-MX': ['gratis'], fr: [] },
    adCopy: { en: { cta: 'Shop now' }, 'es-MX': { cta: 'Compra ahora', legal: 'Aviso' } }
  }

  it('lists English first, then every tag the kit holds copy or words for, by the name a person reads', () => {
    expect(brandLanguages(b)).toEqual(['en', 'fr', 'es-MX'])
    const many: BrandInput = {
      ...b,
      prohibitedWordsByLocale: {},
      adCopy: { 'pt-BR': {}, 'es-MX': {}, 'it-IT': {}, 'es-ES': {}, 'fr-FR': {}, 'de-DE': {}, en: {} }
    }
    // French before German; Spanish (Mexico) before Spanish (Spain), though 'es-ES' sorts before 'es-MX'
    expect(brandLanguages(many)).toEqual(['en', 'fr-FR', 'de-DE', 'it-IT', 'pt-BR', 'es-MX', 'es-ES'])
    expect(brandLanguages({ ...b, adCopy: {}, prohibitedWordsByLocale: {} })).toEqual(['en'])
  })

  it('offers every language the studio lists that the kit does not have, English variants too', () => {
    const offered = addableLanguages(b)
    expect(offered).not.toContain('es-MX')
    expect(offered).not.toContain('en')
    expect(offered).toEqual(
      expect.arrayContaining(['en-US', 'en-GB', 'es-ES', 'es', 'fr-FR', 'de-DE', 'it-IT', 'pt-BR', 'ja-JP'])
    )
    expect(offered.length).toBeGreaterThan(100)
    expect(offered).not.toContain('ar')
    // the kit's tags are left out whatever their case
    expect(addableLanguages({ ...b, adCopy: { 'ES-mx': {} }, prohibitedWordsByLocale: {} })).not.toContain('es-MX')
  })

  it('offers them in the order of the names shown, not the order of the tags', () => {
    const names = addableLanguages(b).map(languageName)
    expect(names).toEqual([...names].sort((x, y) => x.localeCompare(y, 'en')))
    expect(addableLanguages({ ...b, adCopy: {}, prohibitedWordsByLocale: {} })).toContain('es-MX')
  })

  it('finds a language by any word of its name or by its tag, the ones that start with the text first', () => {
    const tags = (q: string) => languageChoices(b, q).map((c) => c.tag)
    expect(tags('')).toEqual(addableLanguages(b))
    expect(tags('portuguese')[0]).toBe('pt')
    expect(tags('portuguese')).toEqual(expect.arrayContaining(['pt', 'pt-BR', 'pt-PT']))
    expect(tags('brazil')).toEqual(['pt-BR'])
    expect(tags('  FR-ca ')).toEqual([])
    expect(tags('fr-fr')).toEqual(['fr-FR'])
    expect(tags('spanish mex')).toEqual([]) // Spanish (Mexico) is in the kit
    expect(tags('spanish spain')).toEqual(['es-ES'])
    expect(tags('qqqq')).toEqual([])
    expect(languageChoices(b, 'german')[0]).toEqual({ tag: 'de', name: 'German' })
  })

  it('reads a tag typed in full that the list lacks as one to add', () => {
    expect(typedLanguage(b, 'fr-CA')).toEqual({ kind: 'new', tag: 'fr-CA', name: 'French (Canada)' })
    expect(typedLanguage(b, ' fr-ca ')).toEqual({ kind: 'new', tag: 'fr-CA', name: 'French (Canada)' })
    expect(typedLanguage(b, 'zh-Hant-TW')).toMatchObject({ kind: 'new', tag: 'zh-Hant-TW' })
    expect(typedLanguage(b, 'xx')).toBeUndefined()
  })

  it('never offers a typed tag the platform cannot name, and puts a typed tag it can name after the list', () => {
    expect(typedLanguage(b, 'po')).toBeUndefined()
    expect(typedLanguage(b, 'sp')).toBeUndefined()
    expect(typedLanguage(b, 'jap')).toBeUndefined()
    expect(addOptions(b, 'sp').map((o) => o.tag)).not.toContain('sp')
    expect(addOptions(b, 'sp')[0]!.tag).toBe('es')
    expect(addOptions(b, 'fr-CA')).toEqual([{ tag: 'fr-CA', name: 'French (Canada)', typed: true }])
    expect(addOptions(b, '')).toEqual(languageChoices(b, ''))
  })

  it('says why a typed tag is not offered: the kit has it, or it is written right to left', () => {
    expect(typedLanguage(b, 'es-mx')).toEqual({ kind: 'taken', tag: 'es-MX', name: 'Spanish (Mexico)' })
    expect(typedLanguage(b, 'EN')).toMatchObject({ kind: 'taken', tag: 'en' })
    expect(typedLanguage(b, 'ar-EG')).toEqual({ kind: 'right-to-left', tag: 'ar-EG', name: 'Arabic (Egypt)' })
    expect(typedLanguage(b, 'he')).toMatchObject({ kind: 'right-to-left' })
  })

  it('leaves a typed tag the list already shows, and text that is not a tag, to the list', () => {
    expect(typedLanguage(b, 'pt-BR')).toBeUndefined()
    expect(typedLanguage(b, 'portuguese')).toBeUndefined()
    expect(typedLanguage(b, 'p')).toBeUndefined()
    expect(typedLanguage(b, 'fr_CA')).toBeUndefined()
    expect(typedLanguage(b, 'abcd')).toBeUndefined()
    expect(typedLanguage(b, 'fr-CA-extra-more')).toBeUndefined()
    expect(typedLanguage(b, '')).toBeUndefined()
  })

  it('reads and writes the words of a language and of all of them', () => {
    expect(wordsOf(b, 'all')).toEqual(['free'])
    expect(wordsOf(b, 'es-MX')).toEqual(['gratis'])
    expect(wordsOf(b, 'de-DE')).toEqual([])
    expect(withWords(b, 'all', ['free', 'cure']).prohibitedWords).toEqual(['free', 'cure'])
    expect(withWords(b, 'de-DE', ['umsonst']).prohibitedWordsByLocale['de-DE']).toEqual(['umsonst'])
    // emptied: a language the kit holds elsewhere loses its list; a language held only by it keeps an empty list
    expect('es-MX' in withWords(b, 'es-MX', []).prohibitedWordsByLocale).toBe(false)
    expect(withWords(b, 'fr', []).prohibitedWordsByLocale.fr).toEqual([])
  })

  it('treats a blank button text or legal line as none, never as an empty string', () => {
    const cleared = withCopy(b, 'es-MX', 'cta', '   ')
    expect(cleared.adCopy['es-MX']).toEqual({ legal: 'Aviso' })
    expect(copyOf(cleared, 'es-MX', 'cta')).toBe('')
    // an entry left empty stays when it is what keeps the language, and goes when something else does
    expect(withCopy(withCopy(b, 'es-MX', 'legal', ''), 'es-MX', 'cta', '').adCopy['es-MX']).toBeUndefined()
    expect(withCopy({ ...b, prohibitedWordsByLocale: {} }, 'es-MX', 'legal', '').adCopy['es-MX']).toEqual({
      cta: 'Compra ahora'
    })
    expect(
      withCopy({ ...b, prohibitedWordsByLocale: {}, adCopy: { 'de-DE': { cta: 'Jetzt' } } }, 'de-DE', 'cta', '').adCopy[
        'de-DE'
      ]
    ).toEqual({})
    expect(withCopy(b, 'en', 'cta', '').adCopy.en).toBeUndefined()
  })

  it('adds a language with nothing set, and removes one with all it holds', () => {
    const added = withLanguage(b, 'de-DE')
    expect(added.adCopy['de-DE']).toEqual({})
    expect(brandLanguages(added)).toContain('de-DE')
    expect(withLanguage(added, 'de-DE')).toBe(added)
    const removed = withoutLanguage(b, 'es-MX')
    expect(removed.adCopy['es-MX']).toBeUndefined()
    expect(removed.prohibitedWordsByLocale['es-MX']).toBeUndefined()
    expect(b.adCopy['es-MX']).toBeDefined()
  })
})
