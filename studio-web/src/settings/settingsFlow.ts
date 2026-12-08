/*
 * What happens when a person presses Save and check, Check or Remove: the requests, in order, and what each answer changes.
 * The studio's API is passed in, so a test runs every path against a fake one.
 *
 * The typed key enters here as the argument of saveAndCheck and goes to the studio in one request, as the JSON body of the PUT.
 * It is not kept, logged, stored or put in any phase: the caller drops its own copy through dropText as soon as the save has an
 * answer (a saved key, a refusal or a failure alike), before the check starts.
 */
import {
  checkKey,
  isCheckNotSetUp,
  isCheckStale,
  removeKey,
  saveKey,
  type KeyCheckView,
  type ProviderKeyView
} from '../api/keys'
import { isAbortError, isApiError } from '../api/http'
import { errorText } from '../shared/errors'
import type { Phase } from './settingsModel'

export interface KeyApi {
  saveKey: (provider: string, key: string, o?: { signal?: AbortSignal }) => Promise<ProviderKeyView>
  removeKey: (provider: string, o?: { signal?: AbortSignal }) => Promise<ProviderKeyView>
  checkKey: (provider: string, o?: { signal?: AbortSignal }) => Promise<KeyCheckView>
}

/** The studio's own routes. */
export const studioKeyApi: KeyApi = { saveKey, removeKey, checkKey }

export interface FlowHooks {
  /** Aborted when the dialog closes. It stops a check that is waiting for the provider; a save or a removal that was sent is never taken back, so it does not carry the signal. */
  signal?: AbortSignal
  /** Where the section is now. */
  phase: (phase: Phase) => void
  /** The studio's newer answer about the provider, to show in place of the older one. */
  view: (view: ProviderKeyView) => void
  /** Providers are read again everywhere on the page (called after a key was saved or removed). */
  changed?: () => void
  /** The caller drops the typed text. Called once, when the save has an answer, before anything else is asked. */
  dropText?: () => void
  /**
   * The save or the removal has its answer (true: it was done). Called once per request, never when a check ends, so the caller can put
   * the focus on a control that still exists (after a saved key: the section's status line, which reads the check as it goes on).
   */
  answered?: (ok: boolean) => void
  /** The studio's list is read again (a refusal that says the page's picture of the keys is out of date). */
  refresh?: () => void
}

const withSignal = (hooks: FlowHooks) => (hooks.signal ? { signal: hooks.signal } : {})
const overtaken = (hooks: FlowHooks, e: unknown): boolean => isAbortError(e) || hooks.signal?.aborted === true

function failed(action: 'save' | 'remove' | 'check', e: unknown): Phase {
  // A 400 on a save is about the key itself: it goes under the field. Every other refusal goes in a notice.
  const reached = isApiError(e) && e.status > 0
  return {
    kind: 'failed',
    action,
    message: errorText(e),
    field: action === 'save' && isApiError(e) && e.status === 400,
    reached
  }
}

/**
 * Asks the provider whether it accepts the key and shows the studio's answer. A studio that cannot check keys says so: right after a save
 * the page words it as "Saved, not checked", and on a Check of its own it shows the studio's sentence as it is.
 */
export async function checkSavedKey(api: KeyApi, provider: string, hooks: FlowHooks, justSaved = false): Promise<void> {
  hooks.phase({ kind: 'checking' })
  try {
    hooks.phase({ kind: 'checked', result: await api.checkKey(provider, withSignal(hooks)) })
  } catch (e) {
    if (overtaken(hooks, e)) return
    hooks.phase(justSaved && isCheckNotSetUp(e) ? { kind: 'notChecked' } : failed('check', e))
    if (isCheckStale(e)) hooks.refresh?.()
  }
}

/** Sends the key, and when the studio keeps it, asks the provider whether it accepts it. */
export async function saveAndCheck(api: KeyApi, provider: string, key: string, hooks: FlowHooks): Promise<void> {
  hooks.phase({ kind: 'saving' })
  let saved: ProviderKeyView
  try {
    saved = await api.saveKey(provider, key)
  } catch (e) {
    hooks.dropText?.()
    hooks.answered?.(false)
    hooks.phase(failed('save', e))
    if (isApiError(e) && e.status === 409) hooks.refresh?.()
    return
  }
  hooks.dropText?.()
  hooks.answered?.(true)
  hooks.view(saved)
  hooks.changed?.()
  hooks.phase({ kind: 'saved' })
  return checkSavedKey(api, provider, hooks, true)
}

/** Removes the saved key. */
export async function removeSavedKey(api: KeyApi, provider: string, hooks: FlowHooks): Promise<void> {
  hooks.phase({ kind: 'removing' })
  try {
    const view = await api.removeKey(provider)
    hooks.view(view)
    hooks.changed?.()
    hooks.phase({ kind: 'removed' })
    hooks.answered?.(true)
  } catch (e) {
    hooks.phase(failed('remove', e))
    hooks.answered?.(false)
    if (isApiError(e) && e.status === 409) hooks.refresh?.()
  }
}
