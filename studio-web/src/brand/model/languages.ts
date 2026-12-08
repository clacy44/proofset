/** The languages of a brand kit and their word lists and ad copy. */
import type { AdCopy, BrandInput } from '../../api/types'
import { BASE_LANGUAGE, canonicalTag, LANGUAGE_TAG_PATTERN, languageName } from '../../shared/languages'
import { isRightToLeft, LANGUAGE_TAGS, languageOptions } from '../../shared/languageList'

/** Order of the names a person reads, compared in the interface's own language (English), never by the tag ('es-ES' comes before 'fr-FR' by tag, but French comes before Spanish by name). */
export const byLanguageName = (a: string, b: string): number =>
  languageName(a).localeCompare(languageName(b), 'en') || a.localeCompare(b)

/** The languages of a kit, English first and then by the name a person reads: those with a button text or legal line, and those with words of their own. */
export function brandLanguages(brand: BrandInput): string[] {
  const others = new Set([...Object.keys(brand.adCopy), ...Object.keys(brand.prohibitedWordsByLocale)])
  others.delete(BASE_LANGUAGE)
  return [BASE_LANGUAGE, ...[...others].sort(byLanguageName)]
}

/** The tags "Add language" offers: every language the studio lists (English variants too) that the kit does not have yet, in the order of the names shown. */
export function addableLanguages(brand: BrandInput): string[] {
  return languageOptions(brandLanguages(brand)).map((o) => o.tag)
}

/** A language as the add menu lists it: the tag the kit keeps it under, and the name a person reads. */
export interface LanguageChoice {
  tag: string
  name: string
}

/**
 * The languages the add menu shows for what was typed: those whose name or tag holds every word of it, the ones that start
 * with it first, then by name. Nothing typed gives every language the kit does not have.
 */
export function languageChoices(brand: BrandInput, query: string): LanguageChoice[] {
  const all = languageOptions(brandLanguages(brand))
  const typed = query.trim().toLowerCase()
  const words = typed.split(/[\s,]+/).filter(Boolean)
  if (words.length === 0) return all
  const hits = all.filter((o) => {
    const text = (o.name + ' ' + o.tag).toLowerCase()
    return words.every((w) => text.includes(w))
  })
  const rank = (o: LanguageChoice) =>
    o.name.toLowerCase().startsWith(typed) || o.tag.toLowerCase().startsWith(typed) ? 0 : 1
  return hits.sort((a, b) => rank(a) - rank(b))
}

/** What a typed tag is, when it is a well-formed one the list does not already show: one to add, one the kit has, or one written right to left (never offered). */
export type TypedLanguage = { kind: 'new' | 'taken' | 'right-to-left'; tag: string; name: string }

/** The typed text read as a language tag; undefined when it is not one, or when it is one the list offers (the list shows it). A listed tag the browser has no name for is not shown in the list, so it comes back here as one to add. */
export function typedLanguage(brand: BrandInput, query: string): TypedLanguage | undefined {
  const text = query.trim()
  if (!LANGUAGE_TAG_PATTERN.test(text)) return undefined
  const tag = canonicalTag(text)
  if (!tag || !LANGUAGE_TAG_PATTERN.test(tag)) return undefined
  const named = { tag, name: languageName(tag) }
  if (brandLanguages(brand).some((l) => l.toLowerCase() === tag.toLowerCase())) return { kind: 'taken', ...named }
  if (isRightToLeft(tag)) return { kind: 'right-to-left', ...named }
  // A tag the platform cannot name is not offered, unless it is one the studio lists: that tag is left out of the list (it has no name), so typing it adds it.
  if (named.name === tag && !LANGUAGE_TAGS.some((l) => l.toLowerCase() === tag.toLowerCase())) return undefined
  return languageOptions(brandLanguages(brand)).some((o) => o.tag === tag) ? undefined : { kind: 'new', ...named }
}

/** What the add menu offers for what was typed: the list's matches, then the typed tag last when the list lacks it and the platform can name it. */
export function addOptions(brand: BrandInput, query: string): (LanguageChoice & { typed?: boolean })[] {
  const t = typedLanguage(brand, query)
  return [...languageChoices(brand, query), ...(t?.kind === 'new' ? [{ tag: t.tag, name: t.name, typed: true }] : [])]
}

/** The words to avoid of one language, or of every language ('all'). */
export const wordsOf = (brand: BrandInput, language: string): string[] =>
  language === 'all' ? brand.prohibitedWords : (brand.prohibitedWordsByLocale[language] ?? [])

/** The words to avoid set for one language, or for every language ('all'). An emptied list of a language the kit holds elsewhere is dropped. */
export function withWords(brand: BrandInput, language: string, words: string[]): BrandInput {
  if (language === 'all') return { ...brand, prohibitedWords: words }
  const byLocale = { ...brand.prohibitedWordsByLocale }
  const heldElsewhere = language === BASE_LANGUAGE || language in brand.adCopy
  if (words.length === 0 && heldElsewhere) delete byLocale[language]
  else byLocale[language] = words
  return { ...brand, prohibitedWordsByLocale: byLocale }
}

/** The button text or legal line of a language, '' when there is none. */
export const copyOf = (brand: BrandInput, language: string, field: keyof AdCopy): string =>
  brand.adCopy[language]?.[field] ?? ''

/**
 * Sets the button text or legal line of a language. A blank one is no default at all: it is left out, never kept as ''.
 * An entry that ends up empty is dropped unless it is what keeps the language in the kit.
 */
export function withCopy(brand: BrandInput, language: string, field: keyof AdCopy, value: string): BrandInput {
  const entry: AdCopy = { ...brand.adCopy[language] }
  if (value.trim() === '') delete entry[field]
  else entry[field] = value
  const adCopy = { ...brand.adCopy }
  const keeps = language !== BASE_LANGUAGE && !(language in brand.prohibitedWordsByLocale)
  if (Object.keys(entry).length === 0 && !keeps) delete adCopy[language]
  else adCopy[language] = entry
  return { ...brand, adCopy }
}

/** Adds a language with nothing set yet. */
export function withLanguage(brand: BrandInput, language: string): BrandInput {
  return brand.adCopy[language] ? brand : { ...brand, adCopy: { ...brand.adCopy, [language]: {} } }
}

/** Takes a language out: its button text, its legal line and its words to avoid. */
export function withoutLanguage(brand: BrandInput, language: string): BrandInput {
  const adCopy = { ...brand.adCopy }
  delete adCopy[language]
  const byLocale = { ...brand.prohibitedWordsByLocale }
  delete byLocale[language]
  return { ...brand, adCopy, prohibitedWordsByLocale: byLocale }
}
