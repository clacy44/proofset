/*
 * Box geometry for the editor: rotated boxes, handles, resizing and rotating. Document coordinates are artboard
 * pixels with the origin at the top left and y down. A layer's box (x, y, width, height) is the unrotated rectangle;
 * rotation turns it clockwise about its centre (contract B.1), which is CSS translate(x, y) rotate(r) with the
 * transform origin at the centre. Nothing in this file touches the DOM.
 */

export interface Vec {
  x: number
  y: number
}

export interface Rect {
  x: number
  y: number
  width: number
  height: number
}

export interface BoxLike extends Rect {
  rotation: number
}

export const MIN_SIZE = 4

export function toRad(deg: number): number {
  return (deg * Math.PI) / 180
}

export function toDeg(rad: number): number {
  return (rad * 180) / Math.PI
}

/** An angle in degrees in (-180, 180]. */
export function normalizeAngle(deg: number): number {
  let a = deg % 360
  if (a > 180) a -= 360
  if (a <= -180) a += 360
  return a === 0 ? 0 : a
}

export function centerOf(b: Rect): Vec {
  return { x: b.x + b.width / 2, y: b.y + b.height / 2 }
}

/** The point turned clockwise (y down) by deg degrees about a centre. */
export function rotatePoint(p: Vec, center: Vec, deg: number): Vec {
  const r = toRad(deg)
  const cos = Math.cos(r)
  const sin = Math.sin(r)
  const dx = p.x - center.x
  const dy = p.y - center.y
  return { x: center.x + dx * cos - dy * sin, y: center.y + dx * sin + dy * cos }
}

/** The four corners of a rotated box in the world: top left, top right, bottom right, bottom left. */
export function boxCorners(b: BoxLike): [Vec, Vec, Vec, Vec] {
  const c = centerOf(b)
  const raw: [Vec, Vec, Vec, Vec] = [
    { x: b.x, y: b.y },
    { x: b.x + b.width, y: b.y },
    { x: b.x + b.width, y: b.y + b.height },
    { x: b.x, y: b.y + b.height }
  ]
  if (b.rotation === 0) return raw
  return raw.map((p) => rotatePoint(p, c, b.rotation)) as [Vec, Vec, Vec, Vec]
}

/** The smallest unrotated rectangle that holds a rotated box. */
export function boundsOf(b: BoxLike): Rect {
  if (b.rotation === 0) return { x: b.x, y: b.y, width: b.width, height: b.height }
  const pts = boxCorners(b)
  const xs = pts.map((p) => p.x)
  const ys = pts.map((p) => p.y)
  const x = Math.min(...xs)
  const y = Math.min(...ys)
  return { x, y, width: Math.max(...xs) - x, height: Math.max(...ys) - y }
}

export function unionRects(rects: readonly Rect[]): Rect | null {
  if (rects.length === 0) return null
  let x1 = Infinity
  let y1 = Infinity
  let x2 = -Infinity
  let y2 = -Infinity
  for (const r of rects) {
    x1 = Math.min(x1, r.x)
    y1 = Math.min(y1, r.y)
    x2 = Math.max(x2, r.x + r.width)
    y2 = Math.max(y2, r.y + r.height)
  }
  return { x: x1, y: y1, width: x2 - x1, height: y2 - y1 }
}

export function rectsIntersect(a: Rect, b: Rect): boolean {
  return a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height
}

/** A rectangle built from two corner points, in any order. */
export function rectFromPoints(a: Vec, b: Vec): Rect {
  return { x: Math.min(a.x, b.x), y: Math.min(a.y, b.y), width: Math.abs(a.x - b.x), height: Math.abs(a.y - b.y) }
}

// ---------------------------------------------------------------- handles

export type HandleId = 'nw' | 'n' | 'ne' | 'e' | 'se' | 's' | 'sw' | 'w'

