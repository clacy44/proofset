/*
 * The arithmetic of reordering layers by dragging rows in the layers panel, with no DOM in it: from the rows' measured
 * boxes, the layers being dragged and the pointer's place it says what a release would do (the target) and where every
 * row that stays sits while the drag is on (the gap). What a drop means is decided by ops/order.ts: slotFor says where a
 * row of the panel is in the stack, dropLayers says whether the drop is possible and does it.
 *
 * Layout while a drag is on. The dragged rows leave the flow: the others close up over them (the "packed" list), and
 * the gap opens in it at the place the drop would land, the height of what was lifted. The pointer is read against the
 * packed list, which is where the rows that are above the gap are seen, so the row the pointer is over is the row
 * that is seen under it, and the target depends on the pointer alone, never on where the gap happens to be (no
 * feedback, no flicker). A plain row opens the gap in its own place (its row moves down and the pointer is in the
 * gap), as a list on a phone does: the neighbour gives way as the pointer leaves the gap. The last member of an open
 * group is the exception, so that a layer can be put last in the group: over its lower half the gap opens below it.
 * A group row has three bands: the middle one makes the group the target (no gap, a ring), the outer ones are before
 * and after it. Until the pointer has left the place of the rows it lifted (armed), it is over home: the group that
 * closed up into that place is not the target yet.
 */
import type { CreativeDocument } from '../../api/types'
import { dropLayers, slotFor, type DropSlot } from './ops/order'
import { topLevelSelection, withMembers } from './ops/basics'

/** A row of the panel as measured in the list's content (its top counts from the top of the scrolled content). */
export interface RowBox {
  id: string
  top: number
  height: number
  depth: 0 | 1
  group: boolean
  /** A group row whose members are shown. */
  expanded: boolean
}

/** The part of a group row that makes the group the target, as fractions of the row's height (the rest is before and after). */
export const GROUP_BAND = { from: 0.28, to: 0.72 } as const

export interface Gap {
  /** The gap opens before the remaining row with this index (the number of remaining rows when it opens at the end). */
  index: number
  top: number
  height: number
  /** The depth the dropped layers land at: 1 inside a group, 0 at the top level. */
  depth: 0 | 1
}

export type TargetKind =
  /** Over the lifted rows: the layers stay where they were. */
  | 'home'
  /** A place in the stack: a gap is open there. */
  | 'drop'
  /** Over the middle of a group row: the layers go into the group (a ring, no gap). */
  | 'into'
  /** Where a drop is not possible: no gap, and a release changes nothing. */
  | 'refused'

export interface DragPlan {
  kind: TargetKind
  /** What a release commits; null for home and for a refused place. */
  slot: DropSlot | null
  /** The row the pointer is over (of those that stay), or null over the lifted rows and outside the list. */
  overId: string | null
  gap: Gap | null
  /** The group row that takes the ring. */
  ring: string | null
  /** Where that row is in the packed list (the ring is drawn over the card there). */
  ringBox: { top: number; height: number } | null
  /** How far each row that stays moves from where it is measured (only those that move). */
  offsets: ReadonlyMap<string, number>
  /** Equal for two plans that look and commit the same. */
  key: string
}

export interface DragInput {
  doc: CreativeDocument
  rows: readonly RowBox[]
  /** The layers dragged: the selection (or the pressed row) as the panel holds it. */
  ids: readonly string[]
  /** The row that was pressed: where the gap sits at home. */
  pressedId: string
  /** The pointer's place in the list's content (the same space as the rows' tops). */
  y: number
  /** The pointer is away from the list sideways: nothing is a target. */
  outside?: boolean
  /** The pointer has left the place of the lifted rows since the lift (default: it has). Until then, over that place is home. */
  armed?: boolean
  /** Plan the gap at home whatever the pointer does (the card goes back). */
  home?: boolean
}

/** The rows that leave the flow: the dragged layers, and the members of a dragged group. */
export function liftedIds(doc: CreativeDocument, ids: readonly string[]): Set<string> {
  return withMembers(doc, topLevelSelection(doc, ids))
}

