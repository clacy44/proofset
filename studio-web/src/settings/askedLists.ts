/*
 * The lists of models that were read from the providers, and the rule for which of them still stand. A list belongs to the state of the
 * provider keys it was asked under: when a key is saved, replaced or removed, or comes from another place, the list is no longer shown.
 * Saving the models or the delivery webhook does not touch a key, so it keeps the lists.
 */
import type { KeySettingsView } from '../api/keys'
import type { ModelListState } from './modelsModel'

/** The state of the keys the lists are asked under; undefined while the keys have not been read. */
export type KeysState = string | undefined

/** The lists read so far, by the name of the setting, with the state of the keys they were asked under. */
export interface AskedLists {
  keys: KeysState
  lists: Readonly<Record<string, ModelListState>>
}

export const NO_LISTS: AskedLists = { keys: undefined, lists: {} }

/**
 * What the keys that serve the model lists stand at, in a word that changes whenever one of them is saved, replaced or removed, or its
 * source changes. Undefined when the keys have not been read.
 */
export function keysStateOf(view: KeySettingsView | undefined): KeysState {
  if (!view) return undefined
  return view.keys
    .filter((key) => key.provider !== 'photoroom')
    .map((key) => [key.provider, key.configured, key.usable, key.source, key.version].join(':'))
    .join('|')
}

/** The lists to show now: those asked under the keys as they stand, and none when a key has changed since. */
export const listsNow = (asked: AskedLists, current: KeysState): AskedLists['lists'] =>
  asked.keys === current ? asked.lists : {}

/**
 * The lists after the provider answered about one setting. The answer is written only when the keys still stand as they did when the
 * question was asked; an answer that arrives after a key changed is dropped, so it cannot hide a list read under the newer keys.
 */
export function withAnswer(
  asked: AskedLists,
  askedUnder: KeysState,
  current: KeysState,
  setting: string,
  state: ModelListState
): AskedLists {
  if (askedUnder !== current) return asked
  return { keys: current, lists: { ...listsNow(asked, current), [setting]: state } }
}
