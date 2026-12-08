/*
 * Snapping (contract D.4): while a layer is moved or resized its edges and center pull to artboard edges and
 * center lines, the safe-area edges, and the edges and centers of the other layers, within a threshold given in
 * screen pixels (so the caller divides it by the zoom). Pure geometry: no DOM.
 */
import type { Rect } from './geometry'

export type Axis = 'x' | 'y'
export type SnapKind = 'artboard' | 'safe' | 'layer'

/** A line a moving box can snap to: a position on one axis, and where it extends on the other axis. */
export interface SnapTarget {
  axis: Axis
  value: number
  kind: SnapKind
  /** The extent along the other axis, used to draw the guide. */
  from: number
  to: number
}

/** A guide to draw: the target that took effect, extended to reach the moving box. */
export interface SnapLine {
  axis: Axis
  value: number
  kind: SnapKind
  from: number
  to: number
}

export interface SnapResult {
  /** What to add to the moving box's position to land on the snap. */
  dx: number
  dy: number
  lines: SnapLine[]
}

export const SNAP_SCREEN_PX = 6

export interface SnapSources {
  artboard: { width: number; height: number }
  /** Safe-area insets; leave out when the safe area is hidden. */
  safeArea?: { top: number; right: number; bottom: number; left: number }
  /** The boxes of the layers to snap to (the moving ones left out). */
  layers: readonly Rect[]
}

/** Every line a box can snap to. */
export function collectTargets({ artboard, safeArea, layers }: SnapSources): SnapTarget[] {
  const { width: w, height: h } = artboard
  const t: SnapTarget[] = [
    { axis: 'x', value: 0, kind: 'artboard', from: 0, to: h },
    { axis: 'x', value: w / 2, kind: 'artboard', from: 0, to: h },
    { axis: 'x', value: w, kind: 'artboard', from: 0, to: h },
    { axis: 'y', value: 0, kind: 'artboard', from: 0, to: w },
    { axis: 'y', value: h / 2, kind: 'artboard', from: 0, to: w },
    { axis: 'y', value: h, kind: 'artboard', from: 0, to: w }
  ]
  if (safeArea) {
    t.push(
      { axis: 'x', value: safeArea.left, kind: 'safe', from: 0, to: h },
      { axis: 'x', value: w - safeArea.right, kind: 'safe', from: 0, to: h },
      { axis: 'y', value: safeArea.top, kind: 'safe', from: 0, to: w },
      { axis: 'y', value: h - safeArea.bottom, kind: 'safe', from: 0, to: w }
    )
  }
  for (const r of layers) {
    for (const x of [r.x, r.x + r.width / 2, r.x + r.width])
      t.push({ axis: 'x', value: x, kind: 'layer', from: r.y, to: r.y + r.height })
    for (const y of [r.y, r.y + r.height / 2, r.y + r.height])
      t.push({ axis: 'y', value: y, kind: 'layer', from: r.x, to: r.x + r.width })
  }
  return t
}

/** Which parts of the moving box take part: its left, center and right (or top, center and bottom). */
export type Anchor = 'start' | 'center' | 'end'

export interface SnapOptions {
  /** Anchors that may snap on x: undefined means all three, an empty list means none. */
  x?: readonly Anchor[]
  y?: readonly Anchor[]
}

const ALL: readonly Anchor[] = ['start', 'center', 'end']

function anchorValue(r: Rect, axis: Axis, a: Anchor): number {
  const start = axis === 'x' ? r.x : r.y
  const size = axis === 'x' ? r.width : r.height
  return a === 'start' ? start : a === 'center' ? start + size / 2 : start + size
}

interface Best {
  delta: number
  target: SnapTarget
  anchorAt: number
}

function bestOnAxis(
  r: Rect,
  axis: Axis,
  anchors: readonly Anchor[],
  targets: readonly SnapTarget[],
  threshold: number
): Best | null {
  let best: Best | null = null
  for (const a of anchors) {
    const at = anchorValue(r, axis, a)
    for (const t of targets) {
      if (t.axis !== axis) continue
      const delta = t.value - at
      if (Math.abs(delta) > threshold) continue
      if (!best || Math.abs(delta) < Math.abs(best.delta) - 1e-9) best = { delta, target: t, anchorAt: at }
    }
  }
  return best
}

/**
 * How far to nudge a moving box so that one of its edges or its center lands on the nearest target within the
 * threshold, per axis, with the guide lines of every target that now lines up with the box.
 */
export function snapRect(
  moving: Rect,
  targets: readonly SnapTarget[],
  threshold: number,
  opts: SnapOptions = {}
): SnapResult {
  const xs = opts.x ?? ALL
  const ys = opts.y ?? ALL
  const bx = xs.length > 0 ? bestOnAxis(moving, 'x', xs, targets, threshold) : null
  const by = ys.length > 0 ? bestOnAxis(moving, 'y', ys, targets, threshold) : null
  const dx = bx ? bx.delta : 0
  const dy = by ? by.delta : 0
  const placed: Rect = { x: moving.x + dx, y: moving.y + dy, width: moving.width, height: moving.height }
  const lines: SnapLine[] = []
  const add = (axis: Axis, anchors: readonly Anchor[]) => {
    const seen = new Set<string>()
    for (const t of targets) {
      if (t.axis !== axis) continue
      for (const a of anchors) {
        if (Math.abs(anchorValue(placed, axis, a) - t.value) > 1e-6) continue
        const key = axis + ':' + t.value.toFixed(3) + ':' + t.kind
        if (seen.has(key)) break
        seen.add(key)
        const lo = axis === 'x' ? placed.y : placed.x
        const hi = axis === 'x' ? placed.y + placed.height : placed.x + placed.width
        lines.push({ axis, value: t.value, kind: t.kind, from: Math.min(lo, t.from), to: Math.max(hi, t.to) })
        break
      }
    }
  }
  if (bx) add('x', xs)
  if (by) add('y', ys)
  return { dx, dy, lines }
}
