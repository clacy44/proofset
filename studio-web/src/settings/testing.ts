/* Builders for the Settings tests and the style guide (/dev/ui chunk). No screen of the studio imports them. */
import type { KeyCheckView, ProviderKeyView } from '../api/keys'

export const GEMINI: ProviderKeyView = {
  provider: 'gemini',
  name: 'Gemini',
  setting: 'GEMINI_API_KEY',
  configured: false,
  usable: false,
  source: 'none',
  editable: true,
  lockedReason: null,
  fileAlsoHolds: false,
  version: 0
}

export const OPENAI: ProviderKeyView = { ...GEMINI, provider: 'openai', name: 'OpenAI', setting: 'OPENAI_API_KEY' }

export const PHOTOROOM: ProviderKeyView = {
  ...GEMINI,
  provider: 'photoroom',
  name: 'Photoroom',
  setting: 'PHOTOROOM_API_KEY'
}

/** A key kept in the settings file that can be sent. */
export const saved = (v: ProviderKeyView, version = 2): ProviderKeyView => ({
  ...v,
  configured: true,
  usable: true,
  source: 'file',
  version
})

/** A key that comes from the environment variable. */
export const fromEnvironment = (v: ProviderKeyView, fileAlsoHolds = false): ProviderKeyView => ({
  ...v,
  configured: true,
  usable: true,
  source: 'environment',
  editable: false,
  fileAlsoHolds,
  version: 1
})

/** A key from the environment variable that has a character a key cannot have: the studio reports it set, not usable. */
export const fromEnvironmentUnusable = (v: ProviderKeyView): ProviderKeyView => ({
  ...fromEnvironment(v),
  usable: false
})

/** The studio's check answer for a version of a key. */
export const checkResult = (v: ProviderKeyView, outcome: KeyCheckView['outcome'], sentence: string): KeyCheckView => ({
  provider: v.provider,
  version: v.version,
  outcome,
  sentence
})

export const ACCEPTED = (v: ProviderKeyView) =>
  checkResult(
    v,
    'accepted',
    v.name + ' accepted this key. The check asked ' + v.name + ' which models the key can use; nothing was made.'
  )
export const REFUSED = (v: ProviderKeyView) =>
  checkResult(v, 'refused', v.name + ' refused this key (API_KEY_INVALID). It is saved: replace it or remove it.')
export const UNREACHED = (v: ProviderKeyView) =>
  checkResult(
    v,
    'unanswered',
    v.name + ' could not be reached, so the key was not checked. It is saved. Check the internet connection.'
  )
