/*
 * What the creatives pane of the campaign page decides from the studio's list of creatives: which language and product it shows, how
 * a campaign's languages are chosen between, what a creative is called when it is downloaded, and what is missing. Pure functions; nothing here fetches or renders.
 */
import type { Matrix, MatrixCell } from '../../api/types'

/** Up to this many languages are a row of segments; more are a menu. */
export const SEGMENT_LIMIT = 3

export type LanguageControl = 'none' | 'segments' | 'menu'

/** How the pane lets a person choose between a campaign's languages: nothing for one, a segmented control for up to three, a menu beyond. */
export function languageControl(count: number): LanguageControl {
  return count < 2 ? 'none' : count <= SEGMENT_LIMIT ? 'segments' : 'menu'
}

/** The language the pane shows: the one picked while the campaign still has it, else the first language the campaign has. */
export function shownLocale(locales: readonly string[], picked: string): string {
  return locales.includes(picked) ? picked : (locales[0] ?? '')
}

/** The product the pane shows: the one picked while the brief still has it, else the first product. */
export function shownProduct(productIds: readonly string[], picked: string): string {
  return productIds.includes(picked) ? picked : (productIds[0] ?? '')
}

/** The cells of one product in one language, by size. */
export function cellsBySize<C extends MatrixCell>(
  cells: readonly C[],
  productId: string,
  locale: string
): Map<string, C> {
  return new Map(cells.filter((c) => c.productId === productId && c.locale === locale).map((c) => [c.formatId, c]))
}

/** The name a downloaded creative gets when the studio names no file: "pancake-story-en.png". */
export const downloadStem = (
  c: Pick<MatrixCell, 'productId' | 'formatId' | 'locale'>,
  extension: 'png' | 'jpg'
): string => c.productId + '-' + c.formatId + '-' + c.locale + '.' + extension

/** The creatives that do not fit their size (the studio gave a reason), across every product and language. */
export const cellsThatDoNotFit = <C extends MatrixCell>(cells: readonly C[]): C[] =>
  cells.filter((c) => !c.exists && c.failure !== undefined)

/** The creatives that can be created now: not there yet, and nothing known to stop them. */
export const cellsToCreate = <C extends MatrixCell>(cells: readonly C[]): C[] =>
  cells.filter((c) => !c.exists && c.failure === undefined)

/**
 * What "Create creatives" will make, from the studio's own numbers: "Creates the 60 creatives: 2 products in 15 sizes and 2 languages."
 * undefined when the studio expects none (nothing is said that is not known).
 */
export function createSummary(
  expected: number,
  products: number,
  sizes: number,
  languages: number
): string | undefined {
  if (expected <= 0) return undefined
  const n = (count: number, one: string) => count + ' ' + one + (count === 1 ? '' : 's')
  return (
    'Creates the ' +
    n(expected, 'creative') +
    ': ' +
    n(products, 'product') +
    ' in ' +
    n(sizes, 'size') +
    ' and ' +
    n(languages, 'language') +
    '.'
  )
}

/** How many creatives exist. */
export const madeCount = (matrix: Pick<Matrix, 'cells'> | undefined): number =>
  (matrix?.cells ?? []).filter((c) => c.exists).length
