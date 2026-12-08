import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { BrandInput } from '../api/types'

/** A browser whose language data has no name for Dzongkha ("dz", "dz-BT"): every other name is the real one. */
const RealDisplayNames = Intl.DisplayNames
const UNNAMED = /^dz(-|$)/i

class WithoutDzongkha extends RealDisplayNames {
  private readonly kind: string | undefined
  constructor(locales: string | string[] | undefined, options: Intl.DisplayNamesOptions) {
    super(locales, options)
    this.kind = options.type
  }
  override of(code: string): string | undefined {
    return this.kind === 'language' && UNNAMED.test(code) ? undefined : super.of(code)
  }
}

beforeEach(() => {
  vi.resetModules()
  Object.defineProperty(Intl, 'DisplayNames', { value: WithoutDzongkha, configurable: true, writable: true })
})
afterEach(() => {
  Object.defineProperty(Intl, 'DisplayNames', { value: RealDisplayNames, configurable: true, writable: true })
})

const kit = (over: Partial<BrandInput> = {}): BrandInput =>
  ({ adCopy: {}, prohibitedWordsByLocale: {}, ...over }) as BrandInput

describe('a language this browser has no name for', () => {
  it('is still given back as its tag by languageName, and is known to have no name', async () => {
    const { languageName, knownLanguageName, knownLanguageShort } = await import('./languages')
    expect(languageName('dz-BT')).toBe('dz-BT')
    expect(knownLanguageName('dz-BT')).toBeUndefined()
    expect(knownLanguageShort('dz-BT')).toBeUndefined()
    expect(knownLanguageName('es-MX')).toBe('Spanish (Mexico)')
    expect(knownLanguageShort('es-MX')).toBe('Spanish')
  })

  it('is left out of the languages the lists offer, with every named one kept', async () => {
    const { languageOptions, LANGUAGE_TAGS } = await import('./languageList')
    expect(LANGUAGE_TAGS).toContain('dz')
    const offered = languageOptions()
    expect(offered.some((o) => UNNAMED.test(o.tag))).toBe(false)
    expect(offered.every((o) => o.name !== o.tag)).toBe(true)
    expect(offered).toContainEqual({ tag: 'es-MX', name: 'Spanish (Mexico)' })
  })

  it('can still be typed in a campaign brief, and is then added as typed', async () => {
    const { typedLanguage } = await import('../campaign-page/brief/brief')
    expect(typedLanguage('dz', ['en'])).toBe('dz')
    expect(typedLanguage('es-MX', ['en'])).toBeUndefined()
  })

  it('can still be typed in a brand kit, and is then offered to add; a tag the studio does not list is not', async () => {
    const { typedLanguage, addableLanguages, addOptions } = await import('../brand/model/languages')
    expect(addableLanguages(kit()).some((t) => UNNAMED.test(t))).toBe(false)
    expect(typedLanguage(kit(), 'dz')).toMatchObject({ kind: 'new', tag: 'dz' })
    expect(addOptions(kit(), 'dz').map((o) => o.tag)).toEqual(['dz'])
    expect(typedLanguage(kit(), 'xx')).toBeUndefined()
  })
})
