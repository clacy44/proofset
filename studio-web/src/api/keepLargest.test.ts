import { afterEach, describe, expect, it, vi } from 'vitest'
import { keepLargestOfAsset } from './assets'
import { ApiError } from './http'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('keeping only the largest thing of a cut-out', () => {
  it('sends one POST with no body to the route of the picture, and answers the new asset', async () => {
    const calls = stubFetch(() => json(201, { id: 'ast_y' }))
    expect(await keepLargestOfAsset('ast_x')).toEqual({ id: 'ast_y' })
    expect(calls).toHaveLength(1)
    expect(calls[0]!.url).toBe('/api/assets/ast_x/cutout/largest')
    expect(calls[0]!.init.method).toBe('POST')
    expect(calls[0]!.init.body).toBeUndefined()
  })

  it('keeps the sentence of a refusal', async () => {
    stubFetch(() => json(422, { error: { code: 'cannot_cut_out', message: 'This cut-out holds only one thing.' } }))
    const e = (await keepLargestOfAsset('ast_x').catch((err: unknown) => err)) as ApiError
    expect([e.code, e.message]).toEqual(['cannot_cut_out', 'This cut-out holds only one thing.'])
  })
})
