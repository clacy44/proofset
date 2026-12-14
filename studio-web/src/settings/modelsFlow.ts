/*
 * What happens when a person presses Save in the Models part or asks for a list of models: the requests, in order, and what each answer
 * changes. The studio's API is passed in, so a test runs every path against a fake one.
 *
 * A save sends only the settings that were changed, in one request, and the studio changes all of them or none. A save that was sent is
 * never taken back, so it does not carry the dialog's closing signal; a request for a list, which only waits for a provider, does.
 */
import {
  getModelSettings,
  isModelListStale,
  isModelListUnavailable,
  listModelChoices,
  saveModelSettings,
  type ModelChoicesView,
  type ModelSettingsView
} from '../api/models'
import { isAbortError, isApiError } from '../api/http'
import { getKeySettings, type KeySettingsView } from '../api/keys'
import { errorText } from '../shared/errors'
import { MODELS_WORDS, type ModelListState, type ModelsPhase } from './modelsModel'

export interface ModelsApi {
  get: (o?: { signal?: AbortSignal }) => Promise<ModelSettingsView>
  save: (changes: Record<string, string | null>, o?: { signal?: AbortSignal }) => Promise<ModelSettingsView>
  choices: (setting: string, refresh: boolean, o?: { signal?: AbortSignal }) => Promise<ModelChoicesView>
  /** The state of the provider keys, which decides whether a list read earlier still stands. */
  keys: (o?: { signal?: AbortSignal }) => Promise<KeySettingsView>
}

/** The studio's own routes. */
export const studioModelsApi: ModelsApi = {
  get: getModelSettings,
  save: saveModelSettings,
  choices: listModelChoices,
  keys: getKeySettings
}

export interface ModelsHooks {
  /** Aborted when the dialog closes. It stops a request for a list that is waiting for the provider. */
  signal?: AbortSignal
  /** Where the well is now. */
  phase: (phase: ModelsPhase) => void
  /** The studio's newer list of the settings, to show in place of the older one. */
  view: (view: ModelSettingsView) => void
  /** The providers are read again everywhere on the page (called after the models were saved: the maker and the picture panel name them). */
  changed?: () => void
  /** The save has its answer (true: it was done). Called once per save, so the caller can put the focus on a control that still exists. */
  answered?: (ok: boolean) => void
  /** The studio's list is read again (a refusal that says the page's picture of the settings is out of date). */
  refresh?: () => void
}

const withSignal = (hooks: { signal?: AbortSignal }) => (hooks.signal ? { signal: hooks.signal } : {})
const overtaken = (hooks: { signal?: AbortSignal }, e: unknown): boolean =>
  isAbortError(e) || hooks.signal?.aborted === true

/** A refusal that names a setting (a 400 about its new value) belongs under that field; any other goes in a notice. */
function saveFailure(e: unknown): ModelsPhase {
  const reached = isApiError(e) && e.status > 0
  const setting = isApiError(e) && e.status === 400 ? e.details?.setting : undefined
  return { kind: 'failed', message: errorText(e), ...(setting ? { setting } : {}), reached }
}

/** Sends the changes in one request and shows the studio's list as it is after the save. */
export async function saveModels(
  api: ModelsApi,
  changes: Record<string, string | null>,
  hooks: ModelsHooks
): Promise<void> {
  hooks.phase({ kind: 'saving' })
  let saved: ModelSettingsView
  try {
    saved = await api.save(changes)
  } catch (e) {
    hooks.answered?.(false)
    hooks.phase(saveFailure(e))
    if (isApiError(e) && e.status === 409) hooks.refresh?.()
    return
  }
  hooks.view(saved)
  hooks.changed?.()
  hooks.phase({ kind: 'saved' })
  hooks.answered?.(true)
}

/** What the page does with the answer to a request for a list of models. */
export interface ModelListHooks {
  /** Aborted when the dialog closes. */
  signal?: AbortSignal
  /** Where the list of the setting is now. */
  list: (state: ModelListState) => void
  /** The studio's list of the settings is read again (the answer says the page's picture of the provider's key is out of date). */
  refresh?: () => void
}

/**
 * Asks the studio for the models of the provider that fit a setting, and shows what came of it in the studio's words. `refresh` asks the
 * provider again now, not the studio's memory of its last answer. A dialog that closed meanwhile leaves the state as it is.
 */
export async function askModelChoices(
  api: ModelsApi,
  setting: string,
  refresh: boolean,
  hooks: ModelListHooks
): Promise<void> {
  hooks.list({ kind: 'asking' })
  try {
    const answer = await api.choices(setting, refresh, withSignal(hooks))
    hooks.list(
      answer.outcome === 'listed'
        ? { kind: 'listed', models: answer.models, ...(answer.sentence ? { sentence: answer.sentence } : {}) }
        : { kind: 'failed', sentence: answer.sentence ?? MODELS_WORDS.listFailed, canRetry: true }
    )
  } catch (e) {
    if (overtaken(hooks, e)) return
    hooks.list({ kind: 'failed', sentence: errorText(e), canRetry: !isModelListUnavailable(e) })
    if (isModelListStale(e)) hooks.refresh?.()
  }
}
