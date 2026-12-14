/*
 * The rules of the information button (InfoTip) that need no screen: where its popover goes, and what a key does to it.
 * The component draws; this decides, so the decisions can be tested without a page.
 */

/** A rectangle in window pixels (what getBoundingClientRect gives, without the extras). */
export interface Rect {
  left: number
  top: number
  right: number
  bottom: number
}

export interface Size {
  width: number
  height: number
}

/** The gap between the button and the popover, and the least distance the popover keeps from the window's edge. */
export const TIP_GAP = 6
export const TIP_EDGE = 8

export interface TipPlace {
  left: number
  top: number
  /** True when there was no room below the button and the popover sits above it. */
  above: boolean
}

/**
 * Where the popover goes (position: fixed, so no scrolling or clipping parent cuts it): under the button with its left
 * edge a little left of the button's, moved left until it fits the window, and above the button when it does not fit
 * below and there is room above.
 */
export function placePopover(anchor: Rect, size: Size, view: Size): TipPlace {
  const maxLeft = Math.max(TIP_EDGE, view.width - TIP_EDGE - size.width)
  const left = Math.min(maxLeft, Math.max(TIP_EDGE, anchor.left - TIP_GAP))
  const below = anchor.bottom + TIP_GAP
  const fitsBelow = below + size.height <= view.height - TIP_EDGE
  const aboveTop = anchor.top - TIP_GAP - size.height
  if (!fitsBelow && aboveTop >= TIP_EDGE) return { left, top: aboveTop, above: true }
  return { left, top: Math.max(TIP_EDGE, Math.min(below, view.height - TIP_EDGE - size.height)), above: false }
}

/** The accessible name of the button: "About Safe area". */
export function tipName(label: string): string {
  return 'About ' + label.trim()
}

/** What a key does to a tip: Escape closes an open one (and the key is spent: it reaches nothing else). */
export function tipKey(open: boolean, key: string): 'close' | null {
  return open && key === 'Escape' ? 'close' : null
}

/**
 * Calls [leave] when the keyboard focus moves from any of [targets] to an element outside [inside]. Focus that goes nowhere (no element
 * receives it) is not a move: a press elsewhere is told by the press itself. Returns the function that stops watching.
 */
export function onFocusLeave(
  targets: readonly (HTMLElement | null)[],
  inside: readonly (Node | null)[],
  leave: () => void
): () => void {
  const watch = (e: FocusEvent) => {
    const to = e.relatedTarget
    if (to instanceof Node && isOutside(to, inside)) leave()
  }
  const watched = targets.filter((t) => t !== null)
  for (const t of watched) t.addEventListener('focusout', watch)
  return () => {
    for (const t of watched) t.removeEventListener('focusout', watch)
  }
}

/**
 * Whether a press at `target` is outside the tip. A press inside the button or the popover is not (the button toggles
 * the popover itself).
 */
export function isOutside(target: Node | null, inside: readonly (Node | null)[]): boolean {
  if (!target) return false
  return !inside.some((n) => n !== null && n.contains(target))
}
