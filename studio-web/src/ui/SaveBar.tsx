import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Button } from './Button'
import { cx } from './cx'
import { prefersReducedMotion } from './motion'
import { barLift } from './saveBarLift'
import { useKeepFocus } from './useKeepFocus'
import './savebar.css'

export interface SaveBarProps {
  /** There are unsaved changes. The bar is there while this is true, and gone when it is not. */
  dirty: boolean
  onSave: () => void
  onDiscard: () => void
  /** The save is running: Save spins and both buttons wait. */
  saving?: boolean
  /** What the bar says. It is announced once, when the bar appears. */
  message?: string
  saveLabel?: string
  discardLabel?: string
  /** Save cannot be pressed yet (a field has a problem). */
  saveDisabled?: boolean
  className?: string
}

/** How long the bar takes to leave: the same as it takes to arrive (--t-bar). */
const LEAVE_MS = 160

/**
 * A bar pinned to the bottom of the scroll container, there only while there are unsaved changes: what it says, then
 * Discard and Save. Put it last in the scroll container (or in the page's own wrapper): it sticks to the bottom edge
 * while the page scrolls, and when the page is scrolled to its end it sits after the last field, never over it, with
 * space above it, so the last field can always be reached.
 *
 * The keyboard focus is looked after. While saving, the buttons wait, and the focus comes back to the button that had it
 * when the save ends without the bar going (a save that failed). When the changes are saved and the bar goes, the focus
 * moves to the last place the person was outside the bar (the field they were in), or to the bar's container if that is
 * gone, so it is never dropped to the top of the page.
 */
export function SaveBar({
  dirty,
  onSave,
  onDiscard,
  saving,
  message = 'Unsaved changes',
  saveLabel = 'Save',
  discardLabel = 'Discard',
  saveDisabled,
  className
}: SaveBarProps) {
  const [present, setPresent] = useState(dirty)
  const bar = useRef<HTMLDivElement>(null)
  const outside = useRef<HTMLElement | null>(null)
  useKeepFocus(bar, !!saving)

  // While the bar is there, say how far above the foot of the window its top edge is (--sbar-lift), for the toasts to stand above it.
  // The bar is not always 12 px from the foot: scrolled to the end of the page it sits after the last field. Read it where it is,
  // again whenever the page scrolls or the bar, or what holds it, changes size.
  useLayoutEffect(() => {
    const el = bar.current
    if (!present || !el) return
    const root = document.documentElement
    let frame = 0
    const publish = () => {
      frame = 0
      const slide = new DOMMatrixReadOnly(getComputedStyle(el).transform).m42
      root.style.setProperty('--sbar-lift', barLift(window.innerHeight, el.getBoundingClientRect().top, slide) + 'px')
    }
    const later = () => {
      if (!frame) frame = window.requestAnimationFrame(publish)
    }
    publish()
    window.addEventListener('resize', later)
    document.addEventListener('scroll', later, true)
    el.addEventListener('animationend', later)
    const watch = new ResizeObserver(later)
    watch.observe(el)
    if (el.parentElement) watch.observe(el.parentElement)
    return () => {
      window.removeEventListener('resize', later)
      document.removeEventListener('scroll', later, true)
      el.removeEventListener('animationend', later)
      watch.disconnect()
      window.cancelAnimationFrame(frame)
      root.style.removeProperty('--sbar-lift')
    }
  }, [present])

  // While the bar is there, note the last place the focus was outside it: where it goes back to when the bar goes.
  useEffect(() => {
    if (!present) return
    const note = (el: EventTarget | null) => {
      if (el instanceof HTMLElement && el !== document.body && !bar.current?.contains(el)) outside.current = el
    }
    note(document.activeElement)
    const onFocus = (e: FocusEvent) => note(e.target)
    document.addEventListener('focusin', onFocus)
    return () => document.removeEventListener('focusin', onFocus)
  }, [present])

  // The changes are gone: a focus in the bar, or dropped to the page, goes back out to where the person was.
  useEffect(() => {
    if (dirty) return
    const el = bar.current
    const active = document.activeElement
    if (!el || (active && active !== document.body && !el.contains(active))) return
    const back = outside.current
    if (back && back.isConnected && !el.contains(back)) {
      back.focus()
      if (document.activeElement === back) return
    }
    const parent = el.parentElement
    if (!parent) return
    if (!parent.hasAttribute('tabindex')) {
      parent.tabIndex = -1
      parent.addEventListener('blur', () => parent.removeAttribute('tabindex'), { once: true })
    }
    parent.focus({ preventScroll: true })
  }, [dirty])

  useEffect(() => {
    if (dirty) {
      setPresent(true)
      return
    }
    if (prefersReducedMotion()) {
      setPresent(false)
      return
    }
    const t = window.setTimeout(() => setPresent(false), LEAVE_MS)
    return () => window.clearTimeout(t)
  }, [dirty])
  return (
    <>
      {/* always in the page, so that its words, put in when the bar comes, are read out once */}
      <div className="sr-only" role="status" aria-live="polite">
        {dirty ? message : ''}
      </div>
      {present ? (
        <div
          ref={bar}
          className={cx('sbar', !dirty && 'is-leaving', className)}
          role="group"
          aria-label={message}
          aria-busy={saving || undefined}
        >
          <div className="sbar-in">
            <p className="sbar-msg">
              <span className="sbar-dot" aria-hidden="true" />
              <span>{message}</span>
            </p>
            <div className="sbar-act">
              <Button variant="quiet" onClick={onDiscard} disabled={saving || !dirty}>
                {discardLabel}
              </Button>
              <Button variant="primary" onClick={onSave} loading={saving} disabled={saveDisabled || !dirty}>
                {saving ? 'Saving' : saveLabel}
              </Button>
            </div>
          </div>
        </div>
      ) : null}
    </>
  )
}
