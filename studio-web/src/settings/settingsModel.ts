/*
 * The words and the states of the Settings dialog, as pure functions. Every sentence a person reads in the dialog that the studio did
 * not write is here, so each can be tested and none is scattered over the components.
 *
 * Nothing in this file takes or returns the key a person types: the typed text lives in one place, the field's own state, and goes to
 * the studio in one request (settingsFlow.ts).
 */
import type { KeyCheckOutcome, KeyCheckView, KeyProvider, KeySettingsView, ProviderKeyView } from '../api/keys'
import type { StorageInfo } from '../api/types'
import type { BadgeStatus } from '../ui'
import { bucketPath } from '../shared/storage'

export const SETTINGS_WORDS = {
  open: 'Settings',
  title: 'Settings',
  keysHeading: 'Provider keys',
  intro:
    "Proofset sends each key only to its own provider: Gemini and OpenAI when it makes designs, pictures and translations, Photoroom when you ask it to cut a product out. A key you save is kept in Proofset's settings file on this computer and is never shown again, not even in part.",
  fieldHelp: 'Paste the key. It goes to Proofset on this computer once and is not shown again.',
  save: 'Save and check',
  check: 'Check',
  replace: 'Replace',
  cancel: 'Cancel',
  remove: 'Remove',
  close: 'Close',
  saving: 'Saving\u2026',
  saved: 'Saved.',
  removed: 'Removed.',
  notSaved: 'The key was not saved.',
  notRemoved: 'The key was not removed.',
  unreached: 'Proofset could not be reached.',
  reading: 'Reading the settings\u2026',
  tryAgain: 'Try again',
  notCheckedNoProbe: 'Saved, not checked: this studio cannot check keys.',
  unusable:
    'The saved key has a character a key cannot have (a space, a curly quote or an invisible character, often from copying it). Replace it.',
  storageHeading: 'Where your work is saved',
  storageEnd: 'Where your work is saved is set when Proofset starts and cannot be changed here.'
} as const

/** What the dialog shows and offers for one provider, decided from what the studio reports about its key. */
export type SectionKind =
  /** The key comes from the environment variable: shown, checked, never changed here. */
  | 'environment'
  /** The studio cannot change keys here (no settings file, or the file is in an unsafe place): its reason is shown. */
  | 'locked'
  /** A key is saved but cannot be sent anywhere: replace it or remove it. */
  | 'unusable'
  /** A usable key is saved. */
  | 'saved'
  /** No key. */
  | 'empty'

export function sectionKind(view: ProviderKeyView): SectionKind {
  if (view.source === 'environment') return 'environment'
  if (!view.editable) return 'locked'
  if (view.configured && !view.usable) return 'unusable'
  return view.configured ? 'saved' : 'empty'
}

const STATUS_WORDS: Record<SectionKind, string> = {
  environment: 'Set outside Proofset',
  locked: 'Cannot be changed here',
  unusable: 'Key cannot be used',
  saved: 'Key saved',
  empty: 'Not set up'
}

/** The status word of a provider: where its key stands, never whether it works. */
export const statusWord = (view: ProviderKeyView): string => STATUS_WORDS[sectionKind(view)]

const STATUS_BADGES: Record<SectionKind, BadgeStatus> = {
  environment: 'inReview',
  locked: 'archived',
  unusable: 'blocked',
  saved: 'approved',
  empty: 'draft'
}

/** The badge that carries the status word: a color, a shape and the word. */
export const statusBadge = (view: ProviderKeyView): BadgeStatus => STATUS_BADGES[sectionKind(view)]

export const fieldLabel = (view: Pick<ProviderKeyView, 'name'>): string => view.name + ' API key'

const USAGE: Record<KeyProvider, string> = {
  gemini: 'Designs, translations and pictures made with Gemini use this key.',
  openai:
    'Pictures made with OpenAI, designs when OpenAI writes them, and the list of OpenAI models in Settings use this key.',
  photoroom:
    'Cut-outs made with Photoroom use this key; each uses one image of the Photoroom account, and Check uses none.'
}

/** What the key is used for, in one sentence. */
export const usageLine = (provider: KeyProvider): string => USAGE[provider]

export const environmentLine = (view: Pick<ProviderKeyView, 'setting'>): string =>
  'Set by the environment variable ' +
  view.setting +
  '. Proofset reads it before its settings file, so to change this key, change that variable and restart Proofset.'

/** The line under a key that comes from the environment but has a character a key cannot have: it cannot be sent, and only the variable can be corrected. */
export const environmentUnusableLine = (view: Pick<ProviderKeyView, 'setting'>): string =>
  'The environment variable ' +
  view.setting +
  ' holds a character a key cannot have. Correct the variable and restart Proofset.'

/** An environment key the studio reports as not usable: the section says so (the settings file's own unusable key has its own sentence). */
export const environmentUnusable = (view: Pick<ProviderKeyView, 'source' | 'usable'>): boolean =>
  view.source === 'environment' && !view.usable

export const fileAlsoLine = (view: Pick<ProviderKeyView, 'name' | 'provider'>): string =>
  'The settings file also holds ' +
  (view.provider === 'openai' ? 'an ' : 'a ') +
  view.name +
  ' key, which is not used while the variable is set.'

/** The field is drawn: always when there is no key or the saved one cannot be used, and after Replace when a key is saved. */
export const fieldShown = (kind: SectionKind, replacing: boolean): boolean =>
  kind === 'empty' || kind === 'unusable' || (kind === 'saved' && replacing)

/** Check is offered for a key that is set and can be sent: saved, or set by the environment. */
export const checkOffered = (view: ProviderKeyView): boolean => {
  const kind = sectionKind(view)
  return view.configured && view.usable && (kind === 'saved' || kind === 'environment' || kind === 'locked')
}

