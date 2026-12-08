import { useEffect, useLayoutEffect, type ReactNode, type RefObject } from 'react'
import { cx } from '../../ui'
import { placeMenu } from '../../ui/menuModel'

/*
 * What the market combobox and the "Add language" menu share: a list of options in the top layer, placed under its anchor,
 * and closed by a press elsewhere. The options are chosen by the keyboard through aria-activedescendant, so the focus stays in
 * the search box.
 */

export interface PickOption {
  value: string
  label: string
  /** A quiet second line: what choosing it also does. */
  note?: string
}

export const optionId = (listId: string, n: number): string => listId + '-o' + n

export interface PickListProps {
  id: string
  label: string
  options: readonly PickOption[]
  /** The option the keyboard is on; -1 for none. */
  active: number
  /** The option that is the current value. */
  selected?: string
  onPick: (option: PickOption) => void
  onActive: (n: number) => void
}

/** The options as a listbox. A press on one chooses it without taking the focus from the search box. */
export function PickList({ id, label, options, active, selected, onPick, onActive }: PickListProps) {
  // The list opens with the current value in the middle of it.
  // It waits one frame: the popover around the list sets its final size and place in its own layout effect, after this one.
  useLayoutEffect(() => {
    const raf = requestAnimationFrame(() => {
      const at = options.findIndex((o) => o.value === selected)
      const option = at < 0 ? null : document.getElementById(optionId(id, at))
      const box = option?.parentElement
      if (option && box) box.scrollTop = option.offsetTop - (box.clientHeight - option.offsetHeight) / 2
    })
    return () => cancelAnimationFrame(raf)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  // The option the keyboard is on stays in sight.
  useEffect(() => {
    document.getElementById(optionId(id, active))?.scrollIntoView({ block: 'nearest' })
  }, [id, active])
  return (
    <div id={id} className="bf-opts" role="listbox" aria-label={label}>
      {options.map((o, n) => (
        <div
          key={o.value}
          id={optionId(id, n)}
          role="option"
          aria-selected={o.value === selected}
          data-active={n === active || undefined}
          className={cx('bf-opt', o.value === selected && 'on')}
          onPointerDown={(e) => e.preventDefault()}
          onPointerMove={() => n !== active && onActive(n)}
          onClick={() => onPick(o)}
        >
          <span className="bf-opt-l">{o.label}</span>
          {o.note ? <span className="bf-opt-n">{o.note}</span> : null}
        </div>
      ))}
    </div>
  )
}

export interface PopProps {
  open: boolean
  anchor: () => HTMLElement | null
  /** The popup is as wide as its anchor (else it takes its own width). */
  matchWidth?: boolean
  /** Changes whenever the popup's height may have: it is placed again. */
  size: number
  onClose: () => void
  className?: string
  children: ReactNode
  popRef: RefObject<HTMLDivElement | null>
}

/**
 * A popup in the top layer under its anchor, as the menu is: moved above it when there is no room below, never taller than the
 * window, and closed by a press outside, a resize, or a scroll that moves the anchor.
 */
export function Pop({ open, anchor, matchWidth, size, onClose, className, children, popRef }: PopProps) {
  useLayoutEffect(() => {
    const el = popRef.current
    const at = anchor()
    if (!open || !el || !at) return
    if (typeof el.showPopover === 'function' && !el.matches(':popover-open')) el.showPopover()
    const t = at.getBoundingClientRect()
    el.style.maxHeight = ''
    if (matchWidth) el.style.width = t.width + 'px'
    const m = el.getBoundingClientRect()
    const place = placeMenu(
      { left: t.left, top: t.top, width: t.width, height: t.height },
      m,
      { width: document.documentElement.clientWidth, height: document.documentElement.clientHeight },
      'start',
      4
    )
    el.style.left = place.left + 'px'
    el.style.top = place.top + 'px'
    el.style.maxHeight = place.maxHeight !== undefined ? place.maxHeight + 'px' : ''
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, size])

  useEffect(() => {
    if (!open) return
    const from = anchor()?.getBoundingClientRect()
    const away = (e: PointerEvent) => {
      const target = e.target as Node
      if (!popRef.current?.contains(target) && !anchor()?.contains(target)) onClose()
    }
    const scrolled = (e: Event) => {
      if (e.target instanceof Node && popRef.current?.contains(e.target)) return
      const now = anchor()?.getBoundingClientRect()
      if (!from || !now || Math.abs(now.top - from.top) > 0.5 || Math.abs(now.left - from.left) > 0.5) onClose()
    }
    document.addEventListener('pointerdown', away)
    window.addEventListener('resize', onClose)
    window.addEventListener('scroll', scrolled, true)
    return () => {
      document.removeEventListener('pointerdown', away)
      window.removeEventListener('resize', onClose)
      window.removeEventListener('scroll', scrolled, true)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open])

  if (!open) return null
  return (
    <div ref={popRef} className={cx('mm-menu', 'bf-pop', className)} popover="manual" data-align="start">
      {children}
    </div>
  )
}