/** True when the two documents do not stack their layers (or group them) alike. */
export function arrangementChanged(a: CreativeDocument, b: CreativeDocument): boolean {
  if (a === b) return false
  if (a.layers.length !== b.layers.length) return true
  return a.layers.some((l, i) => {
    const o = b.layers[i]
    return !o || o.id !== l.id || (o.groupId ?? null) !== (l.groupId ?? null)
  })
}

const EMPTY: ReadonlyMap<string, number> = new Map()

function keyOf(kind: TargetKind, slot: DropSlot | null, gap: Gap | null, ring: string | null): string {
  return [
    kind,
    slot ? (slot.parent ?? '-') + ':' + slot.index : '',
    gap ? gap.index + ':' + gap.depth : '',
    ring ?? ''
  ].join('|')
}

/** Where a drag stands for a pointer place: the target, the gap and where each remaining row moves to. */
export function planDrag(input: DragInput): DragPlan {
  const { doc, rows, ids, pressedId, y } = input
  const lifted = liftedIds(doc, ids)
  const remaining = rows.filter((r) => !lifted.has(r.id))
  const liftedRows = rows.filter((r) => lifted.has(r.id))
  if (liftedRows.length === 0 || rows.length === 0)
    return { kind: 'home', slot: null, overId: null, gap: null, ring: null, ringBox: null, offsets: EMPTY, key: 'none' }

  // The space a row takes in the flow: from its top to the next row's top (the last one: its height).
  const extent = new Map<string, number>()
  rows.forEach((r, i) => extent.set(r.id, (rows[i + 1]?.top ?? r.top + r.height) - r.top))
  const ext = (r: RowBox): number => extent.get(r.id) as number
  const base = (rows[0] as RowBox).top
  const lifts = liftedRows.reduce((sum, r) => sum + ext(r), 0)
  // The packed list: where each remaining row sits once the lifted rows are gone.
  const packed: number[] = []
  let at = base
  for (const r of remaining) {
    packed.push(at)
    at += ext(r)
  }
  const packedEnd = at
  const pressed = rows.findIndex((r) => r.id === pressedId)
  const homeIndex = remaining.filter(
    (r) => rows.indexOf(r) < (pressed < 0 ? rows.indexOf(liftedRows[0] as RowBox) : pressed)
  ).length
  const homeDepth = ((rows[pressed] ?? liftedRows[0]) as RowBox).depth

  const finish = (
    kind: TargetKind,
    slot: DropSlot | null,
    overId: string | null,
    gapAt: { index: number; depth: 0 | 1 } | null,
    ring: string | null
  ): DragPlan => {
    const gapTop = gapAt ? (gapAt.index < remaining.length ? (packed[gapAt.index] as number) : packedEnd) : 0
    const offsets = new Map<string, number>()
    remaining.forEach((r, j) => {
      const to = (packed[j] as number) + (gapAt && j >= gapAt.index ? lifts : 0)
      const d = to - r.top
      if (Math.abs(d) > 0.01) offsets.set(r.id, d)
    })
    const gap: Gap | null = gapAt ? { index: gapAt.index, top: gapTop, height: lifts, depth: gapAt.depth } : null
    const at = ring ? remaining.findIndex((r) => r.id === ring) : -1
    const ringBox = at >= 0 ? { top: packed[at] as number, height: (remaining[at] as RowBox).height } : null
    return { kind, slot, overId, gap, ring, ringBox, offsets, key: keyOf(kind, slot, gap, ring) }
  }
  const home = (): DragPlan => finish('home', null, null, { index: homeIndex, depth: homeDepth }, null)
  const refused = (overId: string | null): DragPlan =>
    finish('refused', null, overId, { index: homeIndex, depth: homeDepth }, null)
  /** A slot, as a drop (a gap at an index), as home when it changes nothing, or refused when the layers cannot go there. */
  const drop = (slot: DropSlot | null, index: number, overId: string | null): DragPlan => {
    if (!slot) return refused(overId)
    const next = dropLayers(doc, ids, slot)
    if (next === doc) return refused(overId)
    if (!arrangementChanged(doc, next)) return finish('home', null, overId, { index, depth: slot.parent ? 1 : 0 }, null)
    return finish('drop', slot, overId, { index, depth: slot.parent ? 1 : 0 }, null)
  }

  if (input.home) return home()
  if (input.outside) return refused(null)
  if (remaining.length === 0) return home()
  // Not yet away from the place of the lifted rows: the gap stays at home.
  if (input.armed === false && liftedRows.some((r) => y >= r.top && y < r.top + ext(r))) return home()

  // The pointer is read in the packed list: the rows above the gap are seen there, and the pointer is in the gap or over the row above it.
  if (y < base)
    return drop(
      slotFor(doc, ids, (remaining[0] as RowBox).id, 'before', (remaining[0] as RowBox).expanded),
      0,
      (remaining[0] as RowBox).id
    )
  if (y >= packedEnd) {
    // Below the last row: the end of the stack, at the top level.
    const top = doc.layers.filter((l) => !l.groupId && !lifted.has(l.id)).length
    return drop({ parent: null, index: top }, remaining.length, null)
  }
  let k = 0
  while (k < remaining.length - 1 && y >= (packed[k + 1] as number)) k++
  const row = remaining[k] as RowBox
  const frac = Math.min(1, (y - (packed[k] as number)) / Math.max(1, ext(row)))
  if (row.group) {
    if (frac >= GROUP_BAND.from && frac < GROUP_BAND.to) {
      const slot: DropSlot = { parent: row.id, index: 0 }
      if (dropLayers(doc, ids, slot) === doc) return refused(row.id)
      return finish('into', slot, row.id, null, row.id)
    }
    const after = frac >= GROUP_BAND.to
    return drop(slotFor(doc, ids, row.id, after ? 'after' : 'before', row.expanded), after ? k + 1 : k, row.id)
  }
  const next = remaining[k + 1]
  const lastMember = row.depth === 1 && (!next || next.depth === 0)
  const after = lastMember && frac >= 0.5
  return drop(slotFor(doc, ids, row.id, after ? 'after' : 'before', row.expanded), after ? k + 1 : k, row.id)
}

