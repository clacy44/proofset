import { readdirSync, readFileSync } from 'node:fs'
import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/http'
import type { DeliverySettingsView } from '../api/delivery'
import { DeliverySectionView, type DeliverySectionViewProps } from './DeliverySection'
import { DELIVERY_IDLE, deliveryKind, onLine, testTone, type DeliveryPhase } from './deliveryModel'
import { removeWebhook, saveWebhook, testWebhook, type DeliveryApi, type DeliveryHooks } from './deliveryFlow'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

// Made-up values, never a real address or key.
const ADDRESS = 'https://hook.example.test/fake-path-0000000000000000'
const KEY = 'fake-not-a-key-000000000000'

const OFF: DeliverySettingsView = { configured: false, editable: true }
const ON: DeliverySettingsView = { configured: true, host: 'hook.example.test', editable: true }

const none = () => undefined
const html = (view: DeliverySettingsView, over: Partial<DeliverySectionViewProps> = {}) =>
  renderToStaticMarkup(
    <DeliverySectionView
      view={view}
      phase={DELIVERY_IDLE}
      replacing={false}
      address=""
      onAddress={none}
      secret=""
      onSecret={none}
      onSave={none}
      onTest={none}
      onReplace={none}
      onCancelReplace={none}
      onRemove={none}
      {...over}
    />
  )
const inputs = (out: string) => out.match(/<input[^>]*>/g) ?? []

describe('the two fields', () => {
  it('are password inputs that no autofill or password manager is asked to keep, with no name and no value', () => {
    const found = inputs(html(OFF))
    expect(found).toHaveLength(2)
    for (const input of found) {
      expect(input).toContain('type="password"')
      expect(input).toMatch(/autoComplete="off"/i)
      expect(input).toContain('spellCheck="false"')
      expect(input).toMatch(/autoCapitalize="off"/i)
      expect(input).toContain('data-1p-ignore')
      expect(input).toContain('data-lpignore="true"')
      expect(input).toContain('data-form-type="other"')
      expect(input).not.toMatch(/\sname=/)
      expect(input).not.toMatch(/value="[^"]+"/)
    }
    expect(html(OFF)).toMatch(/<form[^>]*autoComplete="off"/i)
    expect(html(OFF)).not.toContain('class="cnt')
  })

  it('are labeled as the studio words them', () => {
    const out = html(OFF)
    expect(out).toContain('Webhook address')
    expect(out).toContain('Key (sent in the x-make-apikey header)')
  })

  it('carry one hint, under the key field and not the address field, in the app\u2019s hint style', () => {
    const out = html(OFF)
    expect(out.split('Use a long random key.')).toHaveLength(2)
    expect(out).toMatch(/Key \(sent in the x-make-apikey header\).*?<p class="hint"[^>]*>Use a long random key\.<\/p>/s)
    expect(out.indexOf('Use a long random key.')).toBeGreaterThan(out.indexOf('Key (sent in'))
    expect(html(ON, { replacing: true })).toContain('Use a long random key.')
    expect(html(ON)).not.toContain('Use a long random key.')
  })

  it('show the typed text only as the value the field was given, and the dialog never prints it', () => {
    expect(html(OFF, { address: ADDRESS, secret: KEY })).toContain('value="' + KEY + '"')
    for (const out of [html(ON), html(OFF), html({ ...ON, host: 'hook.example.test' })]) {
      expect(out).not.toContain(KEY)
      expect(out).not.toContain('fake-path')
    }
  })
})

