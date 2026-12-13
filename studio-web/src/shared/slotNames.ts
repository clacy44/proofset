/**
 * The one place that owns the plain name of a template slot. Every screen that shows a slot id to a person (the editor's
 * "Not shown" list and its toast, a layer called by its slot) goes through slotName, so the same slot has the same name
 * everywhere the web app words it. The studio words its own sentences from its own names ("The legal line was left out",
 * "The button label was reduced to ..."): those are shown as the studio wrote them, are not made from this table, and
 * the button is "Button" here and "the button label" there.
 */
import { deviceName } from './deviceNames'

const NAMES: Readonly<Record<string, string>> = {
  legal: 'Legal line',
  hero: 'Flat picture',
  backdrop: 'Backdrop',
  product: 'Product',
  eyebrow: 'Eyebrow',
  subheadline: 'Supporting line',
  badge: 'Badge',
  cta: 'Button',
  headline: 'Headline',
  logo: 'Logo'
}

/** "legal" becomes "Legal line"; a slot of a seam's device by its kind (deviceNames.ts); a slot with no entry above is read from its id: "sun-halo" becomes "Sun halo". */
export function slotName(slot: string): string {
  const known = NAMES[slot] ?? deviceName(slot)
  if (known) return known
  const s = slot.replace(/[-_]+/g, ' ').trim()
  if (s === '') return 'Layer'
  return s.charAt(0).toUpperCase() + s.slice(1)
}
