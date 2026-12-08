/*
 * Colours, fills and strokes as the document model has them (contract B.1, B.2), without any screen: what a colour
 * reference is, how a brand token resolves, how a gradient is drawn in CSS, and the small edits the colour, fill and
 * stroke controls make. The controls (ColorField, FillField, StrokeField) are thin shells around this file.
 */
import type { BrandColorToken, ColorRef, Fill, GradientStop, LinearFill, SolidFill, Stroke } from '../../api/types'

/** The brand swatches, in the order the picker shows them. */
export const BRAND_TOKENS: readonly { token: BrandColorToken; label: string }[] = [
  { token: 'primary', label: 'Brand' },
  { token: 'secondary', label: 'Second' },
  { token: 'accent', label: 'Button' },
  { token: 'surface', label: 'Background' },
  { token: 'ink', label: 'Text' },
  { token: 'onPrimary', label: 'Text on brand' },
  { token: 'onAccent', label: 'Button text' }
]

const TOKEN_LABEL = new Map<string, string>(BRAND_TOKENS.map((t) => [t.token, t.label]))

const HEX = /^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$/
const TOKEN = /^brand:(primary|secondary|accent|surface|ink|onPrimary|onAccent)$/

/** "brand:primary" gives "primary"; anything else gives null. */
export function tokenOf(c: ColorRef): BrandColorToken | null {
  const m = TOKEN.exec(c)
  return m ? (m[1] as BrandColorToken) : null
}

export function brandRef(token: BrandColorToken): ColorRef {
  return 'brand:' + token
}

/**
 * What a person typed as a colour, as "#RRGGBB" (or "#RRGGBBAA"), upper case; null when it is not one. The leading
 * "#" is optional and three digits are expanded ("f80" is "#FF8800").
 */
