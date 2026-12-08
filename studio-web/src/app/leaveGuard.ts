/*
 * The rules of the leave guard, as pure functions: which moves it stops, and what a save that did not work looks like.
 */

export interface Where {
  pathname: string
  search: string
  hash?: string
}

/**
 * Whether a move from one place to another is stopped. Nothing is stopped while nothing is unsaved, or when the move
 * stays where it is. A change of path is always stopped. A change of the query string alone is not (a screen opens a
 * sheet or drops a ?focus= with one), unless the caller passes ignoreSearch false; a change of the hash alone never is.
 */
export function shouldStopMove(dirty: boolean, from: Where, to: Where, ignoreSearch = true): boolean {
  if (!dirty) return false
  if (from.pathname !== to.pathname) return true
  return !ignoreSearch && from.search !== to.search
}

/**
 * What a save reports: nothing or true is saved; false is "not saved, and the person is told why elsewhere"; 'cancelled' is
 * "the save asked a question first (a confirmation) and the person said no": nothing was tried, so nothing failed.
 */
export type SaveResult = boolean | void | 'cancelled'

/** The save went through. */
export const savedOk = (result: SaveResult): boolean => result !== false && result !== 'cancelled'

/** The person answered no to a question the save asked. The guard's sheet then stays as it was, with no "Not saved" line. */
export const saveCancelled = (result: SaveResult): boolean => result === 'cancelled'

/** What the guard does with a save's report: let the move go, stay as it is (the person said no to a question), or say it did not work. */
export const saveOutcome = (r: SaveResult): 'proceed' | 'stay' | 'notSaved' => (savedOk(r) ? 'proceed' : saveCancelled(r) ? 'stay' : 'notSaved')

export const NOT_SAVED = 'Not saved. Fix what needs fixing, then try again.'
export const NOT_SAVED_ERROR = 'Not saved. Try again.'
