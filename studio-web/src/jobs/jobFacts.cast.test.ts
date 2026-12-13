import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { foldFacts, requestsText } from './jobFacts'

const call = (seq: number, kind: string, index: number): JobEvent => ({
  seq,
  at: '2026-12-07T15:10:40Z',
  type: 'providerCall',
  message: '',
  data: { provider: 'gemini', model: 'm', purpose: 'layout', index, attempt: 1, ms: 4000, ok: true, kind, pictures: 0 }
})

describe('the request list of a job that was cast', () => {
  it('names the casting call and does not call it another request', () => {
    const f = foldFacts([call(1, 'cast', 0), call(2, 'compose', 1), call(3, 'compose', 2)])
    expect(f.requests).toEqual({ cast: 1, plan: 2 })
    expect(requestsText(f.requests)).toBe('1 system choice, 2 plans')
    expect(requestsText(f.requests)).not.toContain('other')
  })
})
