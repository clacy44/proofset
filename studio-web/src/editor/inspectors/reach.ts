/*
 * How far an edit made in the editor reaches, and where the whole campaign is edited instead. Pure: the screens
 * (the inspectors' "This size only" line, the "Not shown" list) read their words and addresses from here.
 */
import type { Layer, LinkField } from '../../api/types'
import { briefPath } from '../../shared/paths'

/** The field of the brief's Copy part that a link or a slot of the creative is written in (amendment A4). */
export type BriefKey = 'headline' | 'supporting' | 'eyebrow' | 'button' | 'badge' | 'legal'

const KEYS: Readonly<Record<string, BriefKey>> = {
  headline: 'headline',
  subheadline: 'supporting',
  eyebrow: 'eyebrow',
  cta: 'button',
  badge: 'badge',
  legal: 'legal'
}

/** The brief field for a slot or link name; undefined for one that is not copy (the picture, the logo, a decoration). */
export function briefKeyOf(slot: string | undefined): BriefKey | undefined {
  return slot ? KEYS[slot] : undefined
}

/** The brief, opened at a field in one language: /campaigns/:id?focus=<key>&lang=<locale>. */
export function briefHref(campaignId: string, slot: string | undefined, locale: string): string {
  const key = briefKeyOf(slot)
  return briefPath(campaignId, key, locale)
}

/** The layer property each kind of link fills (contract B.3). */
export const LINK_PROPERTY: Readonly<Record<LinkField, string>> = {
  eyebrow: 'text',
  headline: 'text',
  subheadline: 'text',
  cta: 'text',
  legal: 'text',
  badge: 'lines',
  hero: 'asset',
  backdrop: 'asset',
  product: 'asset',
  logo: 'variant'
}

/** The links that get a "This size only" line: the words of the brief and the hero picture. */
const REACHING: ReadonlySet<LinkField> = new Set<LinkField>([
  'eyebrow',
  'headline',
  'subheadline',
  'cta',
  'legal',
  'badge',
  'hero'
])

/**
 * The links that can be reverted but have no place in the campaign to edit for every size: the logo's version is chosen here,
 * and the backdrop and the product are chosen in the sheet that makes them (which changes every size itself).
 */
const REVERT_ONLY: ReadonlySet<LinkField> = new Set<LinkField>(['logo', 'backdrop', 'product'])

export interface Reach {
  /** The layer's words or picture differ from what the campaign gave it: the server records the property as edited, or the edit is not saved yet. */
  edited: boolean
  /** The layer property that "Revert" asks the studio to put back. */
  property: string
  /** The link, which says where "Edit for all sizes" goes. */
  link: LinkField
  /** Whether "Edit for all sizes" is offered: false for the logo, the backdrop and the product (they get "Edited here" and Revert, nothing else). */
  offerAll: boolean
}

/**
 * Whether the layer is a copy of the campaign's words or picture, and whether it has been edited here. The studio
 * records which properties of a layer were edited by hand (`overrides`); an edit that is not saved yet differs from
 * the saved layer. Nothing here guesses the campaign's text. The logo is the one link that can be reverted but is not
 * edited for all sizes.
 */
export function reachOf(layer: Layer, saved: Layer | undefined): Reach | null {
  const link = layer.link
  if (!link || !(REACHING.has(link) || REVERT_ONLY.has(link))) return null
  const property = LINK_PROPERTY[link]
  const now = (layer as unknown as Record<string, unknown>)[property]
  const was = saved ? (saved as unknown as Record<string, unknown>)[property] : now
  const edited = layer.overrides.includes(property) || JSON.stringify(now) !== JSON.stringify(was)
  return { edited, property, link, offerAll: !REVERT_ONLY.has(link) }
}
