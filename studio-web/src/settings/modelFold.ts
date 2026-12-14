import { looksLike, withoutDate, type NameKind } from './looksLike'

/** A provider's list of names, split into the ones to show first and the ones kept behind "All N models". */
export interface FoldedModels {
  /** The names shown at first, in the order they were listed. */
  shown: string[]
  /** The names folded away, in the order they were listed: dated copies and names that do not look like the kind. */
  rest: string[]
  /** How many of the shown names look like the kind: all of them, or none when no listed name looks like it. */
  matched: number
}

/**
 * Splits a list for a kind of model. A name that looks like the kind is shown, unless it ends in a date and the same name without the date
 * is listed too. When no name looks like the kind (or the kind is not known), nothing is folded, so a menu is never empty of choices.
 */
export function foldModels(names: readonly string[], kind: NameKind | undefined): FoldedModels {
  if (!kind) return { shown: [...names], rest: [], matched: names.length }
  const listed = new Set(names)
  const likely = names.filter((name) => looksLike(name, kind))
  const shown = likely.filter((name) => {
    const base = withoutDate(name)
    return base === undefined || !listed.has(base)
  })
  if (likely.length === 0) return { shown: [...names], rest: [], matched: 0 }
  return { shown, rest: names.filter((name) => !shown.includes(name)), matched: shown.length }
}
