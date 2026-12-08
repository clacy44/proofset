/*
 * Writing a language with Gemini: what the form asks, what it does with the answer, and the mark that stays on words a model wrote until a
 * person confirms or edits them. Pure functions; the form and its tests share them.
 */
import type { ProviderInfo, TranslateRequest, TranslateResponse, TranslateUsage, TranslateWords } from '../../api/types'
import { LAYOUT_WORDS } from '../../design/layoutModel'
import { writerState, type Writer } from '../../design/designModel'
import { providerName } from '../../pictures/generateModel'
import { BASE_LANGUAGE } from '../../shared/languages'
import {
  emptyCopy,
  headlineOf,
  isBaseLanguage,
  isEnglish,
  withHeadline,
  type BriefDraft,
  type CopyDraft
} from './brief'
import { plural } from '../../shared/text'

/** The fields of one language that Gemini writes, by the names the studio gives them, in the order the form shows them. */
export const WRITTEN_FIELDS = ['headline', 'subheadline', 'eyebrow', 'cta', 'badge', 'legal'] as const
export type WrittenField = (typeof WRITTEN_FIELDS)[number]

/** What the form calls each field. */
export const FIELD_LABELS: Record<WrittenField, string> = {
  headline: 'Headline',
  subheadline: 'Supporting line',
  eyebrow: 'Eyebrow',
  cta: 'Button text',
  badge: 'Badge',
  legal: 'Legal line'
}

/** The words the form says itself about writing a language. */
export const TRANSLATE_WORDS = {
  unchecked: 'Written by Gemini, not yet checked',
  confirm: 'Mark as checked',
  needsKey: LAYOUT_WORDS.needsKey,
  needsKit: 'Choose a brand kit first',
  needsWords: 'Write the English words first',
  writing: 'Writing\u2026',
  kept: 'Kept your words: you changed this while Gemini was writing.'
} as const

export const isWrittenField = (name: string): name is WrittenField =>
  (WRITTEN_FIELDS as readonly string[]).includes(name)

const entryOf = (d: BriefDraft, locale: string): CopyDraft => d.copy[locale] ?? emptyCopy()

/** The words of the base language as the form holds them now, saved or not. */
export function sourceWords(d: BriefDraft): TranslateWords {
  const c = d.copy[BASE_LANGUAGE]
  return {
    headline: d.message,
    eyebrow: c?.eyebrow ?? '',
    subheadline: c?.subheadline ?? '',
    cta: c?.cta ?? '',
    legal: c?.legal ?? '',
    badge: (c?.badge ?? []).filter((l) => l.trim() !== '')
  }
}

/** The fields of the base language that hold words: what Gemini is asked to write. */
export function fieldsAsked(d: BriefDraft): WrittenField[] {
  const w = sourceWords(d)
  return WRITTEN_FIELDS.filter((f) => (f === 'badge' ? w.badge.length > 0 : w[f].trim() !== ''))
}

/** The body of POST /api/translations for `locale`: the English words, the market, the audience and the names of the products. */
export function translateRequest(d: BriefDraft, locale: string): TranslateRequest {
  return {
    brandId: d.brandId,
    targetLocale: locale,
    region: d.region,
    audience: d.audience,
    productNames: d.products.map((p) => p.name.trim()).filter((n) => n !== ''),
    source: sourceWords(d)
  }
}

/** The text a language holds in a field; the badge's lines are joined with line breaks. */
export function wordsOf(d: BriefDraft, locale: string, field: WrittenField): string {
  if (field === 'headline') return headlineOf(d, locale)
  const c = entryOf(d, locale)
  return field === 'badge' ? c.badge.join('\n') : c[field]
}

/** What each field of the language holds now, as it was when a call was sent: the words that a person may change while Gemini writes. */
export const snapshotOf = (d: BriefDraft, locale: string): Record<WrittenField, string> =>
  Object.fromEntries(WRITTEN_FIELDS.map((f) => [f, wordsOf(d, locale, f)])) as Record<WrittenField, string>

