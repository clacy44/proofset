/*
 * The accent line of a text: one line of it in another colour, drawn by the server on the first or the last of the lines that have words.
 * The browser draws no text, so all the editor does is write the choice into the layer.
 */
import type { AccentLine, TextLayer } from '../../api/types'

export type AccentChoice = 'none' | AccentLine

/** The colour a new accent line starts with: the brand's accent colour. */
export const DEFAULT_ACCENT_COLOR = 'brand:accent'

export function accentChoice(layer: TextLayer): AccentChoice {
  return layer.accent?.line ?? 'none'
}

/** The patch for a choice: none removes the accent; a line keeps the colour already chosen, else the brand's accent. */
export function accentPatch(layer: TextLayer, choice: AccentChoice): Partial<TextLayer> {
  if (choice === 'none') return { accent: undefined }
  return { accent: { line: choice, color: layer.accent?.color ?? DEFAULT_ACCENT_COLOR } }
}
