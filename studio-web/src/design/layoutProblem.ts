import { isApiError } from '../api/http'
import type { LayoutFailure } from '../api/types'
import { errorText } from '../shared/errors'

/** The server's reason for a layout that does not fit, as a sentence. */
export function failureText(f: LayoutFailure): string {
  const need =
    f.neededPx !== undefined && f.availablePx !== undefined
      ? ' It needs ' + Math.round(f.neededPx) + ' px and ' + Math.round(f.availablePx) + ' px are free.'
      : ''
  return f.reason + need
}

/** What a failed request says: the layout failure's reason when the server gave one, else its message. */
export function layoutProblem(e: unknown): string {
  if (isApiError(e) && e.details?.failure) return failureText(e.details.failure)
  return errorText(e)
}