describe('each state, from what the studio reports', () => {
  it('off: the two fields and Save, nothing to test or remove', () => {
    const out = html(OFF)
    expect(out).toContain('>Save<')
    for (const absent of ['Send a test', 'Replace', 'Remove', 'On: delivers']) expect(out).not.toContain(absent)
  })

  it('on: the host, Send a test with its line, Replace and Remove, and no field', () => {
    const out = html(ON)
    expect(out).toContain('On: delivers to hook.example.test')
    for (const word of ['Send a test', 'Replace', 'Remove']) expect(out).toContain('>' + word + '<')
    expect(out).toContain(
      'Sends one export.finished message for a test campaign, with no creatives. Your scenario&#x27;s summary route runs once.'
    )
    expect(out).not.toContain('<input')
    expect(out).not.toContain('>Save<')
  })

  it('replacing: two empty fields, Save and Cancel, no test and no Remove', () => {
    const out = html(ON, { replacing: true })
    expect(inputs(out)).toHaveLength(2)
    expect(out).toContain('>Save<')
    expect(out).toContain('>Cancel<')
    for (const absent of ['Send a test', '>Remove<', '>Replace<']) expect(out).not.toContain(absent)
  })

  it('locked: the studio\u2019s reason as it is, no field and no button', () => {
    const reason = 'This studio was started without a settings file, so its keys cannot be changed here.'
    const out = html({ ...OFF, editable: false, lockedReason: reason })
    expect(out).toContain(reason)
    for (const absent of ['<input', '<button', 'Webhook address']) expect(out).not.toContain(absent)
  })

  it('names the kind from the view', () => {
    expect([OFF, ON, { ...OFF, editable: false }].map(deliveryKind)).toEqual(['off', 'on', 'locked'])
    expect(onLine(ON)).toBe('On: delivers to hook.example.test')
  })
})

describe('the line under the buttons', () => {
  const live = (phase: DeliveryPhase, view = ON) =>
    /<p class="key-live[^"]*"[^>]*>(.*?)<\/p>/.exec(html(view, { phase }))
  const text = (phase: DeliveryPhase) => (live(phase)?.[1] ?? '').replace(/<[^>]+>/g, '')

  it('is a polite status that can take the focus by script', () => {
    expect(html(ON)).toMatch(/<p class="key-live"[^>]*role="status"[^>]*aria-live="polite"[^>]*tabindex="-1"/i)
  })

  it('says what is happening, then what the studio answered, in the answer\u2019s tone', () => {
    expect(text({ kind: 'testing' })).toBe('Sending the test\u2026')
    const answers = [
      ['delivered', 'The webhook answered with a receipt: the address and the key work.', 'key-live-ok'],
      ['notConfirmed', 'Not confirmed: no answer within 30 seconds.', 'key-live-warn'],
      [
        'refused',
        'The webhook refused the key (HTTP 401). Replace the key, then send the test again.',
        'key-live-block'
      ],
      ['failed', 'Not delivered: the webhook answered HTTP 404.', 'key-live-block']
    ] as const
    for (const [outcome, sentence, tone] of answers) {
      const phase: DeliveryPhase = { kind: 'tested', result: { outcome, sentence } }
      expect(text(phase)).toBe(sentence)
      expect(live(phase)?.[0]).toContain(tone)
      // the line before the click goes once there is an answer
      expect(html(ON, { phase })).not.toContain('Sends one export.finished')
    }
    expect(testTone('delivered')).toBe('ok')
  })

  it('keeps the buttons from being pressed while a request runs, and Save until both fields hold something', () => {
    expect(html(ON, { phase: { kind: 'testing' } })).toMatch(/<button[^>]*disabled[^>]*>.*?Replace/s)
    expect(html(OFF)).toMatch(/<button[^>]*type="submit"[^>]*disabled/)
    expect(html(OFF, { address: 'x' })).toMatch(/<button[^>]*type="submit"[^>]*disabled/)
    expect(html(OFF, { secret: 'x' })).toMatch(/<button[^>]*type="submit"[^>]*disabled/)
    expect(html(OFF, { address: 'x', secret: 'y' })).not.toMatch(/<button[^>]*type="submit"[^>]*disabled/)
  })

  it('puts a refusal in a notice: the studio\u2019s sentence alone, or what was not done when it was not reached', () => {
    const refused: DeliveryPhase = {
      kind: 'failed',
      action: 'save',
      message: "The address must be written plainly, as the webhook's own page shows it.",
      reached: true
    }
    const out = html(OFF, { phase: refused })
    expect(out).toContain('The address must be written plainly, as the webhook&#x27;s own page shows it.')
    expect(out).not.toContain('The webhook was not saved.')
    const gone = html(OFF, { phase: { kind: 'failed', action: 'save', message: 'x', reached: false } })
    expect(gone).toContain('The webhook was not saved. Proofset could not be reached.')
    expect(html(ON, { phase: { kind: 'failed', action: 'remove', message: 'x', reached: false } })).toContain(
      'The webhook was not removed. Proofset could not be reached.'
    )
    expect(html(ON, { phase: { kind: 'failed', action: 'test', message: 'x', reached: false } })).toContain(
      'The test was not sent. Proofset could not be reached.'
    )
  })
})

