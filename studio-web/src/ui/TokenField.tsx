import { useEffect, useId, useRef, useState, type ClipboardEvent, type KeyboardEvent, type ReactNode } from 'react'
import { cx } from './cx'
import { prefersReducedMotion } from './motion'
import { Icon } from './icons'
import {
  addTokens,
  announceAdd,
  announceRemove,
  chipKeyAction,
  describeChips,
  focusAfterRemove,
  hasSeparator,
  inputKeyAction,
  isRefusal,
  takeFromText,
  type AddOutcome
} from './tokenModel'
import './field.css'
import './tokenfield.css'

export interface TokenFieldProps {
  /** The caption above the field, in sentence case. It is the accessible name of the field. */
  label: string
  /**
   * The words now. Update them right away in onChange, even when you also save to a server: the field builds each add
   * and remove on the last list it handed out, so two quick edits both land, but a parent that refuses an edit by not
   * updating leaves that edit in the field's memory until values changes.
   */
  values: readonly string[]
  onChange: (next: string[]) => void
  /** Shown while there are no chips. */
  placeholder?: string
  /** At most this many chips; a count shows beside the label. */
  max?: number
  /** At most this many characters in one chip. A longer word is not added, and the text stays with a line saying so. */
  maxLength?: number
  /**
   * A comma ends a word, as Enter does (the default). False for a field of sentences: only Enter or a line break
   * ends a word, a comma is an ordinary character, and a paste is split at line breaks only.
   */
  splitOnComma?: boolean
  /** The title (tooltip) of a chip: what the word means. */
  describe?: (value: string) => string | undefined
  disabled?: boolean
  /** Something after the label: a small help button, a "Saved" mark. */
  info?: ReactNode
  /** One sentence under the field. */
  help?: ReactNode
  className?: string
}

/** What was last said: its text, whether it is a refusal that shows, and a counter so the same words are heard again. */
interface Said {
  text: string
  show: boolean
  n: number
}

/** A brief pulse on a chip that was typed again: a nudge in size and a wash of colour, only a wash when motion is reduced. */
function pulse(el: HTMLElement | null | undefined) {
  if (!el || typeof el.animate !== 'function') return
  const still = prefersReducedMotion()
  el.animate(
    still
      ? [{ backgroundColor: 'var(--select-wash)' }, { backgroundColor: 'var(--select-wash)', offset: 0.6 }, {}]
      : [
          { transform: 'scale(1)' },
          { transform: 'scale(1.08)', backgroundColor: 'var(--select-wash)', offset: 0.35 },
          { transform: 'scale(1)' }
        ],
    { duration: 420, easing: 'cubic-bezier(0.2, 0.8, 0.2, 1)' }
  )
}

/**
 * A field of chips that you type into: Enter or a comma (unless splitOnComma is false) makes a chip, pasting a list makes one chip a part, and there
 * is no Add button. Backspace on an empty field selects the last chip and again removes it; the arrow keys move
 * through the chips and Delete removes the one in focus. A word already there (any case) is not added twice: its chip
 * pulses once. It never submits a form.
 */
