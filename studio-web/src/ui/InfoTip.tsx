import { useCallback, useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { cx } from './cx'
import { isOutside, placePopover, tipKey, tipName, type TipPlace } from './infoTipModel'
import './infotip.css'

export interface InfoTipProps {
  /** What the text is about: the button is named "About <label>". */
  label: string
  /** The text in the popover. Keep it to a sentence or two. */
  children: ReactNode
  className?: string
  /** Words that open the popover in place of the round "i" (a count that has more behind it, such as "17 sizes checked"). */
  text?: ReactNode
}

/**
 * A quiet round "i" after a label. It opens a small popover with a sentence the person may want once but not every
 * time. It opens on a click or a key press, never on hover alone. Escape closes it and puts the focus back on the
 * button; a click outside or moving the focus away closes it too, and leaves the focus where the click or the Tab put it
 * (a click on the canvas must not pull the focus back to a button, because the editor's Space and arrow keys would
 * then belong to that button). The popover is fixed to the window, so no scrolling panel cuts it. It marks itself
 * data-keeps-focus (see shortcuts.ts), and it takes Escape before the editor does, so the same press does not also
 * deselect the layer.
 */
export function InfoTip({ label, children, className, text }: InfoTipProps) {
  const id = useId()
  const [open, setOpen] = useState(false)
  const [place, setPlace] = useState<TipPlace | null>(null)
  const button = useRef<HTMLButtonElement>(null)
  const pop = useRef<HTMLSpanElement>(null)

  const close = useCallback((restoreFocus: boolean) => {
    setOpen(false)
    setPlace(null)
    if (restoreFocus) button.current?.focus()
  }, [])

  // Under (or over) the button, measured before the first paint.
  useLayoutEffect(() => {
    if (!open) return
    const put = () => {
      const b = button.current
      const p = pop.current
      if (!b || !p) return
      const r = b.getBoundingClientRect()
      setPlace(
        placePopover(
          r,
          { width: p.offsetWidth, height: p.offsetHeight },
          { width: window.innerWidth, height: window.innerHeight }
        )
      )
    }
    put()
    window.addEventListener('resize', put)
    window.addEventListener('scroll', put, true)
    return () => {
      window.removeEventListener('resize', put)
      window.removeEventListener('scroll', put, true)
    }
  }, [open])

  // Escape (before any other listener of the page, so the editor does not also deselect) and a press outside.
  useEffect(() => {
    if (!open) return
    const onKey = (e: KeyboardEvent) => {
      if (e.defaultPrevented || tipKey(true, e.key) !== 'close') return
      e.preventDefault()
      e.stopPropagation()
      close(true)
    }
    const onPress = (e: PointerEvent) => {
      if (!isOutside(e.target instanceof Node ? e.target : null, [button.current, pop.current])) return
      close(false)
    }
    const onFocusOut = (e: FocusEvent) => {
      const to = e.relatedTarget
      if (to instanceof Node && isOutside(to, [button.current, pop.current])) close(false)
    }
    document.addEventListener('keydown', onKey, true)
    document.addEventListener('pointerdown', onPress, true)
    button.current?.addEventListener('focusout', onFocusOut)
    const btn = button.current
    return () => {
      document.removeEventListener('keydown', onKey, true)
      document.removeEventListener('pointerdown', onPress, true)
      btn?.removeEventListener('focusout', onFocusOut)
    }
  }, [open, close])

  return (
    <span className={cx('infotip', className)}>
      <button
        ref={button}
        type="button"
        className={text === undefined ? 'infotip-btn' : 'infotip-btn infotip-txt'}
        aria-label={tipName(label)}
        aria-expanded={open}
        aria-controls={id}
        onClick={() => (open ? close(false) : setOpen(true))}
      >
        {text === undefined ? <span aria-hidden="true">i</span> : text}
      </button>
      <span
        ref={pop}
        id={id}
        role="note"
        className="infotip-pop"
        data-keeps-focus=""
        data-above={place?.above || undefined}
        hidden={!open}
        style={place ? { left: place.left, top: place.top } : { left: 0, top: 0, visibility: 'hidden' }}
      >
        {children}
      </span>
    </span>
  )
}
