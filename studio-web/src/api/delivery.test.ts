import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  getDelivery,
  getDeliverySettings,
  isConfirmNeeded,
  isRecordUnreadable,
  removeDelivery,
  saveDelivery,
  startDelivery,
  testDelivery,
  type DeliverySettingsView,
  type DeliveryView
} from './delivery'
import { ApiError } from './http'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

// Made-up values, never a real address or key.
const ADDRESS = 'https://hook.example.test/fake-path-0000000000000000'
const KEY = 'fake-not-a-key-000000000000'

const guard = (call: { init: RequestInit } | undefined) =>
  (call?.init.headers as Record<string, string>)['X-Studio-Request']

const settings: DeliverySettingsView = {
  configured: true,
  host: 'hook.example.test',
  editable: true
}

describe('the settings routes of the delivery webhook', () => {
  it('reads the settings with one GET and no guard header', async () => {
    const calls = stubFetch(() => json(200, settings))
    expect(await getDeliverySettings()).toEqual(settings)
    expect(calls).toHaveLength(1)
    expect(calls[0]?.url).toBe('/api/settings/delivery')
    expect(calls[0]?.init.method).toBe('GET')
    expect(guard(calls[0])).toBeUndefined()
  })

  it('sends the typed address and key as the JSON body of one PUT, and nowhere else', async () => {
    const calls = stubFetch(() => json(200, settings))
    await saveDelivery(ADDRESS, KEY)
    const call = calls[0]!
    expect(call.url).toBe('/api/settings/delivery')
    expect(call.init.method).toBe('PUT')
    expect(call.init.body).toBe(JSON.stringify({ address: ADDRESS, key: KEY }))
    const headers = call.init.headers as Record<string, string>
    expect(headers['X-Studio-Request']).toBe('1')
    expect(headers['Content-Type']).toBe('application/json')
    // the values are in the body only: not in the address (no query either), not in a header
    for (const secret of [ADDRESS, KEY, 'fake-path-0000000000000000']) {
      expect(call.url).not.toContain(secret)
      expect(Object.values(headers).join('|')).not.toContain(secret)
    }
    expect(call.url).not.toContain('?')
  })

  it('removes and tests with no body, and with the guard header', async () => {
    const calls = stubFetch((url) =>
      json(200, url.endsWith('/test') ? { outcome: 'delivered', sentence: 's' } : settings)
    )
    await removeDelivery()
    await testDelivery()
    expect(calls.map((c) => [c.init.method, c.url, c.init.body])).toEqual([
      ['DELETE', '/api/settings/delivery', undefined],
      ['POST', '/api/settings/delivery/test', undefined]
    ])
    for (const c of calls) expect(guard(c)).toBe('1')
  })

  it('reads every outcome of a test as an answer, not an error', async () => {
    for (const outcome of ['delivered', 'notConfirmed', 'refused', 'failed']) {
      stubFetch(() => json(200, { outcome, sentence: 's' }))
      expect(await testDelivery()).toEqual({ outcome, sentence: 's' })
    }
  })

  it('reads an empty view and a locked one as sent', async () => {
    stubFetch(() => json(200, { configured: false, editable: true }))
    const empty = await getDeliverySettings()
    expect(empty).toEqual({ configured: false, editable: true })
    expect(empty.host).toBeUndefined()
    stubFetch(() => json(200, { configured: false, editable: false, lockedReason: 'Locked.' }))
    expect(await getDeliverySettings()).toMatchObject({ editable: false, lockedReason: 'Locked.' })
  })

  it('keeps the code and the sentence of every refusal the settings routes answer with', async () => {
    const cases: [number, string, string][] = [
      [400, 'bad_request', "The address must be written plainly, as the webhook's own page shows it."],
      [403, 'forbidden', "The delivery webhook can be changed only from the studio's own pages."],
      [415, 'unsupported_media', 'The delivery webhook must be sent as JSON.'],
      [409, 'keys_fixed', 'This studio was started without a settings file, so its keys cannot be changed here.'],
      [409, 'settings_file_unsafe', 'Settings cannot be saved here.'],
      [409, 'settings_file_unreadable', 'The settings file is not plain text.'],
      [500, 'settings_not_saved', 'The webhook could not be saved. Nothing was changed.']
    ]
    for (const [status, code, message] of cases) {
      stubFetch(() => json(status, { error: { code, message } }))
      const e = (await saveDelivery(ADDRESS, KEY).catch((err: unknown) => err)) as ApiError
      expect([e.status, e.code, e.message]).toEqual([status, code, message])
      // an error's own text never carries what was typed
      expect(JSON.stringify([e.message, e.code])).not.toContain(KEY)
    }
    const noWebhook = 'No delivery webhook is set. Save an address and a key in Settings first.'
    stubFetch(() => json(409, { error: { code: 'delivery_off', message: noWebhook } }))
    const off = (await testDelivery().catch((err: unknown) => err)) as ApiError
    expect([off.status, off.code, off.message]).toEqual([409, 'delivery_off', noWebhook])
  })
})

