import { afterEach, describe, expect, it, vi } from 'vitest'
import { buildDocuments, saveDocument } from './documents'
import { createExport } from './exports'
import { getReviews } from './reviews'
import { listAssets } from './assets'
import { getCampaign, listCampaigns } from './campaigns'
import { ApiError, codeForStatus, isApiError, request, urls } from './http'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('error mapping (G.1)', () => {
  it("keeps the studio's own sentence for a brand kit that is gone, a changed brand kit, and a body it cannot read", async () => {
    const answers: [number, string, string][] = [
      [
        409,
        'brand_kit_missing',
        'The brand kit "migasol" of this campaign no longer exists, so this cannot be done. Make a new campaign with another brand kit, or create a kit with that id again.'
      ],
      [
        409,
        'conflict',
        "A campaign's brand kit cannot be changed after it is created: make a new campaign with the other kit."
      ],
      [
        400,
        'bad_request',
        'The request body is not valid for this endpoint: The value "bogus" is not one of the choices.'
      ]
    ]
    for (const [status, code, message] of answers) {
      stubFetch(() => json(status, { error: { code, message } }))
      const e = (await getCampaign('x').catch((err: unknown) => err)) as ApiError
      expect([e.status, e.code, e.message]).toEqual([status, code, message])
    }
  })

  it('unpacks the envelope of a revision conflict', async () => {
    stubFetch(() =>
      json(409, {
        error: {
          code: 'revision_conflict',
          message: 'This creative changed since you opened it; revision 7 is current.',
          details: { currentRevision: 7 }
        }
      })
    )
    const err = await getCampaign('golden-mornings').catch((e: unknown) => e)
    expect(isApiError(err)).toBe(true)
    const e = err as ApiError
    expect(e.status).toBe(409)
    expect(e.code).toBe('revision_conflict')
    expect(e.message).toBe('This creative changed since you opened it; revision 7 is current.')
    expect(e.currentRevision).toBe(7)
    expect(e.envelope?.error.details?.currentRevision).toBe(7)
  })

  it('exposes the problems list of a 422', async () => {
    stubFetch(() =>
      json(422, { error: { code: 'invalid', message: 'The brief is not valid.', details: { problems: ['a', 'b'] } } })
    )
    const e = (await getCampaign('x').catch((err: unknown) => err)) as ApiError
    expect(e.code).toBe('invalid')
    expect(e.problems).toEqual(['a', 'b'])
    expect(e.currentRevision).toBeUndefined()
  })

  it('carries the layout failure of a 422', async () => {
    const failure = {
      templateId: 'diagonal',
      formatId: 'mobile-banner',
      productId: 'p',
      locale: 'en',
      slot: 'headline',
      reason: 'the headline needs 3 lines at the 14 px minimum; this column allows 2',
      neededPx: 48,
      availablePx: 32
    }
    stubFetch(() => json(422, { error: { code: 'invalid', message: 'Layout failed.', details: { failure } } }))
    const e = (await buildDocuments('c', { mode: 'rebuild' }).catch((err: unknown) => err)) as ApiError
    expect(e.details?.failure).toEqual(failure)
  })

  it('maps an answer without an envelope by its status', async () => {
    stubFetch(() => new Response('<html>Bad Gateway</html>', { status: 502, statusText: 'Bad Gateway' }))
    const e = (await getCampaign('x').catch((err: unknown) => err)) as ApiError
    expect(e).toBeInstanceOf(ApiError)
    expect(e.status).toBe(502)
    expect(e.code).toBe('internal')
    expect(e.message).toContain('502')
    expect(e.envelope).toBeUndefined()
  })

  it('maps an empty 404 to not_found', async () => {
    stubFetch(() => new Response(null, { status: 404 }))
    const e = (await getCampaign('x').catch((err: unknown) => err)) as ApiError
    expect(e.code).toBe('not_found')
  })

  it('replaces a code it does not know with the one for the status', async () => {
    stubFetch(() => json(409, { error: { code: 'something_new', message: 'm' } }))
    const e = (await getCampaign('x').catch((err: unknown) => err)) as ApiError
    expect(e.code).toBe('conflict')
    expect(e.message).toBe('m')
  })

  it('reports an unreachable server as status 0, code network', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
    const e = (await getCampaign('x').catch((err: unknown) => err)) as ApiError
    expect(e).toBeInstanceOf(ApiError)
    expect(e.status).toBe(0)
    expect(e.code).toBe('network')
  })

  it('lets an abort through unchanged', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new DOMException('aborted', 'AbortError')))
    const e = await getCampaign('x').catch((err: unknown) => err)
    expect(e).not.toBeInstanceOf(ApiError)
    expect((e as DOMException).name).toBe('AbortError')
  })

  it('keeps the server sentence of a 403, a 411 and a 429', async () => {
    const sentences = {
      403: [
        'forbidden',
        "A request that changes something must carry the header X-Studio-Request: 1, which only the studio's own pages send."
      ],
      411: ['length_required', 'An upload must say how long it is.'],
      429: ['busy', 'Eight jobs are already queued or running; wait for one to finish.']
    } as const
    for (const status of [403, 411, 429] as const) {
      const [code, message] = sentences[status]
      stubFetch(() => json(status, { error: { code, message } }))
      const e = (await createExport('summer-refresh', { selection: 'all', format: 'png' }).catch(
        (err: unknown) => err
      )) as ApiError
      expect(e.status).toBe(status)
      expect(e.code).toBe(code)
      expect(e.message).toBe(message)
    }
  })

  it('gives a plain sentence, never a blank one, to a 403, 411 or 429 that has no envelope', async () => {
    for (const status of [403, 411, 429]) {
      stubFetch(() => new Response('<html>Forbidden</html>', { status }))
      const e = (await getCampaign('x').catch((err: unknown) => err)) as ApiError
      expect(e.status).toBe(status)
      expect(e.message.length).toBeGreaterThan(20)
      expect(e.message).not.toMatch(/without an error message/)
    }
  })

  it('reads the reviews of a campaign with one GET and sends no guard header', async () => {
    const calls = stubFetch(() => json(200, { results: [] }))
    expect(await getReviews('summer-refresh')).toEqual({ results: [] })
    expect(calls).toHaveLength(1)
    expect(calls[0]?.url).toBe('/api/campaigns/summer-refresh/reviews')
    expect(calls[0]?.init.method).toBe('GET')
  })

  it('names every status the contract lists', () => {
    expect([400, 403, 404, 409, 411, 413, 415, 422, 429, 500].map(codeForStatus)).toEqual([
      'bad_request',
      'forbidden',
      'not_found',
      'conflict',
      'length_required',
      'too_large',
      'unsupported_media',
      'invalid',
      'busy',
      'internal'
    ])
  })
})

