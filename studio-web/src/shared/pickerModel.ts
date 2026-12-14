/*
 * The one picker of which provider does a piece of work, for the design maker and the picture panel: who is offered, which is chosen,
 * and the words. It is shown only when both providers have a key; with one key (or none) each screen is exactly what it was.
 */
import type { ProviderInfo } from '../api/types'
import { layoutProvider } from '../design/layoutModel'
import { providerChoices, providerName } from '../pictures/generateModel'

export const PICKER_WORDS = {
  designs: 'writes these designs',
  picture: 'makes this picture',
  modelUnusable: 'Its model name cannot be used. Change it in Settings, Models.',
  notSetUp: 'Not set up'
} as const

/** One provider in the picker: its name, the model it would use, and whether it can be chosen (with the reason when it cannot). */
export interface ProviderOption {
  id: string
  name: string
  /** The model it would use; absent for the placeholder. */
  model?: string
  disabled: boolean
  reason?: string
}

/** Both providers have a key the studio can send: the gemini entry and the openai entry are both available. */
export const bothKeysSet = (list?: readonly ProviderInfo[]): boolean =>
  ['gemini', 'openai'].every((id) => list?.some((p) => p.id === id && p.available) === true)

/** The providers that can write a design, Gemini then OpenAI; one whose model name cannot be sent is listed and cannot be chosen. */
export function designOptions(list: readonly ProviderInfo[]): ProviderOption[] {
  return ['gemini', 'openai'].flatMap((id) => {
    const p = list.find((entry) => entry.id === id)
    if (!p) return []
    return {
      id,
      name: providerName(p),
      ...(p.designModel ? { model: p.designModel } : {}),
      disabled: !p.designModel,
      ...(p.designModel ? {} : { reason: PICKER_WORDS.modelUnusable })
    }
  })
}

/** The providers of the picture row in the order of today's menu (usable ones first); the placeholder has no model. */
export const pictureOptions = (list: readonly ProviderInfo[]): ProviderOption[] =>
  providerChoices(list).map((p) => ({
    id: p.id,
    name: providerName(p),
    ...(p.isPlaceholder || !p.model ? {} : { model: p.model }),
    disabled: !p.available,
    ...(p.available ? {} : { reason: PICKER_WORDS.notSetUp })
  }))

/**
 * The provider that will write a design request, when a person may choose: undefined unless both keys are set. It is the one picked when
 * that can be chosen, else the one the studio is set to write with, else the first that can be chosen; undefined when none can.
 */
export function designChoiceOf(
  list: readonly ProviderInfo[] | undefined,
  picked?: string
): { id: string; model?: string } | undefined {
  if (!list || !bothKeysSet(list)) return undefined
  const open = designOptions(list).filter((o) => !o.disabled)
  const writer = layoutProvider(list)?.id
  const chosen = open.find((o) => o.id === picked) ?? open.find((o) => o.id === writer) ?? open[0]
  return chosen ? { id: chosen.id, ...(chosen.model ? { model: chosen.model } : {}) } : undefined
}
