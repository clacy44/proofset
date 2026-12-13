import { afterEach, describe, expect, it, vi } from 'vitest'
import { picturePreview, renderDocument } from './previews'
import { ApiError } from './http'
import type { CreativeDocument } from './types'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

const png = (headers: Record<string, string> = {}) =>
  new Response(new Uint8Array([137, 80, 78, 71]), { status: 200, headers: { 'Content-Type': 'image/png', ...headers } })

const query = {
  productId: 'hot-cake-mix',
  formatId: 'social-square',
  locale: 'en',
  assetId: 'asset-1',
  role: 'backdrop',
  scale: 0.5
} as const

describe('the picture preview (GET preview/picture.png)', () => {
  it('asks for a PNG at the documented address with every parameter', async () => {
    const calls = stubFetch(() => png({ 'X-Preview-Shows': 'candidate', 'X-Render-Ms': '212' }))
    await picturePreview('migasol golden', query)
    const [call] = calls
    expect(call?.url).toBe(
      '/api/campaigns/migasol%20golden/preview/picture.png?productId=hot-cake-mix&formatId=social-square&locale=en&assetId=asset-1&role=backdrop&scale=0.5'
    )
    expect(call?.init.method).toBe('GET')
    expect((call?.init.headers as Record<string, string>).Accept).toBe('image/png')
  })

  it('returns the image, what it shows and the time the studio took', async () => {
    stubFetch(() => png({ 'X-Preview-Shows': 'own', 'X-Render-Ms': '41' }))
    const out = await picturePreview('c', query)
    expect(out.shows).toBe('own')
    expect(out.renderMs).toBe(41)
    expect(out.image.size).toBe(4)
  })

  it('takes a picture that shows the candidate when the header says so, and a missing time as unknown', async () => {
    stubFetch(() => png({ 'X-Preview-Shows': 'candidate' }))
    const out = await picturePreview('c', query)
    expect(out.shows).toBe('candidate')
    expect(out.renderMs).toBeUndefined()
  })

  it('turns a 409 into an ApiError that carries the studio sentence', async () => {
    const sentence = 'A backdrop needs the product picture first.'
    stubFetch(() => json(409, { error: { code: 'conflict', message: sentence } }))
    const e = (await picturePreview('c', query).catch((err: unknown) => err)) as ApiError
    expect(e).toBeInstanceOf(ApiError)
    expect(e.status).toBe(409)
    expect(e.message).toBe(sentence)
  })

  it('turns a 422 for an incomplete brief into the studio sentence too', async () => {
    stubFetch(() => json(422, { error: { code: 'invalid', message: 'The brief is not complete.' } }))
    const e = (await picturePreview('c', query).catch((err: unknown) => err)) as ApiError
    expect(e.status).toBe(422)
    expect(e.message).toBe('The brief is not complete.')
  })
})

describe('the document preview (POST render/document)', () => {
  const document = { schema: 1, revision: 2, artboard: { width: 10, height: 10 }, layers: [], removedSlots: [] }

  it('sends the document as it is, with the change guard, and asks for a PNG', async () => {
    const calls = stubFetch(() => png({ 'X-Render-Ms': '90' }))
    const out = await renderDocument('c1', {
      locale: 'en',
      scale: 1,
      document: document as unknown as CreativeDocument
    })
    const [call] = calls
    expect(call?.url).toBe('/api/campaigns/c1/render/document')
    expect(call?.init.method).toBe('POST')
    const headers = call?.init.headers as Record<string, string>
    expect(headers.Accept).toBe('image/png')
    expect(headers['X-Studio-Request']).toBe('1')
    expect(JSON.parse(call?.init.body as string)).toEqual({ locale: 'en', scale: 1, document })
    expect(out.shows).toBe('candidate')
    expect(out.renderMs).toBe(90)
  })

  it('turns a 422 into an ApiError with the studio sentence', async () => {
    stubFetch(() => json(422, { error: { code: 'invalid', message: 'This creative cannot be drawn.' } }))
    const e = (await renderDocument('c1', {
      locale: 'en',
      scale: 1,
      document: document as unknown as CreativeDocument
    }).catch((err: unknown) => err)) as ApiError
    expect(e.status).toBe(422)
    expect(e.message).toBe('This creative cannot be drawn.')
  })
})
