import { useRef, useState, type ReactNode } from 'react'
import type { BrandView, TranslateResponse } from '../../api/types'
import { languageName } from '../../shared/languages'
import { cx, Icon, MenuButton, Field, SegmentedControl, Switch, TextArea } from '../../ui'
import type { Writer } from '../../design/designModel'
import { writerLine } from '../../design/layoutModel'
import {
  avoidWordsLine,
  COPY_LIMITS,
  EMPTY_COPY,
  findProhibited,
  formLocales,
  headlineOf,
  isBaseLanguage,
  isEnglish,
  withHeadline,
  wordsForLocale,
  type BriefDraft,
  type CopyDraft
} from './brief'
import { FIELD_IDS } from './briefFocus'
import { copyLanguageLabel } from './briefSummary'
import { translationKey } from './problems'
import { TranslateStrip, type TranslateNote } from './TranslateStrip'
import {
  applyWritten,
  confirmed,
  edited,
  isMarked,
  isWrittenField,
  TRANSLATE_WORDS,
  usageLine,
  wroteSentence,
  type WrittenField
} from './translation'

export interface CopyFieldsProps {
  draft: BriefDraft
  brand: BrandView | undefined
  problems: Record<string, string[]>
  onChange: (next: BriefDraft) => void
  /** The language being edited (the form owns it, so a link can choose it). */
  locale: string
  onLocale: (locale: string) => void
  /** A field was left: its problem may now be shown. */
  onTouch: (fieldKey: string) => void
  /** Whether Gemini can be asked to write a language (the studio's providers, read once by the page). */
  writer: Writer
}

/** The line under a field whose text uses words the brand kit prohibits: a warning (amber, with its icon), not help. It is advice; the brief still saves. */
function Avoid({ hits }: { hits: string[] }) {
  return (
    <span className="bf-avoid">
      <Icon name="warn" size={13} strokeWidth={2.2} />
      {avoidWordsLine(hits)}
    </span>
  )
}

/** Up to this many languages are a row of segments; more are a menu. */
export const SEGMENTS_MAX = 3

interface LanguageSwitchProps {
  locales: readonly string[]
  locale: string
  draft: BriefDraft
  onLocale: (locale: string) => void
}

/** The language being written: the segments of a short list, the menu of a long one. Each is named, and a language with no headline says "not made". */
function LanguageSwitch({ locales, locale, draft, onLocale }: LanguageSwitchProps) {
  const labelOf = (l: string) => copyLanguageLabel(l, headlineOf(draft, l))
  if (locales.length <= SEGMENTS_MAX)
    return (
      <SegmentedControl
        label="Language"
        size="sm"
        value={locale}
        options={locales.map((l) => ({ value: l, label: labelOf(l) }))}
        onChange={onLocale}
      />
    )
  return (
    <MenuButton
      trigger="button"
      label={'Language: ' + languageName(locale)}
      className="bf-langmenu"
      items={locales.map((l) => ({ label: labelOf(l), checked: l === locale, onSelect: () => onLocale(l) }))}
    >
      {labelOf(locale)}
    </MenuButton>
  )
}

/** The line under a field whose words Gemini wrote and nobody has checked: the one sign that the words are a draft. */
function Unchecked() {
  return (
    <span className="tr-gem">
      <Icon name="spark" size={13} strokeWidth={2} />
      {TRANSLATE_WORDS.unchecked}
    </span>
  )
}

/** What the last call to Gemini did to one language: the sentence under the strip, and the reason each field it asked for was left empty. */
interface Written {
  note: TranslateNote
  problems: Partial<Record<WrittenField, string>>
}

