/*
 * Reordering layers by dragging rows of the layers panel, the behavior (the arithmetic is layerDrag.ts, what a drop
 * means is ops/order.ts).
 *
 * A press on a row waits: a mouse, or a finger or pen on the grip, lifts the row once it has moved LIFT_DISTANCE; a
 * finger or pen on the rest of the row lifts it after TOUCH_HOLD_MS (moving first is a scroll, and the browser takes
 * it). A lifted row becomes a card that follows the pointer from a requestAnimationFrame loop through a ref (a
 * transform, no render); the rows stay where they are in the flow, and the ones that stay are moved by transforms to
 * open the gap, so React renders again only when the target changes. The document is not touched until the release:
 * one session.apply, one undo step. Escape, a lost pointer, the window losing focus and a second mouse button cancel:
 * the card glides back and nothing changes.
 */
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, type RefObject } from 'react'
import type { CreativeDocument } from '../../api/types'
import { layerRows, type LayerRow } from './ops/rows'
import { dropLayers } from './ops/order'
import { topLevelSelection } from './ops/basics'
import {
  arrangementChanged,
  awayFromList,
  edgeVelocity,
  GROUP_OPEN_MS,
  liftedIds,
  LIFT_DISTANCE,
  planDrag,
  sway,
  TOUCH_HOLD_MS,
  type DragPlan,
  type RowBox
} from './layerDrag'
import { layerLabel } from './layerName'
import { claimKey } from '../keys/shortcuts'
import type { EditorSession } from '../session/session'
import { prefersReducedMotion } from '../../ui'
import { reorderTiming, useRowGlide, type RowGlide } from './useRowGlide'

export interface DragCard {
  /** Where the pressed row was when it lifted (client pixels). */
  left: number
  top: number
  width: number
  height: number
  /** How many layers travel in the card. */
  count: number
}

export interface DragView {
  pressedId: string
  /** The rows that left the flow: the layers dragged and the members of a dragged group. */
  lifted: ReadonlySet<string>
  plan: DragPlan
  /** drag: the card follows the pointer; commit: it settles into the new place; cancel: it glides back home. */
  phase: 'drag' | 'commit' | 'cancel'
  card: DragCard
}

interface Live {
  pointerId: number
  pointerType: string
  rowEl: HTMLElement
  pressedId: string
  ids: string[]
  sx: number
  sy: number
  x: number
  y: number
  hold: number | undefined
  lifted: boolean
  /** The pointer has been released or the drag cancelled: only the settling is left. */
  over: boolean
  boxes: RowBox[]
  plan: DragPlan | null
  /** The pointer has left the place of the rows it lifted. */
  armed: boolean
  startRect: DOMRect | null
  outside: boolean
  raf: number
  last: number
  carry: number
  into: { id: string; since: number } | null
  reduced: boolean
  done: number | undefined
  /** The document as it was at the lift: a change from outside (undo, delete) while the row is held ends the drag. */
  doc: CreativeDocument | null
}

export interface LayerReorderEnv {
  list: RefObject<HTMLUListElement | null>
  card: RefObject<HTMLDivElement | null>
  doc: CreativeDocument
  rows: LayerRow[]
  collapsed: ReadonlySet<string>
  setCollapsed: (fn: (c: ReadonlySet<string>) => ReadonlySet<string>) => void
  selection: readonly string[]
  session: EditorSession
  /** Said to a screen reader when a drop moved layers. */
  announce: (text: string) => void
}

export interface LayerReorder {
  view: DragView | null
  glide: RowGlide
  /** Pointer down on a row: starts waiting for the lift. */
  press: (row: LayerRow, e: React.PointerEvent) => void
  /** True once for the click that follows a drag (it must not select). */
  consumeClick: () => boolean
}

type Handlers = {
  move: (e: PointerEvent) => void
  up: (e: PointerEvent) => void
  cancel: () => void
  key: (e: KeyboardEvent) => void
  down: (e: PointerEvent) => void
}

