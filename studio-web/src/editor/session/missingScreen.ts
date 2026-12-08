import type { Matrix } from '../../api/types'

/** What the editor shows when the document of a creative answered 404. */
export type MissingScreen = 'wait' | 'failed' | 'notCreated' | 'unknown' | 'reloadDoc'

/**
 * Whether an answer of the editor's matrix read means "no creative exists yet" (the empty matrix) rather than "could not
 * be read". Only 501 does: this studio does not keep a matrix. A 404 is the studio saying the campaign it was asked about
 * is not there, which is the same as not being able to say whether the creative exists (missingScreen 'unknown'), never
 * "this creative has not been created yet" with an offer to create it in a campaign that is gone.
 */
export function matrixReadIsEmpty(status: number): boolean {
  return status === 501
}

/**
 * Reads the editor's own matrix to say why a creative has no document. The matrix loads beside the document, so
 * "not loaded yet" and "could not be loaded" must never read as "never created". Loading comes first: a reload keeps
 * the old data and error while its request runs.
 */
export function missingScreen(key: string, matrix: { data?: Matrix; error?: Error; loading: boolean }): MissingScreen {
  if (matrix.loading) return 'wait'
  if (matrix.error) return 'unknown'
  const cell = matrix.data?.cells.find((c) => c.key === key)
  if (cell?.failure) return 'failed'
  // The matrix was read after the document was built, so the 404 is out of date.
  if (cell?.exists === true) return 'reloadDoc'
  return 'notCreated'
}
