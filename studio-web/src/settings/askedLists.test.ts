import { describe, expect, it } from 'vitest'
import type { KeySettingsView, ProviderKeyView } from '../api/keys'
import { keysStateOf, listsNow, NO_LISTS, withAnswer, type AskedLists } from './askedLists'
import type { ModelListState } from './modelsModel'
import { GEMINI, OPENAI, PHOTOROOM, saved } from './testing'

const view = (...keys: ProviderKeyView[]): KeySettingsView => ({ keys })
const base = view(GEMINI, OPENAI, PHOTOROOM)
const listed = (...models: string[]): ModelListState => ({ kind: 'listed', models })

describe('the state of the keys that serve the lists', () => {
  it('is not known until the keys are read', () => {
    expect(keysStateOf(undefined)).toBeUndefined()
  })

  it('changes when a provider key is saved, replaced, removed or comes from another place', () => {
    const before = keysStateOf(base)
    const withKey = keysStateOf(view(saved(GEMINI), OPENAI, PHOTOROOM))
    expect(withKey).not.toBe(before)
    expect(keysStateOf(view({ ...saved(GEMINI), version: saved(GEMINI).version + 1 }, OPENAI, PHOTOROOM))).not.toBe(
      withKey
    )
    expect(keysStateOf(view({ ...saved(GEMINI), source: 'environment' }, OPENAI, PHOTOROOM))).not.toBe(withKey)
    expect(keysStateOf(view(GEMINI, saved(OPENAI), PHOTOROOM))).not.toBe(before)
    expect(keysStateOf(view(GEMINI, OPENAI, PHOTOROOM))).toBe(before)
  })

  it('does not change with the Photoroom key, which lists no model', () => {
    expect(keysStateOf(view(GEMINI, OPENAI, saved(PHOTOROOM)))).toBe(keysStateOf(base))
  })
})

describe('the lists that stand', () => {
  const under = keysStateOf(base)
  const asked: AskedLists = { keys: under, lists: { GEMINI_LAYOUT_MODEL: listed('a') } }

  it('are kept while the keys stand as they did, as after a save of the models or of the webhook', () => {
    expect(listsNow(asked, keysStateOf(base))).toEqual({ GEMINI_LAYOUT_MODEL: listed('a') })
  })

  it('are dropped when a provider key changed', () => {
    expect(listsNow(asked, keysStateOf(view(saved(GEMINI), OPENAI, PHOTOROOM)))).toEqual({})
  })
})

describe('an answer of a provider', () => {
  const before = keysStateOf(base)
  const after = keysStateOf(view(saved(GEMINI), OPENAI, PHOTOROOM))

  it('is written when the keys still stand as they did when it was asked', () => {
    const next = withAnswer(NO_LISTS, undefined, undefined, 'GEMINI_LAYOUT_MODEL', listed('a'))
    expect(listsNow(next, undefined)).toEqual({ GEMINI_LAYOUT_MODEL: listed('a') })
    const more = withAnswer(next, undefined, undefined, 'GEMINI_IMAGE_MODEL', listed('b'))
    expect(Object.keys(listsNow(more, undefined))).toEqual(['GEMINI_LAYOUT_MODEL', 'GEMINI_IMAGE_MODEL'])
  })

  it('is dropped when a key changed after it was asked, so it cannot overwrite a list read under the newer keys', () => {
    const newer = withAnswer(NO_LISTS, after, after, 'GEMINI_LAYOUT_MODEL', listed('new'))
    const late = withAnswer(newer, before, after, 'GEMINI_LAYOUT_MODEL', listed('old'))
    expect(late).toBe(newer)
    expect(listsNow(late, after)).toEqual({ GEMINI_LAYOUT_MODEL: listed('new') })
  })

  it('does not bring back lists of the older keys when it is the first answer under the newer ones', () => {
    const olderLists: AskedLists = {
      keys: before,
      lists: { GEMINI_LAYOUT_MODEL: listed('old'), GEMINI_IMAGE_MODEL: listed('old') }
    }
    const next = withAnswer(olderLists, after, after, 'GEMINI_LAYOUT_MODEL', listed('new'))
    expect(listsNow(next, after)).toEqual({ GEMINI_LAYOUT_MODEL: listed('new') })
  })
})
