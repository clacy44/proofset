import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/http'
import type { ModelChoicesView } from '../api/models'
import { askModelChoices, saveModels, type ModelListHooks, type ModelsApi, type ModelsHooks } from './modelsFlow'
import type { ModelListState, ModelsPhase } from './modelsModel'
import { BLANK_MODELS, savedIn } from './modelsTesting'

const LISTED: ModelChoicesView = {
  setting: 'GEMINI_LAYOUT_MODEL',
  provider: 'gemini',
  outcome: 'listed',
  models: ['gemini-4-hydrogen', 'gemini-4-hydrogen-pro']
}

function setup(over: Partial<ModelsApi> = {}) {
  const phases: ModelsPhase[] = []
  const api: ModelsApi = {
    get: async () => BLANK_MODELS,
    save: vi.fn(async () => savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', 'gemini-test-2')),
    choices: vi.fn(async () => LISTED),
    keys: async () => ({ keys: [] }),
    ...over
  }
  const hooks = {
    phase: (p: ModelsPhase) => phases.push(p),
    view: vi.fn(),
    changed: vi.fn(),
    answered: vi.fn(),
    refresh: vi.fn()
  } satisfies ModelsHooks
  return { api, hooks, phases }
}

const refusal = (status: number, code: ApiError['code'], message: string, setting?: string) =>
  new ApiError({ status, code, message, ...(setting ? { details: { setting } } : {}) })

describe('saving the models', () => {
  it('sends the changes once, then shows the list, tells the page and says saved', async () => {
    const { api, hooks, phases } = setup()
    await saveModels(api, { GEMINI_LAYOUT_MODEL: 'gemini-test-2' }, hooks)
    expect(api.save).toHaveBeenCalledTimes(1)
    expect(api.save).toHaveBeenCalledWith({ GEMINI_LAYOUT_MODEL: 'gemini-test-2' })
    expect(hooks.view).toHaveBeenCalledTimes(1)
    expect(hooks.changed).toHaveBeenCalledTimes(1)
    expect(hooks.answered).toHaveBeenCalledWith(true)
    expect(phases.map((p) => p.kind)).toEqual(['saving', 'saved'])
    expect(hooks.refresh).not.toHaveBeenCalled()
  })

  it('puts a 400 that names a setting under that field', async () => {
    const { api, hooks, phases } = setup({
      save: async () => {
        throw refusal(400, 'bad_request', 'Designs are written by gemini or openai.', 'LAYOUT_PROVIDER')
      }
    })
    await saveModels(api, { LAYOUT_PROVIDER: 'x' }, hooks)
    expect(phases.at(-1)).toEqual({
      kind: 'failed',
      message: 'Designs are written by gemini or openai.',
      setting: 'LAYOUT_PROVIDER',
      reached: true
    })
    expect(hooks.view).not.toHaveBeenCalled()
    expect(hooks.changed).not.toHaveBeenCalled()
    expect(hooks.answered).toHaveBeenCalledWith(false)
  })

  it('shows a 500 as a notice with the studio sentence, and does not read the list again', async () => {
    const { api, hooks, phases } = setup({
      save: async () => {
        throw refusal(500, 'settings_not_saved', 'The model settings could not be saved.')
      }
    })
    await saveModels(api, { GEMINI_LAYOUT_MODEL: 'gemini-test-2' }, hooks)
    expect(phases.at(-1)).toEqual({ kind: 'failed', message: 'The model settings could not be saved.', reached: true })
    expect(hooks.refresh).not.toHaveBeenCalled()
  })

  it('reads the list again after a 409, and marks a studio that could not be reached', async () => {
    const conflict = setup({
      save: async () => {
        throw refusal(409, 'setting_from_environment', 'It comes from the environment.')
      }
    })
    await saveModels(conflict.api, { LAYOUT_PROVIDER: 'openai' }, conflict.hooks)
    expect(conflict.hooks.refresh).toHaveBeenCalledTimes(1)
    const gone = setup({
      save: async () => {
        throw refusal(0, 'network', 'Failed to fetch')
      }
    })
    await saveModels(gone.api, { LAYOUT_PROVIDER: 'openai' }, gone.hooks)
    expect(gone.phases.at(-1)).toMatchObject({ kind: 'failed', reached: false })
  })
})

describe('asking for the models of a setting', () => {
  function ask(over: Partial<ModelsApi> = {}, signal?: AbortSignal) {
    const { api } = setup(over)
    const states: ModelListState[] = []
    const hooks = {
      list: (s: ModelListState) => states.push(s),
      refresh: vi.fn(),
      ...(signal ? { signal } : {})
    } satisfies ModelListHooks
    return { api, hooks, states }
  }

  it('shows asking, then the names the studio listed, and passes whether to ask the provider again', async () => {
    const first = ask()
    await askModelChoices(first.api, 'GEMINI_LAYOUT_MODEL', false, first.hooks)
    expect(first.api.choices).toHaveBeenCalledWith('GEMINI_LAYOUT_MODEL', false, {})
    expect(first.states).toEqual([
      { kind: 'asking' },
      { kind: 'listed', models: ['gemini-4-hydrogen', 'gemini-4-hydrogen-pro'] }
    ])
    const again = ask()
    await askModelChoices(again.api, 'GEMINI_IMAGE_MODEL', true, again.hooks)
    expect(again.api.choices).toHaveBeenCalledWith('GEMINI_IMAGE_MODEL', true, {})
  })

  it('keeps the sentence of a listing that holds no model that fits', async () => {
    const none = ask({
      choices: async () => ({
        ...LISTED,
        models: [],
        sentence: 'Gemini lists no model that fits here.'
      })
    })
    await askModelChoices(none.api, 'GEMINI_LAYOUT_MODEL', false, none.hooks)
    expect(none.states.at(-1)).toEqual({
      kind: 'listed',
      models: [],
      sentence: 'Gemini lists no model that fits here.'
    })
  })

  it('shows the studio sentence when the provider did not answer, and lets the person ask again', async () => {
    const sentence =
      'Gemini could not be reached, so only the default and the model in use are listed. Check the internet connection.'
    const off = ask({ choices: async () => ({ ...LISTED, outcome: 'unanswered', models: [], sentence }) })
    await askModelChoices(off.api, 'GEMINI_LAYOUT_MODEL', false, off.hooks)
    expect(off.states.at(-1)).toEqual({ kind: 'failed', sentence, canRetry: true })
    const bare = ask({ choices: async () => ({ ...LISTED, outcome: 'unanswered', models: [] }) })
    await askModelChoices(bare.api, 'GEMINI_LAYOUT_MODEL', false, bare.hooks)
    expect(bare.states.at(-1)).toEqual({ kind: 'failed', sentence: 'The models could not be listed.', canRetry: true })
  })

  it('carries the closing signal, and leaves the state alone when the dialog closed', async () => {
    const close = new AbortController()
    const gone = ask(
      {
        choices: async (_setting, _refresh, o) => {
          close.abort()
          expect(o?.signal).toBe(close.signal)
          throw new DOMException('Aborted', 'AbortError')
        }
      },
      close.signal
    )
    await askModelChoices(gone.api, 'GEMINI_LAYOUT_MODEL', false, gone.hooks)
    expect(gone.states.map((s) => s.kind)).toEqual(['asking'])
    expect(gone.hooks.refresh).not.toHaveBeenCalled()
  })

  it('cannot be asked again after a 409 that says there is no key to ask with, and reads the settings again', async () => {
    const sentence = 'There is no Gemini key to ask with. Save one in Provider keys.'
    for (const code of ['no_key', 'key_unusable'] as const) {
      const stale = ask({
        choices: async () => {
          throw refusal(409, code, sentence)
        }
      })
      await askModelChoices(stale.api, 'GEMINI_LAYOUT_MODEL', false, stale.hooks)
      expect(stale.states.at(-1)).toEqual({ kind: 'failed', sentence, canRetry: false })
      expect(stale.hooks.refresh).toHaveBeenCalledTimes(1)
    }
  })

  it('cannot be asked again when the studio was not set up to list, and does not read the settings again', async () => {
    const off = ask({
      choices: async () => {
        throw refusal(409, 'provider_unavailable', 'This studio was not set up to list models.')
      }
    })
    await askModelChoices(off.api, 'GEMINI_LAYOUT_MODEL', false, off.hooks)
    expect(off.states.at(-1)).toEqual({
      kind: 'failed',
      sentence: 'This studio was not set up to list models.',
      canRetry: false
    })
    expect(off.hooks.refresh).not.toHaveBeenCalled()
  })

  it('can be asked again after any other failure, with the studio sentence or a plain one when it was not reached', async () => {
    const sick = ask({
      choices: async () => {
        throw refusal(500, 'internal', 'The models could not be listed just now.')
      }
    })
    await askModelChoices(sick.api, 'GEMINI_LAYOUT_MODEL', false, sick.hooks)
    expect(sick.states.at(-1)).toEqual({
      kind: 'failed',
      sentence: 'The models could not be listed just now.',
      canRetry: true
    })
    const gone = ask({
      choices: async () => {
        throw refusal(0, 'network', 'Failed to fetch')
      }
    })
    await askModelChoices(gone.api, 'GEMINI_LAYOUT_MODEL', false, gone.hooks)
    expect(gone.states.at(-1)).toMatchObject({ kind: 'failed', canRetry: true })
  })
})
