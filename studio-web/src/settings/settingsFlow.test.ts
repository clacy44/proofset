import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/http'
import type { KeyCheckView, ProviderKeyView } from '../api/keys'
import { checkSavedKey, removeSavedKey, saveAndCheck, type FlowHooks, type KeyApi } from './settingsFlow'
import type { Phase } from './settingsModel'
import { ACCEPTED, GEMINI, REFUSED, saved, UNREACHED } from './testing'

const FAKE = 'fake-not-a-key-000000000000'

const refusal = (status: number, code: string, message: string) =>
  new ApiError({ status, code: code as 'conflict', message })

/** A fake studio that records every call, in order, together with what the page did about it. */
function rig(over: Partial<KeyApi> = {}, signal?: AbortSignal) {
  const log: string[] = []
  const phases: Phase[] = []
  const views: ProviderKeyView[] = []
  const sent: unknown[][] = []
  const now = saved(GEMINI, 5)
  const base: KeyApi = {
    saveKey: async () => now,
    removeKey: async () => GEMINI,
    checkKey: async () => ACCEPTED(now)
  }
  const answer = { ...base, ...over }
  // every call is noted before it is answered, whatever the answer is
  const api: KeyApi = {
    saveKey: async (...args) => {
      sent.push(args)
      log.push('PUT')
      return answer.saveKey(...args)
    },
    removeKey: async (...args) => {
      sent.push(args)
      log.push('DELETE')
      return answer.removeKey(...args)
    },
    checkKey: async (...args) => {
      sent.push(args)
      log.push('CHECK')
      return answer.checkKey(...args)
    }
  }
  const hooks: FlowHooks = {
    ...(signal ? { signal } : {}),
    phase: (p) => {
      phases.push(p)
      log.push('phase:' + p.kind)
    },
    view: (v) => {
      views.push(v)
      log.push('view')
    },
    changed: () => log.push('changed'),
    dropText: () => log.push('dropText'),
    answered: (ok) => log.push('answered:' + ok),
    refresh: () => log.push('refresh')
  }
  return { api, hooks, log, phases, views, sent, now }
}

describe('Save and check', () => {
  it("sends the key once, drops the typed text as the save is answered, then asks for the check and shows the studio's sentence", async () => {
    const r = rig()
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.log).toEqual([
      'phase:saving',
      'PUT',
      'dropText',
      'answered:true',
      'view',
      'changed',
      'phase:saved',
      'phase:checking',
      'CHECK',
      'phase:checked'
    ])
    expect(r.sent[0]?.[0]).toBe('gemini')
    expect(r.sent[0]?.[1]).toBe(FAKE)
    expect(r.phases.at(-1)).toEqual({ kind: 'checked', result: ACCEPTED(r.now) })
  })

  it('keeps the key out of every phase, view and request that is not the save itself', async () => {
    const r = rig()
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(JSON.stringify([r.phases, r.views, r.sent.slice(1)])).not.toContain(FAKE)
  })

  it('reads the providers again once, after the save has been kept', async () => {
    const r = rig()
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.log.filter((l) => l === 'changed')).toHaveLength(1)
    expect(r.log.indexOf('changed')).toBeGreaterThan(r.log.indexOf('PUT'))
  })

  it('shows a refusal by the provider as the studio worded it, and still counts the key as saved', async () => {
    const r = rig({ checkKey: async () => REFUSED(saved(GEMINI, 5)) as KeyCheckView })
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.phases.at(-1)).toEqual({ kind: 'checked', result: REFUSED(saved(GEMINI, 5)) })
    expect(r.log).toContain('changed')
  })

  it('puts a refusal of the key itself under the field, drops the text, and neither saves nor checks', async () => {
    const message =
      'A key has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again.'
    const r = rig({ saveKey: async () => Promise.reject(refusal(400, 'bad_request', message)) })
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.phases.at(-1)).toEqual({ kind: 'failed', action: 'save', message, field: true, reached: true })
    expect(r.log).toEqual(['phase:saving', 'PUT', 'dropText', 'answered:false', 'phase:failed'])
  })

  it('shows any other refusal in a notice, drops the text, and reads the list again after a 409', async () => {
    const message = "Gemini's key comes from the environment variable GEMINI_API_KEY."
    const r = rig({ saveKey: async () => Promise.reject(refusal(409, 'conflict', message)) })
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.phases.at(-1)).toEqual({ kind: 'failed', action: 'save', message, field: false, reached: true })
    expect(r.log).toEqual(['phase:saving', 'PUT', 'dropText', 'answered:false', 'phase:failed', 'refresh'])
  })

  it('drops the text and says the studio could not be reached when the request does not arrive', async () => {
    const r = rig({
      saveKey: async () =>
        Promise.reject(
          new ApiError({
            status: 0,
            code: 'network',
            message: 'The studio server could not be reached. Check that it is running, then try again.'
          })
        )
    })
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.log).toEqual(['phase:saving', 'PUT', 'dropText', 'answered:false', 'phase:failed'])
    expect(r.phases.at(-1)).toMatchObject({ kind: 'failed', action: 'save', field: false, reached: false })
  })

  it('says "Saved, not checked" when the studio cannot check keys', async () => {
    const r = rig({
      checkKey: async () =>
        Promise.reject(refusal(409, 'provider_unavailable', 'This studio was not set up to check keys.'))
    })
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.phases.at(-1)).toEqual({ kind: 'notChecked' })
    expect(r.log).toContain('changed')
  })

  it('shows the failure of a check as it came, after the key was kept', async () => {
    const r = rig({
      checkKey: async () => Promise.reject(refusal(500, 'internal', 'Something went wrong on the server.'))
    })
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.phases.at(-1)).toEqual({
      kind: 'failed',
      action: 'check',
      message: 'Something went wrong on the server.',
      field: false,
      reached: true
    })
    expect(r.log).toContain('changed')
  })

  it('stops a check that is waiting when the dialog closes, and shows nothing for it', async () => {
    const ctl = new AbortController()
    const r = rig(
      {
        checkKey: async () => {
          ctl.abort()
          throw new DOMException('aborted', 'AbortError')
        }
      },
      ctl.signal
    )
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.phases.at(-1)).toEqual({ kind: 'checking' })
  })

  it("does not hand the dialog's signal to the save, which cannot be taken back once sent", async () => {
    const ctl = new AbortController()
    const r = rig({}, ctl.signal)
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(r.sent[0]).toEqual(['gemini', FAKE])
    expect((r.sent[1]?.[1] as { signal?: AbortSignal }).signal).toBe(ctl.signal)
  })
})

