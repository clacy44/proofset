import { useEffect, useId, useRef, useState, type ReactNode, type Ref } from 'react'
import { cx, InfoTip, Switch, SegmentedControl, type Choice } from '../../ui'
import { useEditorEnv } from '../context'

/** A titled part of the inspector. */
export function Section({
  title,
  meta,
  info,
  children,
  className
}: {
  title: string
  meta?: ReactNode
  /** Behind a quiet "i" after the title. */ info?: ReactNode
  children: ReactNode
  className?: string
}) {
  return (
    <section className={cx('ed-sec', className)}>
      <header className="ed-sec-head">
        <h3>{title}</h3>
        {info ? <InfoTip label={title}>{info}</InfoTip> : null}
        {meta ? <span className="ed-sec-meta">{meta}</span> : null}
      </header>
      <div className="ed-sec-body">{children}</div>
    </section>
  )
}

/**
 * A labelled line of controls. `hint` is for what the person would otherwise run into (a limit, a consequence), in a few
 * words; `info` is for a sentence they may want once, behind a quiet "i" after the label.
 */
export function Row({
  label,
  children,
  hint,
  info
}: {
  label: string
  children: ReactNode
  hint?: ReactNode
  info?: ReactNode
}) {
  return (
    <div className="ed-row-field">
      {info ? (
        <span className="ed-row-labeled">
          <span className="ed-row-label">{label}</span>
          <InfoTip label={label}>{info}</InfoTip>
        </span>
      ) : (
        <span className="ed-row-label">{label}</span>
      )}
      <div className="ed-row-control">{children}</div>
      {hint ? <p className="ed-hint">{hint}</p> : null}
    </div>
  )
}

/** Text of a number without trailing noise: 12, 12.5, 0.33. */
export function formatNumber(n: number, digits = 2): string {
  const f = Math.pow(10, digits)
  return String(Math.round(n * f) / f)
}

export interface NumberInputProps {
  /**
   * The word that says what the field is ("Width"), above it. Leave it out where a row label already stands over the
   * field. Dragging the word sideways scrubs the value.
   */
  caption?: string
  /** What it is, for assistive technology and the tooltip. */
  label: string
  value: number
  onChange: (value: number, coalesce: boolean) => void
  min?: number
  max?: number
  step?: number
  /** Decimals shown. Pixels are shown whole (0); the stored value keeps its decimals until a number is typed. */
  digits?: number
  unit?: string
  disabled?: boolean
  title?: string
  className?: string
}

/**
 * A number in a box. The value commits on Enter or when the field loses focus; the arrow keys step it (Shift: ten
 * times as far) and commit as they go, as one undo entry. Leaving a field without typing changes nothing, even when
 * the value has more decimals than are shown.
 */
export function NumberInput({
  caption,
  label,
  value,
  onChange,
  min = -Infinity,
  max = Infinity,
  step = 1,
  digits = 2,
  unit,
  disabled,
  title,
  className
}: NumberInputProps) {
  const [draft, setDraft] = useState<string | null>(null)
  const id = useId()
  const { session } = useEditorEnv()
  const input = useRef<HTMLInputElement>(null)
  const scrub = useRef<{ x: number; start: number; moved: boolean } | null>(null)
  const scrubbed = useRef(false)
  useEffect(() => setDraft(null), [value])
  const clamp = (n: number) => Math.min(max, Math.max(min, n))
  const round = (n: number) => Math.round(n * 1e6) / 1e6
  // Dragging the caption scrubs the value: one step per pixel (ten with Shift), one undo entry per drag.
  const scrubMove = (e: React.PointerEvent) => {
    const s = scrub.current
    if (!s) return
    if (Math.abs(e.clientX - s.x) > 2) s.moved = true
    if (!s.moved) return
    const next = clamp(round(s.start + (e.clientX - s.x) * step * (e.shiftKey ? 10 : 1)))
    if (next !== value) onChange(next, true)
  }
  const scrubEnd = (e: React.PointerEvent) => {
    const s = scrub.current
    if (!s) return
    scrub.current = null
    scrubbed.current = s.moved
    if ((e.currentTarget as HTMLElement).hasPointerCapture(e.pointerId))
      (e.currentTarget as HTMLElement).releasePointerCapture(e.pointerId)
    session.endCoalesce()
  }
  const commit = (text: string, coalesce = false) => {
    const n = Number(text.replace(',', '.'))
    setDraft(null)
    if (!Number.isFinite(n) || text.trim() === '') return
    if (text.trim() === formatNumber(value, digits)) return // not changed: the value keeps the decimals that are not shown
    const next = clamp(n)
    if (next !== value) onChange(next, coalesce)
  }
  const field = (
    <>
      <input
        ref={input}
        id={id}
        type="text"
        inputMode="decimal"
        aria-label={label}
        disabled={disabled}
        value={draft ?? formatNumber(value, digits)}
        onFocus={(e) => e.currentTarget.select()}
        onChange={(e) => setDraft(e.target.value)}
        onBlur={(e) => commit(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === 'Enter') {
            commit(e.currentTarget.value)
            e.currentTarget.blur()
          } else if (e.key === 'Escape') {
            setDraft(null)
            e.currentTarget.blur()
          } else if (e.key === 'ArrowUp' || e.key === 'ArrowDown') {
            e.preventDefault()
            const base = draft !== null && Number.isFinite(Number(draft)) ? Number(draft) : value
            const next = clamp(round(base + (e.key === 'ArrowUp' ? 1 : -1) * step * (e.shiftKey ? 10 : 1)))
            setDraft(null)
            if (next !== value) onChange(next, true)
          }
          e.stopPropagation()
        }}
      />
      {unit ? <span className="ed-num-unit">{unit}</span> : null}
    </>
  )
  if (!caption) {
    return (
      <label className={cx('ed-num', disabled && 'is-disabled', className)} title={title ?? label} htmlFor={id}>
        {field}
      </label>
    )
  }
  return (
    <label className={cx('ed-numf', disabled && 'is-disabled', className)} title={title ?? label} htmlFor={id}>
      <span
        className="ed-num-caption"
        data-scrub={!disabled || undefined}
        onPointerDown={(e) => {
          if (disabled || e.button !== 0) return
          e.preventDefault()
          e.currentTarget.setPointerCapture(e.pointerId)
          scrub.current = { x: e.clientX, start: value, moved: false }
        }}
        onPointerMove={scrubMove}
        onPointerUp={scrubEnd}
        onPointerCancel={scrubEnd}
        onClick={(e) => {
          // A drag that scrubbed the value is not a click on the label (which would focus the field).
          if (scrubbed.current) {
            e.preventDefault()
            scrubbed.current = false
          }
        }}
      >
        {caption}
      </span>
      <span className="ed-num">{field}</span>
    </label>
  )
}

