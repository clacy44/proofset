/*
 * The five looks of a button (contract I.4): Pill, Pill outline, Rounded, Square and Ghost. A preset sets the fill,
 * the border, the text colour and the corner radius, and leaves the words, the size and the position alone. Colours
 * are brand tokens, so a change to the brand kit reaches the button.
 */
import type { CtaLayer, Fill, Stroke } from '../../api/types'

export type CtaPresetId = 'pill' | 'pillOutline' | 'rounded' | 'square' | 'ghost'

export const CTA_PRESETS: readonly { id: CtaPresetId; label: string }[] = [
  { id: 'pill', label: 'Pill' },
  { id: 'pillOutline', label: 'Pill outline' },
  { id: 'rounded', label: 'Rounded' },
  { id: 'square', label: 'Square' },
  { id: 'ghost', label: 'Ghost' }
]

const solid = (color: string): Fill => ({ type: 'solid', color })
const border = (color: string, fontSize: number): Stroke => ({
  color,
  width: Math.max(2, Math.round(fontSize * 0.07 * 10) / 10)
})

/** The radius that makes a pill of a button this tall. */
export function pillRadius(height: number): number {
  return Math.round((height / 2) * 100) / 100
}

/** The properties a preset sets, for a button of this size. */
export function ctaPreset(
  id: CtaPresetId,
  box: { height: number; fontSize: number }
): Pick<CtaLayer, 'fill' | 'stroke' | 'textColor' | 'cornerRadius'> {
  const soft = Math.round(box.fontSize * 0.35 * 100) / 100
  switch (id) {
    case 'pill':
      return {
        fill: solid('brand:accent'),
        stroke: undefined,
        textColor: 'brand:onAccent',
        cornerRadius: pillRadius(box.height)
      }
    case 'pillOutline':
      return {
        fill: undefined,
        stroke: border('brand:primary', box.fontSize),
        textColor: 'brand:primary',
        cornerRadius: pillRadius(box.height)
      }
    case 'rounded':
      return { fill: solid('brand:accent'), stroke: undefined, textColor: 'brand:onAccent', cornerRadius: soft }
    case 'square':
      return { fill: solid('brand:primary'), stroke: undefined, textColor: 'brand:onPrimary', cornerRadius: 0 }
    case 'ghost':
      return { fill: undefined, stroke: border('brand:ink', box.fontSize), textColor: 'brand:ink', cornerRadius: soft }
  }
}

/** Which preset a button looks like, or null when it has been changed beyond any of them. */
export function detectCtaPreset(l: Pick<CtaLayer, 'fill' | 'stroke' | 'cornerRadius' | 'height'>): CtaPresetId | null {
  const pill = l.cornerRadius >= l.height / 2 - 1
  if (l.fill && !l.stroke) {
    if (pill) return 'pill'
    return l.cornerRadius <= 0.5 ? 'square' : 'rounded'
  }
  if (!l.fill && l.stroke) return pill ? 'pillOutline' : 'ghost'
  return null
}
