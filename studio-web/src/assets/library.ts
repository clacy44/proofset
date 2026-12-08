/* The pure part of the asset library: filtering, counts, tags, and the words for what an asset is used by. */
import type { Asset, AssetKind, Dependent } from '../api/types'
import { languageName, languageShort } from '../shared/languages'
import { KIND_LABELS, KIND_ORDER } from './kinds'

export type KindFilter = AssetKind | 'all'

export interface LibraryFilter {
  kind: KindFilter
  /** A tag the asset must carry, or ''. */
  tag: string
}

export const NO_ASSET_FILTER: LibraryFilter = { kind: 'all', tag: '' }

export function filterAssets(items: readonly Asset[], f: LibraryFilter): Asset[] {
  return items.filter((a) => (f.kind === 'all' || a.kind === f.kind) && (f.tag === '' || a.tags.includes(f.tag)))
}

/** How many assets of each kind there are, for the filter row; kinds with none are left out, in the usual order. */
export function kindCounts(items: readonly Asset[]): { kind: AssetKind; count: number }[] {
  const n = new Map<AssetKind, number>()
  for (const a of items) n.set(a.kind, (n.get(a.kind) ?? 0) + 1)
  return KIND_ORDER.filter((k) => n.has(k)).map((kind) => ({ kind, count: n.get(kind) ?? 0 }))
}

/** Every tag in use, most used first, then alphabetical. */
export function tagCounts(items: readonly Asset[]): { tag: string; count: number }[] {
  const n = new Map<string, number>()
  for (const a of items) for (const t of a.tags) n.set(t, (n.get(t) ?? 0) + 1)
  return [...n].map(([tag, count]) => ({ tag, count })).sort((a, b) => b.count - a.count || a.tag.localeCompare(b.tag))
}

