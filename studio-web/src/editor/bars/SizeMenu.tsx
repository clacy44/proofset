import { useEffect, useId, useLayoutEffect, useRef, useState, type KeyboardEvent } from 'react'
import type { Format } from '../../api/types'
import { Icon } from '../../ui'
import { nextItem, placeMenu, typeaheadBuffer, typeaheadIndex } from '../../ui/menuModel'
import { aspectBox, neighbourSize, pixelsOf, sizeGroups, sizeSpoken } from './sizeModel'
import '../../ui/moremenu.css'

export interface SizeControlProps {
  formats: readonly Format[]
  currentId: string
  /** Whether the creative of this size exists for the product and language that are open. */
  exists: (formatId: string) => boolean
  onPick: (formatId: string) => void
}

/** The small outline of a size's proportions: dashed while the creative of that size is not created yet. */
function Shape({ format, made, chosen }: { format: Format; made: boolean; chosen?: boolean }) {
  const box = aspectBox(format)
  return (
    <span className="ed-shape-cell" aria-hidden="true">
      <span
        className="ed-shape"
        data-missing={!made || undefined}
        data-chosen={chosen || undefined}
        style={{ width: box.width, height: box.height }}
      />
    </span>
  )
}

/**
 * The size of the creative in one compact control: the arrows step to the size before and after, and the name opens a menu of
 * every size grouped as the formats are grouped, each with its pixels and the shape of its proportions. A size that has not been
 * created yet is dashed and says so. The menu is a popover in the top layer, placed by menuModel like every menu of the product.
 */
