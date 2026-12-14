/*
 * The studio API: the model settings (GET and PUT /api/settings/models, POST /api/settings/models/choices). This file is the one place that
 * knows the wire shapes of those routes, so a change in the studio's answers is corrected here and nowhere else.
 *
 * No answer holds a key or a part of one. A setting whose saved text is not a plain model name or a plain choice comes back without a
 * value, with a sentence under `problem`, so the page never shows what it was.
 */
import { type RequestOptions, isApiError, request } from './http'
import type { KeySource } from './keys'

/** The names of the eight settings, as the studio's settings file and environment know them. */
export const WRITER_SETTING = 'LAYOUT_PROVIDER'
export const LOOK_SETTING = 'GEMINI_LAYOUT_LOOK'

/** One model setting as the studio reads it now. */
export interface ModelSettingView {
  /** The name in the settings file and the environment: "GEMINI_LAYOUT_MODEL". */
  setting: string
  /** The provider whose part holds it; absent for the two settings that serve both. */
  provider?: 'gemini' | 'openai'
  /** The words it takes; absent for a model name, which is chosen from the provider's list. */
  choices?: string[]
  /** What Proofset uses when nothing is set. */
  default: string
  /** What the settings file or the environment holds, when it is a plain model name or one of the choices. */
  value?: string
  /** What Proofset uses now, when that can be said. */
  effective?: string
  source: KeySource
  /** False when the studio cannot change it here: no settings file, a file in an unsafe place, or the environment sets it. */
  editable: boolean
  /** Why the saved text cannot be used, in the studio's own words; it never quotes the text. */
  problem?: string
  /** The provider can be asked for its models: this is a model name and the provider's key is saved and can be sent. */
  listable?: boolean
}

/** What GET answers: the eight settings in a fixed order, and why none can be changed here, when that is so. */
export interface ModelSettingsView {
  settings: ModelSettingView[]
  lockedReason?: string
}

/** Whether the provider listed its models, or did not answer in a way that lists them. */
export type ModelListOutcome = 'listed' | 'unanswered'

/** The models a provider lists for one setting, as the studio answers a request for them. */
export interface ModelChoicesView {
  setting: string
  provider: string
  outcome: ModelListOutcome
  /** The provider's names for the models that fit the setting, sorted; empty when it did not answer. */
  models: string[]
  /** Why there are no more, in the studio's own words; shown as it arrives. */
  sentence?: string
}

export const getModelSettings = (o?: RequestOptions) =>
  request<ModelSettingsView>('GET', '/api/settings/models', undefined, o)

/**
 * Saves the changed settings as one request: a name with its new text, or with null to go back to the default. The studio changes all of
 * them or none, and answers with the whole list as it is after the save.
 */
export const saveModelSettings = (changes: Record<string, string | null>, o?: RequestOptions) =>
  request<ModelSettingsView>('PUT', '/api/settings/models', { changes }, o)

/**
 * Asks the studio for the models of the provider that fit one model setting. The studio asks the provider with the saved key and keeps
 * the answer for a few minutes; `refresh` asks the provider again now. Nothing is made and nothing is saved.
 */
export const listModelChoices = (setting: string, refresh: boolean, o?: RequestOptions) =>
  request<ModelChoicesView>('POST', '/api/settings/models/choices', { setting, refresh }, o)

/** 409 no_key, key_unusable or provider_unavailable on a request for models: asking again cannot help until something else changes. */
export const isModelListUnavailable = (e: unknown): boolean =>
  isApiError(e) && e.status === 409 && ['no_key', 'key_unusable', 'provider_unavailable'].includes(e.code)

/** 409 no_key or key_unusable on a request for models: the page's picture of the provider's key is out of date. */
export const isModelListStale = (e: unknown): boolean =>
  isApiError(e) && e.status === 409 && ['no_key', 'key_unusable'].includes(e.code)
