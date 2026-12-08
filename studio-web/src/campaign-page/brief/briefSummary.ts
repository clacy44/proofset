/*
 * The short words the form says about itself: a market with its language, a part's one-line summary, and the state of
 * each language of the copy. Pure functions of the draft, so the form and its tests share them.
 */
import { BASE_LANGUAGE, languageName, languageShort } from '../../shared/languages'
import { formLocales, isBaseLanguage, type BriefDraft, type PartKey } from './brief'
import { plural } from '../../shared/text'

/**
 * The languages of a campaign in a few words, for a line that has little room: "English" when it is the only one, the other language's
 * name when there are two ("Spanish"; with its region when it would read like English), "3 languages" from three up.
 */
export function languagesWords(locales: readonly string[]): string {
  const [first = BASE_LANGUAGE, second] = locales
  if (locales.length > 2) return locales.length + ' languages'
  if (second === undefined) return languageName(first)
  const short = languageShort(second)
  return short === languageShort(first) ? languageName(second) : short
}

/** A market in a few words: "Mexico \u00b7 Spanish". */
export const marketWords = (region: string, locales: readonly string[]): string =>
  region + ' \u00b7 ' + languagesWords(locales)

/** A language of the copy, with its state: "Spanish (Mexico) \u00b7 not made" (the last two words kept together) until it has a headline. The base language is always made. */
export function copyLanguageLabel(locale: string, headline: string): string {
  const name = languageName(locale)
  return isBaseLanguage(locale) || headline.trim() !== '' ? name : name + ' \u00b7 not\u00a0made'
}

export interface PartSummary {
  text: string
  /** Nothing has been said for the part yet. */
  empty: boolean
}

export interface SummaryContext {
  brandName?: string
  templateName?: string
}

/** One line for a closed part's header. */
export function partSummary(part: PartKey, d: BriefDraft, ctx: SummaryContext): PartSummary {
  switch (part) {
    case 'campaign':
      return d.region.trim() === ''
        ? { text: 'No market yet', empty: true }
        : { text: marketWords(d.region.trim(), formLocales(d)), empty: false }
    case 'brand':
      return ctx.brandName ? { text: ctx.brandName, empty: false } : { text: 'Choose one', empty: true }
    case 'products':
      return d.products.length === 0
        ? { text: 'None yet', empty: true }
        : { text: plural(d.products.length, 'product'), empty: false }
    case 'copy': {
      const headline = d.message.trim()
      return headline ? { text: headline, empty: false } : { text: 'No headline yet', empty: true }
    }
    case 'template': {
      const sizes = d.formatIds.length === 0 ? 'No sizes' : plural(d.formatIds.length, 'size')
      return { text: [ctx.templateName, sizes].filter(Boolean).join(' \u00b7 '), empty: d.formatIds.length === 0 }
    }
  }
}
