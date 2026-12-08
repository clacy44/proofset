/*
 * "Try designs" in the layers panel asks the right panel to show the artboard's design cards. The two do not share a
 * parent that owns the panel's tab, so the request is one window event.
 */
export const SHOW_LAYOUTS = 'ed:show-layouts'

export function requestLayouts(): void {
  window.dispatchEvent(new Event(SHOW_LAYOUTS))
}

/** The same for the content field: a double click on a text, button or badge asks the right panel to show its Design tab. */
export const SHOW_DESIGN = 'ed:show-design'

export function requestDesign(): void {
  window.dispatchEvent(new Event(SHOW_DESIGN))
}

/** The attribute that marks the Design section of the artboard panel (its cards, and the buttons above them). */
export const LAYOUTS_ANCHOR = 'data-layouts-anchor'

/** The attribute that is set on the anchor for a moment after the cards were asked for: the editor.css ring that shows where they are. */
export const LAYOUTS_REVEAL = 'data-reveal'
const REVEAL_MS = 1200
let revealTimer: ReturnType<typeof setTimeout> | undefined

/**
 * Brings the design cards into view, puts the keyboard on the first card that can be chosen (the buttons above them are
 * not what "Try designs" is for), and rings the cards for a moment: when the panel was already open and the cards already
 * in view, nothing else on screen would change. Returns false when they are not on screen.
 */
export function revealLayouts(root: ParentNode = document): boolean {
  const anchor = root.querySelector<HTMLElement>('[' + LAYOUTS_ANCHOR + ']')
  if (!anchor) return false
  anchor.scrollIntoView({ block: 'start', behavior: 'smooth' })
  const target =
    anchor.querySelector<HTMLElement>('.ed-layout:not(:disabled)') ??
    anchor.querySelector<HTMLElement>('button:not(:disabled)') ??
    anchor.querySelector<HTMLElement>('button')
  // focusVisible asks for the focus ring after a mouse click too; a browser that does not know the option ignores it.
  target?.focus({ preventScroll: true, focusVisible: true } as FocusOptions)
  clearTimeout(revealTimer)
  // Taken off and put back, so that a second request starts the ring from the beginning.
  anchor.removeAttribute(LAYOUTS_REVEAL)
  void anchor.offsetWidth
  anchor.setAttribute(LAYOUTS_REVEAL, '')
  revealTimer = setTimeout(() => anchor.removeAttribute(LAYOUTS_REVEAL), REVEAL_MS)
  return true
}