export interface SliderProps {
  label: string
  value: number
  min: number
  max: number
  step: number
  onChange: (value: number) => void
  onDone?: () => void
  disabled?: boolean
}

/** A slider; the changes along one drag are one undo entry (the caller coalesces them). */
export function Slider({ label, value, min, max, step, onChange, onDone, disabled }: SliderProps) {
  return (
    <input
      className="ed-slider"
      type="range"
      aria-label={label}
      min={min}
      max={max}
      step={step}
      value={value}
      disabled={disabled}
      style={{ '--fill': ((value - min) / (max - min)) * 100 + '%' } as React.CSSProperties}
      onChange={(e) => onChange(Number(e.target.value))}
      onPointerUp={onDone}
      onBlur={onDone}
    />
  )
}

export interface SelectOption<V extends string> {
  value: V
  label: string
  disabled?: boolean
}

/** A dropdown of a few named choices, in the soft filled style of the inspector. */
export function SelectInput<V extends string>({
  label,
  value,
  options,
  onChange,
  disabled,
  selectRef
}: {
  label: string
  value: V
  options: readonly SelectOption<V>[]
  onChange: (value: V) => void
  disabled?: boolean
  /** For a caller that moves the focus here. */
  selectRef?: Ref<HTMLSelectElement>
}) {
  return (
    <select
      ref={selectRef}
      className="in sm ed-select"
      aria-label={label}
      title={label}
      value={value}
      disabled={disabled}
      onChange={(e) => {
        onChange(e.target.value as V)
        e.currentTarget.blur() // the choice is made: the keys go back to the editor
      }}
    >
      {options.map((o) => (
        <option key={o.value} value={o.value} disabled={o.disabled}>
          {o.label}
        </option>
      ))}
    </select>
  )
}

/** An on or off setting with its words, taking effect at once. */
export function Toggle({
  label,
  checked,
  onChange,
  description,
  disabled
}: {
  label: string
  checked: boolean
  onChange: (checked: boolean) => void
  description?: ReactNode
  disabled?: boolean
}) {
  return (
    <Switch
      className="ed-toggle"
      label={label}
      checked={checked}
      onChange={onChange}
      description={description}
      disabled={disabled}
    />
  )
}

/** A few exclusive choices as a sliding segmented control that fills the width. */
export function Segmented<V extends string>({
  label,
  value,
  options,
  onChange
}: {
  label: string
  value: V
  options: readonly Choice<V>[]
  onChange: (value: V) => void
}) {
  return <SegmentedControl label={label} size="sm" fill options={options} value={value} onChange={onChange} />
}

/**
 * A line of text in a box. The change commits as the user types (the caller coalesces it into one undo entry) and
 * the entry closes when the field loses focus.
 */
export function TextInput({
  label,
  value,
  onChange,
  maxLength,
  placeholder,
  disabled,
  required,
  contentField
}: {
  label: string
  value: string
  onChange: (value: string) => void
  maxLength?: number
  placeholder?: string
  disabled?: boolean
  /** The field may not be empty: an empty box is not committed, and the last good value returns when the field is left. */
  required?: boolean
  /** This is the layer's content field: a double click on the layer on the canvas puts the caret here. */
  contentField?: boolean
}) {
  const { session } = useEditorEnv()
  const [draft, setDraft] = useState<string | null>(null)
  return (
    <input
      className="in sm"
      type="text"
      aria-label={label}
      data-content-field={contentField ? '' : undefined}
      aria-invalid={draft !== null || undefined}
      title={label}
      value={draft ?? value}
      maxLength={maxLength}
      placeholder={placeholder}
      disabled={disabled}
      onChange={(e) => {
        const v = e.target.value
        if (required && v.trim() === '') {
          setDraft(v)
          return
        }
        setDraft(null)
        onChange(v)
      }}
      onBlur={() => {
        setDraft(null)
        session.endCoalesce()
      }}
      onKeyDown={(e) => {
        if (e.key === 'Enter') e.currentTarget.blur()
        e.stopPropagation()
      }}
    />
  )
}
