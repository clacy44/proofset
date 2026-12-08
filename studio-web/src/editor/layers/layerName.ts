/*
 * The name a person reads for a layer. The studio gives a layer a plain name of its own when it makes one ("CTA",
 * "Subheadline", "Promotional badge", "Hero"), and the product says those things in the words of the brief: the button, the
 * supporting line, the badge, the flat picture. So a layer that still has the studio's default name for its kind is shown in the brief's word.
 * A name the person gave is shown as given. This is only what is shown: the stored name is never changed because of it, and
 * renaming starts from the shown name (see renameTo) and writes only a name that is different.
 */
import type { Layer } from '../../api/types'

/** The names the studio gives a layer of a type when it makes one, and what the screen says in their place. */
const DEFAULT_NAMES: readonly { type: Layer['type']; stored: string; shown: string }[] = [
  { type: 'cta', stored: 'CTA', shown: 'Button' },
  { type: 'text', stored: 'Subheadline', shown: 'Supporting line' },
  { type: 'badge', stored: 'Promotional badge', shown: 'Badge' },
  { type: 'image', stored: 'Hero', shown: 'Flat picture' },
]

/** The name to show for a layer: every list, heading, tooltip, aria-label and announcement goes through here. */
export function layerLabel(layer: Pick<Layer, 'type' | 'name'>): string {
  const d = DEFAULT_NAMES.find((n) => n.type === layer.type && n.stored === layer.name)
  return d ? d.shown : layer.name
}

/**
 * What committing the rename field does. The field starts from the SHOWN name, so a commit that leaves it as it was must write
 * nothing: writing "Button" over the stored "CTA" would turn a default into a name the person never gave. A blank field writes
 * nothing either. A different name is written as typed, without the spaces around it.
 */
export function renameTo(layer: Pick<Layer, 'type' | 'name'>, typed: string): string | undefined {
  const name = typed.trim()
  if (name === '' || name === layerLabel(layer) || name === layer.name) return undefined
  return name
}
