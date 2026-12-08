import { useState } from 'react'
import { foldDesigns, type Folded } from './designModel'

export interface FoldedList<T> extends Folded<T> {
  /** "Show all" when folded, "Show fewer" when open (never while the chosen design is past the fold). */
  toggle: () => void
  /** Draws the whole list (the keyboard went past the last card). */
  expand: () => void
}

/**
 * The state of a folded list of standard designs: whether the person opened it. When the chosen design is past the fold the list opens
 * and stays open, so choosing another card does not fold it away under the hand.
 */
export function useFold<T extends { id: string }>(
  items: readonly T[],
  columns: number,
  chosenId: string | undefined
): FoldedList<T> {
  const [expanded, setExpanded] = useState(false)
  const fold = foldDesigns(items, columns, chosenId, expanded)
  if (fold.foldable && !fold.canFold && !expanded) setExpanded(true)
  return { ...fold, toggle: () => setExpanded(!fold.open), expand: () => setExpanded(true) }
}