/** The fields Gemini would write that the language already holds words in: writing again replaces them, so the person is asked first. */
export function wordsToReplace(d: BriefDraft, locale: string): WrittenField[] {
  return fieldsAsked(d).filter((f) => wordsOf(d, locale, f).trim() !== '')
}

// ---------------------------------------------------------------- whether Gemini can be asked

export type TranslateAvailability =
  | { ready: true; model?: string }
  | {
      ready: false
      /** What to say beside the button; '' while that is not known yet. */ reason: string
      /** The studio's own sentence about the provider, when it gave one. */ note?: string
    }

/**
 * Whether Gemini can be asked to write `locale` now, and if not, the one reason to show. English is written by hand (the studio refuses it), so no action is
 * offered and nothing is said. The key comes next, as for the layout maker: with no Gemini key
 * nothing else a person does helps, and the studio's own note about the provider is shown as it was sent.
 */
export function translateAvailability(i: { writer: Writer; draft: BriefDraft; locale: string }): TranslateAvailability {
  if (isEnglish(i.locale)) return { ready: false, reason: '' }
  const gemini: ProviderInfo | undefined = i.writer.providers?.find((p) => p.id === 'gemini')
  if (i.writer.providers !== undefined && !gemini?.available)
    return { ready: false, reason: TRANSLATE_WORDS.needsKey, note: gemini?.note }
  // The state that is not known yet says nothing; a failed read lets the studio itself say no.
  if (writerState(i.writer) === 'loading') return { ready: false, reason: '' }
  if (i.draft.brandId === '') return { ready: false, reason: TRANSLATE_WORDS.needsKit }
  if (fieldsAsked(i.draft).length === 0) return { ready: false, reason: TRANSLATE_WORDS.needsWords }
  return { ready: true, model: gemini?.layoutModel }
}

// ---------------------------------------------------------------- the mark

/** The fields of a language that Gemini wrote and no person has confirmed or edited since. */
export function markedFields(d: BriefDraft, locale: string): WrittenField[] {
  const marked = d.copy[locale]?.machineTranslated ?? []
  return WRITTEN_FIELDS.filter((f) => marked.includes(f))
}

export const isMarked = (d: BriefDraft, locale: string, field: WrittenField): boolean =>
  markedFields(d, locale).includes(field)

/** [d] with the language's marks set to `fields` (none leaves the key out, so a language with none saves as it always did). A language with no copy entry gets one only when it has a mark. */
function withMarks(d: BriefDraft, locale: string, fields: readonly WrittenField[]): BriefDraft {
  const entry = d.copy[locale]
  if (!entry && fields.length === 0) return d
  const { machineTranslated: _old, ...rest } = entryOf(d, locale)
  return { ...d, copy: { ...d.copy, [locale]: fields.length > 0 ? { ...rest, machineTranslated: [...fields] } : rest } }
}

/** [d] after a person edited `field` of the language: the words are theirs now, so the mark leaves that field and no other. */
export function edited(d: BriefDraft, locale: string, field: WrittenField): BriefDraft {
  const marked = markedFields(d, locale)
  return marked.includes(field)
    ? withMarks(
        d,
        locale,
        marked.filter((f) => f !== field)
      )
    : d
}

/** [d] after a person confirmed the language's words: no field is marked. */
export const confirmed = (d: BriefDraft, locale: string): BriefDraft => withMarks(d, locale, [])

// ---------------------------------------------------------------- what the answer does to the form

export interface Applied {
  draft: BriefDraft
  /** The fields that were asked for and left empty, each with the reason the studio gave. */
  problems: Partial<Record<WrittenField, string>>
  /** The lines of text that were written (a badge counts each of its lines). */
  lines: number
}

