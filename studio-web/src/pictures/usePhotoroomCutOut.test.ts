import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, stubFetch } from '../api/testing'
import type { Asset } from '../api/types'
import { rememberAsset } from '../assets/useAssets'
import { photoroomCutOutRunner, type CutOutSink } from './usePhotoroomCutOut'

vi.mock('../assets/useAssets', () => ({ rememberAsset: vi.fn() }))

afterEach(() => {
  vi.unstubAllGlobals()
  vi.mocked(rememberAsset).mockClear()
})

const made = { id: 'ast_y', name: 'tonic cut-out' } as Asset

const sink = () => {
  const told: string[] = []
  const it: CutOutSink = {
    busy: (b) => told.push('busy ' + b),
    error: (m) => told.push('error ' + m),
    warning: (m) => told.push('warning ' + m)
  }
  return { told, it }
}

describe('cutting a picture out with Photoroom', () => {
  it('sends one POST to the Photoroom route and answers the new asset', async () => {
    const calls = stubFetch(() => json(201, { asset: made }))
    const { told, it } = sink()
    expect(await photoroomCutOutRunner(it)('ast_x')).toEqual(made)
    expect(calls.map((c) => [c.init.method, c.url])).toEqual([['POST', '/api/assets/ast_x/cutout/photoroom']])
    expect(told).toEqual(['busy true', 'error undefined', 'warning undefined', 'warning undefined', 'busy false'])
  })

  it('remembers the asset, so the screens that read it find it', async () => {
    stubFetch(() => json(201, { asset: made }))
    await photoroomCutOutRunner(sink().it)('ast_x')
    expect(rememberAsset).toHaveBeenCalledExactlyOnceWith(made)
  })

  it('keeps the warning the studio gave beside the new picture', async () => {
    stubFetch(() => json(201, { asset: made, warning: 'Photoroom kept more than one thing in this photograph.' }))
    const { told, it } = sink()
    expect(await photoroomCutOutRunner(it)('ast_x')).toEqual(made)
    expect(told).toContain('warning Photoroom kept more than one thing in this photograph.')
  })

  it('gives the studio sentence of a failure and answers nothing', async () => {
    stubFetch(() =>
      json(502, {
        error: { code: 'photoroom_failed', message: 'Photoroom could not be reached, so the photograph was not sent.' }
      })
    )
    const { told, it } = sink()
    expect(await photoroomCutOutRunner(it)('ast_x')).toBeUndefined()
    expect(rememberAsset).not.toHaveBeenCalled()
    expect(told).toEqual([
      'busy true',
      'error undefined',
      'warning undefined',
      'error Photoroom could not be reached, so the photograph was not sent.',
      'busy false'
    ])
  })

  it('sends nothing for a second call while one is on its way', async () => {
    const calls = stubFetch(() => json(201, { asset: made }))
    const run = photoroomCutOutRunner(sink().it)
    await Promise.all([run('ast_x'), run('ast_x')])
    expect(calls).toHaveLength(1)
  })
})
