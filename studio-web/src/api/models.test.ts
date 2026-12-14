import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  getModelSettings,
  isModelListStale,
  isModelListUnavailable,
  listModelChoices,
  saveModelSettings
} from './models'
import { ApiError } from './http'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

const view = {
  settings: [
    {
      setting: 'GEMINI_LAYOUT_MODEL',
      provider: 'gemini',
      default: 'gemini-4-hydrogen',
      effective: 'gemini-4-hydrogen',
      source: 'none',
      editable: true,
      listable: false
    }
  ]
}

describe('the model routes', () => {
  it('reads the settings with one GET that has no body, no query string and no guard header', async () => {
    const calls = stubFetch(() => json(200, view))
    expect(await getModelSettings()).toEqual(view)
    expect(calls).toHaveLength(1)
    expect(calls[0]?.url).toBe('/api/settings/models')
    expect(calls[0]?.init.method).toBe('GET')
    expect(calls[0]?.init.body).toBeUndefined()
    expect((calls[0]?.init.headers as Record<string, string>)['X-Studio-Request']).toBeUndefined()
  })

  it('saves the changes as one PUT and keeps a null, which means the default', async () => {
    const calls = stubFetch(() => json(200, view))
    await saveModelSettings({ GEMINI_LAYOUT_MODEL: 'gemini-test-2', OPENAI_LAYOUT_THINKING: null })
    const call = calls[0]!
    expect(call.url).toBe('/api/settings/models')
    expect(call.init.method).toBe('PUT')
    expect(call.init.body).toBe('{"changes":{"GEMINI_LAYOUT_MODEL":"gemini-test-2","OPENAI_LAYOUT_THINKING":null}}')
    expect((call.init.headers as Record<string, string>)['X-Studio-Request']).toBe('1')
  })

  it('asks for the models of a setting with one POST that names the setting and whether to ask again', async () => {
    const answer = {
      setting: 'GEMINI_LAYOUT_MODEL',
      provider: 'gemini',
      outcome: 'listed',
      models: ['gemini-4-hydrogen', 'gemini-4-hydrogen-pro']
    }
    const calls = stubFetch(() => json(200, answer))
    expect(await listModelChoices('GEMINI_LAYOUT_MODEL', false)).toEqual(answer)
    await listModelChoices('GEMINI_IMAGE_MODEL', true)
    expect(calls).toHaveLength(2)
    expect(calls[0]?.url).toBe('/api/settings/models/choices')
    expect(calls[0]?.init.method).toBe('POST')
    expect(calls[0]?.init.body).toBe('{"setting":"GEMINI_LAYOUT_MODEL","refresh":false}')
    expect(calls[1]?.url).toBe('/api/settings/models/choices')
    expect(calls[1]?.init.body).toBe('{"setting":"GEMINI_IMAGE_MODEL","refresh":true}')
  })

  it('reads an answer that gives no models and says why', async () => {
    stubFetch(() =>
      json(200, {
        setting: 'OPENAI_LAYOUT_MODEL',
        provider: 'openai',
        outcome: 'unanswered',
        models: [],
        sentence: 'OpenAI refused the saved key, so only the default and the model in use are listed.'
      })
    )
    const answer = await listModelChoices('OPENAI_LAYOUT_MODEL', false)
    expect(answer.outcome).toBe('unanswered')
    expect(answer.models).toEqual([])
    expect(answer.sentence).toContain('refused the saved key')
  })

  it('carries the setting a refusal is about, and the code of a refusal from the environment', async () => {
    stubFetch(() =>
      json(400, {
        error: {
          code: 'bad_request',
          message: 'Designs are written by gemini or openai.',
          details: { setting: 'LAYOUT_PROVIDER' }
        }
      })
    )
    const refused = await saveModelSettings({ LAYOUT_PROVIDER: 'x' }).catch((e: unknown) => e)
    expect(refused).toBeInstanceOf(ApiError)
    expect((refused as ApiError).details?.setting).toBe('LAYOUT_PROVIDER')
    stubFetch(() =>
      json(409, { error: { code: 'setting_from_environment', message: 'It comes from the environment.' } })
    )
    const fixed = await saveModelSettings({ LAYOUT_PROVIDER: 'openai' }).catch((e: unknown) => e)
    expect((fixed as ApiError).code).toBe('setting_from_environment')
  })

  it('tells a request for models that cannot be helped by asking again from any other failure', () => {
    const conflict = (code: ApiError['code']) => new ApiError({ status: 409, code, message: 'x' })
    for (const code of ['no_key', 'key_unusable', 'provider_unavailable'] as const)
      expect(isModelListUnavailable(conflict(code))).toBe(true)
    expect(isModelListUnavailable(conflict('setting_from_environment'))).toBe(false)
    expect(isModelListUnavailable(new ApiError({ status: 400, code: 'bad_request', message: 'x' }))).toBe(false)
    expect(isModelListUnavailable(new Error('x'))).toBe(false)
  })

  it('tells a key that changed since the page read it from a studio that cannot list at all', () => {
    const conflict = (code: ApiError['code']) => new ApiError({ status: 409, code, message: 'x' })
    expect(isModelListStale(conflict('no_key'))).toBe(true)
    expect(isModelListStale(conflict('key_unusable'))).toBe(true)
    expect(isModelListStale(conflict('provider_unavailable'))).toBe(false)
    expect(isModelListStale(new Error('x'))).toBe(false)
  })
})