describe('requests', () => {
  it('sends JSON with a content type, and the signal', async () => {
    const calls = stubFetch(() => json(200, { ok: true }))
    const ctl = new AbortController()
    await request('PUT', '/api/x', { a: 1 }, { signal: ctl.signal })
    const call = calls[0]!
    expect(call.url).toBe('/api/x')
    expect(call.init.method).toBe('PUT')
    expect(call.init.body).toBe('{"a":1}')
    expect((call.init.headers as Record<string, string>)['Content-Type']).toBe('application/json')
    expect(call.init.signal).toBe(ctl.signal)
  })

  it('sends the request guard on every request that is not a GET, and only on those', async () => {
    const calls = stubFetch(() => json(200, {}))
    await request('GET', '/api/x')
    await request('POST', '/api/x', {})
    await request('PUT', '/api/x', {})
    await request('DELETE', '/api/x')
    const guarded = calls.map((c) => (c.init.headers as Record<string, string>)['X-Studio-Request'])
    expect(guarded).toEqual([undefined, '1', '1', '1'])
  })

  it('resolves a 204 to undefined', async () => {
    stubFetch(() => new Response(null, { status: 204 }))
    await expect(request('DELETE', '/api/campaigns/x')).resolves.toBeUndefined()
  })

  it('reports an answer that is not JSON', async () => {
    stubFetch(() => new Response('oops', { status: 200 }))
    const e = (await request('GET', '/api/x').catch((err: unknown) => err)) as ApiError
    expect(e.code).toBe('unknown')
  })

  it('builds query strings and leaves out what is not set', async () => {
    const calls = stubFetch(() => json(200, []))
    await listCampaigns(true)
    await listAssets({ brandId: 'migasol', kind: 'hero', q: 'jar of honey', campaignId: undefined, limit: 20 })
    expect(calls[0]!.url).toBe('/api/campaigns?archived=true')
    expect(calls[1]!.url).toBe('/api/assets?brandId=migasol&kind=hero&q=jar+of+honey&limit=20')
  })

  it('encodes path segments', async () => {
    const calls = stubFetch(() => json(200, {}))
    await saveDocument(
      { campaignId: 'c', productId: 'p', formatId: 'f', locale: 'es-MX' },
      { baseRevision: 3, document: {} as never }
    )
    expect(calls[0]!.url).toBe('/api/campaigns/c/documents/p/f/es-MX')
    expect(urls.assetThumbnail('ast_a/b')).toBe('/api/assets/ast_a%2Fb/thumbnail')
  })

  it('sends a FormData body as it is, and leaves its content type to the browser', async () => {
    const calls = stubFetch(() => json(201, {}))
    const form = new FormData()
    form.append('file', new Blob(['x'], { type: 'image/png' }), 'pack.png')
    form.append('meta', JSON.stringify({ brandId: 'migasol', kind: 'packshot' }))
    await request('POST', '/api/assets', form)
    const body = calls[0]!.init.body as FormData
    expect(body).toBeInstanceOf(FormData)
    expect((body.get('file') as File).name).toBe('pack.png')
    expect(JSON.parse(body.get('meta') as string)).toEqual({ brandId: 'migasol', kind: 'packshot' })
    expect((calls[0]!.init.headers as Record<string, string>)['Content-Type']).toBeUndefined()
  })

  it('builds the links the browser loads itself', () => {
    const r = { campaignId: 'c', productId: 'p', formatId: 'f', locale: 'en' }
    expect(urls.renderPng(r, 0.5)).toBe('/api/campaigns/c/documents/p/f/en/render.png?scale=0.5')
    expect(urls.download(r, 'jpeg')).toBe('/api/campaigns/c/documents/p/f/en/download?format=jpeg')
    expect(urls.jobEvents('job_abc123def456')).toBe('/api/jobs/job_abc123def456/events')
    expect(urls.preview('c', { productId: 'p', formatId: 'f', locale: 'en', templateId: 'arch' })).toBe(
      '/api/campaigns/c/preview.png?productId=p&formatId=f&locale=en&templateId=arch'
    )
  })
})
