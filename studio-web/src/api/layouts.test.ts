import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  acceptLayout,
  deleteLayout,
  designLayouts,
  layoutChoices,
  listLayouts,
  listReusableLayouts,
  rejectLayout,
  takeLayout
} from './layouts'
import { listCampaignTemplates, listTemplates } from './catalogs'
import { ApiError } from './http'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('layouts written by a model', () => {
  it('asks the catalog with the campaign wherever a campaign is known, and without it where none is', async () => {
    const calls = stubFetch(() => json(200, []))
    await listCampaignTemplates('migasol-golden-mornings')
    await listTemplates()
    expect(calls.map((c) => c.url)).toEqual(['/api/templates?campaignId=migasol-golden-mornings', '/api/templates'])
  })

  it('asks for layouts: the body, the guard header and the job that answers', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    const out = await designLayouts('migasol-golden-mornings', { count: 3, direction: 'bright and loud' })
    expect(out).toEqual({ jobId: 'job_abcdefghijkl' })
    const call = calls[0]!
    expect(call.url).toBe('/api/campaigns/migasol-golden-mornings/layouts/generate')
    expect(call.init.method).toBe('POST')
    expect(call.init.body).toBe('{"count":3,"direction":"bright and loud"}')
    expect((call.init.headers as Record<string, string>)['X-Studio-Request']).toBe('1')
  })

  it('sends a style and a density in the body, only the words that were chosen', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    await designLayouts('c', { count: 3, style: 'photoLed', density: 'quiet' })
    expect(calls[0]!.init.body).toBe('{"count":3,"style":"photoLed","density":"quiet"}')
  })

  it('reads which style goes with which density, and passes a 404 of an older studio on', async () => {
    const answer = {
      styles: [{ word: 'minimal', densities: ['quiet'], unavailable: [{ density: 'rich', why: 'No.' }] }],
      densities: ['quiet', 'rich']
    }
    const calls = stubFetch(() => json(200, answer))
    expect(await layoutChoices()).toEqual(answer)
    expect(calls[0]!.url).toBe('/api/layouts/choices')
    expect(calls[0]!.init.method).toBe('GET')
    stubFetch(() => json(404, { error: { code: 'not_found', message: 'Not found.' } }))
    await expect(layoutChoices()).rejects.toBeInstanceOf(ApiError)
  })

  it('lists candidates newest first, accepts, rejects and deletes', async () => {
    const view = {
      id: 'made-v8co4768',
      name: 'Split Window',
      idea: '',
      status: 'candidate',
      source: 'file',
      campaignId: 'c',
      createdAt: '2026-12-05T22:01:21.257679100Z',
      attempts: 0,
      proof: { sizes: 17, notes: [] }
    }
    const calls = stubFetch((url, init) =>
      init.method === 'DELETE'
        ? new Response(null, { status: 204 })
        : url.startsWith('/api/layouts?')
          ? json(200, { items: [view] })
          : json(200, view)
    )
    expect((await listLayouts({ campaignId: 'c', status: 'candidate' })).items).toHaveLength(1)
    await acceptLayout('made-v8co4768')
    await rejectLayout('made-v8co4768')
    await expect(deleteLayout('made-v8co4768')).resolves.toBeUndefined()
    expect(calls.map((c) => c.init.method + ' ' + c.url)).toEqual([
      'GET /api/layouts?campaignId=c&status=candidate',
      'POST /api/layouts/made-v8co4768/accept',
      'POST /api/layouts/made-v8co4768/reject',
      'DELETE /api/layouts/made-v8co4768'
    ])
  })

  it('keeps the code, the sentence and the details of every refusal the layout routes make', async () => {
    const answers: [number, string, string, Record<string, unknown> | undefined][] = [
      [
        409,
        'provider_unavailable',
        'Not available: set GEMINI_API_KEY in the .env file and restart the studio.',
        undefined
      ],
      [
        422,
        'legal_required',
        'Layouts cannot be made while the legal line is marked required. Mark it as not required in the brief, or choose one of the standard designs that come with the studio.',
        undefined
      ],
      [
        409,
        'layout_limit',
        '200 made layouts are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read. Choose other layouts for those campaigns, or wait for those jobs to finish.',
        undefined
      ],
      [
        422,
        'layout_refused',
        'This layout was refused.',
        {
          problems: [
            'Not valid layout data: the top level has the key "layout", which is not one of: name, idea, type, layouts, headlineAccent.'
          ]
        }
      ],
      [
        409,
        'in_use',
        'In use by Golden Mornings. Choose another layout there first.',
        { campaignIds: ['migasol-golden-mornings'] }
      ],
      [409, 'not_accepted', 'Use this layout first.', undefined]
    ]
    for (const [status, code, message, details] of answers) {
      stubFetch(() => json(status, { error: { code, message, ...(details ? { details } : {}) } }))
      const e = (await rejectLayout('made-v8co4768').catch((err: unknown) => err)) as ApiError
      expect([e.status, e.code, e.message, e.details]).toEqual([status, code, message, details])
    }
  })
})

