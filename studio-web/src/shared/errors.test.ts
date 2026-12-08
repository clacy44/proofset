import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/http'
import { errorText, isNotFound } from './errors'

const apiError = (status: number, code: 'not_found' | 'internal' = 'internal') =>
  new ApiError({ status, code, message: 'There is no campaign no-such-campaign.' })

describe('isNotFound', () => {
  it('is true only for an answer of 404 from the studio', () => {
    expect(isNotFound(apiError(404, 'not_found'))).toBe(true)
    expect(isNotFound(apiError(500))).toBe(false)
    expect(isNotFound(apiError(0))).toBe(false)
    expect(isNotFound(new Error('There is no campaign x.'))).toBe(false)
    expect(isNotFound(undefined)).toBe(false)
  })

  it("leaves the studio's own sentence to errorText", () => {
    expect(errorText(apiError(404, 'not_found'))).toBe('There is no campaign no-such-campaign.')
  })
})
