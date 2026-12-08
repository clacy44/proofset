import { afterEach, describe, expect, it, vi } from 'vitest'
import { checkBrandSave } from './brands'
import type { BrandSaveCheck, UpdateBrandRequest } from './types'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('the brand save check', () => {
  it('posts the save body to the check and returns what the server says, writing nothing itself', async () => {
    const answer: BrandSaveCheck = {
      resets: true,
      campaigns: [{ campaignId: 'c', campaignName: 'C', reviewed: 2, approved: 1 }]
    }
    const calls = stubFetch(() => json(200, answer))
    const body = { baseRevision: 3 } as unknown as UpdateBrandRequest
    expect(await checkBrandSave('larkwell', body)).toEqual(answer)
    expect(calls).toHaveLength(1)
    expect(calls[0].url).toBe('/api/brands/larkwell/save-check')
    expect(calls[0].init.method).toBe('POST')
    expect(JSON.parse(String(calls[0].init.body))).toEqual({ baseRevision: 3 })
  })
})
