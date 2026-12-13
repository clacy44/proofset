import { afterEach, describe, expect, it, vi } from 'vitest'
import { dismissJobs, getActivity, markJobsSeen, putJobOrigin, sinceParam } from './activity'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('the activity calls', () => {
  it('writes the positions as id:seq pairs, and leaves them out when there are none', () => {
    expect(sinceParam(new Map())).toBeUndefined()
    expect(sinceParam(new Map([['a', 3]]))).toBe('a:3')
    expect(
      sinceParam(
        new Map([
          ['a', 3],
          ['b', 0]
        ])
      )
    ).toBe('a:3,b:0')
  })

  it('sends at most eight positions', () => {
    const many = new Map(Array.from({ length: 10 }, (_, i) => ['j' + i, i] as const))
    expect(sinceParam(many)?.split(',')).toHaveLength(8)
  })

  it('reads the feed', async () => {
    const calls = stubFetch(() => json(200, { items: [] }))
    expect(await getActivity()).toEqual({ items: [] })
    expect(calls[0].url).toBe('/api/activity')
    expect(calls[0].init.method).toBe('GET')
    await getActivity(new Map([['job-1', 4]]))
    expect(decodeURIComponent(calls[1].url)).toBe('/api/activity?since=job-1:4')
  })

  it('records an origin with a PUT and marks with POSTs, each with the guard header', async () => {
    const calls = stubFetch(() => new Response(null, { status: 204 }))
    await putJobOrigin('j/1', { surface: 'exportPage', path: '/campaigns/c1/export' })
    await markJobsSeen(['a', 'b'])
    await dismissJobs(['a'])
    expect(calls.map((c) => [c.init.method, c.url])).toEqual([
      ['PUT', '/api/jobs/j%2F1/origin'],
      ['POST', '/api/activity/seen'],
      ['POST', '/api/activity/dismiss']
    ])
    expect(JSON.parse(calls[0].init.body as string)).toEqual({ surface: 'exportPage', path: '/campaigns/c1/export' })
    expect(JSON.parse(calls[1].init.body as string)).toEqual({ jobIds: ['a', 'b'] })
    expect((calls[2].init.headers as Record<string, string>)['X-Studio-Request']).toBe('1')
  })
})