/** Replace and Remove are offered for a key kept in the settings file that can be changed here. */
export const changeOffered = (kind: SectionKind): boolean => kind === 'saved' || kind === 'unusable'

const STOPS: Record<KeyProvider, string> = {
  gemini: 'Designs, translations and pictures made with Gemini stop until a key is added again.',
  openai:
    'Pictures made with OpenAI, designs when OpenAI writes them, and the list of OpenAI models stop until a key is added again.',
  photoroom: 'Cut-outs with Photoroom stop until a key is added again.'
}

/** What happens to work that has already begun: a Gemini or OpenAI job keeps the key it started with, a Photoroom photograph is sent with the key read at that moment. */
const RUNNING: Record<KeyProvider, string> = {
  gemini: 'Jobs that are running now finish with the key they started with.',
  openai: 'Jobs that are running now finish with the key they started with.',
  photoroom: 'A separation that has not sent its photograph yet stops, and nothing is sent.'
}

/** The confirmation before a key is removed. */
export function removeSheet(view: Pick<ProviderKeyView, 'name' | 'provider'>): {
  title: string
  body: string
  confirm: string
  keep: string
} {
  return {
    title: 'Remove the ' + view.name + ' key?',
    body: STOPS[view.provider] + ' ' + RUNNING[view.provider],
    confirm: 'Remove key',
    keep: 'Keep it'
  }
}

/** Where a section is in what the person asked for. The typed key is not part of it. */
export type Phase =
  | { kind: 'idle' }
  | { kind: 'saving' }
  | { kind: 'saved' }
  | { kind: 'checking' }
  | { kind: 'checked'; result: KeyCheckView }
  | { kind: 'notChecked' }
  | { kind: 'removing' }
  | { kind: 'removed' }
  /** The studio refused or could not do it. `reached` is false when no sentence came from the studio (it could not be reached). A refusal of the key itself (400) belongs under the field; any other goes in a notice. */
  | { kind: 'failed'; action: 'save' | 'remove' | 'check'; message: string; field: boolean; reached: boolean }

export const IDLE: Phase = { kind: 'idle' }

/** A request is running: the buttons wait. */
export const isBusy = (phase: Phase): boolean =>
  phase.kind === 'saving' || phase.kind === 'checking' || phase.kind === 'removing'

/**
 * The answer of a check is shown only for the key it checked: a result of an older version (the key was replaced or removed
 * since) is not shown.
 */
export const shownCheck = (view: Pick<ProviderKeyView, 'version'>, phase: Phase): KeyCheckView | undefined =>
  phase.kind === 'checked' && phase.result.version === view.version ? phase.result : undefined

/** The line read out as it changes: what is happening, or what the studio answered. Undefined when there is nothing to say. */
export function liveLine(view: Pick<ProviderKeyView, 'name' | 'version'>, phase: Phase): string | undefined {
  switch (phase.kind) {
    case 'saving':
      return SETTINGS_WORDS.saving
    case 'saved':
      return SETTINGS_WORDS.saved
    case 'checking':
      return 'Asking ' + view.name + ' whether it accepts the key\u2026'
    case 'checked':
      return shownCheck(view, phase)?.sentence
    case 'notChecked':
      return SETTINGS_WORDS.notCheckedNoProbe
    case 'removed':
      return SETTINGS_WORDS.removed
    default:
      return undefined
  }
}

/** The tone of the check's answer: accepted is quiet, refused is red, anything else is amber. */
export const checkTone = (outcome: KeyCheckOutcome): 'ok' | 'block' | 'warn' =>
  outcome === 'accepted' ? 'ok' : outcome === 'refused' ? 'block' : 'warn'

/** The sentence under the field for a key the studio refused to take (400): the studio's own words. */
export const fieldError = (phase: Phase): string | undefined =>
  phase.kind === 'failed' && phase.field ? phase.message : undefined

/**
 * The notice for a failure that is not about the key's own shape: the studio's sentence alone, once. Only when the studio gave no
 * sentence (it could not be reached) does the page say what was not done, then what it knows.
 */
export function failureNotice(phase: Phase): string | undefined {
  if (phase.kind !== 'failed' || phase.field) return undefined
  if (phase.reached || phase.action === 'check') return phase.message
  return (
    (phase.action === 'save' ? SETTINGS_WORDS.notSaved : SETTINGS_WORDS.notRemoved) + ' ' + SETTINGS_WORDS.unreached
  )
}

/** The Save button can be pressed: something is typed and nothing is running. */
export const canSave = (hasText: boolean, phase: Phase): boolean => hasText && !isBusy(phase)

/** The list with one provider's entry replaced by the studio's newer answer. */
export const withView = (list: KeySettingsView, view: ProviderKeyView): KeySettingsView => ({
  keys: list.keys.map((k) => (k.provider === view.provider ? view : k))
})

/** The storage paragraph: where the work is saved and that keys are kept apart from it; nothing when the studio did not say. */
export function storageWords(info: StorageInfo | undefined): string | undefined {
  if (!info) return undefined
  if (info.mode === 'local') {
    return (
      "Your work is saved on this computer. Keys are kept apart from it, in Proofset's settings file. " +
      SETTINGS_WORDS.storageEnd
    )
  }
  const place = info.location ? bucketPath(info.location) : undefined
  if (!place) return undefined
  return (
    'Your work is saved in Amazon S3: ' +
    place +
    ". Keys are never sent there: they stay in Proofset's settings file on this computer. " +
    SETTINGS_WORDS.storageEnd
  )
}
