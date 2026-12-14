import { afterEach, describe, expect, it, vi } from 'vitest'
import { kitFontsApi, studioFontsApi } from './fonts'
import { ApiError } from './http'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

const added = { id: 'font_abc123def456', family: 'Fraunces', weight: 700, state: 'ready' }
const file = () => new File([new Uint8Array([0, 1, 0, 0])], 'Fraunces-Bold.ttf', { type: 'font/ttf' })

describe('the font routes', () => {
  it('adds a studio font as multipart with the file and the confirmation, and the studio header', async () => {
    const calls = stubFetch(() => json(201, added))
    expect(await studioFontsApi.add(file())).toEqual(added)
    const call = calls[0]!
    expect(call.url).toBe('/api/studio-fonts')
    expect(call.init.method).toBe('POST')
    expect((call.init.headers as Record<string, string>)['X-Studio-Request']).toBe('1')
    expect((call.init.headers as Record<string, string>)['Content-Type']).toBeUndefined()
    const form = call.init.body as FormData
    expect((form.get('file') as File).name).toBe('Fraunces-Bold.ttf')
    expect(form.get('rights')).toBe('confirmed')
  })

  it("adds a kit's font under the kit, encoding its id", async () => {
    const calls = stubFetch(() => json(201, added))
    await kitFontsApi('copper wren').add(file())
    expect(calls[0]?.url).toBe('/api/brands/copper%20wren/fonts')
  })

  it('lists and removes in both places', async () => {
    const calls = stubFetch((_url, init) =>
      init.method === 'DELETE' ? new Response(null, { status: 204 }) : json(200, [added])
    )
    expect(await studioFontsApi.list()).toEqual([added])
    await studioFontsApi.remove('font_abc123def456')
    await kitFontsApi('copper-wren').remove('font_abc123def456')
    expect(calls.map((c) => c.init.method + ' ' + c.url)).toEqual([
      'GET /api/studio-fonts',
      'DELETE /api/studio-fonts/font_abc123def456',
      'DELETE /api/brands/copper-wren/fonts/font_abc123def456'
    ])
  })

  it("keeps the studio's own sentence and code for a font in use, with what uses it", async () => {
    const message = 'Fraunces, weight 700, is the headline font of Copper Wren. Choose another font there first.'
    stubFetch(() => json(409, { error: { code: 'font_in_use', message, details: { brandIds: ['copper-wren'] } } }))
    const e = (await studioFontsApi.remove('font_abc123def456').catch((err: unknown) => err)) as ApiError
    expect([e.status, e.code, e.message, e.details?.brandIds]).toEqual([409, 'font_in_use', message, ['copper-wren']])
  })
})