describe('the focus hook', () => {
  const answers = (log: string[]) => log.filter((l) => l.startsWith('answered:'))

  it('is called once with true, before the check starts, and not again when the check ends (accepted, refused, unanswered or failed)', async () => {
    const checks = [
      async () => ACCEPTED(saved(GEMINI, 5)),
      async () => REFUSED(saved(GEMINI, 5)),
      async () => UNREACHED(saved(GEMINI, 5)),
      async () => Promise.reject(refusal(409, 'no_key', 'There is no Gemini key to check. Save one first.'))
    ]
    for (const checkKey of checks) {
      const r = rig({ checkKey })
      await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
      expect(answers(r.log)).toEqual(['answered:true'])
      expect(r.log.indexOf('answered:true')).toBeLessThan(r.log.indexOf('phase:checking'))
      expect(r.log.at(-1)).not.toMatch(/^answered/)
    }
  })

  it('is called once with false after a failed save, and a Check of its own never calls it', async () => {
    const r = rig({ saveKey: async () => Promise.reject(refusal(500, 'settings_not_saved', 'x')) })
    await saveAndCheck(r.api, 'gemini', FAKE, r.hooks)
    expect(answers(r.log)).toEqual(['answered:false'])
    const c = rig()
    await checkSavedKey(c.api, 'gemini', c.hooks)
    expect(answers(c.log)).toEqual([])
  })

  it('reads the list again when a check says there is no key or the key cannot be sent', async () => {
    for (const code of ['no_key', 'key_unusable']) {
      const r = rig({ checkKey: async () => Promise.reject(refusal(409, code, 'm')) })
      await checkSavedKey(r.api, 'gemini', r.hooks)
      expect(r.log).toEqual(['phase:checking', 'CHECK', 'phase:failed', 'refresh'])
    }
  })
})

describe('Check', () => {
  it("asks and shows the studio's sentence, with no save and no change of the providers", async () => {
    const r = rig()
    await checkSavedKey(r.api, 'gemini', r.hooks)
    expect(r.log).toEqual(['phase:checking', 'CHECK', 'phase:checked'])
  })

  it('shows the studio\'s own sentence when it cannot check keys, not "Saved, not checked"', async () => {
    const r = rig({
      checkKey: async () =>
        Promise.reject(refusal(409, 'provider_unavailable', 'This studio was not set up to check keys.'))
    })
    await checkSavedKey(r.api, 'gemini', r.hooks)
    expect(r.phases.at(-1)).toEqual({
      kind: 'failed',
      action: 'check',
      message: 'This studio was not set up to check keys.',
      field: false,
      reached: true
    })
  })
})

describe('Remove', () => {
  it('removes, shows the studio\'s newer answer, reads the providers again and says "Removed."', async () => {
    const r = rig()
    await removeSavedKey(r.api, 'gemini', r.hooks)
    expect(r.log).toEqual(['phase:removing', 'DELETE', 'view', 'changed', 'phase:removed', 'answered:true'])
    expect(r.views).toEqual([GEMINI])
  })

  it("says what was not done and the studio's sentence, and changes nothing else", async () => {
    const message = "The key could not be removed: Proofset's settings file could not be written. Nothing was changed."
    const r = rig({ removeKey: async () => Promise.reject(refusal(500, 'internal', message)) })
    await removeSavedKey(r.api, 'gemini', r.hooks)
    expect(r.phases.at(-1)).toEqual({ kind: 'failed', action: 'remove', message, field: false, reached: true })
    expect(r.log).toEqual(['phase:removing', 'DELETE', 'phase:failed', 'answered:false'])
  })
})