function setWords(d: BriefDraft, locale: string, field: WrittenField, lines: readonly string[]): BriefDraft {
  if (field === 'headline') return withHeadline(d, locale, lines.join(' '))
  const entry = entryOf(d, locale)
  const next: CopyDraft = field === 'badge' ? { ...entry, badge: [...lines] } : { ...entry, [field]: lines.join(' ') }
  return { ...d, copy: { ...d.copy, [locale]: next } }
}

/**
 * The draft with the answer applied to the language: each field that was asked for gets the lines that passed the checks and is marked, or is left empty with
 * its reason. A field that was not asked for is not touched. The base language is never written (its words are what the others are written from).
 * When `sent` is given (the words of each field when the call was sent), a field whose words are not those any more was changed by a person while Gemini
 * wrote: it keeps its words and its mark, and says so.
 */
export function applyWritten(
  d: BriefDraft,
  locale: string,
  answer: TranslateResponse,
  sent?: Record<WrittenField, string>
): Applied {
  if (isBaseLanguage(locale)) return { draft: d, problems: {}, lines: 0 }
  let next = d
  const marked = new Set<WrittenField>(markedFields(d, locale))
  const problems: Applied['problems'] = {}
  let lines = 0
  for (const field of WRITTEN_FIELDS) {
    const got = answer.fields[field]
    if (!got) continue
    if (sent && wordsOf(d, locale, field) !== sent[field]) {
      problems[field] = TRANSLATE_WORDS.kept
      continue
    }
    const ok = got.lines.length > 0 && !got.problem
    if (ok) {
      lines += got.lines.length
      marked.add(field)
    } else {
      marked.delete(field)
      problems[field] = got.problem ?? 'Nothing was written.'
    }
    next = setWords(next, locale, field, ok ? got.lines : [])
  }
  return {
    draft: withMarks(
      next,
      locale,
      WRITTEN_FIELDS.filter((f) => marked.has(f))
    ),
    problems,
    lines
  }
}

// ---------------------------------------------------------------- what really happened, in words

/** Seconds with one decimal: "3.2 s". */
export const secondsOf = (ms: number): string => (Math.round(Math.max(0, ms) / 100) / 10).toFixed(1) + ' s'

const count = (n: number): string => n.toLocaleString('en-US')

/**
 * The counts the provider sent, as it sent them: "420 tokens in, 80 out, 12 thinking". A count it did not send is not said, nothing is added up, and
 * when it sent none the line is left out.
 */
export function usageLine(usage: TranslateUsage | undefined): string | undefined {
  if (!usage) return undefined
  const parts: string[] = []
  if (usage.inputTokens !== undefined)
    parts.push(count(usage.inputTokens) + (usage.inputTokens === 1 ? ' token in' : ' tokens in'))
  if (usage.outputTokens !== undefined)
    parts.push(
      count(usage.outputTokens) + (parts.length > 0 ? ' out' : usage.outputTokens === 1 ? ' token out' : ' tokens out')
    )
  if (usage.thoughtTokens !== undefined) parts.push(count(usage.thoughtTokens) + ' thinking')
  if (parts.length === 0 && usage.totalTokens !== undefined)
    parts.push(plural(usage.totalTokens, 'token', 'tokens') + ' in all')
  return parts.length > 0 ? parts.join(', ') : undefined
}

/** "Gemini wrote 5 lines in 3.2 s"; when nothing passed the checks, "Gemini answered in 3.2 s, but no line passed the checks". */
export function wroteSentence(answer: Pick<TranslateResponse, 'provider' | 'elapsedMs'>, lines: number): string {
  const who = providerName(answer.provider) || 'The model'
  return lines > 0
    ? who + ' wrote ' + plural(lines, 'line', 'lines') + ' in ' + secondsOf(answer.elapsedMs)
    : who + ' answered in ' + secondsOf(answer.elapsedMs) + ', but no line passed the checks'
}

/** "Headline: It had 41 characters, and the limit is 40.": a field left empty, with the studio's reason. */
export const problemLine = (field: WrittenField, reason: string): string => FIELD_LABELS[field] + ': ' + reason
