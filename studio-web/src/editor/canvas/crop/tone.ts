import type { ColorRef, ImageTone } from '../../../api/types'
import { resolveColor } from '../../inspectors/colorModel'

/** The share, in 100, of the tint that a tinted picture shows when the tone does not say: the server's DEFAULT_TONE_AMOUNT. */
export const DEFAULT_TONE_AMOUNT = 70

/** The CSS filter that turns a picture to grays, as the server does for a mono or a tinted tone, and darker and stronger in contrast for a deep one; undefined for a picture that keeps its colors. */
export function toneFilter(tone: ImageTone | undefined): string | undefined {
  if (!tone || tone.mode === 'none') return undefined
  return tone.mode === 'deep' ? 'grayscale(1) brightness(0.8) contrast(1.4)' : 'grayscale(1)'
}

export interface ToneTint {
  /** "#RRGGBB" of the color laid over the grays. */
  color: string
  /** 0 to 1: the tone's amount. */
  opacity: number
}

/** The color that a tinted picture has laid over its grays, and how much of it; null for any other tone, and for a tint the brand has no color for. */
export function toneTint(
  tone: ImageTone | undefined,
  tokens: Readonly<Record<string, string>> | undefined
): ToneTint | null {
  if (!tone || tone.mode !== 'tinted' || !tone.tint) return null
  const color = resolveColor(tone.tint as ColorRef, tokens)
  if (!color) return null
  const amount = Math.min(100, Math.max(0, tone.amount ?? DEFAULT_TONE_AMOUNT))
  return { color, opacity: amount / 100 }
}
