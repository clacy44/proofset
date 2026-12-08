import { useEffect, useId, useRef, useState } from 'react'
import { translateWords } from '../../api/catalogues'
import { isAbortError } from '../../api/http'
import type { TranslateResponse } from '../../api/types'
import { errorText } from '../../shared/errors'
import { languageName } from '../../shared/languages'
import { Button, ConfirmSheet, Icon } from '../../ui'
import type { Writer } from '../../design/designModel'
import type { BriefDraft } from './brief'
import {
  FIELD_LABELS,
  markedFields,
  snapshotOf,
  translateAvailability,
  translateRequest,
  TRANSLATE_WORDS,
  wordsToReplace,
  type WrittenField
} from './translation'
import './translate.css'

/** What the last call did to a language, as the strip tells it: the sentence with the measured time, the counts the provider sent, and the model. */
export interface TranslateNote {
  sentence: string
  usage?: string
  model: string
}

export interface TranslateStripProps {
  draft: BriefDraft
  /** The language to write: never the base language. */
  locale: string
  writer: Writer
  /** What the last call did to this language, kept by the form while the language is open. */
  last: TranslateNote | undefined
  /** The answer came, with the words each field held when the call was sent: the form applies it to the draft as it is then, and keeps a field the person changed while it was coming. */
  onWritten: (answer: TranslateResponse, sent: Record<WrittenField, string>) => void
  /** A person confirmed the words that were marked. */
  onConfirm: () => void
}

/**
 * Where a person types a translation: one action, "Write in <language> with Gemini". It asks the studio to adapt the English words for the market and
 * the brand's tone, and the answer fills the form as a draft that is marked until it is confirmed or edited. With no Gemini key the action is disabled and
 * says why, as the layout maker does. What it says afterwards is what was measured: the lines written, the time, and the counts the provider sent.
 */
export function TranslateStrip({ draft, locale, writer, last, onWritten, onConfirm }: TranslateStripProps) {
  const why = useId()
  const language = languageName(locale)
  const can = translateAvailability({ writer, draft, locale })
  const marked = markedFields(draft, locale)
  const [busy, setBusy] = useState(false)
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState<string>()
  const abort = useRef<AbortController | undefined>(undefined)
  // The call finishes some time after it was asked: it reads the draft and the form's handler as they are then.
  const latest = useRef({ draft, onWritten })
  latest.current = { draft, onWritten }
  const replaced = wordsToReplace(draft, locale)

  // Leaving the language (or the page) stops the call: nothing arrives in a form the person has left.
  useEffect(() => () => abort.current?.abort(), [])

  const run = async () => {
    const ctl = new AbortController()
    abort.current = ctl
    setBusy(true)
    setError(undefined)
    try {
      const sent = latest.current.draft
      const answer = await translateWords(translateRequest(sent, locale), { signal: ctl.signal })
      if (!ctl.signal.aborted) latest.current.onWritten(answer, snapshotOf(sent, locale))
    } catch (e) {
      if (!isAbortError(e) && !ctl.signal.aborted) setError(errorText(e))
    } finally {
      if (!ctl.signal.aborted) setBusy(false)
    }
  }
  // Words already in the language are replaced, so the person is asked first; an empty language is written at once.
  const ask = () => (replaced.length > 0 ? setAsking(true) : void run())

  const reason = !can.ready ? can.reason : undefined
  const names = (fields: readonly WrittenField[]) => fields.map((f) => FIELD_LABELS[f]).join(', ')

  return (
    <section
      className="tr"
      aria-label={'Write ' + language + ' with Gemini'}
      data-state={busy ? 'busy' : can.ready ? 'ready' : 'off'}
    >
      <div className="tr-row">
        <span className="tr-spark" aria-hidden="true">
          <Icon name="spark" size={16} strokeWidth={2} />
        </span>
        <p className="tr-lead">
          Adapted from the English words for the market, in the brand&rsquo;s tone. You edit it like anything you type.
        </p>
        <Button
          variant="secondary"
          size="sm"
          icon="spark"
          loading={busy}
          disabled={!can.ready}
          aria-describedby={!can.ready ? why : undefined}
          onClick={ask}
        >
          {busy ? TRANSLATE_WORDS.writing : 'Write in ' + language + ' with Gemini'}
        </Button>
      </div>
      {!can.ready && (reason || can.note) ? (
        <p className="tr-why" id={why}>
          {reason ? <b>{reason}</b> : null}
          {can.note ? <span>{can.note}</span> : null}
        </p>
      ) : null}
      {error ? (
        <p className="hint hint-error tr-error" role="alert">
          {error}
        </p>
      ) : null}
      {last && !busy ? (
        <p className="tr-done" aria-live="polite">
          <span>{last.sentence}</span>
          {last.usage ? <span className="tr-usage">{last.usage}</span> : null}
          <span className="tr-usage">{last.model}</span>
        </p>
      ) : null}
      {marked.length > 0 ? (
        <div className="tr-check">
          <span className="tr-unchecked">
            <b>{TRANSLATE_WORDS.unchecked}</b>
            <span>{names(marked)}</span>
          </span>
          <Button variant="quiet" size="sm" icon="check" onClick={onConfirm}>
            {TRANSLATE_WORDS.confirm}
          </Button>
        </div>
      ) : null}
      <ConfirmSheet
        open={asking}
        title={'Replace the ' + language + ' words?'}
        safe={{ label: 'Keep my words', onClick: () => setAsking(false) }}
        danger={{
          label: 'Replace with Gemini',
          onClick: () => {
            setAsking(false)
            void run()
          }
        }}
      >
        {'Gemini writes ' + names(replaced).toLowerCase() + ' again, and what is there now is replaced.'}
      </ConfirmSheet>
    </section>
  )
}
