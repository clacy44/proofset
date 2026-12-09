/*
 * Which layer a point on the artboard is over, decided on the document and not by the browser. A layer's element is its
 * whole rectangular box, so a polygon, an oval or a masked picture would take presses on the empty part of its box; here a
 * layer is hit only where it is drawn. Points are artboard pixels (origin at the top left, y down). Nothing in this file
 * touches the DOM.
 */
import type { CreativeDocument, Layer, Point, ShapeKind } from '../../api/types'
import { boxOf, coversArtboard, effectiveStates } from '../layers/ops/basics'
import { centerOf, rotatePoint, type Vec } from './geometry'

/** The outline a layer is drawn in: its shape, or its picture's mask; none for a layer that is drawn as its whole box. */
interface Outline {
  shape: ShapeKind
  points: readonly Point[]
}

function outlineOf(l: Layer): Outline | null {
  if (l.type === 'shape') return l
  if (l.type === 'image' && l.mask) return l.mask
  return null
}

/** The half-ellipse an arch has on top: as wide as the box, and as high as half its width (or the whole box when that is lower). */
function archRise(width: number, height: number): number {
  return Math.min(width / 2, height)
}

/** Whether (u, v), a point of the box in fractions of its width and height, lies inside the outline. */
function outlineContains(o: Outline, u: number, v: number, width: number, height: number): boolean {
  if (o.shape === 'ellipse') return (2 * u - 1) ** 2 + (2 * v - 1) ** 2 <= 1
  if (o.shape === 'arch') {
    const rx = width / 2
    const ry = archRise(width, height)
    const y = v * height
    if (y >= ry) return true
    return ((u * width - rx) / rx) ** 2 + ((y - ry) / ry) ** 2 <= 1
  }
  if (o.shape === 'polygon' && o.points.length >= 3) {
    let inside = false
    for (let i = 0, j = o.points.length - 1; i < o.points.length; j = i++) {
      const a = o.points[i] as Point
      const b = o.points[j] as Point
      if (a.y > v !== b.y > v && u < ((b.x - a.x) * (v - a.y)) / (b.y - a.y) + a.x) inside = !inside
    }
    return inside
  }
  return true
}

/** The thinnest a drawn area may feel to press, in screen pixels: a thinner layer is pressed as if it were this thick. */
export const MIN_PRESS_PX = 12

/** The outline's polygon corners in pixels of the layer's own frame (origin at the box's top left), or null for any other outline. */
function polygonPixels(o: Outline | null, width: number, height: number): Point[] | null {
  if (!o || o.shape !== 'polygon' || o.points.length < 3) return null
  return o.points.map((c) => ({ x: c.x * width, y: c.y * height }))
}

/** The length of a closed polygon's outline. */
function polygonPerimeter(points: readonly Point[]): number {
  let sum = 0
  for (let i = 0, j = points.length - 1; i < points.length; j = i++) {
    const a = points[i] as Point
    const b = points[j] as Point
    sum += Math.hypot(a.x - b.x, a.y - b.y)
  }
  return sum
}

/** The distance from a point to the segment a-b. */
function distanceToSegment(p: Vec, a: Point, b: Point): number {
  const dx = b.x - a.x
  const dy = b.y - a.y
  const len2 = dx * dx + dy * dy
  const t = len2 === 0 ? 0 : Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2))
  return Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

/**
 * How thick, in artboard pixels, a layer's drawn area is: the smaller side of its box, or for a polygon its mean width
 * (twice the area over the perimeter, as for a strip).
 */
function thicknessOf(l: Layer, poly: readonly Point[] | null): number {
  if (poly) {
    const perimeter = polygonPerimeter(poly)
    return perimeter > 0 ? (2 * polygonArea(poly)) / perimeter : 0
  }
  return Math.min(l.width, l.height)
}

/**
 * How far, in artboard pixels, a press may miss a layer's drawn area and still hit it: half of what the layer lacks to
 * be MIN_PRESS_PX screen pixels thick at the scale (screen pixels per artboard pixel); 0 for a layer that thick already.
 */
