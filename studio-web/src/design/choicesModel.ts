import { useCallback, useEffect, useState } from 'react'
import { layoutChoices } from '../api/layouts'
import type { JsonObject, LayoutChoicesAnswer } from '../api/types'

/** The six styles, by the words on the wire (the studio's own enum: "photoLed" is shown as "Photo-led"). */
export const STYLES = ['minimal', 'editorial', 'geometric', 'organic', 'bold', 'photoLed'] as const
export type DesignStyle = (typeof STYLES)[number]

/** How full the designs are: no band means as full as the checks allow. */
export const DENSITIES = ['quiet', 'balanced', 'rich'] as const
export type DesignDensity = (typeof DENSITIES)[number]

/** What the person chose; a field that is absent is "Any". */
export interface DesignChoices {
  style?: DesignStyle
  density?: DesignDensity
}

export const STYLE_LABELS: Record<DesignStyle, string> = {
  minimal: 'Minimal',
  editorial: 'Editorial',
  geometric: 'Geometric',
  organic: 'Organic',
  bold: 'Bold',
  photoLed: 'Photo-led'
}

export const DENSITY_LABELS: Record<DesignDensity, string> = { quiet: 'Quiet', balanced: 'Balanced', rich: 'Rich' }

/** One plain sentence for each style, in a designer's words. */
export const STYLE_MEANING: Record<DesignStyle, string> = {
  minimal: 'A plain split or one framed shape, with at most one small decoration.',
  editorial: 'A straight split or a frame, set in editorial type, with only fine lines for decoration.',
  geometric: "A diagonal cut with bands of the brand's colors.",
  organic: 'Curves: an arc, an arch or a circle, on a light ground.',
  bold: 'Poster or caps type with swaths, dots and bands, on a light, accent or dark ground.',
  photoLed: 'The picture fills the canvas under a tint or a scrim, with at most one small decoration.'
}

/** What "Any" means for style: the studio spreads the three designs over three styles. */
export const STYLE_ANY_MEANING = 'The three designs will differ in style.'

export const DENSITY_MEANING: Record<DesignDensity, string> = {
  quiet: 'One or two devices and a calm ground around the words.',
  balanced: 'Two to four devices, at least one crossing the edge of the picture.',
  rich: 'Four to six devices, some overlapping, with texture and marks in the banners too.'
}

const isStyle = (v: unknown): v is DesignStyle => STYLES.some((s) => s === v)
const isDensity = (v: unknown): v is DesignDensity => DENSITIES.some((d) => d === v)

/** What a job was asked for, read from its own request (a job started elsewhere, or by an older studio, may have neither). */
export function choicesOf(request: JsonObject): DesignChoices {
  const { style, density } = request
  return { ...(isStyle(style) ? { style } : {}), ...(isDensity(density) ? { density } : {}) }
}

/** The words that say what a run was asked for ("Geometric style, quiet density"), or undefined when nothing was chosen. */
export function askedWords(c: DesignChoices): string | undefined {
  const parts = [
    c.style ? STYLE_LABELS[c.style] + ' style' : undefined,
    c.density ? DENSITY_LABELS[c.density].toLowerCase() + ' density' : undefined
  ].filter((p): p is string => p !== undefined)
  if (parts.length === 0) return undefined
  const [first, ...rest] = parts
  return [first!.charAt(0).toUpperCase() + first!.slice(1), ...rest].join(', ')
}

/** The densities the chosen style does not allow, each with the studio's reason; empty when the studio did not say (no table, no style). */
export function unavailableFor(
  table: LayoutChoicesAnswer | undefined,
  style: DesignStyle | undefined
): Record<string, string> {
  const entry = table?.styles.find((s) => s.word === style)
  return Object.fromEntries((entry?.unavailable ?? []).map((u) => [u.density, u.why]))
}

/** What a change of style leaves: the same choices with the new style, and the density moved back to Any when the new style does not allow it. */
export interface StyleChange {
  choices: DesignChoices
  /** The reason of the studio for the density that was moved back, when one was. */
  moved?: string
}

export function chooseStyle(
  current: DesignChoices,
  style: DesignStyle | undefined,
  table: LayoutChoicesAnswer | undefined
): StyleChange {
  const why = current.density ? unavailableFor(table, style)[current.density] : undefined
  if (why) return { choices: { ...(style ? { style } : {}) }, moved: why }
  return { choices: { ...current, style } }
}

/** The studio's table of what goes with what, read once when the maker opens; undefined while it loads and when the route fails (every chip then stays enabled). */
export function useLayoutChoices(): LayoutChoicesAnswer | undefined {
  const [table, setTable] = useState<LayoutChoicesAnswer>()
  useEffect(() => {
    let live = true
    layoutChoices().then(
      (answer) => live && setTable(answer),
      () => undefined
    )
    return () => {
      live = false
    }
  }, [])
  return table
}

// The choices stay for each campaign while the page is open (the dialog is closed and opened, the maker is left and came back to).
const remembered = new Map<string, DesignChoices>()

export const recalledChoices = (campaignId: string): DesignChoices => remembered.get(campaignId) ?? {}
export const rememberChoices = (campaignId: string, c: DesignChoices) => void remembered.set(campaignId, c)

/** The campaign's choices, kept while the page is open. */
export function useDesignChoices(campaignId: string) {
  const [choices, setState] = useState<DesignChoices>(() => recalledChoices(campaignId))
  const set = useCallback(
    (next: DesignChoices) => {
      rememberChoices(campaignId, next)
      setState(next)
    },
    [campaignId]
  )
  return [choices, set] as const
}