/** A fake studio that records what it was asked and answers with the given view. */
function fakeApi(over: Partial<DeliveryApi> = {}) {
  const calls: string[] = []
  const api: DeliveryApi = {
    getSettings: async () => ON,
    save: async (address, key) => {
      calls.push('save:' + (address === ADDRESS && key === KEY ? 'both' : 'wrong'))
      return ON
    },
    remove: async () => {
      calls.push('remove')
      return OFF
    },
    test: async () => {
      calls.push('test')
      return { outcome: 'delivered', sentence: 's' }
    },
    ...over
  }
  return { api, calls }
}
const refusal = (status: number, code: 'bad_request' | 'delivery_off' | 'internal') =>
  new ApiError({ status, code, message: 'The studio says no.' })

describe('the requests of a save, a test and a removal', () => {
  it('sends both values together, drops the typed text as soon as the save has an answer, then shows the view', async () => {
    const order: string[] = []
    const { api, calls } = fakeApi()
    const hooks: DeliveryHooks = {
      phase: (p) => order.push('phase:' + p.kind),
      view: () => order.push('view'),
      changed: () => order.push('changed'),
      dropText: () => order.push('dropText'),
      answered: (ok) => order.push('answered:' + ok)
    }
    await saveWebhook(api, ADDRESS, KEY, hooks)
    expect(calls).toEqual(['save:both'])
    expect(order).toEqual(['phase:saving', 'dropText', 'answered:true', 'view', 'changed', 'phase:saved'])
  })

  it('drops the typed text on a refusal too, and says the studio\u2019s sentence; a 409 reads the settings again', async () => {
    const order: string[] = []
    let refreshed = 0
    const hooks: DeliveryHooks = {
      phase: (p) => order.push(p.kind === 'failed' ? 'failed:' + p.message + ':' + p.reached : p.kind),
      view: none,
      dropText: () => order.push('dropText'),
      refresh: () => (refreshed += 1)
    }
    await saveWebhook(
      fakeApi({ save: async () => Promise.reject(refusal(400, 'bad_request')) }).api,
      ADDRESS,
      KEY,
      hooks
    )
    expect(order).toEqual(['saving', 'dropText', 'failed:The studio says no.:true'])
    expect(refreshed).toBe(0)
    await saveWebhook(fakeApi({ save: async () => Promise.reject(refusal(409, 'internal')) }).api, ADDRESS, KEY, hooks)
    expect(refreshed).toBe(1)
  })

  it('tests the saved webhook with nothing typed, and shows the answer', async () => {
    const phases: DeliveryPhase[] = []
    const { api, calls } = fakeApi()
    await testWebhook(api, { phase: (p) => phases.push(p), view: none })
    expect(calls).toEqual(['test'])
    expect(phases.map((p) => p.kind)).toEqual(['testing', 'tested'])
  })

  it('says delivery_off from a test as the studio\u2019s sentence and reads the settings again; an aborted test says nothing', async () => {
    const phases: DeliveryPhase[] = []
    let refreshed = 0
    const hooks: DeliveryHooks = { phase: (p) => phases.push(p), view: none, refresh: () => (refreshed += 1) }
    await testWebhook(fakeApi({ test: async () => Promise.reject(refusal(409, 'delivery_off')) }).api, hooks)
    expect(phases.at(-1)).toMatchObject({
      kind: 'failed',
      action: 'test',
      message: 'The studio says no.',
      reached: true
    })
    expect(refreshed).toBe(1)
    const stop = new AbortController()
    stop.abort()
    const aborted = Object.assign(new Error('aborted'), { name: 'AbortError' })
    const after: DeliveryPhase[] = []
    await testWebhook(fakeApi({ test: async () => Promise.reject(aborted) }).api, {
      signal: stop.signal,
      phase: (p) => after.push(p),
      view: none
    })
    expect(after.map((p) => p.kind)).toEqual(['testing'])
  })

  it('removes the webhook and shows the empty view; a failed removal keeps the view', async () => {
    const seen: string[] = []
    const { api, calls } = fakeApi()
    await removeWebhook(api, { phase: (p) => seen.push(p.kind), view: (v) => seen.push('view:' + v.configured) })
    expect(calls).toEqual(['remove'])
    expect(seen).toEqual(['removing', 'view:false', 'removed'])
    const failed: string[] = []
    await removeWebhook(fakeApi({ remove: async () => Promise.reject(refusal(409, 'internal')) }).api, {
      phase: (p) => failed.push(p.kind),
      view: (v) => failed.push('view:' + v.configured)
    })
    expect(failed).toEqual(['removing', 'failed'])
  })
})

