/** The seven shapes the studio sorts a size into, by its width over its height. */
export const SHAPE_WORDS = ['skyscraper', 'tall', 'portrait', 'square', 'landscape', 'wide', 'strip'] as const

const SIZE_NAME = /^[\p{L}-]+(?: [\p{L}-]+){0,4}$/u

const QUOTATION_MARK = /["\u201c\u201d\u201e]/

/** Whether words hold a quotation mark, straight or curly: a name the studio quotes is never the start of a size. */
export const hasQuotationMark = (words: string): boolean => QUOTATION_MARK.test(words)

/** Whether words could be a size's name: one to five words of letters and hyphens, with no digit, quotation mark or other punctuation. */
export const looksLikeSizeName = (name: string): boolean => SIZE_NAME.test(name)

/** The shape of a size of the given pixels, by the same bounds the studio uses: each lower bound is inclusive. */
export function shapeOfSize(width: number, height: number): string {
  const ratio = height > 0 ? width / height : Infinity
  if (ratio < 0.35) return 'skyscraper'
  if (ratio < 0.65) return 'tall'
  if (ratio < 0.9) return 'portrait'
  if (ratio < 1.3) return 'square'
  if (ratio < 2.2) return 'landscape'
  if (ratio < 5) return 'wide'
  return 'strip'
}
