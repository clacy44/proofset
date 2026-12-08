/*
 * The arithmetic of a resizable panel: the limits for a window, the clamp, what a key or a drag does to the width, and
 * how the chosen width is remembered. No React in here, so it is tested on its own; Splitter.tsx wires it to a handle.
 */

/** The smallest and largest width a panel may have, in pixels. */
export interface SplitterLimits {
  min: number
  max: number
}

/** What a panel is allowed to be: never narrower than `min`, never wider than `maxShare` of the window. */
export interface SplitterSpec {
  min: number
  /** The largest share of the window the panel may take (0.5 is half). */
  maxShare: number
  /** The width of a panel nobody has resized, for a window this wide. */
  fallback: (viewport: number) => number
}

/** One arrow-key step, and the larger step with Shift held, in pixels. */
export const SPLITTER_STEP = 24
export const SPLITTER_BIG_STEP = 96

/** The limits in a window this wide. A window too narrow for the share still gets `min`: the limits never cross. */
export function limitsFor(spec: Pick<SplitterSpec, 'min' | 'maxShare'>, viewport: number): SplitterLimits {
  const max = Math.floor(viewport * spec.maxShare)
  return { min: spec.min, max: Math.max(spec.min, max) }
}

/** A width inside the limits, in whole pixels. Anything that is not a number falls back to the lower limit. */
export function clampWidth(width: number, limits: SplitterLimits): number {
  if (!Number.isFinite(width)) return limits.min
  return Math.min(limits.max, Math.max(limits.min, Math.round(width)))
}

/** What the panel measures now: the remembered width when there is one, else the default for the window, kept inside the limits. */
export function currentWidth(stored: number | undefined, spec: SplitterSpec, viewport: number): number {
  const limits = limitsFor(spec, viewport)
  return clampWidth(stored ?? spec.fallback(viewport), limits)
}

/**
 * The width a key asks for, or undefined when the key is not one the separator answers. Right widens a panel that sits
 * on the left, Left narrows it; Home and End go to the limits; Shift makes the arrow step larger.
 */
export function widthForKey(key: string, width: number, limits: SplitterLimits, shift = false): number | undefined {
  const step = shift ? SPLITTER_BIG_STEP : SPLITTER_STEP
  switch (key) {
    case 'ArrowRight':
      return clampWidth(width + step, limits)
    case 'ArrowLeft':
      return clampWidth(width - step, limits)
    case 'Home':
      return limits.min
    case 'End':
      return limits.max
    default:
      return undefined
  }
}

/** The width after a drag: where it started, plus how far the pointer moved to the right. */
export function widthForDrag(startWidth: number, startX: number, x: number, limits: SplitterLimits): number {
  return clampWidth(startWidth + (x - startX), limits)
}

type ReadStore = Pick<Storage, 'getItem'>
type WriteStore = Pick<Storage, 'setItem' | 'removeItem'>

/** The width remembered under this key, or undefined. Never throws: a blocked store or a stray value means "none". */
export function readWidth(store: ReadStore | undefined, key: string): number | undefined {
  try {
    const raw = store?.getItem(key)
    if (raw === null || raw === undefined || raw.trim() === '') return undefined
    const n = Number(raw)
    return Number.isFinite(n) && n > 0 ? n : undefined
  } catch {
    return undefined
  }
}

/** Remembers a width, or forgets it when given undefined. A blocked store is not an error: the choice only lasts for the visit. */
export function writeWidth(store: WriteStore | undefined, key: string, width: number | undefined): void {
  try {
    if (width === undefined) store?.removeItem(key)
    else store?.setItem(key, String(Math.round(width)))
  } catch {
    /* the width is only a convenience */
  }
}