function slackOf(thickness: number, scale: number): number {
  if (!(scale > 0) || !Number.isFinite(scale)) return 0
  return Math.max(0, (MIN_PRESS_PX / scale - thickness) / 2)
}

/**
 * Whether the point is on what the layer draws: inside its polygon, oval, arch or picture mask, or inside its box for a
 * rectangle, a picture with no mask, text, a button, a badge and a logo. A turned layer is tested in its own frame.
 *
 * With a scale (screen pixels per artboard pixel), a layer thinner than MIN_PRESS_PX on screen is also hit within some
 * slack of what it draws, as if it were that thick. Without one there is no slack.
 */
export function drawnAreaContains(l: Layer, p: Vec, scale: number = Number.POSITIVE_INFINITY): boolean {
  if (l.width <= 0 || l.height <= 0) return false
  const q = l.rotation === 0 ? p : rotatePoint(p, centerOf(boxOf(l)), -l.rotation)
  const o = outlineOf(l)
  const poly = polygonPixels(o, l.width, l.height)
  const slack = slackOf(thicknessOf(l, poly), scale)
  if (slack > 0 && poly) {
    const local = { x: q.x - l.x, y: q.y - l.y }
    const inBox = local.x >= 0 && local.y >= 0 && local.x <= l.width && local.y <= l.height
    if (inBox && outlineContains(o as Outline, local.x / l.width, local.y / l.height, l.width, l.height)) return true
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
      if (distanceToSegment(local, poly[i] as Point, poly[j] as Point) <= slack) return true
    }
    return false
  }
  const x = l.x - slack
  const y = l.y - slack
  const width = l.width + 2 * slack
  const height = l.height + 2 * slack
  if (q.x < x || q.y < y || q.x > x + width || q.y > y + height) return false
  return o ? outlineContains(o, (q.x - x) / width, (q.y - y) / height, width, height) : true
}

/** The area of a polygon given by its corners (the shoelace formula). */
function polygonArea(points: readonly Point[]): number {
  let twice = 0
  for (let i = 0, j = points.length - 1; i < points.length; j = i++) {
    const a = points[i] as Point
    const b = points[j] as Point
    twice += b.x * a.y - a.x * b.y
  }
  return Math.abs(twice) / 2
}

/**
 * The share, 0 to 1, of its own box that a layer paints: a polygon's area, an oval's pi/4, an arch's outline, a picture's
 * mask; 1 for a rectangle, a picture with no mask and every other layer.
 */
export function paintedShare(l: Layer): number {
  const o = outlineOf(l)
  if (!o) return 1
  if (o.shape === 'ellipse') return Math.PI / 4
  if (o.shape === 'arch') return 1 - (archRise(l.width, l.height) / l.height) * (1 - Math.PI / 4)
  if (o.shape === 'polygon' && o.points.length >= 3) return Math.min(1, polygonArea(o.points))
  return 1
}

/**
 * True when the layer's box is at least 90 percent of the artboard (coversArtboard) and it paints at least 90 percent
 * of that box: a layer that is the canvas.
 */
export function paintsWholeArtboard(doc: CreativeDocument, l: Layer): boolean {
  return coversArtboard(doc, l) && paintedShare(l) >= 0.9
}

/**
 * The ids of the layers drawn at the point, topmost first. A group, a hidden layer (its group's state counts) and a locked
 * one are not in it, and nothing is drawn outside the artboard, which clips its layers.
 */
export function layersAt(doc: CreativeDocument, p: Vec, scale?: number): string[] {
  const { width, height } = doc.artboard
  if (p.x < 0 || p.y < 0 || p.x > width || p.y > height) return []
  const eff = effectiveStates(doc)
  const out: string[] = []
  for (let i = doc.layers.length - 1; i >= 0; i--) {
    const l = doc.layers[i] as Layer
    const s = eff.get(l.id)
    if (l.type === 'group' || !s || !s.visible || s.locked) continue
    if (drawnAreaContains(l, p, scale)) out.push(l.id)
  }
  return out
}

/** The topmost layer drawn at the point, or null over empty ground. */
export function hitLayer(doc: CreativeDocument, p: Vec, scale?: number): string | null {
  return layersAt(doc, p, scale)[0] ?? null
}
