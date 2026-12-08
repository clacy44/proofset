import { describe, expect, it } from 'vitest'
import { languageTag } from './languageTag'

describe('languageTag', () => {
  it('keeps the language and the region in capitals', () => {
    expect(languageTag('es-MX')).toBe('ES-MX')
  })

  it('drops the script', () => {
    expect(languageTag('zh-Hant-TW')).toBe('ZH-TW')
    expect(languageTag('sr-Latn')).toBe('SR')
  })

  it('gives a bare language in capitals', () => {
    expect(languageTag('en')).toBe('EN')
  })

  it('falls back to the capitals of the text when it is not a language tag', () => {
    expect(languageTag('%%')).toBe('%%')
  })
})