describe('designs of other brands', () => {
  const reusable = {
    id: 'made-k3j9x0ab',
    name: 'Split Window',
    idea: 'A color panel carrying the words.',
    brandName: 'MigaSol',
    createdAt: '2026-12-07T21:00:00Z',
    provider: 'gemini',
    model: 'gemini-3-pro'
  }

  it("reads the list of another brand's accepted designs of a campaign, with nothing sent", async () => {
    const calls = stubFetch(() =>
      json(200, {
        items: [
          reusable,
          {
            id: 'made-q81mzp2c',
            name: 'Arch and Sun',
            idea: '',
            brandName: 'MigaSol',
            createdAt: '2026-12-06T10:00:00Z'
          }
        ]
      })
    )
    const page = await listReusableLayouts('summer-refresh')
    expect(page.items.map((i) => i.id)).toEqual(['made-k3j9x0ab', 'made-q81mzp2c'])
    expect(page.items[1]).not.toHaveProperty('provider')
    expect(calls[0]!.url).toBe('/api/campaigns/summer-refresh/layouts/reusable')
    expect(calls[0]!.init.method).toBe('GET')
    expect(calls[0]!.init.body).toBeUndefined()
  })

  it('takes a design into a campaign: a POST with no body, answered 201 with the new accepted design', async () => {
    const view = {
      id: 'made-z5t2c7dn',
      name: 'Split Window',
      idea: '',
      status: 'accepted',
      source: 'file',
      provider: 'gemini',
      model: 'gemini-3-pro',
      campaignId: 'summer-refresh',
      createdAt: '2026-12-07T22:10:00Z',
      attempts: 0,
      proof: { sizes: 8, notes: ['a note'] }
    }
    const calls = stubFetch(() => json(201, view))
    expect(await takeLayout('summer-refresh', 'made-k3j9x0ab')).toEqual(view)
    expect(calls[0]!.url).toBe('/api/campaigns/summer-refresh/layouts/from/made-k3j9x0ab')
    expect(calls[0]!.init.method).toBe('POST')
    expect(calls[0]!.init.body).toBeUndefined()
    expect((calls[0]!.init.headers as Record<string, string>)['X-Studio-Request']).toBe('1')
  })

  it("carries the studio's sentences of a refusal as problems, and its own sentence for the rest", async () => {
    stubFetch(() =>
      json(422, {
        error: {
          code: 'layout_refused',
          message: 'This layout was refused.',
          details: { problems: ['Custom 250 x 250 does not fit.'] }
        }
      })
    )
    const refused = (await takeLayout('c', 'made-k3j9x0ab').catch((e: unknown) => e)) as ApiError
    expect(refused).toMatchObject({ status: 422, code: 'layout_refused', problems: ['Custom 250 x 250 does not fit.'] })
    stubFetch(() =>
      json(409, { error: { code: 'conflict', message: 'This design is already available to this brand.' } })
    )
    expect(await takeLayout('c', 'made-k3j9x0ab').catch((e: unknown) => e)).toMatchObject({
      status: 409,
      code: 'conflict',
      message: 'This design is already available to this brand.'
    })
    stubFetch(() => json(404, { error: { code: 'not_found', message: 'There is no such design.' } }))
    expect(await takeLayout('c', 'made-k3j9x0ab').catch((e: unknown) => e)).toMatchObject({
      status: 404,
      message: 'There is no such design.'
    })
  })
})