describe('where the typed address and key may go', () => {
  const here = new URL('.', import.meta.url)
  const mine = ['DeliverySection.tsx', 'deliveryFlow.ts', 'deliveryModel.ts']

  it('are written by no file of the delivery section to storage, the console, an address or a cookie', () => {
    const sources = [...mine.map((n) => new URL(n, here)), new URL('../api/delivery.ts', import.meta.url)]
    // positive control: the scan sees the files that hold the fields and the requests
    expect(readFileSync(sources[0]!, 'utf8')).toContain('type: ')
    expect(readFileSync(sources[1]!, 'utf8')).toContain('saveWebhook')
    expect(readdirSync(here)).toEqual(expect.arrayContaining(mine))
    for (const url of sources) {
      const code = readFileSync(url, 'utf8')
      expect(code, url.pathname).not.toMatch(
        /localStorage|sessionStorage|indexedDB|document\.cookie|console\.|location\.|history\.|navigator\.|postMessage|BroadcastChannel/
      )
    }
  })

  it('are never written to storage or the console while a save, a test and a removal run', async () => {
    const spies = [
      vi.spyOn(console, 'log'),
      vi.spyOn(console, 'info'),
      vi.spyOn(console, 'warn'),
      vi.spyOn(console, 'error'),
      vi.spyOn(console, 'debug')
    ]
    const store = { setItem: vi.fn(), getItem: vi.fn(), removeItem: vi.fn() }
    vi.stubGlobal('localStorage', store)
    vi.stubGlobal('sessionStorage', store)
    const { api } = fakeApi()
    const hooks: DeliveryHooks = { phase: none, view: none }
    await saveWebhook(api, ADDRESS, KEY, hooks)
    await testWebhook(api, hooks)
    await removeWebhook(api, hooks)
    await saveWebhook(
      fakeApi({ save: async () => Promise.reject(refusal(400, 'bad_request')) }).api,
      ADDRESS,
      KEY,
      hooks
    )
    expect(store.setItem).not.toHaveBeenCalled()
    expect(store.getItem).not.toHaveBeenCalled()
    expect(spies.map((s) => s.mock.calls.length)).toEqual([0, 0, 0, 0, 0])
  })
})