export function useLayerReorder(env: LayerReorderEnv): LayerReorder {
  const { list, card, doc, rows } = env
  const [view, setView] = useState<DragView | null>(null)
  const live = useRef<Live | null>(null)
  const latest = useRef(env)
  const viewRef = useRef<DragView | null>(null)
  const suppress = useRef(false)
  const handlers = useRef<Handlers | null>(null)
  const order = useMemo(() => rows.map((r) => r.layer.id), [rows])
  const glide = useRowGlide(list, order, view?.phase === 'drag')

  useLayoutEffect(() => {
    latest.current = env
    viewRef.current = view
  })

  // ---- listeners, held only while a press is down
  const wired = useRef<(() => void) | null>(null)
  // A finger on a lifted row moves the card, not the page (the browser's own scroll is stopped before it starts).
  const prevent = useRef((e: Event) => {
    if (live.current?.lifted && e.cancelable) e.preventDefault()
  })
  const noMenu = useRef((e: Event) => {
    if (live.current?.lifted) e.preventDefault() // a long press must not open a menu over the card
  })
  const unwire = useCallback(() => {
    wired.current?.()
    wired.current = null
  }, [])
  const wire = useCallback(
    (rowEl: HTMLElement) => {
      unwire()
      const h = (name: keyof Handlers) => (e: Event) => (handlers.current?.[name] as (e: Event) => void)(e)
      const move = h('move')
      const up = h('up')
      const down = h('down')
      const key = h('key')
      const cancel = () => handlers.current?.cancel()
      const pv = prevent.current
      const menu = noMenu.current
      window.addEventListener('pointermove', move)
      window.addEventListener('pointerup', up)
      window.addEventListener('pointercancel', cancel)
      window.addEventListener('pointerdown', down, true)
      window.addEventListener('keydown', key, true)
      window.addEventListener('blur', cancel)
      window.addEventListener('contextmenu', menu)
      window.addEventListener('touchmove', pv, { passive: false })
      rowEl.addEventListener('lostpointercapture', cancel)
      wired.current = () => {
        window.removeEventListener('pointermove', move)
        window.removeEventListener('pointerup', up)
        window.removeEventListener('pointercancel', cancel)
        window.removeEventListener('pointerdown', down, true)
        window.removeEventListener('keydown', key, true)
        window.removeEventListener('blur', cancel)
        window.removeEventListener('contextmenu', menu)
        window.removeEventListener('touchmove', pv)
        rowEl.removeEventListener('lostpointercapture', cancel)
      }
    },
    [unwire]
  )

  // ---- measuring and planning
  const measure = useCallback((): RowBox[] => {
    const ul = list.current
    if (!ul) return []
    const { rows: rs, collapsed: closed } = latest.current
    const byId = new Map(rs.map((r) => [r.layer.id, r]))
    const out: RowBox[] = []
    for (const el of ul.querySelectorAll<HTMLElement>('[data-row-id]')) {
      const id = el.dataset.rowId as string
      const r = byId.get(id)
      if (!r) continue
      const group = r.layer.type === 'group'
      out.push({
        id,
        top: el.offsetTop,
        height: el.offsetHeight,
        depth: r.depth,
        group,
        expanded: group && !closed.has(id)
      })
    }
    return out
  }, [list])

  const planNow = useCallback((): DragPlan | null => {
    const L = live.current
    const ul = list.current
    if (!L || !ul) return null
    const r = ul.getBoundingClientRect()
    const y = L.y - (r.top + ul.clientTop) + ul.scrollTop
    const d = latest.current.doc
    // Until the pointer has left the place of the rows it lifted, it is over home.
    if (!L.armed) {
      const own = liftedIds(d, L.ids)
      if (!L.boxes.some((b) => own.has(b.id) && y >= b.top && y < b.top + b.height)) L.armed = true
    }
    return planDrag({
      doc: d,
      rows: L.boxes,
      ids: L.ids,
      pressedId: L.pressedId,
      y,
      outside: L.outside,
      armed: L.armed
    })
  }, [list])

  const homePlan = useCallback((): DragPlan | null => {
    const L = live.current
    if (!L) return null
    return planDrag({ doc: latest.current.doc, rows: L.boxes, ids: L.ids, pressedId: L.pressedId, y: 0, home: true })
  }, [])

  const placeCard = useCallback(() => {
    const L = live.current
    const el = card.current
    if (!L?.startRect || !el || L.over) return
    el.style.translate = L.startRect.left + sway(L.x - L.sx) + 'px ' + (L.startRect.top + (L.y - L.sy)) + 'px'
  }, [card])

  // ---- ending
  const finish = useCallback(() => {
    const L = live.current
    if (L) {
      window.clearTimeout(L.hold)
      window.clearTimeout(L.done)
      cancelAnimationFrame(L.raf)
    }
    unwire()
    live.current = null
    setView(null)
  }, [unwire])

  const abandon = useCallback(() => {
    const L = live.current
    if (L) window.clearTimeout(L.hold)
    unwire()
    live.current = null
  }, [unwire])

  /** The card goes home (or lands): the rows are put in order and the card is dropped when it has arrived. */
  const settle = useCallback(
    (phase: 'commit' | 'cancel', plan: DragPlan) => {
      const L = live.current
      const v = viewRef.current
      if (!L || !v) return finish()
      L.over = true
      cancelAnimationFrame(L.raf)
      window.clearTimeout(L.hold)
      setView({ ...v, phase, plan })
    },
    [finish]
  )

  const retreat = useCallback(() => {
    const plan = homePlan()
    if (plan) settle('cancel', plan)
    else finish()
  }, [homePlan, settle, finish])

  const commit = useCallback(
    (plan: DragPlan, slot: NonNullable<DragPlan['slot']>) => {
      const L = live.current
      const v = viewRef.current
      if (!L || !v) return finish()
      const { doc: d, collapsed: closed, session, announce } = latest.current
      const next = dropLayers(d, L.ids, slot)
      const after = layerRows(next, closed)
      const own = d.layers.find((l) => l.id === L.pressedId)
      // The row's own place; its group's row only when the group is closed and the row is not shown.
      let pos = after.findIndex((r) => r.layer.id === L.pressedId)
      if (pos < 0) pos = after.findIndex((r) => r.layer.id === next.layers.find((l) => l.id === L.pressedId)?.groupId)
      const more = L.ids.length - 1
      glide.from(glide.seen(), v.lifted)
      settle('commit', plan)
      session.apply((cur) => dropLayers(cur, L.ids, slot))
      announce(
        (own ? layerLabel(own, d.layers) : '') +
          (more > 0 ? ' and ' + more + ' more' : '') +
          ', ' +
          (pos + 1) +
          ' of ' +
          after.length
      )
    },
    [glide, settle, finish]
  )

  const cancelDrag = useCallback(() => {
    const L = live.current
    if (!L || L.over) return
    if (!L.lifted) return abandon()
    suppress.current = true
    retreat()
  }, [abandon, retreat])

  // ---- the lift
  const lift = useCallback(() => {
    const L = live.current
    const ul = list.current
    if (!L || L.lifted || !ul) return
    window.clearTimeout(L.hold)
    const { doc: d, selection: sel, session } = latest.current
    const own = d.layers.find((l) => l.id === L.pressedId)
    L.boxes = measure()
    L.startRect = L.rowEl.getBoundingClientRect()
    L.reduced = prefersReducedMotion()
    L.lifted = true
    L.doc = d
    L.last = 0
    // The row that was pressed is chosen at the lift, so the canvas shows which layer is moving.
    if (!sel.includes(L.pressedId)) {
      session.select([L.pressedId])
      session.enterGroup(own?.groupId ?? null)
    }
    const plan = planNow() as DragPlan
    L.plan = plan
    const r = L.startRect
    const next: DragView = {
      pressedId: L.pressedId,
      lifted: liftedIds(d, L.ids),
      plan,
      phase: 'drag',
      card: { left: r.left, top: r.top, width: r.width, height: r.height, count: L.ids.length }
    }
    viewRef.current = next
    setView(next)
    L.raf = requestAnimationFrame(tick.current)
  }, [list, measure, planNow])

  /** The loop of a lifted row: the card, the edge scroll, the target, the hold over a collapsed group. */
  const tick = useRef<FrameRequestCallback>(() => undefined)
  tick.current = (now: number) => {
    const L = live.current
    const ul = list.current
    if (!L || !ul || !L.lifted || L.over) return
    const dt = L.last ? Math.min(48, now - L.last) : 16
    L.last = now
    const r = ul.getBoundingClientRect()
    L.outside = awayFromList(r, L.x, L.y)
    let v = L.outside ? 0 : edgeVelocity(L.y, r.top, r.bottom)
    if (v < 0 && ul.scrollTop <= 0) v = 0
    if (v > 0 && ul.scrollTop >= ul.scrollHeight - ul.clientHeight - 0.5) v = 0
    if (v !== 0) {
      L.carry += (v * dt) / 1000
      const step = Math.trunc(L.carry)
      L.carry -= step
      if (step) ul.scrollTop += step
    } else L.carry = 0
    placeCard()
    const plan = planNow()
    if (plan && plan.key !== L.plan?.key) {
      L.plan = plan
      setView((cur) => (cur && cur.phase === 'drag' ? { ...cur, plan } : cur))
    }
    // Held over the middle of a collapsed group: it opens, and the layers can be put among its members.
    const ring = plan?.kind === 'into' ? plan.ring : null
    if (ring && latest.current.collapsed.has(ring)) {
      if (L.into?.id !== ring) L.into = { id: ring, since: now }
      else if (now - L.into.since >= GROUP_OPEN_MS) {
        L.into = null
        latest.current.setCollapsed((c) => {
          const n = new Set(c)
          n.delete(ring)
          return n
        })
      }
    } else L.into = null
    L.raf = requestAnimationFrame(tick.current)
  }

  // The document changed from outside while a row is held (undo, delete, a duplicate undone): the drag ends and nothing is dropped.
  // The drag's own commit sets L.over first, so it never lands here.
  useLayoutEffect(() => {
    const L = live.current
    if (!L?.lifted || L.over || !L.doc) return
    if (L.ids.some((id) => !doc.layers.some((l) => l.id === id)) || arrangementChanged(L.doc, doc)) cancelDrag()
  }, [doc, cancelDrag])

  // A group that opened mid-drag: the rows are measured again and the ones that moved glide from where they were seen.
  useLayoutEffect(() => {
    const L = live.current
    const ul = list.current
    if (!L?.lifted || L.over || viewRef.current?.phase !== 'drag' || !ul) return
    const old = L.boxes
    const shown = L.plan?.offsets ?? new Map<string, number>()
    const next = measure()
    if (
      next.length === old.length &&
      next.every((b, i) => b.id === old[i]?.id && b.top === old[i]?.top && b.height === old[i]?.height)
    )
      return
    L.boxes = next
    const plan = planNow()
    if (!plan) return
    const lifted = viewRef.current?.lifted ?? new Set<string>()
    if (!L.reduced && typeof ul.animate === 'function') {
      const timing = reorderTiming(ul)
      const before = new Map(old.map((b) => [b.id, b]))
      for (const b of next) {
        const el = ul.querySelector<HTMLElement>('[data-row-id="' + b.id + '"]')
        if (!el || lifted.has(b.id)) continue
        const was = before.get(b.id)
        if (!was) el.animate([{ opacity: 0 }, { opacity: 1 }], { duration: timing.ms, easing: timing.ease })
        else {
          const from = was.top + (shown.get(b.id) ?? 0) - b.top
          const to = plan.offsets.get(b.id) ?? 0
          if (Math.abs(from - to) > 0.5)
            el.animate([{ transform: 'translateY(' + from + 'px)' }, { transform: 'translateY(' + to + 'px)' }], {
              duration: timing.ms,
              easing: timing.ease
            })
        }
      }
    }
    L.plan = plan
    setView((cur) => (cur && cur.phase === 'drag' ? { ...cur, plan } : cur))
  }, [rows, list, measure, planNow])

  // The card is put where the pointer is before it first paints.
  useLayoutEffect(() => {
    if (view?.phase === 'drag') placeCard()
  }, [view?.card, view?.phase, placeCard])

  // Released or cancelled: the card goes to the row's place, and is dropped when it has arrived.
  useLayoutEffect(() => {
    const L = live.current
    const el = card.current
    const ul = list.current
    if (!view || view.phase === 'drag' || !L) return
    if (!el || !ul) return finish() // the card or the list is gone: nothing is left to settle
    let row = ul.querySelector<HTMLElement>('[data-row-id="' + view.pressedId + '"]')
    if (!row) {
      // The layer went into a closed group: the card sinks into that group's row.
      const group = doc.layers.find((l) => l.id === view.pressedId)?.groupId
      row = group ? ul.querySelector<HTMLElement>('[data-row-id="' + group + '"]') : null
      if (row) el.dataset.into = ''
    }
    if (!row) return finish()
    const target = row.getBoundingClientRect()
    el.dataset.settle = ''
    el.style.translate = target.left + 'px ' + target.top + 'px'
    el.style.width = target.width + 'px'
    if (L.done === undefined) L.done = window.setTimeout(finish, L.reduced ? 0 : reorderTiming(ul).ms + 30)
  }, [view?.phase, view?.pressedId, doc, card, list, finish])

  // The cursor is the grabbing hand everywhere while the drag lasts.
  const active = view !== null
  useEffect(() => {
    if (!active) return
    document.documentElement.setAttribute('data-reordering', '')
    return () => document.documentElement.removeAttribute('data-reordering')
  }, [active])

  useEffect(
    () => () => {
      const L = live.current
      if (L) {
        window.clearTimeout(L.hold)
        window.clearTimeout(L.done)
        cancelAnimationFrame(L.raf)
      }
      wired.current?.()
    },
    []
  )

  // ---- the events of a press
  handlers.current = {
    move: (e) => {
      const L = live.current
      if (!L || e.pointerId !== L.pointerId) return
      L.x = e.clientX
      L.y = e.clientY
      if (L.over) return
      if (!L.lifted) {
        const d = Math.hypot(L.x - L.sx, L.y - L.sy)
        if (e.pointerType === 'mouse' && e.buttons === 0) return abandon()
        if (L.hold !== undefined) {
          if (d > 8) abandon() // a finger that moves before the hold is scrolling the list
          return
        }
        if (d >= LIFT_DISTANCE) lift()
        return
      }
      if (e.pointerType === 'mouse' && (e.buttons & ~1) !== 0) cancelDrag() // a second button
    },
    up: (e) => {
      const L = live.current
      if (!L || e.pointerId !== L.pointerId || L.over) return
      if (!L.lifted) return abandon()
      L.x = e.clientX
      L.y = e.clientY
      suppress.current = true
      const ul = list.current
      L.outside = ul ? awayFromList(ul.getBoundingClientRect(), L.x, L.y) : true
      const plan = planNow()
      const { doc: d } = latest.current
      const slot = plan?.slot ?? null
      if (plan && slot && arrangementChanged(d, dropLayers(d, L.ids, slot))) commit(plan, slot)
      else retreat()
    },
    cancel: () => cancelDrag(),
    key: (e) => {
      const L = live.current
      if (!L?.lifted || L.over || e.key !== 'Escape') return
      claimKey(e) // the drag owns Escape while it lasts: it cancels the drag and nothing else
      cancelDrag()
    },
    down: (e) => {
      const L = live.current
      if (!L?.lifted || L.over) return
      if (e.pointerId !== L.pointerId || e.button > 0) cancelDrag()
    }
  }

  const press = useCallback(
    (row: LayerRow, e: React.PointerEvent) => {
      suppress.current = false
      if (e.button !== 0 || (e.target as HTMLElement).closest('button:not(.ed-row-grip), input')) return
      if (live.current) finish() // a drop that is still settling gives way to the new press
      const { doc: d, selection: sel } = latest.current
      const id = row.layer.id
      const ids = sel.includes(id) ? topLevelSelection(d, sel) : [id]
      const rowEl = e.currentTarget as HTMLElement
      const fromGrip = !!(e.target as HTMLElement).closest('.ed-row-grip')
      live.current = {
        pointerId: e.pointerId,
        pointerType: e.pointerType,
        rowEl,
        pressedId: id,
        ids,
        sx: e.clientX,
        sy: e.clientY,
        x: e.clientX,
        y: e.clientY,
        hold: undefined,
        lifted: false,
        over: false,
        boxes: [],
        plan: null,
        armed: false,
        startRect: null,
        outside: false,
        raf: 0,
        last: 0,
        carry: 0,
        into: null,
        reduced: false,
        done: undefined,
        doc: null
      }
      try {
        rowEl.setPointerCapture(e.pointerId)
      } catch {
        // a pointer that is already gone: the press goes nowhere
      }
      wire(rowEl)
      if (e.pointerType !== 'mouse' && !fromGrip) live.current.hold = window.setTimeout(lift, TOUCH_HOLD_MS)
    },
    [finish, lift, wire]
  )

  const consumeClick = useCallback(() => {
    const was = suppress.current
    suppress.current = false
    return was
  }, [])

  return { view, glide, press, consumeClick }
}
