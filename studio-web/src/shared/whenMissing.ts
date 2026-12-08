import { ApiError } from '../api/http'

/** The matrix with nothing in it: what a campaign looks like before any creative exists. */
export const EMPTY_MATRIX = { products: [], formats: [], locales: [], cells: [] }

/**
 * Runs a request for something the server may not have yet (creatives, exports, jobs). A 404 or 501 answer means
 * "there is none": the fallback is returned. Every other failure, including an unreachable server, still throws.
 */
export async function whenMissing<T>(request: Promise<T>, fallback: T): Promise<T> {
  try {
    return await request
  } catch (e) {
    if (e instanceof ApiError && (e.status === 404 || e.status === 501)) return fallback
    throw e
  }
}
