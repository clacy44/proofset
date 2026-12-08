/**
 * How far above the foot of the window the top edge of a save bar is, in pixels, for the toasts to stand above it. The bar sticks
 * 12 px above the foot of the window, but a page scrolled to its end shows it where the page leaves it, after the last field and
 * above the page's own bottom space, so the distance is read from the bar, never assumed. `slideY` is the vertical part of the bar's
 * transform: while it slides in or out the box is displaced by it, and the place it comes to rest at is the one that counts.
 */
export function barLift(windowHeight: number, barTop: number, slideY = 0): number {
  const lift = windowHeight - (barTop - slideY)
  return Number.isFinite(lift) ? Math.max(0, Math.round(lift)) : 0
}