/** Tags as typed: separated by commas, trimmed, lower case, no leading #, no empties, no repeats. */
export function parseTags(text: string): string[] {
  const out: string[] = []
  for (const part of text.split(',')) {
    const t = part.trim().replace(/^#+/, '').trim().toLowerCase()
    if (t && !out.includes(t)) out.push(t)
  }
  return out
}

/** The asset's name without its extension, for a rename field that keeps the extension apart. */
export function splitExtension(name: string): { stem: string; ext: string } {
  const dot = name.lastIndexOf('.')
  return dot > 0 && dot >= name.length - 6
    ? { stem: name.slice(0, dot), ext: name.slice(dot) }
    : { stem: name, ext: '' }
}

/** One creative that uses a picture: its size and language, and the key the editor opens it by. */
export interface UsedCreative {
  /** productId/formatId/locale, the editor's address of the creative. */
  key: string
  /** The size's name; absent when the size was deleted. */
  formatName?: string
  /** The size's id: what a creative's size is told apart by, since a size can lose its name. */
  formatId?: string
  locale?: string
}

/** Everything one product of one campaign uses a picture for: the one row of the pane's usage. */
export interface UsageGroup {
  id: string
  campaignId: string
  campaignName: string
  productName: string
  hero: boolean
  reference: boolean
  creatives: UsedCreative[]
}

/** A brand kit that holds the picture: its logo, or a packaging photo. */
export interface BrandUse {
  brandId: string
  brandName: string
  role: 'brandLogo' | 'other'
}

/**
 * The structured usage the server sends (one entry per hero, reference, creative or brand kit) as the pane shows it: one
 * group per campaign and product, in the order the server listed them, and the brand kits apart. The page never reads a
 * sentence: only the fields.
 */
export function groupUsage(dependents: readonly Dependent[]): { groups: UsageGroup[]; brands: BrandUse[] } {
  const groups = new Map<string, UsageGroup>()
  const brands: BrandUse[] = []
  for (const d of dependents) {
    if (d.role === 'brandLogo' || d.role === 'other') {
      // ux-wire-contract S2: brandName is always sent with a brand kit's logo or packaging photo.
      if (d.brandId) brands.push({ brandId: d.brandId, brandName: d.brandName!, role: d.role })
      continue
    }
    if (!d.campaignId) continue
    const id = d.campaignId + '/' + (d.productId ?? '')
    let g = groups.get(id)
    if (!g) {
      // ux-wire-contract S2: campaignName is always sent with a campaignId. A product or a size can be gone, so those two keep a word.
      g = {
        id,
        campaignId: d.campaignId,
        campaignName: d.campaignName!,
        productName: d.productName ?? 'Removed product',
        hero: false,
        reference: false,
        creatives: []
      }
      groups.set(id, g)
    }
    if (d.role === 'hero') g.hero = true
    else if (d.role === 'reference') g.reference = true
    else if (d.key) g.creatives.push({ key: d.key, formatName: d.formatName, formatId: d.formatId, locale: d.locale })
  }
  return { groups: [...groups.values()], brands }
}

/**
 * The sizes behind a group's creatives: one entry per size, in the order each size first appears, with that size's
 * creatives (one to a language) in the order the server listed them. A size is told apart by its id, so a deleted size
 * (no name any more) is a size of its own and never merges with another.
 */
export function sizesOf(
  creatives: readonly UsedCreative[]
): { id: string; formatName?: string; creatives: UsedCreative[] }[] {
  const sizes = new Map<string, { id: string; formatName?: string; creatives: UsedCreative[] }>()
  for (const c of creatives) {
    // The key is productId/formatId/locale, so an entry without a formatId still has its size in its key.
    const id = c.formatId ?? c.key.split('/')[1] ?? c.key
    let s = sizes.get(id)
    if (!s) {
      s = { id, formatName: c.formatName, creatives: [] }
      sizes.set(id, s)
    }
    s.formatName ??= c.formatName
    s.creatives.push(c)
  }
  return [...sizes.values()]
}

/**
 * The short word that stands for each language on a size's row, keyed by locale: the language alone ("Spanish") unless
 * two locales of the group share it ("Spanish (Mexico)" and "Spanish (Spain)"), then each is told apart by its full name.
 */
export function languageMarks(creatives: readonly UsedCreative[]): Map<string, string> {
  const locales = [...new Set(creatives.map((c) => c.locale).filter((l): l is string => !!l))]
  const marks = new Map<string, string>()
  for (const l of locales) {
    const short = languageShort(l)
    marks.set(l, locales.some((o) => o !== l && languageShort(o) === short) ? languageName(l) : short)
  }
  return marks
}

/** "Summer Refresh · Sea Salt Bar". */
export const usageTitle = (g: UsageGroup): string => g.campaignName + ' \u00b7 ' + g.productName

/** The role word of a group: "Flat picture", "Reference", "Flat picture and reference", or "In creatives" when it is only used by creatives. */
export function roleWord(g: UsageGroup): string {
  if (g.hero && g.reference) return 'Flat picture and reference'
  if (g.hero) return 'Flat picture'
  if (g.reference) return 'Reference'
  return 'In creatives'
}

/** "30 creatives", "1 creative". */
export const creativeCount = (n: number): string => n + (n === 1 ? ' creative' : ' creatives')

/** The languages of a group's creatives, named, in the order they first appear: "English and Spanish (Mexico)". */
export function languagesOf(creatives: readonly UsedCreative[]): string {
  const names: string[] = []
  for (const c of creatives) {
    if (!c.locale) continue
    const n = languageName(c.locale)
    if (!names.includes(n)) names.push(n)
  }
  return names.length <= 2 ? names.join(' and ') : names.slice(0, -1).join(', ') + ' and ' + names[names.length - 1]
}

/** "Used in 2 campaigns", "Used in 1 campaign and a brand kit", or "" when nothing uses it. */
export function usedInSummary(dependents: readonly Dependent[]): string {
  if (dependents.length === 0) return ''
  const { groups, brands } = groupUsage(dependents)
  const campaigns = new Set(groups.map((g) => g.campaignId)).size
  const parts: string[] = []
  if (campaigns > 0) parts.push(campaigns === 1 ? '1 campaign' : campaigns + ' campaigns')
  if (brands.length > 0) parts.push(brands.length === 1 ? 'a brand kit' : brands.length + ' brand kits')
  return 'Used in ' + parts.join(' and ')
}

/** The tags every one of these assets carries. */
export function sharedTags(assets: readonly Asset[]): string[] {
  const [first, ...rest] = assets
  if (!first) return []
  return first.tags.filter((t) => rest.every((a) => a.tags.includes(t)))
}

/** A list of tag words as the library keeps them: trimmed, lower case, no leading #, no empties, no repeats. */
export const normalizeTags = (tags: readonly string[]): string[] => parseTags(tags.join(','))

/** The ids of a selection that are still in what is shown. `waiting` are pictures that have just arrived and are not in the list yet. */
export function pruneSelection(
  selected: readonly string[],
  shown: readonly Asset[],
  waiting: readonly string[] = []
): string[] {
  const keep = selected.filter((id) => shown.some((a) => a.id === id) || waiting.includes(id))
  return keep.length === selected.length ? (selected as string[]) : keep
}

/** The asset to select once `gone` has left the list: the one that took its place, else the one before it. */
export function followingAsset(shown: readonly Asset[], goneId: string): Asset | undefined {
  const at = shown.findIndex((a) => a.id === goneId)
  if (at < 0) return undefined
  const rest = shown.filter((a) => a.id !== goneId)
  return rest[at] ?? rest[at - 1]
}

/** Names for a sentence: "a", "a and b", "a, b and 2 more". */
export function nameList(names: readonly string[], most = 3): string {
  if (names.length <= most)
    return names.length <= 2 ? names.join(' and ') : names.slice(0, -1).join(', ') + ' and ' + names[names.length - 1]
  const more = names.length - most
  return names.slice(0, most).join(', ') + ' and ' + more + ' more'
}

/**
 * What the picker lists: the pictures of the kinds it offers, the current one first (whatever its kind, while nothing is
 * searched), and, when a search finds nothing to offer, how many pictures of other types it did find.
 */
export function pickerList(
  found: readonly Asset[],
  kinds: readonly AssetKind[],
  query: string,
  currentId?: string
): { shown: Asset[]; elsewhere: Asset[] } {
  const offered = found.filter((a) => kinds.includes(a.kind))
  const elsewhere = found.filter((a) => !kinds.includes(a.kind))
  const current = currentId ? found.find((a) => a.id === currentId) : undefined
  const rest = offered.filter((a) => a.id !== currentId)
  return { shown: current && (offered.includes(current) || query === '') ? [current, ...rest] : rest, elsewhere }
}

/**
 * What a search that found only pictures of other types says, under a title that already says nothing matched:
 * "Found 1 Logo lockup, not offered here." It names the type when there is one, and only counts when there are several.
 */
export function elsewhereLine(elsewhere: readonly Asset[]): string {
  const kinds = [...new Set(elsewhere.map((a) => KIND_LABELS[a.kind]))]
  const n = elsewhere.length
  if (n === 1) return 'Found 1 ' + kinds[0] + ', not offered here.'
  if (kinds.length === 1) return 'Found ' + n + ' ' + kinds[0] + 's, not offered here.'
  return 'Found ' + n + ' pictures of other types, not offered here.'
}

/**
 * Who a delete reaches, once the usage of each picture was asked: the ones nothing uses, the ones something uses, and the
 * ones whose usage could not be read (a failed lookup is not an answer, so those are never offered for deletion).
 */
export function partitionRemoval(
  assets: readonly Asset[],
  usage: ReadonlyMap<string, readonly Dependent[] | undefined>
): { deletable: Asset[]; staying: Asset[]; unknown: Asset[] } {
  const out = { deletable: [] as Asset[], staying: [] as Asset[], unknown: [] as Asset[] }
  for (const a of assets) {
    const used = usage.get(a.id)
    if (used === undefined) out.unknown.push(a)
    else if (used.length > 0) out.staying.push(a)
    else out.deletable.push(a)
  }
  return out
}

/** Upload progress as a whole percent, never above 100 and never below 0. */
export const percent = (fraction: number): number => Math.max(0, Math.min(100, Math.round(fraction * 100)))