export function TokenField({
  label,
  values,
  onChange,
  placeholder,
  max,
  maxLength,
  splitOnComma = true,
  describe,
  disabled,
  info,
  help,
  className
}: TokenFieldProps) {
  const id = useId()
  const box = useRef<HTMLDivElement>(null)
  // The last list handed to onChange: an edit made before the parent has answered builds on it, not on a stale prop.
  const latest = useRef(values)
  const prevValues = useRef(values)
  if (values !== prevValues.current) {
    latest.current = values
    prevValues.current = values
  }
  const [text, setText] = useState('')
  const [said, setSaid] = useState<Said>({ text: '', show: false, n: 0 })
  const input = useRef<HTMLInputElement>(null)
  const chips = useRef(new Map<number, HTMLElement>())
  const focusNext = useRef<{ type: 'chip'; index: number } | { type: 'input' } | null>(null)
  const pulseNext = useRef<string | null>(null)
  const limits = { max, maxLength }

  // Moving the focus and pulsing wait for the chips to be drawn again.
  useEffect(() => {
    const to = focusNext.current
    focusNext.current = null
    if (to?.type === 'chip') chips.current.get(to.index)?.focus()
    else if (to?.type === 'input') input.current?.focus()
    const dup = pulseNext.current
    pulseNext.current = null
    if (dup !== null) {
      const at = values.indexOf(dup)
      if (at >= 0) pulse(chips.current.get(at))
    }
  })

  const say = (message: string, show = false) => setSaid((s) => ({ text: message, show, n: s.n + 1 }))

  /** Adds the parts; returns whether the typed text is used up (so the input can be cleared). */
  const add = (parts: string[]): AddOutcome => {
    const o = addTokens(latest.current, parts, limits)
    if (o.added.length > 0) {
      latest.current = o.next
      onChange(o.next)
    }
    if (o.duplicates.length > 0) pulseNext.current = o.duplicates[0]!
    const message = announceAdd(o, limits)
    if (message) say(message, isRefusal(o))
    return o
  }

  const commitText = () => {
    const parts = takeFromText(text, true, splitOnComma).parts
    if (parts.length === 0) {
      setText('')
      return
    }
    const o = add(parts)
    // a refusal keeps what was typed, so nothing a person wrote is thrown away unseen
    if (!isRefusal(o)) setText('')
  }

  const removeAt = (index: number, then: 'chip' | 'input') => {
    const value = values[index]
    if (value === undefined) return
    // by the word, not the place: an edit still waiting for its answer may have moved the places
    const at = latest.current.indexOf(value)
    if (at < 0) return
    const next = latest.current.filter((_, i) => i !== at)
    latest.current = next
    onChange(next)
    say(announceRemove(value))
    focusNext.current = then === 'input' ? { type: 'input' } : focusAfterRemove(index, values.length - 1)
  }

  const onInputKey = (e: KeyboardEvent<HTMLInputElement>) => {
    const action = inputKeyAction({
      key: e.key,
      text,
      selectionStart: e.currentTarget.selectionStart,
      selectionEnd: e.currentTarget.selectionEnd,
      composing: e.nativeEvent.isComposing,
      repeat: e.repeat,
      count: values.length,
      splitOnComma
    })
    if (action === 'commit') {
      e.preventDefault() // never a form's Enter, never a comma in a chip
      commitText()
    } else if (action === 'selectLast') {
      e.preventDefault()
      chips.current.get(values.length - 1)?.focus()
    }
  }

  const onInputChange = (value: string) => {
    if (!hasSeparator(value, splitOnComma)) {
      setText(value)
      if (said.show) say('')
      return
    }
    // a separator typed on a keyboard that sends no key name, or dropped in by other means
    const { parts, rest } = takeFromText(value, false, splitOnComma)
    const o = add(parts)
    setText(isRefusal(o) ? value : rest)
  }

  const onPaste = (e: ClipboardEvent<HTMLInputElement>) => {
    const pasted = e.clipboardData.getData('text')
    if (!hasSeparator(pasted, splitOnComma)) return // one word: let it land in the input like any text
    e.preventDefault()
    const el = e.currentTarget
    const from = el.selectionStart ?? text.length
    const to = el.selectionEnd ?? from
    const whole = text.slice(0, from) + pasted + text.slice(to)
    const o = add(takeFromText(whole, true, splitOnComma).parts)
    setText(isRefusal(o) ? whole : '')
  }

  const onChipKey = (e: KeyboardEvent<HTMLElement>, index: number) => {
    const action = chipKeyAction(e.key, index, values.length, e.repeat)
    if (action) {
      e.preventDefault()
      if (action.type === 'remove') removeAt(index, 'chip')
      else if (action.type === 'chip') chips.current.get(action.index)?.focus()
      else input.current?.focus()
      return
    }
    // typing while a chip is selected goes on in the input
    if (e.key.length === 1 && !e.ctrlKey && !e.metaKey && !e.altKey) input.current?.focus()
  }

  const full = max !== undefined && values.length >= max
  const seen = new Map<string, number>()
  return (
    <div className={cx('field', 'tf', disabled && 'tf-disabled', className)}>
      <div className="lbl tf-top">
        <span className="tf-name">
          <label htmlFor={id}>{label}</label>
          {info ? <span className="tf-info">{info}</span> : null}
        </span>
        {max !== undefined ? (
          <span className={cx('cnt', full && 'hot')} aria-hidden="true">
            {values.length}/{max}
          </span>
        ) : null}
      </div>
      <div
        ref={box}
        className="tf-box"
        onBlur={(e) => {
          // The focus moving between the input and a chip of this field (Left, Backspace) is not leaving it: nothing is committed.
          if (e.relatedTarget instanceof Node && box.current?.contains(e.relatedTarget)) return
          // What was typed and left is a chip, not lost.
          if (text.trim()) commitText()
        }}
        onMouseDown={(e) => {
          // a click on the empty part of the box is a click in the input
          if (e.target === e.currentTarget && !disabled) {
            e.preventDefault()
            input.current?.focus()
          }
        }}
      >
        {values.map((v, i) => {
          const lower = v.toLowerCase()
          const nth = seen.get(lower) ?? 0
          seen.set(lower, nth + 1)
          return (
            <span
              key={lower + '#' + nth}
              ref={(el) => {
                if (el) chips.current.set(i, el)
                else chips.current.delete(i)
              }}
              className="tf-chip"
              role="group"
              aria-label={v}
              title={describe?.(v)}
              tabIndex={disabled ? undefined : -1}
              onKeyDown={disabled ? undefined : (e) => e.target === e.currentTarget && onChipKey(e, i)}
            >
              <span className="tf-text">{v}</span>
              <button
                type="button"
                className="tf-x"
                tabIndex={-1}
                disabled={disabled}
                aria-label={'Remove ' + v}
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => removeAt(i, 'input')}
              >
                <Icon name="x" size={12} strokeWidth={2} />
              </button>
            </span>
          )
        })}
        <input
          ref={input}
          id={id}
          className="tf-input"
          type="text"
          value={text}
          disabled={disabled}
          placeholder={values.length === 0 ? placeholder : undefined}
          autoComplete="off"
          autoCapitalize="off"
          spellCheck={false}
          enterKeyHint="done"
          aria-describedby={id + '-chips' + (help ? ' ' + id + '-help' : '')}
          onChange={(e) => onInputChange(e.target.value)}
          onKeyDown={onInputKey}
          onPaste={onPaste}
        />
      </div>
      <span className="sr-only" id={id + '-chips'}>
        {describeChips(values)}
      </span>
      <p
        className={cx('tf-say', said.show && 'tf-say-show')}
        id={id + '-say'}
        role="status"
        aria-live="polite"
        aria-atomic="true"
      >
        {said.text + (said.n % 2 === 0 ? '' : '\u200b')}
      </p>
      {help ? (
        <p className="hint" id={id + '-help'}>
          {help}
        </p>
      ) : null}
    </div>
  )
}
