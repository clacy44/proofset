/*
 * The studio API: the provider keys. This file is the one place that knows the wire shapes of the key routes
 * (GET /api/settings/keys, PUT and DELETE /api/settings/keys/{provider}, POST /api/settings/keys/{provider}/check),
 * so a change in the studio's answers is corrected here and nowhere else.
 *
 * The studio never sends a key back: no field of any answer holds a key or a part of one. The key is typed once and
 * sent once, as the JSON body of the PUT. It is never put in an address, a header, a stored value or an error.
 */
import { type RequestOptions, isApiError, request, seg } from './http'

/** The providers a key can be set for. */
export type KeyProvider = 'gemini' | 'openai' | 'photoroom'

/** The providers in the order the dialog shows them. */
export const KEY_PROVIDERS: readonly KeyProvider[] = ['gemini', 'openai', 'photoroom']

/** Where the studio reads a provider's key from: nowhere, its settings file, or the environment variable of the process. */
export type KeySource = 'none' | 'file' | 'environment'

/** One provider's key as the studio reports it. It says whether a key is set and where it comes from, never what it is. */
export interface ProviderKeyView {
  provider: KeyProvider
  /** The provider as a person says it: "Gemini", "OpenAI", "Photoroom". */
  name: string
  /** The setting that holds the key: "GEMINI_API_KEY". */
  setting: string
  configured: boolean
  /** The key has no character a request header cannot carry; a configured key that is not usable cannot be sent anywhere. */
  usable: boolean
  source: KeySource
  /** False when the studio cannot change this key here: started without a settings file, or the file is where the studio keeps its work. */
  editable: boolean
  /** Why it cannot be changed here, in the studio's own words; null unless the studio cannot change keys (no settings file, or the file is in an unsafe place). */
  lockedReason: string | null
  /** The key comes from the environment and the settings file also holds one, which is not used while the variable is set. */
  fileAlsoHolds: boolean
  /** Raised at every save and removal; a check names the version it checked. */
  version: number
}

export interface KeySettingsView {
  keys: ProviderKeyView[]
}

/** What a check found: the provider accepted the key, refused it, or did not answer in a way that says either. */
export type KeyCheckOutcome = 'accepted' | 'refused' | 'unanswered'

export interface KeyCheckView {
  provider: string
  /** The version of the key that was checked. */
  version: number
  outcome: KeyCheckOutcome
  /** The studio's own sentence for the outcome; shown as it arrives. */
  sentence: string
}

export const getKeySettings = (o?: RequestOptions) =>
  request<KeySettingsView>('GET', '/api/settings/keys', undefined, o)

/** Sends the typed key as the JSON body of one PUT. The address holds the provider and nothing else. */
export const saveKey = (provider: string, key: string, o?: RequestOptions) =>
  request<ProviderKeyView>('PUT', '/api/settings/keys/' + seg(provider), { key }, o)

export const removeKey = (provider: string, o?: RequestOptions) =>
  request<ProviderKeyView>('DELETE', '/api/settings/keys/' + seg(provider), undefined, o)

/** Asks the provider whether it accepts the saved key. It checks the saved key only; nothing is sent in the request. */
export const checkKey = (provider: string, o?: RequestOptions) =>
  request<KeyCheckView>('POST', '/api/settings/keys/' + seg(provider) + '/check', undefined, o)

/**
 * 409 provider_unavailable on a check: the studio was not set up to check keys. The other codes of the key routes
 * (keys_fixed, settings_file_unsafe, settings_file_unreadable, settings_not_saved, key_from_environment, no_key, key_unusable)
 * are known to the client too; the page branches on the status and shows the studio's sentence as it is.
 */
/** 409 no_key or key_unusable on a check: the page's picture of the key is out of date (it was removed, or it cannot be sent). */
export const isCheckStale = (e: unknown): boolean =>
  isApiError(e) && e.status === 409 && (e.code === 'no_key' || e.code === 'key_unusable')

export const isCheckNotSetUp = (e: unknown): boolean =>
  isApiError(e) && e.status === 409 && e.code === 'provider_unavailable'
