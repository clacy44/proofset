import { useEffect, useRef, useState, useSyncExternalStore } from 'react'
import type { ColorRef } from '../../api/types'
import { cx } from '../../ui'
import { useEditorEnv } from '../context'
import {
  BRAND_TOKENS,
  brandRef,
  createRecentStore,
  describeColor,
  normalizeHex,
  pickerValue,
  resolveColor,
  type RecentStore
} from './colorModel'

let recent: RecentStore | undefined

/** The colours picked by hand lately, shared by every colour field and kept in the browser. */
export function recentColors(): RecentStore {
  if (!recent) {
    let storage: Storage | undefined
    try {
      storage = typeof window !== 'undefined' ? window.localStorage : undefined
    } catch {
      storage = undefined
    }
    recent = createRecentStore(storage)
  }
  return recent
}

export interface ColorFieldProps {
  /** What the colour is for ("Colour", "Fill", "Text colour"): shown above the field and read out by assistive technology. */
  label: string
  /** "#RRGGBB", "#RRGGBBAA" or "brand:<token>" (contract B.2). */
  value: ColorRef
  /**
   * Called with the new colour. coalesce is true for the many small changes of dragging in the native picker (the
   * caller makes them one undo entry) and false for a choice: a swatch, a typed hex.
   */
  onChange: (value: ColorRef, coalesce: boolean) => void
  hideLabel?: boolean
  disabled?: boolean
  /** Opens the picker at once (the stop editor of a gradient does). */
  defaultOpen?: boolean
  className?: string
}

/**
 * A colour: a swatch with its name, and under it, when opened, the brand swatches first (choosing one writes the
 * token, so the colour follows the brand kit), then the colours picked lately, then a custom colour by hex or with
 * the browser's own picker. A brand colour shows the colour it resolves to now.
 */
export function ColorField({ label, value, onChange, hideLabel, disabled, defaultOpen, className }: ColorFieldProps) {
  const { brand, session } = useEditorEnv()
  const tokens = brand?.tokens
  const [open, setOpen] = useState(!!defaultOpen)
  const store = recentColors()
  const recentList = useSyncExternalStore(store.subscribe, store.get)
  const desc = describeColor(value, tokens)
  const [draft, setDraft] = useState<string | null>(null)
  const [bad, setBad] = useState(false)
  /** The role name of the swatch the pointer or the keyboard is on: the swatches themselves carry no words. */
  const [peek, setPeek] = useState<string | null>(null)
  const box = useRef<HTMLDivElement>(null)
  useEffect(() => setDraft(null), [value])

  const choose = (c: ColorRef) => {
    session.endCoalesce()
    onChange(c, false)
  }
  const commitHex = (text: string) => {
    const hex = normalizeHex(text)
    setDraft(null)
    if (!hex) {
      setBad(text.trim() !== '')
      return
    }
    setBad(false)
    if (hex !== value.toUpperCase()) onChange(hex, false)
    store.remember(hex)
  }
  const hexNow = desc.hex ?? ''

  return (
    <div className={cx('ed-color', open && 'is-open', disabled && 'is-disabled', className)} ref={box}>
      {hideLabel ? null : <span className="ed-row-label">{label}</span>}
      <button
        type="button"
        className="ed-color-trigger"
        aria-expanded={open}
        aria-label={label + ': ' + desc.name + (desc.token && desc.hex ? ' (' + desc.hex + ')' : '')}
        disabled={disabled}
        onClick={() => setOpen((o) => !o)}
      >
        <span
          className="ed-swatch"
          style={{ background: desc.hex ?? undefined }}
          data-unknown={!desc.hex || undefined}
        />
        <span className="ed-color-name">{desc.name}</span>
        {desc.token && desc.hex ? <span className="ed-color-hex">{desc.hex}</span> : null}
      </button>
      {open ? (
        <div
          className="ed-color-panel"
          data-keeps-focus=""
          role="group"
          aria-label={label + ' choices'}
          onKeyDown={(e) => {
            if (e.key === 'Escape') {
              e.preventDefault()
              e.stopPropagation()
              setOpen(false)
              ;(box.current?.querySelector('.ed-color-trigger') as HTMLElement | null)?.focus()
            }
          }}
        >
          <span className="ed-color-cap ed-color-cap-row">
            <span>Brand colours</span>
            <span className="ed-color-peek" aria-hidden="true">
              {peek ?? (desc.token ? desc.name : '')}
            </span>
          </span>
          <div className="ed-swatches">
            {BRAND_TOKENS.map(({ token, label: name }) => {
              const ref = brandRef(token)
              const hex = resolveColor(ref, tokens)
              return (
                <button
                  key={token}
                  type="button"
                  className="ed-swatch-btn"
                  data-color={ref}
                  aria-pressed={value === ref}
                  aria-label={name + (hex ? ' ' + hex : '')}
                  title={name + (hex ? ' ' + hex : '')}
                  onClick={() => choose(ref)}
                  onPointerEnter={() => setPeek(name)}
                  onPointerLeave={() => setPeek(null)}
                  onFocus={() => setPeek(name)}
                  onBlur={() => setPeek(null)}
                >
                  <span className="ed-swatch" style={{ background: hex }} data-unknown={!hex || undefined} />
                </button>
              )
            })}
          </div>
          {recentList.length > 0 ? (
            <>
              <span className="ed-color-cap">Recent</span>
              <div className="ed-swatches">
                {recentList.map((hex) => (
                  <button
                    key={hex}
                    type="button"
                    className="ed-swatch-btn"
                    data-color={hex}
                    aria-pressed={value.toUpperCase() === hex}
                    aria-label={'Recent colour ' + hex}
                    title={hex}
                    onClick={() => choose(hex)}
                  >
                    <span className="ed-swatch" style={{ background: hex }} />
                  </button>
                ))}
              </div>
            </>
          ) : null}
          <span className="ed-color-cap">Custom colour</span>
          <div className="ed-color-custom">
            <input
              type="color"
              className="ed-color-native"
              aria-label={label + ': pick a colour'}
              value={pickerValue(hexNow)}
              onChange={(e) => onChange(e.target.value.toUpperCase(), true)}
              onBlur={() => {
                session.endCoalesce()
                if (!desc.token && /^#[0-9A-Fa-f]{6}/.test(value)) store.remember(value)
              }}
            />
            <input
              type="text"
              className={cx('in sm mono', bad && 'is-bad')}
              aria-label={label + ': hex colour'}
              aria-invalid={bad || undefined}
              placeholder="#RRGGBB"
              spellCheck={false}
              maxLength={9}
              value={draft ?? (desc.token ? hexNow : value.toUpperCase())}
              onFocus={(e) => e.currentTarget.select()}
              onChange={(e) => {
                setDraft(e.target.value)
                setBad(false)
              }}
              onBlur={(e) => commitHex(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  commitHex(e.currentTarget.value)
                  e.currentTarget.blur()
                } else if (e.key === 'Escape') {
                  setDraft(null)
                  setBad(false)
                }
                e.stopPropagation()
              }}
            />
          </div>
          {bad ? <p className="ed-hint ed-hint-bad">A colour is six hex digits, such as #FF7A1A.</p> : null}
        </div>
      ) : null}
    </div>
  )
}
