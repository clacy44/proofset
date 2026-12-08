import { isApiError } from '../api/http'

/** A sentence for a failure: the server's message for an ApiError, otherwise the error's own text. */
export function errorText(e: unknown): string {
  if (isApiError(e)) return e.message
  if (e instanceof Error) return e.message
  return 'Something went wrong.'
}

/** The studio answered "not found" (404): the thing asked for does not exist, which is not a failure that trying again can mend. */
export function isNotFound(e: unknown): boolean {
  return isApiError(e) && e.status === 404
}

/** The pipeline's own problem messages carried by a 422, or an empty list. */
export function problemsOf(e: unknown): string[] {
  return isApiError(e) ? e.problems : []
}
