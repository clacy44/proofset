import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/http'
import { refusalOf } from './generateModel'

describe('refusalOf', () => {
  it("shows the studio's own sentence for a busy studio, under a title that says why", () => {
    const e = new ApiError({
      status: 429,
      code: 'busy',
      message: 'The studio already has 8 jobs queued or running. Wait for one to finish, or cancel one.'
    })
    expect(refusalOf(e)).toEqual({
      title: 'The studio is busy',
      message: 'The studio already has 8 jobs queued or running. Wait for one to finish, or cancel one.'
    })
  })
  it('shows the sentence of a refused request (403), never a blank', () => {
    const e = new ApiError({ status: 403, code: 'forbidden', message: 'This request is not allowed from here.' })
    expect(refusalOf(e).message).toBe('This request is not allowed from here.')
  })
  it('keeps the other refusals as they were, under the new name of the job', () => {
    expect(refusalOf(new ApiError({ status: 409, code: 'conflict', message: 'A run is already going.' })).title).toBe(
      'Creatives were not created'
    )
  })
  it('hands the products with no picture to the page, which names them itself', () => {
    const e = new ApiError({
      status: 422,
      code: 'no_hero_source',
      message: 'No hero picture exists for Citrus.',
      details: { productIds: ['citrus'] }
    })
    expect(refusalOf(e).productIds).toEqual(['citrus'])
  })
  it('treats a no-picture refusal that names no product as an ordinary refusal, so no empty sheet opens', () => {
    const none = new ApiError({ status: 422, code: 'no_hero_source', message: 'No hero picture exists.' })
    const empty = new ApiError({
      status: 422,
      code: 'no_hero_source',
      message: 'No hero picture exists.',
      details: { productIds: [] }
    })
    for (const e of [none, empty]) {
      const r = refusalOf(e)
      expect(r.productIds).toBeUndefined()
      expect(r.message).toBe('No hero picture exists.')
    }
  })
})
