/* Words for asset kinds and where a picture came from. */
import type { Asset, AssetKind, AssetOrigin } from '../api/types'

export const KIND_LABELS: Record<AssetKind, string> = {
  packshot: 'Product packshot',
  cutout: 'Product cutout',
  hero: 'Flat picture',
  lifestyle: 'Lifestyle picture',
  background: 'Background',
  logo: 'Logo lockup',
  icon: 'Icon',
  decor: 'Decoration',
  reference: 'Reference photo',
  export: 'Exported creative'
}

/** The order the filter row lists kinds in. */
export const KIND_ORDER: readonly AssetKind[] = [
  'packshot',
  'cutout',
  'hero',
  'lifestyle',
  'background',
  'logo',
  'icon',
  'decor',
  'reference',
  'export'
]

/** What a person can choose as a product's hero or reference photo. */
export const PRODUCT_IMAGE_KINDS: readonly AssetKind[] = ['packshot', 'cutout', 'hero', 'lifestyle', 'reference']

/** What a person can upload as. Exported creatives are made by the studio, never uploaded. */
export const UPLOAD_KINDS: readonly AssetKind[] = KIND_ORDER.filter((k) => k !== 'export')

export const ORIGIN_LABELS: Record<AssetOrigin, string> = {
  uploaded: 'Uploaded',
  generated: 'Generated',
  edited: 'Edited',
  derived: 'Copied from another asset',
  seeded: 'Demo content',
  exported: 'Exported'
}

/**
 * A picture the studio drew as a stand-in: the placeholder provider's output, and every copy of it (a duplicate, the same
 * bytes uploaded again, a picture made from one). The studio flags them all, blocks a creative that uses one in review,
 * and refuses to approve it.
 */
export const isStandIn = (asset: Asset): boolean => asset.provenance.placeholder === true

/** "Uploaded packshot", "Generated from a reference photo", "Demo flat picture": the line under a product's flat picture. */
export function heroBadge(asset: Asset | undefined): string {
  if (!asset) return 'Picture not found'
  const { origin, derivedFrom } = asset.provenance
  const kind = KIND_LABELS[asset.kind].toLowerCase()
  if (isStandIn(asset)) return 'Stand-in picture'
  if (origin === 'generated') return derivedFrom.length > 0 ? 'Generated from a reference photo' : 'Generated'
  if (origin === 'uploaded') return 'Uploaded ' + kind
  if (origin === 'seeded') return 'Demo ' + kind
  return ORIGIN_LABELS[origin] + ' ' + kind
}

/** A cut-out that Photoroom made from another picture: the same test the product card uses to say "Cut out by Photoroom". */
const isPhotoroomCutout = (asset: Asset): boolean =>
  asset.kind === 'cutout' &&
  asset.provenance.provider === 'photoroom' &&
  (asset.provenance.origin === 'derived' || asset.provenance.origin === 'edited')

/**
 * Where a picture came from, in a few words for the Source row: "Uploaded", "Generated", "Generated · Stand-in", "Demo picture",
 * "Copy" (the original is named beside it by the pane), "Cut out by Photoroom" for a cut-out that Photoroom made, with the provider
 * after a dot when one is recorded. It never prints the provenance note, which is written for the pipeline.
 */
export function sourceLine(asset: Asset): string {
  if (isPhotoroomCutout(asset)) return 'Cut out by Photoroom'
  const { origin, provider } = asset.provenance
  const base: Record<AssetOrigin, string> = {
    uploaded: 'Uploaded',
    generated: 'Generated',
    edited: 'Edited',
    derived: 'Copy',
    seeded: 'Demo picture',
    exported: 'Exported'
  }
  const parts = [base[origin]]
  if (isStandIn(asset)) parts.push('Stand-in')
  // A copy was not made by a provider: the provider belongs to the picture it was copied from.
  else if (provider && origin !== 'derived') parts.push(provider.charAt(0).toUpperCase() + provider.slice(1))
  return parts.join(' \u00b7 ')
}

/** The word between the Source line and the picture it names: a copy is "of" its original, anything else was made "from" it. */
export const sourceJoin = (asset: Asset): 'of' | 'from' =>
  asset.provenance.origin === 'derived' && !isPhotoroomCutout(asset) ? 'of' : 'from'

/** Provider and model in one phrase, or what is known of it. */
export function providerLine(asset: Asset): string {
  const { provider, model, origin, note } = asset.provenance
  if (provider && model) return provider.charAt(0).toUpperCase() + provider.slice(1) + ' \u00b7 ' + model
  if (provider) return provider.charAt(0).toUpperCase() + provider.slice(1)
  if (origin === 'uploaded') return 'Uploaded by you'
  if (origin === 'generated') return note ?? 'Not recorded'
  return ORIGIN_LABELS[origin]
}