/** The words of the campaign, one language at a time: headline, supporting line, button text, legal line and badge. */
export function CopyFields({
  draft,
  brand,
  problems,
  onChange,
  locale: wanted,
  onLocale,
  onTouch,
  writer
}: CopyFieldsProps) {
  const locales = formLocales(draft)
  const locale = locales.includes(wanted) ? wanted : locales[0]!
  const copy: CopyDraft = draft.copy[locale] ?? EMPTY_COPY
  const words = brand ? wordsForLocale(brand.brand, locale) : []
  const [written, setWritten] = useState<Record<string, Written>>({})
  const mine = written[locale]
  // The answer of Gemini arrives some time after it was asked: it is applied to the draft as it is then, and a field changed meanwhile keeps its words.
  const current = useRef(draft)
  current.current = draft

  /** A person typed in `field`: the words are theirs now, so the mark and the reason it was left empty both go, and no other field changes. */
  const typed = (next: BriefDraft, field: WrittenField): BriefDraft => {
    if (mine?.problems[field] !== undefined)
      setWritten((w) => ({
        ...w,
        [locale]: { ...w[locale]!, problems: { ...w[locale]!.problems, [field]: undefined } }
      }))
    return edited(next, locale, field)
  }
  const patch = (p: Partial<CopyDraft>) => {
    let next: BriefDraft = { ...draft, copy: { ...draft.copy, [locale]: { ...copy, ...p } } }
    for (const key of Object.keys(p)) if (isWrittenField(key)) next = typed(next, key)
    onChange(next)
  }
  const headline = headlineOf(draft, locale)
  const setHeadline = (v: string) => onChange(typed(withHeadline(draft, locale, v), 'headline'))
  const onWritten = (answer: TranslateResponse, sent: Record<WrittenField, string>) => {
    const applied = applyWritten(current.current, locale, answer, sent)
    onChange(applied.draft)
    const note: TranslateNote = {
      sentence: wroteSentence(answer, applied.lines),
      usage: usageLine(answer.usage),
      model: writerLine(answer.provider, answer.model)
    }
    setWritten((w) => ({ ...w, [locale]: { note, problems: applied.problems } }))
  }
  /** The mark, the reason it was left empty, and the warning about words to avoid, as the one line under a field. */
  const helpOf = (field: WrittenField, text: string): ReactNode => {
    const warning = note(text)
    return isMarked(draft, locale, field) ? (
      <>
        <Unchecked />
        {warning ? <> {warning}</> : null}
      </>
    ) : (
      warning
    )
  }
  const emptied = (field: WrittenField): string | undefined =>
    mine?.problems[field]
      ? mine.problems[field] === TRANSLATE_WORDS.kept
        ? TRANSLATE_WORDS.kept
        : 'Left empty. ' + mine.problems[field]
      : undefined
  const writtenClass = (field: WrittenField, text: string) =>
    cx(warn(text), isMarked(draft, locale, field) && 'field-written')
  const headlineKey = isBaseLanguage(locale) ? 'message' : translationKey(locale)
  const headlineError = problems[headlineKey]?.[0]
  const hitsOf = (text: string) => findProhibited(text, words)
  const note = (text: string) => (hitsOf(text).length > 0 ? <Avoid hits={hitsOf(text)} /> : undefined)
  // The box of such a field is marked too, so the line is not the only sign.
  const warn = (text: string) => (hitsOf(text).length > 0 ? 'field-warn' : undefined)
  const badge = copy.badge.join('\n')
  const approved = brand?.meta.approvedMessaging.filter((l) => l.trim() !== '') ?? []

  // The line goes in as typing would, so the field's own undo takes it back; where the browser cannot, it is set directly.
  const useLine = (line: string) => {
    const el = document.getElementById(FIELD_IDS.headline) as HTMLInputElement | null
    if (!el) return setHeadline(line)
    el.focus()
    el.select()
    const done = typeof document.execCommand === 'function' && document.execCommand('insertText', false, line)
    if (!done || el.value !== line) setHeadline(line)
  }

  return (
    <div className="bf-copy">
      {locales.length > 1 ? (
        <LanguageSwitch locales={locales} locale={locale} draft={draft} onLocale={onLocale} />
      ) : null}
      {isEnglish(locale) ? null : (
        <TranslateStrip
          key={locale}
          draft={draft}
          locale={locale}
          writer={writer}
          last={mine?.note}
          onWritten={onWritten}
          onConfirm={() => onChange(confirmed(draft, locale))}
        />
      )}
      <div className="bf-headline">
        <Field
          id={FIELD_IDS.headline}
          label="Headline"
          maxLength={COPY_LIMITS.headline}
          value={headline}
          onChange={(e) => setHeadline(e.target.value)}
          onBlur={() => onTouch(headlineKey)}
          error={headlineError ?? emptied('headline')}
          help={helpOf('headline', headline)}
          className={writtenClass('headline', headline)}
        />
        {approved.length > 0 ? (
          <MenuButton
            trigger="button"
            label="Approved lines"
            items={approved.map((line) => ({ label: line, onSelect: () => useLine(line) }))}
            className="bf-lines"
          >
            Approved lines
          </MenuButton>
        ) : null}
      </div>
      <div className="bf-two">
        <Field
          id={FIELD_IDS.supporting}
          label="Supporting line"
          optional
          maxLength={COPY_LIMITS.subheadline}
          value={copy.subheadline}
          onChange={(e) => patch({ subheadline: e.target.value })}
          error={emptied('subheadline')}
          help={helpOf('subheadline', copy.subheadline)}
          className={writtenClass('subheadline', copy.subheadline)}
        />
        <Field
          id={FIELD_IDS.eyebrow}
          label="Eyebrow"
          optional
          maxLength={COPY_LIMITS.eyebrow}
          value={copy.eyebrow}
          onChange={(e) => patch({ eyebrow: e.target.value })}
          placeholder="New this season"
          error={emptied('eyebrow')}
          help={helpOf('eyebrow', copy.eyebrow)}
          className={writtenClass('eyebrow', copy.eyebrow)}
        />
      </div>
      <div className="bf-two">
        <Field
          id={FIELD_IDS.button}
          label="Button text"
          optional
          maxLength={COPY_LIMITS.cta}
          value={copy.cta}
          onChange={(e) => patch({ cta: e.target.value })}
          placeholder="Find a store"
          error={emptied('cta')}
          help={helpOf('cta', copy.cta)}
          className={writtenClass('cta', copy.cta)}
        />
        <TextArea
          id={FIELD_IDS.badge}
          label="Badge"
          optional
          info={'A round sticker on the creative. One line per row, up to ' + COPY_LIMITS.badgeLines + ' lines.'}
          rows={2}
          value={badge}
          onChange={(e) =>
            patch({
              badge: e.target.value
                .split('\n')
                .slice(0, COPY_LIMITS.badgeLines)
                .map((l) => l.slice(0, COPY_LIMITS.badgeLine))
            })
          }
          placeholder={'New\nIn stores now'}
          error={emptied('badge')}
          help={helpOf('badge', badge)}
          className={writtenClass('badge', badge)}
        />
      </div>
      <TextArea
        id={FIELD_IDS.legal}
        label="Legal line"
        rows={2}
        maxLength={COPY_LIMITS.legal}
        value={copy.legal}
        onChange={(e) => patch({ legal: e.target.value })}
        placeholder="Small print, such as a disclaimer"
        error={emptied('legal')}
        help={helpOf('legal', copy.legal)}
        className={writtenClass('legal', copy.legal)}
      />
      <Switch
        checked={copy.legalRequired}
        onChange={(v) => patch({ legalRequired: v })}
        label="Legal line required"
        description="A creative without it is marked To fix. A size with no room for it fails."
      />
    </div>
  )
}
