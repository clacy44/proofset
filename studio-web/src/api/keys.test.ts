import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  checkKey,
  getKeySettings,
  isCheckNotSetUp,
  isCheckStale,
  KEY_PROVIDERS,
  removeKey,
  saveKey,
  type ProviderKeyView
} from './keys'
import { ApiError } from './http'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

const FAKE = 'fake-not-a-key-000000000000'

const view: ProviderKeyView = {
  provider: 'gemini',
  name: 'Gemini',
  setting: 'GEMINI_API_KEY',
  configured: true,
  usable: true,
  source: 'file',
  editable: true,
  lockedReason: null,
  fileAlsoHolds: false,
  version: 3
}

describe('the key routes', () => {
  it('reads the keys with one GET and no guard header', async () => {
    const calls = stubFetch(() => json(200, { keys: [view] }))
    expect(await getKeySettings()).toEqual({ keys: [view] })
    expect(calls).toHaveLength(1)
    expect(calls[0]?.url).toBe('/api/settings/keys')
    expect(calls[0]?.init.method).toBe('GET')
    expect((calls[0]?.init.headers as Record<string, string>)['X-Studio-Request']).toBeUndefined()
  })

  it('sends the typed key as the JSON body of one PUT, and nowhere else', async () => {
    const calls = stubFetch(() => json(200, view))
    await saveKey('gemini', FAKE)
    const call = calls[0]!
    expect(call.url).toBe('/api/settings/keys/gemini')
    expect(call.init.method).toBe('PUT')
    expect(call.init.body).toBe(JSON.stringify({ key: FAKE }))
    const headers = call.init.headers as Record<string, string>
    expect(headers['X-Studio-Request']).toBe('1')
    expect(headers['Content-Type']).toBe('application/json')
    // the value is in the body only: not in the address (no query either), not in a header
    expect(call.url).not.toContain(FAKE)
    expect(call.url).not.toContain('?')
    expect(Object.values(headers).join('|')).not.toContain(FAKE)
  })

  it('removes and checks with no body, and with the guard header', async () => {
    const calls = stubFetch((url) =>
      json(200, url.endsWith('/check') ? { provider: 'openai', version: 1, outcome: 'accepted', sentence: 's' } : view)
    )
    await removeKey('openai')
    await checkKey('openai')
    expect(calls.map((c) => [c.init.method, c.url, c.init.body])).toEqual([
      ['DELETE', '/api/settings/keys/openai', undefined],
      ['POST', '/api/settings/keys/openai/check', undefined]
    ])
    for (const c of calls) expect((c.init.headers as Record<string, string>)['X-Studio-Request']).toBe('1')
  })

  it('encodes the provider in the path, so a value that is not a provider cannot add to the address', async () => {
    const calls = stubFetch(() => json(200, view))
    await saveKey('a/b?c', FAKE)
    expect(calls[0]?.url).toBe('/api/settings/keys/a%2Fb%3Fc')
  })

  it('keeps the studio\'s sentence for a refusal and tells the one 409 that means "not set up to check keys"', async () => {
    const message =
      "Gemini's key comes from the environment variable GEMINI_API_KEY, which Proofset reads before its settings file, so a key saved here would not be used. Change or clear the variable and restart Proofset."
    stubFetch(() => json(409, { error: { code: 'key_from_environment', message } }))
    const e = (await saveKey('gemini', FAKE).catch((err: unknown) => err)) as ApiError
    expect([e.status, e.message]).toEqual([409, message])
    expect(isCheckNotSetUp(e)).toBe(false)

    stubFetch(() =>
      json(409, { error: { code: 'provider_unavailable', message: 'This studio was not set up to check keys.' } })
    )
    const n = await checkKey('gemini').catch((err: unknown) => err)
    expect(isCheckNotSetUp(n)).toBe(true)

    stubFetch(() =>
      json(409, { error: { code: 'no_key', message: 'There is no Gemini key to check. Save one first.' } })
    )
    expect(isCheckNotSetUp(await checkKey('gemini').catch((err: unknown) => err))).toBe(false)
  })

  it('keeps the code and the sentence of every refusal the key routes answer with', async () => {
    const cases: [number, string, string][] = [
      [403, 'forbidden', "Keys can be changed only from the studio's own pages."],
      [415, 'unsupported_media', 'The key must be sent as JSON.'],
      [409, 'keys_fixed', 'This studio was started without a settings file, so its keys cannot be changed here.'],
      [
        409,
        'settings_file_unsafe',
        'Keys cannot be saved here: the settings file is inside a folder the studio stores, serves or starts from. Start the studio from another folder.'
      ],
      [
        409,
        'settings_file_unreadable',
        "Proofset's settings file is not plain text it can change safely, so nothing was written. Fix or remove the file, then try again."
      ],
      [409, 'key_from_environment', "Gemini's key comes from the environment variable GEMINI_API_KEY."],
      [
        500,
        'settings_not_saved',
        "The key could not be saved: Proofset's settings file could not be written. Nothing was changed."
      ]
    ]
    for (const [status, code, message] of cases) {
      stubFetch(() => json(status, { error: { code, message } }))
      const e = (await saveKey('gemini', FAKE).catch((err: unknown) => err)) as ApiError
      expect([e.status, e.code, e.message]).toEqual([status, code, message])
    }
  })

  it('reads a view with a locked reason, a file that also holds a key and a null reason, as sent', async () => {
    const locked = {
      ...view,
      editable: false,
      source: 'none',
      configured: false,
      usable: false,
      lockedReason: 'Keys cannot be saved here.'
    }
    const env = { ...view, provider: 'openai', source: 'environment', editable: false, fileAlsoHolds: true, version: 0 }
    stubFetch(() => json(200, { keys: [locked, env] }))
    const got = await getKeySettings()
    expect(got.keys[0]?.lockedReason).toBe('Keys cannot be saved here.')
    expect(got.keys[1]).toMatchObject({ lockedReason: null, fileAlsoHolds: true, editable: false })
  })

  it('answers a check of every outcome as a reply, not an error', async () => {
    for (const outcome of ['accepted', 'refused', 'unanswered']) {
      stubFetch(() => json(200, { provider: 'gemini', version: 4, outcome, sentence: 's' }))
      expect(await checkKey('gemini')).toEqual({ provider: 'gemini', version: 4, outcome, sentence: 's' })
    }
  })

  it('tells a check that found no key or an unusable one from one that cannot be set up', async () => {
    for (const code of ['no_key', 'key_unusable']) {
      stubFetch(() => json(409, { error: { code, message: 'm' } }))
      const e = (await checkKey('gemini').catch((err: unknown) => err)) as ApiError
      expect([e.code, isCheckStale(e), isCheckNotSetUp(e)]).toEqual([code, true, false])
    }
  })

  it('names the three providers in the order the dialog shows them', () => {
    expect(KEY_PROVIDERS).toEqual(['gemini', 'openai', 'photoroom'])
  })
})