const view: DeliveryView = {
  configured: true,
  host: 'hook.example.test',
  creatives: [
    { key: 'tote/1x1/en', state: 'delivered', host: 'hook.example.test', receipt: 'abc', at: '2026-12-11T10:00:00Z' },
    { key: 'tote/9x16/en', state: 'held', reason: 'Not approved when it was exported.' }
  ],
  summary: 'waiting'
}

describe('the delivery routes of one export', () => {
  it('reads the delivery of an export with one GET, the ids encoded in the path', async () => {
    const calls = stubFetch(() => json(200, view))
    expect(await getDelivery('c 1', 'exp_000000000001')).toEqual(view)
    expect(calls[0]?.url).toBe('/api/campaigns/c%201/exports/exp_000000000001/delivery')
    expect(calls[0]?.init.method).toBe('GET')
    expect(guard(calls[0])).toBeUndefined()
  })

  it('starts a delivery with one POST with no body, and reads the job id of the 202', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_1' }))
    expect(await startDelivery('c1', 'exp_000000000001', false)).toEqual({ jobId: 'job_1' })
    expect([calls[0]?.init.method, calls[0]?.url, calls[0]?.init.body]).toEqual([
      'POST',
      '/api/campaigns/c1/exports/exp_000000000001/delivery',
      undefined
    ])
    expect(guard(calls[0])).toBe('1')
  })

  it('after the sheet, sends {"confirmed": true} as JSON, and only then', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_2' }))
    expect(await startDelivery('c1', 'exp_000000000001', true)).toEqual({ jobId: 'job_2' })
    const call = calls[0]!
    expect([call.init.method, call.url]).toEqual(['POST', '/api/campaigns/c1/exports/exp_000000000001/delivery'])
    expect(call.init.body).toBe(JSON.stringify({ confirmed: true }))
    const headers = call.init.headers as Record<string, string>
    expect([headers['Content-Type'], headers['X-Studio-Request']]).toEqual(['application/json', '1'])
  })

  it('keeps the code, the sentence and the details of 409 confirm_needed, which posted nothing', async () => {
    const message = '2 creatives and the summary may already be in the scenario. Choose Retry to send them again.'
    stubFetch(() => json(409, { error: { code: 'confirm_needed', message, details: { creatives: 2, summary: true } } }))
    const e = (await startDelivery('c1', 'exp_1', false).catch((err: unknown) => err)) as ApiError
    expect([e.status, e.code, e.message, e.details]).toEqual([
      409,
      'confirm_needed',
      message,
      { creatives: 2, summary: true }
    ])
    expect([isConfirmNeeded(e), isRecordUnreadable(e)]).toEqual([true, false])
  })

  it('keeps the sentence of 409 delivery_record_unreadable from a start and from the view', async () => {
    const message = "The record of this export's delivery cannot be read, or is not this export's, so nothing was sent."
    stubFetch(() => json(409, { error: { code: 'delivery_record_unreadable', message } }))
    for (const call of [() => startDelivery('c1', 'exp_1', false), () => getDelivery('c1', 'exp_1')]) {
      const e = (await call().catch((err: unknown) => err)) as ApiError
      expect([e.status, e.code, e.message]).toEqual([409, 'delivery_record_unreadable', message])
      expect([isRecordUnreadable(e), isConfirmNeeded(e)]).toEqual([true, false])
    }
    // a refusal that is neither is neither
    stubFetch(() => json(409, { error: { code: 'delivery_running', message: 'm' } }))
    const other = await startDelivery('c1', 'exp_1', false).catch((err: unknown) => err)
    expect([isRecordUnreadable(other), isConfirmNeeded(other)]).toEqual([false, false])
  })

  it('keeps the code and the sentence of every refusal a start answers with', async () => {
    const cases: [number, string][] = [
      [409, 'delivery_off'],
      [409, 'nothing_to_deliver'],
      [409, 'delivered_already'],
      [409, 'delivery_running'],
      [409, 'delivery_record_unreadable'],
      [400, 'bad_request'],
      [415, 'unsupported_media'],
      [429, 'busy'],
      [404, 'not_found']
    ]
    for (const [status, code] of cases) {
      stubFetch(() => json(status, { error: { code, message: 'The studio says ' + code + '.' } }))
      const e = (await startDelivery('c1', 'exp_1', false).catch((err: unknown) => err)) as ApiError
      expect([e.status, e.code, e.message]).toEqual([status, code, 'The studio says ' + code + '.'])
    }
  })
})
