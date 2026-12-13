/*
 * The words and the states of the delivery webhook's part of the Settings dialog, as pure functions. Every sentence a person reads there
 * that the studio did not write is here, so each can be tested and none is scattered over the component.
 *
 * Nothing in this file takes or returns the address or the key a person types: the typed text lives in one place, the fields' own
 * state, and goes to the studio in one request (deliveryFlow.ts).
 */
import type { DeliverySettingsView, WebhookTestOutcome, WebhookTestView } from '../api/delivery'

export const DELIVERY_WORDS = {
  heading: 'Delivery webhook',
  intro:
    'After each export, Proofset can post the approved creatives to a webhook, such as a Make scenario. Off until you set one.',
  addressLabel: 'Webhook address',
  keyLabel: 'Key (sent in the x-make-apikey header)',
  keyHint: 'Use a long random key.',
  save: 'Save',
  test: 'Send a test',
  testNote:
    "Sends one export.finished message for a test campaign, with no creatives. Your scenario's summary route runs once.",
  replace: 'Replace',
  cancel: 'Cancel',
  remove: 'Remove',
  removeTitle: 'Remove the delivery webhook?',
  removeBody: 'Exports made after this are not delivered.',
  removeConfirm: 'Remove webhook',
  removeKeep: 'Keep it',
  sending: 'Sending the test\u2026',
  notSaved: 'The webhook was not saved.',
  notRemoved: 'The webhook was not removed.',
  notTested: 'The test was not sent.'
} as const

/** What the part shows and offers, decided from what the studio reports. */
export type DeliveryKind =
  /** The studio cannot change the webhook here: its reason is shown. */
  | 'locked'
  /** A webhook is set: its host, a test, Replace and Remove. */
  | 'on'
  /** No webhook: the two fields and Save. */
  | 'off'

export function deliveryKind(view: DeliverySettingsView): DeliveryKind {
  if (!view.editable) return 'locked'
  return view.configured ? 'on' : 'off'
}

/** The line that says where a set webhook delivers. */
export const onLine = (view: Pick<DeliverySettingsView, 'host'>): string => 'On: delivers to ' + (view.host ?? '')

/** Where the part is in what the person asked for. The typed address and key are not part of it. */
export type DeliveryPhase =
  | { kind: 'idle' }
  | { kind: 'saving' }
  | { kind: 'saved' }
  | { kind: 'testing' }
  | { kind: 'tested'; result: WebhookTestView }
  | { kind: 'removing' }
  | { kind: 'removed' }
  /** The studio refused or could not do it. `reached` is false when no sentence came from the studio (it could not be reached). */
  | { kind: 'failed'; action: 'save' | 'remove' | 'test'; message: string; reached: boolean }

export const DELIVERY_IDLE: DeliveryPhase = { kind: 'idle' }

/** A request is running: the buttons wait. */
export const deliveryBusy = (phase: DeliveryPhase): boolean =>
  phase.kind === 'saving' || phase.kind === 'testing' || phase.kind === 'removing'

/** Save can be pressed: both fields hold something and nothing is running. There is no partial update, so both are needed. */
export const canSaveDelivery = (hasAddress: boolean, hasKey: boolean, phase: DeliveryPhase): boolean =>
  hasAddress && hasKey && !deliveryBusy(phase)

/** The fields are drawn: when no webhook is set, and after Replace when one is. */
export const deliveryFieldsShown = (kind: DeliveryKind, replacing: boolean): boolean =>
  kind === 'off' || (kind === 'on' && replacing)

/** The tone of a test's answer: delivered is quiet, a refused key or a failure is red, a post that may have been filed is amber. */
export const testTone = (outcome: WebhookTestOutcome): 'ok' | 'block' | 'warn' =>
  outcome === 'delivered' ? 'ok' : outcome === 'notConfirmed' ? 'warn' : 'block'

/** The tone of the line under the buttons; undefined for a line that is only information. */
export const deliveryLiveTone = (phase: DeliveryPhase): 'ok' | 'block' | 'warn' | undefined =>
  phase.kind === 'tested' ? testTone(phase.result.outcome) : undefined

/** The line read out as it changes: what is happening, or what the studio answered. Undefined when there is nothing to say. */
export function deliveryLiveLine(phase: DeliveryPhase): string | undefined {
  switch (phase.kind) {
    case 'testing':
      return DELIVERY_WORDS.sending
    case 'tested':
      return phase.result.sentence
    default:
      return undefined
  }
}

/** The test's own line is shown while no test has been asked for since the webhook last changed. */
export const testNoteShown = (phase: DeliveryPhase): boolean => deliveryLiveLine(phase) === undefined

/**
 * The notice for a failure: the studio's sentence alone, once. Only when the studio gave no sentence (it could not be reached) does the
 * page say what was not done, then what it knows.
 */
export function deliveryNotice(phase: DeliveryPhase, unreached: string): string | undefined {
  if (phase.kind !== 'failed') return undefined
  if (phase.reached) return phase.message
  const undone =
    phase.action === 'save'
      ? DELIVERY_WORDS.notSaved
      : phase.action === 'remove'
        ? DELIVERY_WORDS.notRemoved
        : DELIVERY_WORDS.notTested
  return undone + ' ' + unreached
}
