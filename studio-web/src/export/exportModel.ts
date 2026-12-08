/*
 * The export screen as data: what the choices mean, how many creatives each would send, and how a finished
 * export reads. Pure functions; nothing here fetches or renders.
 */
import type { Counts, ExportFormat, ExportItem, ExportRecord, ExportRequest, ExportSelection } from '../api/types'
import { creativeStateOfWorst, type CreativeStateKey } from '../shared/creativeState'

/** What the export screen offers to export: the approved creatives, or every creative made. */
export type ExportChoice = Exclude<ExportSelection, 'keys'>

export interface Choice {
  selection: ExportChoice
  /** The creatives it would send, as far as the page knows. */
  count: number
}

/** The two ways to choose, with the number each would send. */
export function choices(counts: Pick<Counts, 'documents' | 'approved'>): Choice[] {
  return [
    { selection: 'approved', count: counts.approved },
    { selection: 'all', count: counts.documents }
  ]
}

/** What the screen starts with: the approved creatives when there are any, else everything created. */
export function defaultSelection(counts: Pick<Counts, 'documents' | 'approved'>): ExportChoice {
  return counts.approved > 0 ? 'approved' : 'all'
}

/** The request body for POST /exports. */
export function exportRequest(selection: ExportChoice, format: ExportFormat): ExportRequest {
  return { selection, format }
}

/** What the header of a running export says: "Exporting 60 creatives as PNG". */
export function exportTitle(count: number, format: ExportFormat): string {
  return 'Exporting ' + count + (count === 1 ? ' creative' : ' creatives') + ' as ' + formatName(format)
}

/** What the header of a finished export says: "Exported 60 creatives as PNG" (only the leading "Exporting" changes; any other title is kept). */
export function exportedTitle(title: string): string {
  return title.replace(/^Exporting\b/, 'Exported')
}

/** What the header of a failed or cancelled export says: the action, "Export 15 creatives as JPEG" (any other title is kept). */
export function exportActionTitle(title: string): string {
  return title.replace(/^Exporting\b/, 'Export')
}

/** The finished card's title: from the record once it is known (what is really in the ZIP), else from the running title. */
export function finishedExportTitle(title: string, record: Pick<ExportRecord, 'items' | 'format'> | undefined): string {
  return record ? exportedTitle(exportTitle(record.items.length, record.format)) : exportedTitle(title)
}

/**
 * The exports "Earlier exports" lists: every export except the one "Your export" already shows, newest first as the studio sends them.
 * "Latest" is the export shown above when there is one (it is the newest, even when the history has not reloaded to hold it yet),
 * else the newest of the history; none of the earlier ones is ever called Latest while one is shown above.
 */
export function earlierExports<T extends Pick<ExportRecord, 'id'>>(
  records: readonly T[],
  shownId: string | undefined
): { list: T[]; latestId: string | undefined } {
  return {
    list: records.filter((r) => r.id !== shownId),
    latestId: records.length === 0 ? undefined : (shownId ?? records[0]?.id)
  }
}

export const formatName = (format: ExportFormat): string => (format === 'png' ? 'PNG' : 'JPEG')

/** The total size of the files an export holds. */
export function totalBytes(items: readonly Pick<ExportItem, 'bytes'>[]): number {
  return items.reduce((n, i) => n + i.bytes, 0)
}

/**
 * How an exported creative stood when it left, in the five words of the review: approved first, then its review.
 * Something the studio could not check is "To look at", never "Not reviewed".
 */
export function itemState(item: Pick<ExportItem, 'approved' | 'worst'>): CreativeStateKey {
  return creativeStateOfWorst(item.worst, { approved: item.approved })
}

/** "Maple Style Syrup, Square social, Spanish (Mexico)" from a key; a part the maps do not know is shown as it is. */
export function creativeName(
  key: string,
  products: ReadonlyMap<string, string>,
  formats: ReadonlyMap<string, string>,
  language: (locale: string) => string
): string {
  const [productId = '', formatId = '', ...rest] = key.split('/')
  const locale = rest.join('/')
  return [products.get(productId) ?? productId, formats.get(formatId) ?? formatId, locale ? language(locale) : '']
    .filter((s) => s.length > 0)
    .join(', ')
}

/** The same name in two parts for a list that has room for two lines: the product, then "Format · Language" (a part the maps do not know is shown as it is). */
export function creativeParts(
  key: string,
  products: ReadonlyMap<string, string>,
  formats: ReadonlyMap<string, string>,
  language: (locale: string) => string
): { product: string; detail: string } {
  const [productId = '', formatId = '', ...rest] = key.split('/')
  const locale = rest.join('/')
  return {
    product: products.get(productId) ?? productId,
    detail: [formats.get(formatId) ?? formatId, locale ? language(locale) : '']
      .filter((s) => s.length > 0)
      .join(' \u00b7 ')
  }
}

/** How many of an export's items carry a warning or a blocking issue, or were never reviewed: what a person should know before sending it on. */
export function unreviewedCount(record: Pick<ExportRecord, 'items'>): number {
  return record.items.filter((i) => !i.approved).length
}

/** The header of an export that was found already running (after a reload), from the request the job holds. */
export function requestTitle(request: unknown): string {
  const r =
    typeof request === 'object' && request !== null
      ? (request as { selection?: unknown; keys?: unknown; format?: unknown })
      : {}
  const format: ExportFormat = r.format === 'jpeg' ? 'jpeg' : 'png'
  if (r.selection === 'keys' && Array.isArray(r.keys) && r.keys.length > 0) return exportTitle(r.keys.length, format)
  const what = r.selection === 'approved' ? 'approved creatives' : 'creatives'
  return 'Exporting ' + what + ' as ' + formatName(format)
}

/** The id of the export a finished export job made, from its result. */
export function exportIdOf(result: unknown): string | undefined {
  if (typeof result !== 'object' || result === null) return undefined
  const id = (result as { exportId?: unknown }).exportId
  return typeof id === 'string' && id.length > 0 ? id : undefined
}

/** One aspect ratio's folder in an export and the files in it. */
export interface RatioBranch {
  /** The folder name, as the studio wrote it: "1x1", "9x16". */
  ratio: string
  items: ExportItem[]
}

/** One product's folder in an export, with its ratio folders. */
export interface ProductBranch {
  /** The folder name, which is the product's id. */
  product: string
  ratios: RatioBranch[]
  /** The files under it, all ratios together. */
  count: number
}

/** An export as the tree in its ZIP; [loose] holds the files of an export made before files had folders (no product or ratio to show). */
export interface ExportTree {
  products: ProductBranch[]
  loose: ExportItem[]
}

/** The files of an export as `<product>/<ratio>/<file>`, read from each file's path; products and ratios come in the order the files first name them. */
export function exportTree(items: readonly ExportItem[]): ExportTree {
  const products = new Map<string, Map<string, ExportItem[]>>()
  const loose: ExportItem[] = []
  for (const item of items) {
    const [product, ratio, ...rest] = item.file.split('/')
    if (!product || !ratio || rest.length === 0) {
      loose.push(item)
      continue
    }
    const ratios = products.get(product) ?? new Map<string, ExportItem[]>()
    ratios.set(ratio, [...(ratios.get(ratio) ?? []), item])
    products.set(product, ratios)
  }
  return {
    products: [...products].map(([product, ratios]) => {
      const branches = [...ratios].map(([ratio, files]) => ({ ratio, items: files }))
      return { product, ratios: branches, count: branches.reduce((n, b) => n + b.items.length, 0) }
    }),
    loose
  }
}
