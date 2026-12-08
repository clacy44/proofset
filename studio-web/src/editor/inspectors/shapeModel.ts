/*
 * The kinds of shape and of image mask the editor offers (contract I.4 and the addendum): what each one writes into
 * the document, and how to tell which one a layer is. Polygons come from presets only; an outline that came from a
 * template and matches no preset is shown as "Custom" and left alone until a preset replaces it.
 */
import type { Mask, Point, ShapeKind } from '../../api/types'

export type ShapeChoice = 'rect' | 'ellipse' | 'arch' | 'triangle' | 'parallelogram' | 'diagonal'

/** Box-relative corners (0..1) of the polygon presets. */
export const POLYGON_PRESETS: Readonly<Record<'triangle' | 'parallelogram' | 'diagonal', readonly Point[]>> = {
  triangle: [
    { x: 0.5, y: 0 },
    { x: 1, y: 1 },
    { x: 0, y: 1 }
  ],
  parallelogram: [
    { x: 0.2, y: 0 },
    { x: 1, y: 0 },
    { x: 0.8, y: 1 },
    { x: 0, y: 1 }
  ],
  diagonal: [
    { x: 0, y: 0 },
    { x: 1, y: 0 },
    { x: 0.78, y: 1 },
    { x: 0, y: 1 }
  ]
}

export const SHAPE_CHOICES: readonly { id: ShapeChoice; label: string }[] = [
  { id: 'rect', label: 'Rectangle' },
  { id: 'ellipse', label: 'Ellipse' },
  { id: 'arch', label: 'Arch' },
  { id: 'triangle', label: 'Triangle' },
  { id: 'parallelogram', label: 'Parallelogram' },
  { id: 'diagonal', label: 'Diagonal panel' }
]

const same = (a: readonly Point[], b: readonly Point[]) =>
  a.length === b.length &&
  a.every((p, i) => Math.abs(p.x - (b[i] as Point).x) < 0.002 && Math.abs(p.y - (b[i] as Point).y) < 0.002)

/** Which choice a shape layer is, or "custom" for a polygon that is none of the presets. */
export function shapeChoice(layer: { shape: ShapeKind; points: readonly Point[] }): ShapeChoice | 'custom' {
  if (layer.shape === 'rect' || layer.shape === 'ellipse' || layer.shape === 'arch') return layer.shape
  for (const key of ['triangle', 'parallelogram', 'diagonal'] as const)
    if (same(layer.points, POLYGON_PRESETS[key])) return key
  return 'custom'
}

export interface ShapePatch {
  shape: ShapeKind
  points: Point[]
  cornerRadius: number
}

/** What choosing a kind writes. Only a rectangle has corners; only a polygon has points. */
export function shapePatch(choice: ShapeChoice, currentRadius = 0): ShapePatch {
  if (choice === 'rect') return { shape: 'rect', points: [], cornerRadius: currentRadius }
  if (choice === 'ellipse' || choice === 'arch') return { shape: choice, points: [], cornerRadius: 0 }
  return { shape: 'polygon', points: POLYGON_PRESETS[choice].map((p) => ({ ...p })), cornerRadius: 0 }
}

/** The corner radius that makes a pill: half the shorter side. */
export function maxRadius(width: number, height: number): number {
  return Math.max(1, Math.floor(Math.min(width, height) / 2))
}

// ---------------------------------------------------------------- image masks

export type MaskChoice = 'none' | 'rounded' | 'ellipse' | 'arch' | 'custom'

export function maskChoice(mask: Mask | undefined): MaskChoice {
  if (!mask) return 'none'
  if (mask.shape === 'rect') return 'rounded'
  if (mask.shape === 'ellipse') return 'ellipse'
  if (mask.shape === 'arch') return 'arch'
  return 'custom'
}

/** The mask a choice writes; "Rounded" starts with soft corners (a tenth of the shorter side). */
export function maskFor(choice: MaskChoice, width: number, height: number, current?: Mask): Mask | undefined {
  if (choice === 'none') return undefined
  if (choice === 'rounded')
    return {
      shape: 'rect',
      cornerRadius: current?.shape === 'rect' ? current.cornerRadius : Math.round(Math.min(width, height) * 0.1),
      points: []
    }
  if (choice === 'ellipse') return { shape: 'ellipse', cornerRadius: 0, points: [] }
  if (choice === 'arch') return { shape: 'arch', cornerRadius: 0, points: [] }
  return current
}

/** The CSS that clips a box of this size (screen pixels) to a mask: for the picture shown while cropping. */
export function maskStyle(
  mask: Mask | undefined,
  width: number,
  height: number
): { borderRadius?: string; clipPath?: string } {
  if (!mask) return {}
  if (mask.shape === 'ellipse') return { borderRadius: '50%' }
  if (mask.shape === 'rect')
    return { borderRadius: Math.min(Math.max(0, mask.cornerRadius), Math.min(width, height) / 2) + 'px' }
  if (mask.shape === 'arch') {
    const rx = width / 2
    const ry = Math.min(rx, height)
    return { borderRadius: rx + 'px ' + rx + 'px 0 0 / ' + ry + 'px ' + ry + 'px 0 0' }
  }
  if (mask.points.length >= 3)
    return { clipPath: 'polygon(' + mask.points.map((p) => p.x * 100 + '% ' + p.y * 100 + '%').join(', ') + ')' }
  return {}
}
