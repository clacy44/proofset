/*
 * The rules of a menu as pure functions: which item a key moves to, what typing a word finds, where the menu sits.
 * The component wires them to the page, so they are tested here without a browser.
 */

export interface MenuItemShape {
  label: string
  tone?: 'default' | 'danger'
  /** A rule is drawn before this item (never before the first one). */
  separatorBefore?: boolean
}

/**
 * The items as they are shown: the usual ones in the order given, then the destructive ones, which are always last.
 * `rules` are the places in `all` that a separator is drawn before: the first destructive item (when something comes
 * before it) and every item that asks for one with `separatorBefore`, but never the first item, and never two for one place.
 */
export function arrangeItems<T extends MenuItemShape>(
  items: readonly T[]
): { main: T[]; danger: T[]; all: T[]; rules: ReadonlySet<number> } {
  const main = items.filter((i) => i.tone !== 'danger')
  const danger = items.filter((i) => i.tone === 'danger')
  const all = [...main, ...danger]
  const rules = new Set<number>()
  for (let i = 1; i < all.length; i++) if (all[i]!.separatorBefore || i === main.length) rules.add(i)
  return { main, danger, all, rules }
}

/** The item a navigation key moves to; undefined for any other key. The arrows wrap round; Home and End go to the ends. */
export function nextItem(count: number, current: number, key: string): number | undefined {
  if (count <= 0) return undefined
  switch (key) {
    case 'ArrowDown':
      return (current + 1 + count) % count
    case 'ArrowUp':
      return current < 0 ? count - 1 : (current - 1 + count) % count
    case 'Home':
      return 0
    case 'End':
      return count - 1
    default:
      return undefined
  }
}

/**
 * The row that takes the focus when the items change under an open menu and the row that had it is gone: the row with the
 * same label when there still is one, else the row that says it takes over from that label (`heirs` holds, for each row of
 * `after`, the label it takes over from), else the row at the old place, or the last row when the list is shorter now. A place
 * that is not known (below 0) is taken as the first row. Undefined when no row is left.
 */
export function refocusIndex(
  before: readonly string[],
  focused: number,
  after: readonly string[],
  heirs: readonly (string | undefined)[] = []
): number | undefined {
  if (after.length === 0) return undefined
  const label = before[focused]
  const same = label === undefined ? -1 : after.indexOf(label)
  if (same >= 0) return same
  const heir = label === undefined ? -1 : heirs.indexOf(label)
  return heir >= 0 ? heir : Math.min(Math.max(focused, 0), after.length - 1)
}

/** How long a pause ends a typed word. */
export const TYPEAHEAD_MS = 700

/** The word typed so far: the key joins it unless the pause was long, in which case it starts a new one. */
export function typeaheadBuffer(buffer: string, key: string, sinceLastMs: number): string {
  return (sinceLastMs > TYPEAHEAD_MS ? '' : buffer) + key.toLowerCase()
}

/**
 * The item that typing finds: the first whose label starts with the word, searching on from the current item. One
 * letter typed again and again steps through the items that start with it.
 */
export function typeaheadIndex(labels: readonly string[], current: number, word: string): number | undefined {
  if (labels.length === 0 || word === '') return undefined
  const repeated = [...word].every((c) => c === word[0])
  const needle = repeated ? word[0]! : word
  const from = repeated ? current + 1 : Math.max(current, 0)
  for (let step = 0; step < labels.length; step++) {
    const at = (from + step) % labels.length
    if (labels[at]!.toLowerCase().startsWith(needle)) return at
  }
  return undefined
}

export interface Box {
  left: number
  top: number
  width: number
  height: number
}

/** The least a menu is allowed to shrink to when the window is very short, so it never becomes a sliver. */
const LEAST_HEIGHT = 96

/**
 * Where the menu sits: under the button, its edge to the button's edge, moved up over the button when there is no room
 * below, and kept inside the window. When it fits on neither side it takes the side with more room and gets a
 * maxHeight, so it is never taller than the window: its own list then scrolls, and every item can be reached.
 */
export function placeMenu(
  button: Box,
  menu: Pick<Box, 'width' | 'height'>,
  view: Pick<Box, 'width' | 'height'>,
  align: 'start' | 'end',
  gap = 6,
  margin = 8
): { left: number; top: number; maxHeight?: number } {
  const wanted = align === 'end' ? button.left + button.width - menu.width : button.left
  const left = Math.max(margin, Math.min(wanted, view.width - menu.width - margin))
  const below = button.top + button.height + gap
  const roomBelow = view.height - margin - below
  const roomAbove = button.top - gap - margin
  if (menu.height <= roomBelow) return { left, top: below }
  if (menu.height <= roomAbove) return { left, top: button.top - gap - menu.height }
  if (roomAbove > roomBelow) return { left, top: margin, maxHeight: Math.max(roomAbove, LEAST_HEIGHT) }
  return { left, top: below, maxHeight: Math.max(roomBelow, LEAST_HEIGHT) }
}