/** How far the pointer moves from the press before the row lifts (px). */
export const LIFT_DISTANCE = 4
/** A press with a finger or a pen on the row itself (not the grip) lifts after this hold (ms); moving before it is a scroll. */
export const TOUCH_HOLD_MS = 200
/** A collapsed group opens after the pointer has held over its middle for this long (ms). */
export const GROUP_OPEN_MS = 600
/** The distance from the list's top or bottom edge within which it scrolls by itself (px). */
export const EDGE_ZONE = 28

/** How fast the list scrolls, in pixels per second, for a pointer this far (px) inside the edge it is near (0 or less: on or past it). */
export function edgeSpeed(distance: number, zone = EDGE_ZONE, max = 720): number {
  if (distance >= zone) return 0
  const ratio = Math.min(1, Math.max(0, (zone - distance) / zone))
  return max * (0.12 + 0.88 * ratio * ratio)
}

/** The scroll velocity (px/s, negative is up) for a pointer height against the list's visible top and bottom edge. */
export function edgeVelocity(y: number, top: number, bottom: number, zone = EDGE_ZONE, max = 720): number {
  const up = edgeSpeed(y - top, zone, max)
  const down = edgeSpeed(bottom - y, zone, max)
  if (up > 0 && down > 0) return 0 // a list shorter than two zones: no side wins
  return down - up
}

/** How far the card follows the pointer sideways: a little, damped and clamped, so it stays attached to the list. */
export function sway(dx: number, ratio = 0.14, max = 6): number {
  return Math.max(-max, Math.min(max, dx * ratio))
}

export interface Box {
  left: number
  right: number
  top: number
  bottom: number
}

/** True when the pointer is so far from the list that it is not aiming at it: nothing there is a target. */
export function awayFromList(box: Box, x: number, y: number, side = 36, vertical = 80): boolean {
  return x < box.left - side || x > box.right + side || y < box.top - vertical || y > box.bottom + vertical
}