/** Which sides a handle moves: -1 the left or top side, +1 the right or bottom side, 0 neither. */
export const HANDLE_VECTORS: Record<HandleId, { x: -1 | 0 | 1; y: -1 | 0 | 1 }> = {
  nw: { x: -1, y: -1 },
  n: { x: 0, y: -1 },
  ne: { x: 1, y: -1 },
  e: { x: 1, y: 0 },
  se: { x: 1, y: 1 },
  s: { x: 0, y: 1 },
  sw: { x: -1, y: 1 },
  w: { x: -1, y: 0 }
}

export interface ResizeOptions {
  /** Keep the proportions of the box at the start of the gesture. */
  keepAspect?: boolean
  /** Resize about the centre instead of the opposite side or corner. */
  fromCenter?: boolean
  minSize?: number
}

/**
 * The box after dragging a handle to a pointer position (document coordinates). The side or corner opposite the
 * handle stays where it is in the world, whatever the rotation; the box keeps its rotation.
 */
export function resizeBox(start: BoxLike, handle: HandleId, pointer: Vec, opts: ResizeOptions = {}): BoxLike {
  const min = opts.minSize ?? MIN_SIZE
  const v = HANDLE_VECTORS[handle]
  const c0 = centerOf(start)
  const w0 = start.width
  const h0 = start.height
  // The pointer in the box's own frame: origin at the start centre, axes along the box.
  const p = rotatePoint(pointer, c0, -start.rotation)
  const px = p.x - c0.x
  const py = p.y - c0.y

  let w = w0
  let h = h0
  if (v.x !== 0) w = opts.fromCenter ? 2 * v.x * px : v.x * px + w0 / 2
  if (v.y !== 0) h = opts.fromCenter ? 2 * v.y * py : v.y * py + h0 / 2
  w = Math.max(min, w)
  h = Math.max(min, h)

  if (opts.keepAspect && w0 > 0 && h0 > 0) {
    let s: number
    if (v.x !== 0 && v.y !== 0) s = Math.max(w / w0, h / h0)
    else if (v.x !== 0) s = w / w0
    else s = h / h0
    s = Math.max(s, min / w0, min / h0)
    w = w0 * s
    h = h0 * s
  }

  // Local centre of the new box, relative to the start centre: the fixed side stays, the centre follows.
  const lx = opts.fromCenter || v.x === 0 ? 0 : (v.x * (w - w0)) / 2
  const ly = opts.fromCenter || v.y === 0 ? 0 : (v.y * (h - h0)) / 2
  const centre = rotatePoint({ x: c0.x + lx, y: c0.y + ly }, c0, start.rotation)
  return { x: centre.x - w / 2, y: centre.y - h / 2, width: w, height: h, rotation: start.rotation }
}

export interface RotateOptions {
  /** Round to a multiple of this many degrees (Shift). */
  step?: number
  /** Pull to a multiple of 45 degrees when this close, in degrees. */
  magnet?: number
}

/** The rotation that puts the rotation handle (straight above the centre at zero) under the pointer. */
export function rotationFromPointer(center: Vec, pointer: Vec, opts: RotateOptions = {}): number {
  let deg = toDeg(Math.atan2(pointer.y - center.y, pointer.x - center.x)) + 90
  if (opts.step && opts.step > 0) deg = Math.round(deg / opts.step) * opts.step
  else if (opts.magnet && opts.magnet > 0) {
    const nearest = Math.round(deg / 45) * 45
    if (Math.abs(deg - nearest) <= opts.magnet) deg = nearest
  }
  return normalizeAngle(deg)
}

/** The CSS cursor for a handle on a box turned by rotation degrees. */
export function cursorFor(handle: HandleId, rotation: number): string {
  const v = HANDLE_VECTORS[handle]
  const angle = toDeg(Math.atan2(v.y, v.x)) + rotation
  const idx = ((Math.round(angle / 45) % 8) + 8) % 8
  return (
    ['ew-resize', 'nwse-resize', 'ns-resize', 'nesw-resize', 'ew-resize', 'nwse-resize', 'ns-resize', 'nesw-resize'][
      idx
    ] ?? 'move'
  )
}
