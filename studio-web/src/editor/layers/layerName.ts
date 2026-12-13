/*
 * The name a person reads for a layer. The studio gives a layer a plain name of its own when it makes one ("CTA",
 * "Subheadline", "Promotional badge", "Hero"), and the product says those things in the words of the brief: the button, the
 * supporting line, the badge, the flat picture. So a layer that still has the studio's default name for its kind is shown in the brief's word.
 * A name the person gave is shown as given. This is only what is shown: the stored name is never changed because of it, and
 * renaming starts from the shown name (see renameTo) and writes only a name that is different.
 */
import type { Layer } from '../../api/types'
import { deviceName, deviceSlotOfName, isDeviceName } from '../../shared/deviceNames'

/** The names the studio gives a layer of a type when it makes one, and what the screen says in their place. */
const DEFAULT_NAMES: readonly { type: Layer['type']; stored: string; shown: string }[] = [
  { type: 'cta', stored: 'CTA', shown: 'Button' },
  { type: 'text', stored: 'Subheadline', shown: 'Supporting line' },
  { type: 'badge', stored: 'Promotional badge', shown: 'Badge' },
  { type: 'image', stored: 'Hero', shown: 'Flat picture' }
]

/** What the label of a layer needs to know of the others: the slots of the creative, so that the parts of a device can be counted. */
type Sibling = Pick<Layer, 'name'> & { slot?: string }

const slotOf = (l: Sibling): string | undefined => l.slot ?? deviceSlotOfName(l.name)

/**
 * The name to show for a layer: every list, heading, tooltip, aria-label and announcement goes through here. A layer the engine
 * named for one of a seam's devices ("Rider 2 swath 1") is shown by its kind ("Corner stroke 1 of 2"); `all` is the creative's
 * layers, which the count of parts is read from. A name the person typed is shown as typed.
 */
export function layerLabel(layer: Pick<Layer, 'type' | 'name'> & { slot?: string }, all?: readonly Sibling[]): string {
  const d = DEFAULT_NAMES.find((n) => n.type === layer.type && n.stored === layer.name)
  if (d) return d.shown
  if (isDeviceName(layer.name)) {
    const slot = slotOf(layer)
    const plain =
      slot === undefined
        ? undefined
        : deviceName(
            slot,
            all?.flatMap((l) => slotOf(l) ?? [])
          )
    if (plain !== undefined) return plain
  }
  return layer.name
}

/**
 * What committing the rename field does. The field starts from the SHOWN name, so a commit that leaves it as it was must write
 * nothing: writing "Button" over the stored "CTA" would turn a default into a name the person never gave. A blank field writes
 * nothing either. A different name is written as typed, without the spaces around it.
 */
export function renameTo(
  layer: Pick<Layer, 'type' | 'name'> & { slot?: string },
  typed: string,
  all?: readonly Sibling[]
): string | undefined {
  const name = typed.trim()
  if (name === '' || name === layerLabel(layer, all) || name === layer.name) return undefined
  return name
}
