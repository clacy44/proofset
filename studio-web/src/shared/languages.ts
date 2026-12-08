/*
 * Language and market names for people. A locale tag ("es-MX") is a file's word, never a person's: every screen shows
 * the name this module gives it. Every tag is named by the browser's own language data.
 */

/**
 * The language every campaign and every brand kit has: English, the locale "en". A brief's headline is written in it; every other
 * language is held in the brief's translations and copy. An English variant such as "en-GB" is a language of its own.
 */
export const BASE_LANGUAGE = 'en'

/** What the studio accepts as a language tag: two or three letters, then up to two more parts ("fr", "fr-CA", "zh-Hant-TW"). */
export const LANGUAGE_TAG_PATTERN = /^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,2}$/

const names: { language?: Intl.DisplayNames; standard?: Intl.DisplayNames; region?: Intl.DisplayNames } = {}

/** The browser's English names, made once. Undefined where the browser has no DisplayNames at all. */
function displayNames() {
  try {
    names.language ??= new Intl.DisplayNames(['en'], { type: 'language', fallback: 'none' })
    names.standard ??= new Intl.DisplayNames(['en'], {
      type: 'language',
      languageDisplay: 'standard',
      fallback: 'none'
    })
    return names as Required<typeof names>
  } catch {
    return undefined
  }
}

/** A name from DisplayNames, or undefined when it has none (it throws for a few odd tags). */
function nameOf(dn: Intl.DisplayNames, code: string): string | undefined {
  try {
    return dn.of(code) || undefined
  } catch {
    return undefined
  }
}

/** The tag in its canonical casing ("es-mx" is "es-MX"), or undefined when it is not a language tag at all. Spaces round it are ignored. */
export function canonicalTag(tag: string): string | undefined {
  try {
    return Intl.getCanonicalLocales(tag.trim())[0]
  } catch {
    return undefined
  }
}

/**
 * The name of a language as a person says it, or undefined when the tag is malformed or this browser has no name for it. A place
 * that lists languages uses this, so a tag is never shown as if it were a name.
 */
export function knownLanguageName(locale: string): string | undefined {
  const tag = canonicalTag(locale)
  const dn = displayNames()
  if (!tag || !dn) return undefined
  const [language = '', ...rest] = tag.split('-')
  // The browser's own "standard" form is "Spanish (Argentina)"; it is undefined for a tag it cannot name in full.
  return rest.length === 0 ? nameOf(dn.language, language) : nameOf(dn.standard, tag)
}

/** The language alone ("es-MX" is "Spanish"), or undefined when the tag is malformed or this browser has no name for its language. */
export function knownLanguageShort(locale: string): string | undefined {
  const tag = canonicalTag(locale)
  const dn = displayNames()
  return tag && dn ? nameOf(dn.language, tag.split('-')[0] ?? '') : undefined
}

/**
 * The name of a language as a person says it: "English", "Spanish (Mexico)", "Portuguese (Brazil)". A bare language
 * gives the bare name. A tag that is malformed, or that the browser has no name for, comes back unchanged: showing the
 * tag is better than showing a wrong name. (A list of languages asks {@link knownLanguageName} instead and leaves such a tag out.)
 */
export const languageName = (locale: string): string => knownLanguageName(locale) ?? locale

/** The language alone, for tight places: "es-MX" is "Spanish". Unknown or malformed tags come back unchanged. */
export const languageShort = (locale: string): string => knownLanguageShort(locale) ?? locale
