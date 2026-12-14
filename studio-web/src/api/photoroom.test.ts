import { afterEach, describe, expect, it, vi } from 'vitest'
import { cutOutAgainWithPhotoroom, cutOutWithPhotoroom, separateWithPhotoroom } from './photoroom'
import { ApiError } from './http'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('the Photoroom requests', () => {
  it('sends one POST with no body to cut one picture out, and answers the asset and its warning', async () => {
    const calls = stubFetch(() => json(201, { asset: { id: 'ast_y' }, warning: 'More than one thing.' }))
    const made = await cutOutWithPhotoroom('ast_x')
    expect(made).toEqual({ asset: { id: 'ast_y' }, warning: 'More than one thing.' })
    expect(calls).toHaveLength(1)
    expect(calls[0]!.url).toBe('/api/assets/ast_x/cutout/photoroom')
    expect(calls[0]!.init.method).toBe('POST')
    expect(calls[0]!.init.body).toBeUndefined()
    expect((calls[0]!.init.headers as Record<string, string>)['X-Studio-Request']).toBe('1')
  })

  it('sends one POST with no body to separate a product, and answers the job', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    expect(await separateWithPhotoroom('c', 'p')).toEqual({ jobId: 'job_abcdefghijkl' })
    expect(calls).toHaveLength(1)
    expect(calls[0]!.url).toBe('/api/campaigns/c/products/p/separate/photoroom')
    expect(calls[0]!.init.method).toBe('POST')
    expect(calls[0]!.init.body).toBeUndefined()
  })

  it('sends one POST with no body to cut a separated product out again, and answers the job', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    expect(await cutOutAgainWithPhotoroom('c', 'p')).toEqual({ jobId: 'job_abcdefghijkl' })
    expect(calls).toHaveLength(1)
    expect(calls[0]!.url).toBe('/api/campaigns/c/products/p/separate/photoroom/again')
    expect(calls[0]!.init.method).toBe('POST')
    expect(calls[0]!.init.body).toBeUndefined()
    expect((calls[0]!.init.headers as Record<string, string>)['X-Studio-Request']).toBe('1')
  })

  it('keeps the codes of the refusals, whatever the status says', async () => {
    const codes = [
      'already_separating',
      'not_separate',
      'not_studio_cut',
      'stand_in',
      'already_cut_out',
      'photoroom_limit',
      'photoroom_failed'
    ]
    for (const code of codes) {
      stubFetch(() =>
        json(code === 'photoroom_failed' ? 502 : 409, { error: { code, message: 'Said by the studio.' } })
      )
      const e = (await separateWithPhotoroom('c', 'p').catch((err: unknown) => err)) as ApiError
      expect([e.code, e.message]).toEqual([code, 'Said by the studio.'])
    }
  })
})
