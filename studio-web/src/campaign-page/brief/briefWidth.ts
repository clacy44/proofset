import type { SplitterSpec } from '../../ui'

/** Where the width of the brief sidebar is remembered. */
export const BRIEF_WIDTH_KEY = 'proofset.brief.width'

/** Where the width of the brief of a campaign with no creatives is remembered: dragging the wide draft layout leaves the other alone. */
export const BRIEF_WIDTH_EARLY_KEY = 'proofset.brief.width.early'

/** The width of the sidebar nobody has resized: a bit over a quarter of the window, between 360 and 450 pixels. */
export function defaultBriefWidth(viewport: number): number {
  return Math.min(450, Math.max(360, Math.round(viewport * 0.28)))
}

/**
 * The width of the brief of a campaign that has no creatives yet, when nobody has resized it: the brief is the screen then, so it gets
 * two fifths of the window, between 360 and 640 pixels, and the empty card takes what is left. (The new-campaign page says the same in CSS.)
 */
export function earlyBriefWidth(viewport: number): number {
  return Math.min(640, Math.max(360, Math.round(viewport * 0.42)))
}

/** The sidebar may be a little narrower than it has ever been, and up to half the window. */
export const BRIEF_SPLIT: SplitterSpec = { min: 320, maxShare: 0.5, fallback: defaultBriefWidth }

/** The same limits, with the wider default of a campaign that has no creatives. A width the person dragged is kept as it is in both. */
export const BRIEF_SPLIT_EARLY: SplitterSpec = { ...BRIEF_SPLIT, fallback: earlyBriefWidth }
