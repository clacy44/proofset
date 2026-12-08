import { useEffect, useLayoutEffect, useRef, type RefObject } from 'react'

const isFocusable = (el: HTMLElement | null | undefined): el is HTMLElement =>
  !!el && el.isConnected && !(el as HTMLButtonElement).disabled && !el.hasAttribute('inert') && !el.closest('[inert]')

/**
 * Keeps the keyboard focus where it was while a container waits. A button that is pressed and then disabled (a Save that
 * is saving) loses the focus to the page, and a person using the keyboard is left at the top of the document. This
 * remembers the focused element inside the container when busy turns true, and when busy turns false and the focus is
 * on the page itself (body, or nowhere) it puts the focus back: on that element when it can have it, otherwise on the
 * container's first enabled button. A focus that went somewhere real in the meantime is left alone.
 */
export function useKeepFocus(container: RefObject<HTMLElement | null>, busy: boolean): void {
  const kept = useRef<HTMLElement | null>(null)
  const last = useRef<HTMLElement | null>(null)
  const was = useRef(busy)

  // The last element focused inside the container, for the case where the browser has already let go of it.
  // (On the document, because the container may not be drawn yet when this runs.)
  useEffect(() => {
    const note = (e: FocusEvent) => {
      if (e.target instanceof HTMLElement && container.current?.contains(e.target)) last.current = e.target
    }
    document.addEventListener('focusin', note)
    return () => document.removeEventListener('focusin', note)
  }, [container])

  useLayoutEffect(() => {
    const el = container.current
    const before = was.current
    was.current = busy
    if (!el || before === busy) return
    if (busy) {
      const active = document.activeElement
      kept.current = active instanceof HTMLElement && el.contains(active) ? active : last.current
      return
    }
    const active = document.activeElement
    if (active && active !== document.body) return
    const target = isFocusable(kept.current) && el.contains(kept.current) ? kept.current : null
    const first = Array.from(el.querySelectorAll<HTMLElement>('button')).find(isFocusable)
    ;(target ?? first)?.focus()
    kept.current = null
  }, [busy, container])
}