export function normalizeHex(text: string): ColorRef | null {
  let t = text.trim().replace(/^#/, '')
  if (/^[0-9A-Fa-f]{3}$/.test(t)) t = t.replace(/./g, (c) => c + c)
  if (!/^([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$/.test(t)) return null
  return '#' + t.toUpperCase()
}

/** The colour as the server will draw it: a brand token through the brand's own colours, a hex as itself. */
export function resolveColor(ref: ColorRef, tokens: Readonly<Record<string, string>> | undefined): string | undefined {
  const token = tokenOf(ref)
  if (token) return tokens?.[token]?.toUpperCase()
  return HEX.test(ref) ? ref.toUpperCase() : undefined
}

export interface ColorDescription {
  /** "Primary" for a brand colour, the hex for a custom one. */
  name: string
  /** The colour it stands for, when known. */
  hex: string | undefined
  token: BrandColorToken | null
}

export function describeColor(ref: ColorRef, tokens: Readonly<Record<string, string>> | undefined): ColorDescription {
  const token = tokenOf(ref)
  const hex = resolveColor(ref, tokens)
  if (token) return { name: TOKEN_LABEL.get(token) ?? token, hex, token }
  return { name: ref.toUpperCase(), hex, token: null }
}

/** "#RRGGBB" plus an extra opacity as a CSS colour. */
export function rgbaOf(hex: string, opacity = 1): string {
  const h = hex.replace('#', '')
  const r = parseInt(h.slice(0, 2), 16)
  const g = parseInt(h.slice(2, 4), 16)
  const b = parseInt(h.slice(4, 6), 16)
  const own = h.length === 8 ? parseInt(h.slice(6, 8), 16) / 255 : 1
  const a = Math.round(Math.min(1, Math.max(0, own * opacity)) * 1000) / 1000
  return 'rgba(' + r + ', ' + g + ', ' + b + ', ' + a + ')'
}

/** The six digits a native colour picker understands. */
export function pickerValue(hex: string | undefined): string {
  return hex && HEX.test(hex) ? '#' + hex.slice(1, 7).toLowerCase() : '#000000'
}

// ---------------------------------------------------------------- recent colours

export const RECENT_MAX = 8

/** A colour used lately goes to the front; the list keeps each colour once and at most RECENT_MAX of them. */
export function pushRecent(list: readonly string[], hex: string, max = RECENT_MAX): string[] {
  const h = hex.toUpperCase()
  return [h, ...list.filter((c) => c !== h)].slice(0, max)
}

const RECENT_KEY = 'studio.editor.recentColors'

export interface RecentStore {
  get: () => readonly string[]
  remember: (hex: string) => void
  subscribe: (fn: () => void) => () => void
}

/** The recent colours, kept in the browser (any storage with getItem and setItem will do, for the tests). */
export function createRecentStore(storage: Pick<Storage, 'getItem' | 'setItem'> | undefined): RecentStore {
  const read = (): string[] => {
    try {
      const raw = storage?.getItem(RECENT_KEY)
      const list: unknown = raw ? JSON.parse(raw) : []
      return Array.isArray(list)
        ? list.filter((c): c is string => typeof c === 'string' && HEX.test(c)).slice(0, RECENT_MAX)
        : []
    } catch {
      return []
    }
  }
  let list: readonly string[] = read()
  const subs = new Set<() => void>()
  return {
    get: () => list,
    remember: (hex) => {
      if (!HEX.test(hex)) return
      const next = pushRecent(list, hex)
      if (next.length === list.length && next.every((c, i) => c === list[i])) return
      list = next
      try {
        storage?.setItem(RECENT_KEY, JSON.stringify(list))
      } catch {
        /* the list is only a convenience */
      }
      subs.forEach((f) => f())
    },
    subscribe: (fn) => {
      subs.add(fn)
      return () => void subs.delete(fn)
    }
  }
}

// ---------------------------------------------------------------- fills

export type FillMode = 'none' | 'solid' | 'linear'

export const MAX_STOPS = 4
export const MIN_STOPS = 2

export function fillMode(f: Fill | undefined): FillMode {
  return f ? f.type : 'none'
}

/** The colour a fill is mostly made of: the solid colour, or the first stop. */
export function leadColor(f: Fill | undefined, fallback: ColorRef): ColorRef {
  if (!f) return fallback
  return f.type === 'solid' ? f.color : (f.stops[0]?.color ?? fallback)
}

export function solidFill(color: ColorRef): SolidFill {
  return { type: 'solid', color }
}

/** A gradient that starts from a colour and fades out downwards: the usual first gradient of a scrim. */
export function defaultLinear(color: ColorRef): LinearFill {
  return {
    type: 'linear',
    angle: 90,
    stops: [
      { offset: 0, color, opacity: 1 },
      { offset: 1, color, opacity: 0 }
    ]
  }
}

/** Switches a fill to another mode, carrying its colour over. */
export function changeMode(f: Fill | undefined, mode: FillMode, fallback: ColorRef): Fill | undefined {
  if (mode === 'none') return undefined
  if (mode === fillMode(f)) return f
  const lead = leadColor(f, fallback)
  return mode === 'solid' ? solidFill(lead) : defaultLinear(lead)
}

const round3 = (n: number) => Math.round(n * 1000) / 1000

/** A new stop in the widest gap, with the colour of the stop before it. */
export function addStop(stops: readonly GradientStop[]): GradientStop[] {
  if (stops.length >= MAX_STOPS) return [...stops]
  let at = 0
  let widest = -1
  for (let i = 0; i < stops.length - 1; i++) {
    const gap = (stops[i + 1] as GradientStop).offset - (stops[i] as GradientStop).offset
    if (gap > widest) {
      widest = gap
      at = i
    }
  }
  const before = stops[at] as GradientStop
  const after = stops[at + 1] as GradientStop
  const made: GradientStop = {
    offset: round3((before.offset + after.offset) / 2),
    color: before.color,
    opacity: before.opacity
  }
  return [...stops.slice(0, at + 1), made, ...stops.slice(at + 1)]
}

export function removeStop(stops: readonly GradientStop[], index: number): GradientStop[] {
  if (stops.length <= MIN_STOPS) return [...stops]
  return stops.filter((_, i) => i !== index)
}

/** Moves a stop, never past its neighbours (the offsets stay ascending, as the server requires). */
export function moveStop(stops: readonly GradientStop[], index: number, offset: number): GradientStop[] {
  const lo = index > 0 ? (stops[index - 1] as GradientStop).offset : 0
  const hi = index < stops.length - 1 ? (stops[index + 1] as GradientStop).offset : 1
  const next = round3(Math.min(hi, Math.max(lo, offset)))
  return stops.map((s, i) => (i === index ? { ...s, offset: next } : s))
}

export function patchStop(stops: readonly GradientStop[], index: number, patch: Partial<GradientStop>): GradientStop[] {
  return stops.map((s, i) => (i === index ? { ...s, ...patch } : s))
}

/** A gradient as CSS: the contract's angle 0 runs left to right and 90 top to bottom; CSS 90deg is left to right. */
export function gradientCss(fill: LinearFill, tokens: Readonly<Record<string, string>> | undefined): string {
  const stops = fill.stops.map((s) => {
    const hex = resolveColor(s.color, tokens)
    return (hex ? rgbaOf(hex, s.opacity) : 'transparent') + ' ' + round3(s.offset * 100) + '%'
  })
  return 'linear-gradient(' + round3(fill.angle + 90) + 'deg, ' + stops.join(', ') + ')'
}

// ---------------------------------------------------------------- strokes

export const MAX_STROKE = 200

/** A stroke to start from when the outline is switched on: a hairline in a colour the picture already has. */
export function defaultStroke(color: ColorRef, artboardMin: number): Stroke {
  return { color, width: Math.max(1, Math.round(artboardMin * 0.004)) }
}
