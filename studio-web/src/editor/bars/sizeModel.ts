/*
 * The size control of the editor's top row as pure functions: the sizes in the order the menu shows them (grouped as the
 * formats are grouped), the size that the arrows lead to, the small shape of an aspect, and the words for a size.
 */
import type { Format } from '../../api/types'
import { formatColumns, type FormatColumns } from '../../campaign-page/creatives/matrixModel'

/** The multiplication sign between the two sides of a size. */
const TIMES = '\u00d7'

/** "1080 \u00d7 1080". */
export function pixelsOf(f: Pick<Format, 'width' | 'height'>): string {
  return f.width + ' ' + TIMES + ' ' + f.height
}

/** The groups of the menu, each with its formats; a group stays together where its first format sits. */
export function sizeGroups(formats: readonly Format[]): FormatColumns[] {
  return formatColumns(formats)
}

/** Every format in the order of the menu: the order the previous and next arrows walk. */
export function sizeOrder(formats: readonly Format[]): Format[] {
  return sizeGroups(formats).flatMap((g) => g.formats)
}

/** The format one step before (-1) or after (1) the current one in the menu's order; undefined at either end, or when the current one is not in the list. */
export function neighbourSize(formats: readonly Format[], currentId: string, step: -1 | 1): Format | undefined {
  const order = sizeOrder(formats)
  const at = order.findIndex((f) => f.id === currentId)
  return at < 0 ? undefined : order[at + step]
}

/** The thinnest a side of the shape is drawn: a 728 \u00d7 90 leaderboard is still a visible bar. */
const LEAST_SIDE = 3

/** The box of an aspect's shape: the longer side is `longest` px and the other follows the proportions, never under three. */
export function aspectBox(f: Pick<Format, 'width' | 'height'>, longest = 22): { width: number; height: number } {
  const w = Math.max(1, f.width)
  const h = Math.max(1, f.height)
  const scale = longest / Math.max(w, h)
  const side = (n: number) => Math.max(LEAST_SIDE, Math.round(n * scale * 2) / 2)
  return { width: side(w), height: side(h) }
}

/** What a screen reader says for one size of the menu. */
export function sizeSpoken(f: Format, made: boolean): string {
  return f.name + ', ' + pixelsOf(f) + (made ? '' : ', not created yet')
}
