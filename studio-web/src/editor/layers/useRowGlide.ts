/*
 * Rows that change places glide to their new places (a FLIP: measure, apply, invert, play). After every render of the
 * layers panel the rows' tops are measured; when the order of the rows that were there before and still are has
 * changed (Alt+Up and Alt+Down on a grip, the bracket shortcuts, undo and redo, a drop), each row that moved starts
 * where it was and plays to where it is, with the duration and the curve of the custom properties --reorder-t and
 * --reorder-ease. This runs before the browser paints, so there is no frame at the new place. A row that is already
 * gliding starts from where it is seen, not from where its glide began. Under prefers-reduced-motion rows change
 * places at once. A drag in progress moves the rows itself (its own transforms), so the glide only keeps count then.
 */
import { useCallback, useLayoutEffect, useRef, type RefObject } from 'react'
import { prefersReducedMotion } from '../../ui'

/** The duration (ms) and the curve of a reorder, from the custom properties of the element (defined once, in editor.css). */
export function reorderTiming(el: Element): { ms: number; ease: string } {
  const cs = getComputedStyle(el)
  const t = cs.getPropertyValue('--reorder-t').trim()
  const ms = t.endsWith('ms') ? parseFloat(t) : t.endsWith('s') ? parseFloat(t) * 1000 : NaN
  return { ms: Number.isFinite(ms) ? ms : 180, ease: cs.getPropertyValue('--reorder-ease').trim() || 'ease-out' }
}

/** How far a row is shifted by the animation that is running on it now (px). */
function shiftOf(el: HTMLElement): number {
  if (el.getAnimations().length === 0) return 0
  const m = getComputedStyle(el).transform
  if (!m || m === 'none') return 0
  return new DOMMatrixReadOnly(m).m42
}

function sameOrder(a: readonly string[], b: readonly string[]): boolean {
  const inB = new Set(b)
  const inA = new Set(a)
  const x = a.filter((id) => inB.has(id))
  const y = b.filter((id) => inA.has(id))
  return x.length === y.length && x.every((id, i) => id === y[i])
}

export interface RowGlide {
  /** The rows' tops as they are seen now (a drag's offsets and a running glide included), in the list's content. */
  seen: () => Map<string, number>
  /** The next render starts the glide from these tops, whatever the order did; the rows in skip do not glide. */
  from: (tops: Map<string, number>, skip: ReadonlySet<string>) => void
}

export function useRowGlide(list: RefObject<HTMLElement | null>, order: readonly string[], frozen: boolean): RowGlide {
  const last = useRef<{ order: readonly string[]; tops: Map<string, number> } | null>(null)
  const forced = useRef<{ tops: Map<string, number>; skip: ReadonlySet<string> } | null>(null)

  const seen = useCallback((): Map<string, number> => {
    const ul = list.current
    const out = new Map<string, number>()
    if (!ul) return out
    const base = ul.getBoundingClientRect().top + ul.clientTop - ul.scrollTop
    for (const el of ul.querySelectorAll<HTMLElement>('[data-row-id]'))
      out.set(el.dataset.rowId as string, el.getBoundingClientRect().top - base)
    return out
  }, [list])
  const from = useCallback((tops: Map<string, number>, skip: ReadonlySet<string>) => {
    forced.current = { tops, skip }
  }, [])

  useLayoutEffect(() => {
    const ul = list.current
    if (!ul) return
    const rows = [...ul.querySelectorAll<HTMLElement>('[data-row-id]')]
    const tops = new Map(rows.map((el) => [el.dataset.rowId as string, el.offsetTop]))
    const prev = last.current
    const force = forced.current
    forced.current = null
    last.current = { order, tops }
    if (frozen || prefersReducedMotion() || typeof rows[0]?.animate !== 'function') return
    if (!prev && !force) return
    if (!force && prev && sameOrder(prev.order, order)) return
    const timing = reorderTiming(ul)
    const moves: { el: HTMLElement; d: number }[] = []
    for (const el of rows) {
      const id = el.dataset.rowId as string
      const now = tops.get(id) as number
      const was = force
        ? force.tops.get(id)
        : prev?.tops.get(id) === undefined
          ? undefined
          : (prev?.tops.get(id) as number) + shiftOf(el)
      if (was === undefined || force?.skip.has(id)) continue
      moves.push({ el, d: was - now })
    }
    for (const { el, d } of moves) {
      for (const a of el.getAnimations()) a.cancel()
      if (Math.abs(d) < 0.5) continue
      el.animate([{ transform: 'translateY(' + d + 'px)' }, { transform: 'translateY(0)' }], {
        duration: timing.ms,
        easing: timing.ease
      })
    }
  })

  return { seen, from }
}
