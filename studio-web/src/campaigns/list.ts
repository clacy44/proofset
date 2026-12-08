/* The pure part of the campaign list: filters, order, tallies, status, identifiers. */
import type { CampaignSummary, Matrix, MatrixCell } from '../api/types'

/** The statuses a campaign can show in the list. */
export type StatusKind = 'draft' | 'ready' | 'review' | 'approved' | 'archived' | 'blocked'

export type StatusFilter = 'any' | 'draft' | 'review' | 'approved' | 'archived'

export interface CampaignFilter {
  q: string
  /** A brand id, or 'all'. */
  brandId: string
  status: StatusFilter
}

export const NO_FILTER: CampaignFilter = { q: '', brandId: 'all', status: 'any' }

export const STATUS_FILTERS: { value: StatusFilter; label: string }[] = [
  { value: 'any', label: 'Any status' },
  { value: 'draft', label: 'Draft' },
  { value: 'review', label: 'In review' },
  { value: 'approved', label: 'Approved' },
  { value: 'archived', label: 'Archived' }
]

/** Which filter a campaign answers to. A campaign with a valid brief and no creatives yet is still a draft of work. */
export function filterOf(c: CampaignSummary): Exclude<StatusFilter, 'any'> {
  switch (c.status) {
    case 'archived':
      return 'archived'
    case 'approved':
      return 'approved'
    case 'inProduction':
      return 'review'
    default:
      return 'draft'
  }
}

export const isFiltered = (f: CampaignFilter): boolean => f.q.trim() !== '' || f.brandId !== 'all' || f.status !== 'any'

export function filterCampaigns(list: readonly CampaignSummary[], f: CampaignFilter): CampaignSummary[] {
  const q = f.q.trim().toLowerCase()
  return list.filter((c) => {
    if (f.brandId !== 'all' && c.brandId !== f.brandId) return false
    if (f.status !== 'any' && filterOf(c) !== f.status) return false
    if (q && !(c.name + ' ' + c.brandName + ' ' + c.id).toLowerCase().includes(q)) return false
    return true
  })
}

const rank = (c: CampaignSummary): number => {
  if (c.status === 'archived') return 5
  if (c.status === 'inProduction') return c.counts.blocking > 0 ? 0 : 1
  if (c.status === 'approved') return 2
  if (c.status === 'ready') return 3
  return 4
}

/** Work that needs a person first, then finished work, then drafts, then the archive; newest first within each. */
export function sortCampaigns(list: readonly CampaignSummary[]): CampaignSummary[] {
  return [...list].sort((a, b) => rank(a) - rank(b) || b.updatedAt.localeCompare(a.updatedAt))
}

/** The status a campaign shows: a draft until its creatives exist, then in review, blocked, or approved. */
export function statusFor(c: CampaignSummary): StatusKind {
  switch (c.status) {
    case 'archived':
      return 'archived'
    case 'approved':
      return 'approved'
    case 'inProduction':
      return c.counts.blocking > 0 ? 'blocked' : 'review'
    default:
      return 'draft'
  }
}

// ---------------------------------------------------------------- identifiers

const DEVICE_NAMES = new Set([
  'con',
  'prn',
  'aux',
  'nul',
  ...Array.from({ length: 9 }, (_, i) => 'com' + (i + 1)),
  ...Array.from({ length: 9 }, (_, i) => 'lpt' + (i + 1))
])
export const ID_PATTERN = /^[a-z0-9]+(-[a-z0-9]+)*$/
export const ID_MAX = 64

/** "Golden Mornings!" -> "golden-mornings", ASCII only, accents folded, at most 64 characters. */
export function slugify(text: string): string {
  const s = text
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, ID_MAX)
    .replace(/-+$/g, '')
  return s
}

export const isValidId = (id: string): boolean =>
  id.length > 0 && id.length <= ID_MAX && ID_PATTERN.test(id) && !DEVICE_NAMES.has(id)

/** A campaign identifier from a brand and a name ("migasol-golden-mornings"), made unique among `taken`. */
export function campaignIdFor(brandId: string, name: string, taken: ReadonlySet<string>): string {
  const slug = slugify(name)
  const base = slugify(slug ? brandId + '-' + slug : brandId + '-campaign')
  return uniqueId(base, taken)
}

/** `base`, or base-2, base-3 ... the first not in `taken`; the suffix always fits inside 64 characters. */
export function uniqueId(base: string, taken: ReadonlySet<string>): string {
  if (!taken.has(base)) return base
  for (let n = 2; ; n++) {
    const suffix = '-' + n
    const candidate = base.slice(0, ID_MAX - suffix.length).replace(/-+$/g, '') + suffix
    if (!taken.has(candidate)) return candidate
  }
}

/** `base`, or "base 2", "base 3" ... the first no name in `taken` has (case and the space round a name aside). */
export function numberedName(base: string, taken: readonly string[]): string {
  const names = new Set(taken.map((n) => n.trim().toLowerCase()))
  let candidate = base
  for (let n = 2; names.has(candidate.toLowerCase()); n++) candidate = base + ' ' + n
  return candidate
}

/** "Golden Mornings" -> "Golden Mornings copy"; a copy of a copy numbers itself. */
export function copyName(name: string, taken: readonly string[] = []): string {
  const stem = name.replace(/ copy( \d+)?$/, '')
  const names = new Set(taken)
  let candidate = stem + ' copy'
  for (let n = 2; names.has(candidate); n++) candidate = stem + ' copy ' + n
  return candidate
}

// ---------------------------------------------------------------- the cover of a campaign card

/** The formats a campaign card's cover prefers, tall to wide, so the three previews differ. */
export const COVER_FORMATS = [
  'story',
  'social-square',
  'skyscraper',
  'social-portrait',
  'wide-skyscraper',
  'half-page',
  'social-landscape'
]

/** Up to `max` existing creatives of the first product, in the first locale, in the preferred formats. */
export function pickCoverCells(matrix: Matrix | undefined, max = 3): MatrixCell[] {
  if (!matrix) return []
  const first = matrix.products[0]?.id
  const locale = matrix.locales[0]
  const mine = matrix.cells.filter(
    (c) => c.exists && (first === undefined || c.productId === first) && (locale === undefined || c.locale === locale)
  )
  const picked: MatrixCell[] = []
  for (const id of COVER_FORMATS) {
    const hit = mine.find((c) => c.formatId === id)
    if (hit) picked.push(hit)
    if (picked.length === max) return picked
  }
  for (const c of mine) {
    if (picked.length === max) break
    if (!picked.includes(c)) picked.push(c)
  }
  return picked
}
