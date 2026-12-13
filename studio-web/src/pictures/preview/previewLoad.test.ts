import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/http'
import { json, stubFetch } from '../../api/testing'
import { createPreviewStore, fetchPreview, loadPreview, type PreviewStore } from './previewLoad'
import type { EveryTarget, HereTarget } from './previewModel'
import { documentOf, imageLayer, SQUARE } from './testing'

const every: EveryTarget = {
  kind: 'every',
  campaignId: 'c1',
  productId: 'hot-cake-mix',
  locale: 'en',
  role: 'backdrop',
  revision: 7
}
const here: HereTarget = {
  kind: 'here',
  campaignId: 'c1',
  locale: 'en',
  document: documentOf(imageLayer('backdrop', 'old')),
  layerId: 'backdrop'
}
const png = (headers: Record<string, string> = {}) =>
  new Response(new Uint8Array([137, 80, 78, 71]), { status: 200, headers: { 'Content-Type': 'image/png', ...headers } })

let store: PreviewStore
beforeEach(() => {
  store = createPreviewStore()
  let n = 0
  vi.spyOn(URL, 'createObjectURL').mockImplementation(() => 'blob:preview-' + n++)
  vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined)
})
afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const load = (key = 'k', target: EveryTarget | HereTarget = every, assetId: string | null = 'a1') =>
  loadPreview(
    store,
    key,
    (signal) => fetchPreview(target, assetId ?? undefined, SQUARE, 0.5, signal),
    new AbortController().signal
  )

describe('asking for a preview', () => {
  it('asks the picture route for every format, and keeps the drawn picture', async () => {
    const calls = stubFetch(() => png({ 'X-Preview-Shows': 'candidate' }))
    expect(await load()).toEqual({ state: 'ready', url: 'blob:preview-0' })
    expect(calls[0]?.url).toContain('/api/campaigns/c1/preview/picture.png?')
    expect(calls[0]?.url).toContain('assetId=a1')
    expect(calls[0]?.url).toContain('role=backdrop')
    expect(calls[0]?.url).toContain('formatId=social-square')
    expect(store.cache.size).toBe(1)
  })

  it('asks the document route for this creative, with the picture on the layer', async () => {
    const calls = stubFetch(() => png())
    await load('h', here)
    expect(calls[0]?.url).toBe('/api/campaigns/c1/render/document')
    const body = JSON.parse(calls[0]?.init.body as string)
    expect(body.scale).toBe(0.5)
    expect(body.document.layers[0]).toMatchObject({ asset: 'a1', crop: { focusX: 0.5, focusY: 0.5, zoom: 1 } })
  })

  it('sends this creative as it is when there is no picture (the Current tile)', async () => {
    const calls = stubFetch(() => png())
    await load('h', here, null)
    const body = JSON.parse(calls[0]?.init.body as string)
    expect(body.document.layers[0]).toMatchObject({ asset: 'old', crop: { zoom: 3 } })
  })

  it('answers from what it drew before, without asking again', async () => {
    const calls = stubFetch(() => png())
    const first = await load()
    const second = await load()
    expect(second).toEqual(first)
    expect(calls).toHaveLength(1)
  })

  it('says when the creative keeps a picture of its own', async () => {
    stubFetch(() => png({ 'X-Preview-Shows': 'own' }))
    expect(await load()).toEqual({ state: 'own', url: 'blob:preview-0' })
  })
})

describe('when the layout could not be placed', () => {
  it('gives the studio sentence, and asks again when asked again (a failure is not kept)', async () => {
    let answers = [json(422, { error: { code: 'invalid', message: 'The brief is not complete.' } }), png()]
    const calls = stubFetch(() => answers.shift() as Response)
    expect(await load()).toEqual({ state: 'failed', message: 'The brief is not complete.', refused: false })
    expect(store.cache.size).toBe(0)
    expect(await load()).toEqual({ state: 'ready', url: 'blob:preview-0' })
    expect(calls).toHaveLength(2)
  })

  it('takes a 409 or a 400 as the studio refusing this picture for this role: no second try', async () => {
    stubFetch(() => json(409, { error: { code: 'conflict', message: 'A backdrop needs the product picture first.' } }))
    expect(await load('a')).toEqual({
      state: 'failed',
      message: 'A backdrop needs the product picture first.',
      refused: true
    })
    stubFetch(() => json(400, { error: { code: 'bad_request', message: 'A product picture must be cut out.' } }))
    expect(await load('b')).toMatchObject({ state: 'failed', refused: true })
  })

  it('says the studio could not be reached when it could not', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('network')
      })
    )
    const out = await load()
    expect(out.state).toBe('failed')
    expect(out).toMatchObject({ refused: false })
  })

  it('has no picture to place for every format without one', async () => {
    stubFetch(() => png())
    expect(await load('k', every, null)).toMatchObject({
      state: 'failed',
      message: 'There is no picture to place.'
    })
  })

  it('throws the cancellation, never an answer, when the tile went away', async () => {
    stubFetch(() => png())
    const stop = new AbortController()
    stop.abort()
    await expect(
      loadPreview(
        store,
        'k',
        () => Promise.reject(new ApiError({ status: 0, code: 'network', message: 'x' })),
        stop.signal
      )
    ).rejects.toMatchObject({
      name: 'AbortError'
    })
    expect(store.cache.size).toBe(0)
  })
})
