/*
 * What happens when a person presses Save, Send a test or Remove on the delivery webhook: the requests, in order, and what each answer
 * changes. The studio's API is passed in, so a test runs every path against a fake one.
 *
 * The typed address and key enter here as the arguments of saveWebhook and go to the studio in one request, as the JSON body of the
 * PUT. They are not kept, logged, stored or put in any phase: the caller drops its own copies through dropText as soon as the save has
 * an answer (a saved webhook, a refusal or a failure alike).
 */
import {
  getDeliverySettings,
  removeDelivery,
  saveDelivery,
  testDelivery,
  type DeliverySettingsView,
  type WebhookTestView
} from '../api/delivery'
import { isAbortError, isApiError } from '../api/http'
import { errorText } from '../shared/errors'
import type { DeliveryPhase } from './deliveryModel'

export interface DeliveryApi {
  getSettings: (o?: { signal?: AbortSignal }) => Promise<DeliverySettingsView>
  save: (address: string, key: string, o?: { signal?: AbortSignal }) => Promise<DeliverySettingsView>
  remove: (o?: { signal?: AbortSignal }) => Promise<DeliverySettingsView>
  test: (o?: { signal?: AbortSignal }) => Promise<WebhookTestView>
}

/** The studio's own routes. */
export const studioDeliveryApi: DeliveryApi = {
  getSettings: getDeliverySettings,
  save: saveDelivery,
  remove: removeDelivery,
  test: testDelivery
}

export interface DeliveryHooks {
  /** Aborted when the dialog closes. It stops a test that is waiting for the webhook; a save or a removal that was sent is never taken back, so it does not carry the signal. */
  signal?: AbortSignal
  /** Where the part is now. */
  phase: (phase: DeliveryPhase) => void
  /** The studio's newer answer about the webhook, to show in place of the older one. */
  view: (view: DeliverySettingsView) => void
  /** The webhook was saved or removed: screens that show where exports are delivered read it again. */
  changed?: () => void
  /** The caller drops the typed address and key. Called once, when the save has an answer, before anything else is asked. */
  dropText?: () => void
  /** The save, the removal or the test has its answer (true: it was done). Called once per request, so the caller can put the focus on a control that still exists. */
  answered?: (ok: boolean) => void
  /** The studio's settings are read again (a refusal that says the page's picture of the webhook is out of date). */
  refresh?: () => void
}

const withSignal = (hooks: DeliveryHooks) => (hooks.signal ? { signal: hooks.signal } : {})
const overtaken = (hooks: DeliveryHooks, e: unknown): boolean => isAbortError(e) || hooks.signal?.aborted === true

function failed(action: 'save' | 'remove' | 'test', e: unknown): DeliveryPhase {
  return { kind: 'failed', action, message: errorText(e), reached: isApiError(e) && e.status > 0 }
}

/** Sends the address and the key together; the studio keeps both or neither. */
export async function saveWebhook(api: DeliveryApi, address: string, key: string, hooks: DeliveryHooks): Promise<void> {
  hooks.phase({ kind: 'saving' })
  let saved: DeliverySettingsView
  try {
    saved = await api.save(address, key)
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
}

/** Posts the test message to the saved webhook and shows the studio's answer. */
export async function testWebhook(api: DeliveryApi, hooks: DeliveryHooks): Promise<void> {
  hooks.phase({ kind: 'testing' })
  try {
    hooks.phase({ kind: 'tested', result: await api.test(withSignal(hooks)) })
    hooks.answered?.(true)
  } catch (e) {
    if (overtaken(hooks, e)) return
    hooks.phase(failed('test', e))
    hooks.answered?.(false)
    // 409 delivery_off: the webhook was removed since the page read it.
    if (isApiError(e) && e.status === 409) hooks.refresh?.()
  }
}

/** Removes the saved webhook. */
export async function removeWebhook(api: DeliveryApi, hooks: DeliveryHooks): Promise<void> {
  hooks.phase({ kind: 'removing' })
  try {
    const view = await api.remove()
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