export function SizeControl({ formats, currentId, exists, onPick }: SizeControlProps) {
  const [open, setOpen] = useState<'first' | 'last' | null>(null)
  const id = useId()
  const group = useRef<HTMLDivElement>(null)
  const button = useRef<HTMLButtonElement>(null)
  const menu = useRef<HTMLDivElement>(null)
  const rows = useRef<(HTMLButtonElement | null)[]>([])
  const typed = useRef({ word: '', at: 0 })
  const anchored = useRef<{ top: number; left: number } | null>(null)
  const groups = sizeGroups(formats)
  const order = groups.flatMap((g) => g.formats)
  const current = order.find((f) => f.id === currentId)
  const before = neighbourSize(formats, currentId, -1)
  const after = neighbourSize(formats, currentId, 1)

  const close = (refocus: boolean) => {
    setOpen(null)
    if (refocus) button.current?.focus()
  }

  // Opens in the top layer, centred under the control, and puts the focus on the size that is open.
  useLayoutEffect(() => {
    const el = menu.current
    const anchor = group.current
    if (!open || !el || !anchor) return
    if (typeof el.showPopover === 'function' && !el.matches(':popover-open')) el.showPopover()
    const t = anchor.getBoundingClientRect()
    const m = el.getBoundingClientRect()
    const view = { width: document.documentElement.clientWidth, height: document.documentElement.clientHeight }
    const at = placeMenu({ left: t.left, top: t.top, width: t.width, height: t.height }, m, view, 'start')
    const centred = t.left + t.width / 2 - m.width / 2
    el.style.left = Math.max(8, Math.min(centred, view.width - m.width - 8)) + 'px'
    el.style.top = at.top + 'px'
    el.style.maxHeight = at.maxHeight !== undefined ? at.maxHeight + 'px' : ''
    anchored.current = { top: t.top, left: t.left }
    const chosen = order.findIndex((f) => f.id === currentId)
    rows.current[open === 'last' ? order.length - 1 : Math.max(0, chosen)]?.focus()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open])

  // A press elsewhere, a resize, or a scroll that moves the control closes the menu: it would be left behind.
  useEffect(() => {
    if (!open) return
    const away = (e: PointerEvent) => {
      const target = e.target as Node
      if (!menu.current?.contains(target) && !button.current?.contains(target)) setOpen(null)
    }
    const leave = () => setOpen(null)
    const scrolled = (e: Event) => {
      if (e.target instanceof Node && menu.current?.contains(e.target)) return
      const from = anchored.current
      const now = group.current?.getBoundingClientRect()
      if (!from || !now || Math.abs(now.top - from.top) > 0.5 || Math.abs(now.left - from.left) > 0.5) setOpen(null)
    }
    document.addEventListener('pointerdown', away)
    window.addEventListener('resize', leave)
    window.addEventListener('scroll', scrolled, true)
    return () => {
      document.removeEventListener('pointerdown', away)
      window.removeEventListener('resize', leave)
      window.removeEventListener('scroll', scrolled, true)
    }
  }, [open])

  if (formats.length === 0) return null

  const choose = (f: Format) => {
    close(true)
    if (f.id !== currentId) onPick(f.id)
  }

  const onMenuKey = (e: KeyboardEvent<HTMLDivElement>) => {
    const at = rows.current.findIndex((r) => r === document.activeElement)
    if (e.key === 'Escape') {
      e.preventDefault()
      e.stopPropagation()
      close(true)
      return
    }
    if (e.key === 'Tab') {
      close(true)
      return
    }
    const to = nextItem(order.length, at, e.key)
    if (to !== undefined) {
      e.preventDefault()
      rows.current[to]?.focus()
      return
    }
    if (e.key.length === 1 && !e.ctrlKey && !e.metaKey && !e.altKey && (e.key !== ' ' || typed.current.word !== '')) {
      const now = Date.now()
      typed.current = { word: typeaheadBuffer(typed.current.word, e.key, now - typed.current.at), at: now }
      const found = typeaheadIndex(
        order.map((f) => f.name),
        at,
        typed.current.word
      )
      if (found !== undefined) rows.current[found]?.focus()
      e.preventDefault()
    }
  }

  let index = -1
  const popup = open ? (
    <div
      ref={menu}
      id={id}
      className="mm-menu ed-sizemenu"
      role="menu"
      aria-label="Choose a size"
      popover="manual"
      data-align="start"
      onKeyDown={onMenuKey}
    >
      {groups.map((g) => (
        <div key={g.group} className="ed-size-group" role="group" aria-label={g.label}>
          <div className="ed-size-cap" aria-hidden="true">
            {g.label}
          </div>
          {g.formats.map((f) => {
            const i = ++index
            const made = exists(f.id)
            const here = f.id === currentId
            return (
              <button
                key={f.id}
                ref={(el) => {
                  rows.current[i] = el
                }}
                type="button"
                role="menuitemradio"
                aria-checked={here}
                aria-label={sizeSpoken(f, made)}
                tabIndex={-1}
                className="mm-item ed-size-item"
                data-missing={!made || undefined}
                onClick={() => choose(f)}
              >
                <Shape format={f} made={made} chosen={here} />
                <span className="ed-size-itemname" aria-hidden="true">
                  <span>{f.name}</span>
                  {made ? null : <small>Not created yet</small>}
                </span>
                <span className="ed-size-itempx" aria-hidden="true">
                  {pixelsOf(f)}
                </span>
                <span className="ed-size-itemmark" aria-hidden="true">
                  {here ? <Icon name="check" size={16} strokeWidth={2.2} /> : null}
                </span>
              </button>
            )
          })}
        </div>
      ))}
    </div>
  ) : null

  return (
    <div className="ed-size" ref={group} role="group" aria-label="Size">
      <button
        type="button"
        className="ed-size-step"
        data-dir="prev"
        aria-label={before ? 'Previous size: ' + before.name : 'Previous size'}
        title={before ? before.name : undefined}
        disabled={!before}
        onClick={() => before && onPick(before.id)}
      >
        <Icon name="chev" size={16} strokeWidth={2} />
      </button>
      <button
        ref={button}
        type="button"
        className="ed-size-now"
        aria-haspopup="menu"
        aria-expanded={open !== null}
        aria-controls={open ? id : undefined}
        aria-label={'Size: ' + (current ? current.name + ', ' + pixelsOf(current) : currentId)}
        onClick={() => (open ? close(false) : setOpen('first'))}
        onKeyDown={(e) => {
          if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
            e.preventDefault()
            setOpen(e.key === 'ArrowUp' ? 'last' : 'first')
          }
        }}
      >
        {current ? <Shape format={current} made={exists(current.id)} /> : null}
        <span className="ed-size-name">{current ? current.name : currentId}</span>
        {current ? <span className="ed-size-px">{pixelsOf(current)}</span> : null}
        <Icon name="chev" size={16} className="ed-size-chev" />
      </button>
      <button
        type="button"
        className="ed-size-step"
        data-dir="next"
        aria-label={after ? 'Next size: ' + after.name : 'Next size'}
        title={after ? after.name : undefined}
        disabled={!after}
        onClick={() => after && onPick(after.id)}
      >
        <Icon name="chev" size={16} strokeWidth={2} />
      </button>
      {popup}
    </div>
  )
}
