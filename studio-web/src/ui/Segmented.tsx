import type { CSSProperties, KeyboardEvent, ReactNode } from 'react'
import { cx } from './cx'
import './segmented.css'

export interface Choice<V extends string> {
  value: V
  label: ReactNode
  /** A count after the label. */
  count?: number | string
  /** A small caption after the label (tabs only). */
  caption?: string
  disabled?: boolean
}

/** Where the chosen option sits, which is where the thumb slides to. -1 when the value is not among the options. */
export function segmentIndex<V extends string>(options: readonly Choice<V>[], value: V): number {
  return options.findIndex((o) => o.value === value)
}

/** The option an arrow key (or Home or End) moves to; undefined for any other key. The ends do not wrap. */
export function nextSegment<V extends string>(enabled: readonly Choice<V>[], value: V, key: string): V | undefined {
  if (enabled.length === 0) return undefined
  const at = Math.max(
    0,
    enabled.findIndex((o) => o.value === value)
  )
  switch (key) {
    case 'ArrowRight':
    case 'ArrowDown':
      return enabled[Math.min(enabled.length - 1, at + 1)]?.value
    case 'ArrowLeft':
    case 'ArrowUp':
      return enabled[Math.max(0, at - 1)]?.value
    case 'Home':
      return enabled[0]?.value
    case 'End':
      return enabled[enabled.length - 1]?.value
    default:
      return undefined
  }
}

export interface SegmentedControlProps<V extends string> {
  options: readonly Choice<V>[]
  value: V
  onChange: (value: V) => void
  /** Names the group for assistive technology. */
  label: string
  size?: 'sm' | 'md'
  /** Buttons share the width equally. */
  fill?: boolean
  className?: string
}

/** A stone track of choices; the chosen one is raised and outlined. */
export function SegmentedControl<V extends string>({
  options,
  value,
  onChange,
  label,
  size = 'md',
  fill,
  className
}: SegmentedControlProps<V>) {
  // One tab stop for the whole control (on the chosen option); the arrow keys, Home and End move the choice and the focus.
  const enabled = options.filter((o) => !o.disabled)
  const stop = enabled.some((o) => o.value === value) ? value : enabled[0]?.value
  const onKey = (e: KeyboardEvent<HTMLDivElement>) => {
    const next = nextSegment(enabled, value, e.key)
    if (next === undefined) return
    e.preventDefault()
    if (next !== value) onChange(next)
    e.currentTarget.querySelector<HTMLElement>('[data-value="' + next + '"]')?.focus()
  }
  return (
    <div
      className={cx('seg', size === 'sm' && 'seg-sm', fill && 'seg-fill', className)}
      role="group"
      aria-label={label}
      onKeyDown={onKey}
      data-unset={segmentIndex(options, value) < 0 ? '' : undefined}
      style={{ '--seg-n': options.length, '--seg-i': Math.max(0, segmentIndex(options, value)) } as CSSProperties}
    >
      <span className="seg-thumb" aria-hidden="true" />
      {options.map((o) => (
        <button
          key={o.value}
          type="button"
          aria-pressed={o.value === value}
          tabIndex={o.value === stop ? 0 : -1}
          data-value={o.value}
          disabled={o.disabled}
          onClick={() => onChange(o.value)}
        >
          {o.label}
          {o.count !== undefined ? <span className="seg-count">{o.count}</span> : null}
        </button>
      ))}
    </div>
  )
}

export interface TabsProps<V extends string> {
  options: readonly Choice<V>[]
  value: V
  onChange: (value: V) => void
  label: string
  /** "mono" is the small tab of a form; "ui" is the larger tab of a page. */
  tone?: 'mono' | 'ui'
  className?: string
}

/** Tabs on a hairline: the chosen tab carries an ink bar. Arrow keys move between tabs. */
export function Tabs<V extends string>({ options, value, onChange, label, tone = 'ui', className }: TabsProps<V>) {
  const enabled = options.filter((o) => !o.disabled)
  const onKey = (e: KeyboardEvent<HTMLDivElement>) => {
    const step = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
    if (step === 0) return
    const at = enabled.findIndex((o) => o.value === value)
    const next = enabled[(at + step + enabled.length) % enabled.length]
    if (!next) return
    e.preventDefault()
    onChange(next.value)
    e.currentTarget.querySelector<HTMLElement>('[data-tab="' + next.value + '"]')?.focus()
  }
  return (
    <div
      className={cx('tabs', tone === 'ui' && 'tabs-ui', className)}
      role="tablist"
      aria-label={label}
      onKeyDown={onKey}
    >
      {options.map((o) => (
        <button
          key={o.value}
          type="button"
          role="tab"
          className="tab"
          data-tab={o.value}
          aria-selected={o.value === value}
          tabIndex={o.value === value ? 0 : -1}
          disabled={o.disabled}
          onClick={() => onChange(o.value)}
        >
          {o.label}
          {o.caption ? <small>{o.caption}</small> : null}
        </button>
      ))}
    </div>
  )
}
