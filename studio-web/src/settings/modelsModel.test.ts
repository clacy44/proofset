import { describe, expect, it } from 'vitest'
import {
  changesOf,
  choiceLabel,
  failureNotice,
  fieldFailure,
  fieldNote,
  helpOf,
  kindOf,
  labelOf,
  LIST_IDLE,
  listLine,
  liveLine,
  MODELS_IDLE,
  MODELS_WORDS,
  modelItems,
  modelsBusy,
  pickLabel,
  resetPending,
  settingsOf,
  shouldAsk,
  shownChoice,
  shownModel,
  useDefaultOffered,
  WELLS,
  withDraft,
  withoutDrafts,
  type ModelListState,
  type ModelsPhase
} from './modelsModel'
import { BLANK_MODELS, savedIn, settingOf, withSetting } from './modelsTesting'

const gemini = (name: string) => settingOf(BLANK_MODELS, name)

describe('the words of the Models part', () => {
  it('are the sentences of the dialog, by key', () => {
    expect(MODELS_WORDS.heading).toBe('Models')
    expect(MODELS_WORDS.intro).toBe(
      'Which models Proofset asks, and how long they think. A change is used from the next request; work that has already started finishes with what it started with.'
    )
    expect(MODELS_WORDS.designsName).toBe('Designs')
    expect(MODELS_WORDS.writerLabel).toBe('Written by')
    expect(Object.values(MODELS_WORDS.writerOptions)).toEqual(['Gemini', 'OpenAI'])
    expect(MODELS_WORDS.writerHelp).toBe(
      'Who writes and looks at designs, in the design maker and in a production. When both keys are set, the design maker can also choose for one request.'
    )
    expect(MODELS_WORDS.lookLabel).toBe('Look at each design')
    expect(Object.values(MODELS_WORDS.lookOptions)).toEqual(['On', 'Record only', 'Off'])
    expect(MODELS_WORDS.lookHelp).toBe(
      'After a design passes the checks, the model that wrote it looks at pictures of it. On asks once for a mended design when it sees a fault, Record only notes what it saw, and Off sends no look.'
    )
    expect(MODELS_WORDS.languageLabel).toBe('Language model')
    expect(MODELS_WORDS.geminiLanguageHelp).toBe(
      'Writes and looks at designs when Gemini writes them, finds the product in a photograph for those designs, and writes every translation.'
    )
    expect(MODELS_WORDS.openaiLanguageHelp).toBe(
      'Writes and looks at designs when OpenAI writes them. Translations always use Gemini.'
    )
    expect(MODELS_WORDS.thinkingLabel).toBe('Thinking effort')
    expect(Object.values(MODELS_WORDS.thinkingOptions)).toEqual(['Low', 'Medium', 'High', 'Extra high'])
    expect(MODELS_WORDS.geminiThinkingHelp).toBe(
      'How long Gemini thinks before it writes a design, sent as its thinking level. Higher is slower and uses more tokens. Looks, product finding and translations always think low.'
    )
    expect(MODELS_WORDS.openaiThinkingHelp).toBe(
      'How long OpenAI reasons before it writes a design, sent as its reasoning effort. Higher is slower and uses more tokens. Looks always reason low.'
    )
    expect(MODELS_WORDS.pictureLabel).toBe('Picture model')
    expect(MODELS_WORDS.geminiPictureHelp).toBe('Makes every picture Proofset asks Gemini for.')
    expect(MODELS_WORDS.openaiPictureHelp).toBe('Makes every picture Proofset asks OpenAI for.')
    expect(MODELS_WORDS.useDefault).toBe('Use default')
    expect(MODELS_WORDS.resetPending).toBe('Goes back to the default when you save.')
    expect([MODELS_WORDS.save, MODELS_WORDS.saving, MODELS_WORDS.saved]).toEqual([
      'Save',
      'Saving\u2026',
      'Saved. Used from the next request.'
    ])
    expect(MODELS_WORDS.notSaved).toBe('The models were not saved.')
    expect([MODELS_WORDS.chooseModel, MODELS_WORDS.theDefault, MODELS_WORDS.defaultMark, MODELS_WORDS.refresh]).toEqual(
      ['Choose a model', 'the default', 'Default', 'Refresh']
    )
    expect(MODELS_WORDS.listFailed).toBe('The models could not be listed.')
    expect(MODELS_WORDS.notListed('Gemini')).toBe("Not in Gemini's list")
    expect(MODELS_WORDS.defaultNotListed('OpenAI')).toBe("Default, not in OpenAI's list")
    expect(MODELS_WORDS.asking('Gemini')).toBe('Asking Gemini for its models\u2026')
    expect(MODELS_WORDS.notAsked('Gemini')).toBe("Gemini's models are listed when you open this list.")
    expect(MODELS_WORDS.listed('Gemini', 23)).toBe('Gemini lists 23 models that fit here.')
    expect(MODELS_WORDS.listed('Gemini', 1)).toBe('Gemini lists 1 model that fits here.')
    expect(MODELS_WORDS.listedNone('Gemini')).toBe('Gemini lists no model that fits here.')
    expect(MODELS_WORDS.noKey('OpenAI')).toBe("Save a OpenAI key in Provider keys to list OpenAI's models.")
  })

  it('name each setting by its kind, and give each provider its own help', () => {
    expect(BLANK_MODELS.settings.map(kindOf)).toEqual([
      'writer',
      'look',
      'language',
      'thinking',
      'picture',
      'language',
      'thinking',
      'picture'
    ])
    expect(kindOf({ setting: 'SOMETHING_ELSE' })).toBeUndefined()
    expect(BLANK_MODELS.settings.map(labelOf)).toEqual([
      'Written by',
      'Look at each design',
      'Language model',
      'Thinking effort',
      'Picture model',
      'Language model',
      'Thinking effort',
      'Picture model'
    ])
    expect(helpOf(gemini('GEMINI_LAYOUT_MODEL'))).toBe(MODELS_WORDS.geminiLanguageHelp)
    expect(helpOf(gemini('OPENAI_LAYOUT_MODEL'))).toBe(MODELS_WORDS.openaiLanguageHelp)
    expect(helpOf(gemini('OPENAI_LAYOUT_THINKING'))).toBe(MODELS_WORDS.openaiThinkingHelp)
    expect(helpOf(gemini('GEMINI_IMAGE_MODEL'))).toBe(MODELS_WORDS.geminiPictureHelp)
    expect(choiceLabel('xhigh')).toBe('Extra high')
    expect(choiceLabel('record')).toBe('Record only')
    expect(choiceLabel('unheard-of')).toBe('unheard-of')
  })

  it('divide the eight settings into three wells in the order of the studio', () => {
    expect(WELLS.map((w) => w.name)).toEqual(['Designs', 'Gemini', 'OpenAI'])
    expect(WELLS.flatMap((w) => w.settings)).toEqual(BLANK_MODELS.settings.map((s) => s.setting))
    const [designs] = WELLS
    expect(settingsOf(designs!, BLANK_MODELS.settings).map((s) => s.setting)).toEqual([
      'LAYOUT_PROVIDER',
      'GEMINI_LAYOUT_LOOK'
    ])
    expect(settingsOf(designs!, [])).toEqual([])
  })
})

describe('what Save sends', () => {
  const all = BLANK_MODELS.settings
  const filed = savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', 'gemini-test-1').settings

  it('sends the chosen name', () => {
    expect(changesOf(all, { GEMINI_LAYOUT_MODEL: 'gemini-test-2' })).toEqual({ GEMINI_LAYOUT_MODEL: 'gemini-test-2' })
  })

  it('sends null for the default chosen over a value the settings file holds, and nothing when nothing is saved', () => {
    expect(changesOf(filed, { GEMINI_LAYOUT_MODEL: null })).toEqual({ GEMINI_LAYOUT_MODEL: null })
    expect(changesOf(all, { GEMINI_LAYOUT_MODEL: null })).toEqual({})
  })

  it('sends nothing for the name already in effect', () => {
    expect(changesOf(filed, { GEMINI_LAYOUT_MODEL: 'gemini-test-1' })).toEqual({})
    expect(changesOf(all, { GEMINI_LAYOUT_MODEL: 'gemini-4-hydrogen' })).toEqual({})
  })

  it('sends a chosen word, and nothing for the word already in effect', () => {
    expect(changesOf(all, { GEMINI_LAYOUT_THINKING: 'high', LAYOUT_PROVIDER: 'openai' })).toEqual({
      GEMINI_LAYOUT_THINKING: 'high',
      LAYOUT_PROVIDER: 'openai'
    })
    expect(changesOf(all, { GEMINI_LAYOUT_THINKING: 'medium' })).toEqual({})
  })

  it('writes a word again when the studio reports a problem about what it holds', () => {
    const broken = withSetting(BLANK_MODELS, 'GEMINI_LAYOUT_LOOK', {
      source: 'file',
      effective: 'off',
      problem: 'It is not a word.'
    })
    expect(changesOf(broken.settings, { GEMINI_LAYOUT_LOOK: 'off' })).toEqual({ GEMINI_LAYOUT_LOOK: 'off' })
  })

  it('leaves out a setting the studio cannot change, and a setting that was not touched', () => {
    const fixed = withSetting(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', {
      source: 'environment',
      editable: false,
      value: 'gemini-env'
    })
    expect(changesOf(fixed.settings, { GEMINI_LAYOUT_MODEL: 'gemini-test-2' })).toEqual({})
    expect(changesOf(all, {})).toEqual({})
  })

  it('keeps a draft only while it changes something', () => {
    const view = gemini('GEMINI_LAYOUT_MODEL')
    expect(withDraft({}, view, 'gemini-test-2')).toEqual({ GEMINI_LAYOUT_MODEL: 'gemini-test-2' })
    expect(withDraft({ GEMINI_LAYOUT_MODEL: 'gemini-test-2' }, view, null)).toEqual({})
    expect(withDraft({}, view, 'gemini-4-hydrogen')).toEqual({})
    expect(withoutDrafts({ A: 'x', B: null, C: 'z' }, ['A', 'C'])).toEqual({ B: null })
  })
})

describe('what a control shows', () => {
  const filed = settingOf(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', 'gemini-test-1'), 'GEMINI_LAYOUT_MODEL')

  it('shows the chosen name, else the name in use, and marks the default', () => {
    expect(shownModel(filed, {})).toEqual({ name: 'gemini-test-1', isDefault: false })
    expect(shownModel(filed, { GEMINI_LAYOUT_MODEL: 'gemini-test-2' })).toEqual({
      name: 'gemini-test-2',
      isDefault: false
    })
    expect(shownModel(filed, { GEMINI_LAYOUT_MODEL: null })).toEqual({ name: 'gemini-4-hydrogen', isDefault: true })
    expect(shownModel(gemini('GEMINI_LAYOUT_MODEL'), {})).toEqual({ name: 'gemini-4-hydrogen', isDefault: true })
  })

  it('shows no name when the studio holds one it cannot use, until one is chosen', () => {
    const broken = { ...filed, effective: undefined, problem: 'It is not a model name.' }
    expect(shownModel(broken, {})).toEqual({ name: 'Choose a model', isDefault: false })
    expect(shownModel(broken, { GEMINI_LAYOUT_MODEL: 'gemini-test-2' }).name).toBe('gemini-test-2')
    expect(shownModel({ ...gemini('GEMINI_LAYOUT_MODEL'), effective: undefined }, {}).name).toBe('gemini-4-hydrogen')
  })

  it('names the button by its label, the name shown, and the default when it is', () => {
    expect(pickLabel('Language model', { name: 'gemini-4-hydrogen', isDefault: true })).toBe(
      'Language model: gemini-4-hydrogen, the default'
    )
    expect(pickLabel('Language model', { name: 'gemini-test-1', isDefault: false })).toBe(
      'Language model: gemini-test-1'
    )
  })

  it('shows the chosen word, else the word in effect, and the default while a reset waits', () => {
    const thinking = savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_THINKING', 'high')
    const view = settingOf(thinking, 'GEMINI_LAYOUT_THINKING')
    expect(shownChoice(view, {})).toBe('high')
    expect(shownChoice(view, { GEMINI_LAYOUT_THINKING: 'low' })).toBe('low')
    expect(shownChoice(view, { GEMINI_LAYOUT_THINKING: null })).toBe('medium')
    expect(shownChoice({ ...view, effective: undefined }, {})).toBeUndefined()
  })

  it('offers Use default only for a saved setting that can be changed and has no reset waiting', () => {
    expect(useDefaultOffered(filed, {})).toBe(true)
    expect(useDefaultOffered(filed, { GEMINI_LAYOUT_MODEL: null })).toBe(false)
    expect(useDefaultOffered(gemini('GEMINI_LAYOUT_MODEL'), {})).toBe(false)
    expect(useDefaultOffered({ ...filed, editable: false }, {})).toBe(false)
    expect(resetPending(filed, { GEMINI_LAYOUT_MODEL: null })).toBe(true)
    expect(resetPending(filed, { GEMINI_LAYOUT_MODEL: 'gemini-test-2' })).toBe(false)
    expect(resetPending(gemini('GEMINI_LAYOUT_MODEL'), { GEMINI_LAYOUT_MODEL: null })).toBe(false)
  })

  it('says where a setting stands: the environment sets it, or what the studio holds cannot be used', () => {
    const env = { ...filed, source: 'environment' as const, editable: false }
    expect(fieldNote(env)).toEqual({
      text: 'Set by the environment variable GEMINI_LAYOUT_MODEL, which Proofset reads before its settings file. Change the variable and restart Proofset to change it.',
      warn: false
    })
    const bad = {
      ...gemini('GEMINI_LAYOUT_LOOK'),
      problem: 'GEMINI_LAYOUT_LOOK is set to a word that is not on, record or off, so no look is made.'
    }
    expect(fieldNote(bad)).toEqual({ text: bad.problem, warn: true })
    expect(fieldNote({ ...filed, editable: false })).toBeUndefined()
    expect(fieldNote(filed)).toBeUndefined()
  })
})

describe('where a well is in what was asked', () => {
  it('is busy while it saves, and says what is happening', () => {
    expect(modelsBusy({ kind: 'saving' })).toBe(true)
    expect([MODELS_IDLE, { kind: 'saved' } as ModelsPhase].map(modelsBusy)).toEqual([false, false])
    expect(liveLine({ kind: 'saving' })).toBe('Saving\u2026')
    expect(liveLine({ kind: 'saved' })).toBe('Saved. Used from the next request.')
    expect(liveLine(MODELS_IDLE)).toBeUndefined()
  })

  it('puts a refusal that names a setting under that field, and any other in a notice', () => {
    const field: ModelsPhase = {
      kind: 'failed',
      message: 'The look must be on, record or off.',
      setting: 'GEMINI_LAYOUT_LOOK',
      reached: true
    }
    expect(fieldFailure(field, 'GEMINI_LAYOUT_LOOK')).toBe('The look must be on, record or off.')
    expect(fieldFailure(field, 'LAYOUT_PROVIDER')).toBeUndefined()
    expect(failureNotice(field)).toBeUndefined()
    const sentence =
      "The model settings could not be saved: Proofset's settings file could not be written. Nothing was changed."
    expect(failureNotice({ kind: 'failed', message: sentence, reached: true })).toBe(sentence)
    expect(failureNotice({ kind: 'failed', message: 'x', reached: false })).toBe(
      'The models were not saved. Proofset could not be reached.'
    )
  })
})

describe('the items of a model list', () => {
  const view = settingOf(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL')
  const inUse = settingOf(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', 'gemini-test-1'), 'GEMINI_LAYOUT_MODEL')
  const listed = (...models: string[]): ModelListState => ({ kind: 'listed', models })
  const items = (v: typeof view, drafts = {}, list: ModelListState = LIST_IDLE) =>
    modelItems(v, drafts, list, 'Gemini', () => undefined)
  const shape = (v: typeof view, drafts = {}, list: ModelListState = LIST_IDLE) =>
    items(v, drafts, list).map((i) => [i.label, i.note, i.checked, i.separatorBefore])

  it('are the default alone, before the provider was asked, with the default marked and chosen', () => {
    expect(shape(view)).toEqual([['gemini-4-hydrogen', 'Default', true, undefined]])
    expect(items(view).every((i) => i.mono === true)).toBe(true)
  })

  it('hold the name in use after the default, and choose it', () => {
    expect(shape(inUse)).toEqual([
      ['gemini-4-hydrogen', 'Default', false, undefined],
      ['gemini-test-1', undefined, true, undefined]
    ])
  })

  it('hold, after one separator, the listed names without the default and the name in use, in the order they came', () => {
    const list = listed('gemini-4-hydrogen', 'gemini-4-hydrogen-pro', 'gemini-test-1', 'gemini-zeta')
    expect(shape(inUse, {}, list)).toEqual([
      ['gemini-4-hydrogen', 'Default', false, undefined],
      ['gemini-test-1', undefined, true, undefined],
      ['gemini-4-hydrogen-pro', undefined, false, true],
      ['gemini-zeta', undefined, false, undefined]
    ])
  })

  it('say that a name a read list does not hold is not in it, the default in its own words', () => {
    const list = listed('gemini-zeta')
    expect(shape(inUse, {}, list).slice(0, 2)).toEqual([
      ['gemini-4-hydrogen', "Default, not in Gemini's list", false, undefined],
      ['gemini-test-1', "Not in Gemini's list", true, undefined]
    ])
    expect(shape(view, {}, listed())).toEqual([['gemini-4-hydrogen', "Default, not in Gemini's list", true, undefined]])
  })

  it('say nothing about a list that was not read', () => {
    const failed: ModelListState = { kind: 'failed', sentence: 'x', canRetry: true }
    expect(shape(inUse, {}, failed).map((i) => i[1])).toEqual(['Default', undefined])
    expect(
      shape(inUse, {}, { kind: 'asking' })
        .map((i) => i[1])
        .slice(0, 2)
    ).toEqual(['Default', undefined])
  })

  it('end with a disabled item that says it is asking, while it is asked', () => {
    const asking = items(inUse, {}, { kind: 'asking' })
    expect(asking).toHaveLength(3)
    expect(asking.at(-1)).toMatchObject({ label: 'Asking Gemini for its models\u2026', disabled: true })
    expect(asking.at(-1)?.checked).toBeUndefined()
  })

  it('check what was chosen, else what is in use', () => {
    const list = listed('gemini-zeta')
    expect(shape(inUse, { GEMINI_LAYOUT_MODEL: 'gemini-zeta' }, list).map((i) => i[2])).toEqual([false, false, true])
    expect(shape(inUse, { GEMINI_LAYOUT_MODEL: null }, list).map((i) => i[2])).toEqual([true, false, false])
  })

  it('choose null for the default and the name for any other', () => {
    const chosen: (string | null)[] = []
    const all = modelItems(inUse, {}, listed('gemini-zeta'), 'Gemini', (name) => chosen.push(name))
    for (const item of all) item.onSelect()
    expect(chosen).toEqual([null, 'gemini-test-1', 'gemini-zeta'])
  })
})

describe('the line under a model list', () => {
  const view = { ...settingOf(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL'), listable: true }
  const line = (v = view, list: ModelListState = LIST_IDLE) => listLine(v, list, 'Gemini')
  const quiet = { warn: false, asking: false }

  it('says before asking that the list comes when it is opened, with Refresh', () => {
    expect(line()).toEqual({ text: "Gemini's models are listed when you open this list.", refresh: true, ...quiet })
  })

  it('says it is asking, with no Refresh', () => {
    expect(line(view, { kind: 'asking' })).toEqual({
      text: 'Asking Gemini for its models\u2026',
      refresh: false,
      warn: false,
      asking: true
    })
  })

  it('counts the models of a list that was read, one model or many', () => {
    expect(line(view, { kind: 'listed', models: ['a', 'b', 'c'] })).toEqual({
      text: 'Gemini lists 3 models that fit here.',
      refresh: true,
      ...quiet
    })
    expect(line(view, { kind: 'listed', models: ['a'] })?.text).toBe('Gemini lists 1 model that fits here.')
  })

  it('shows the studio sentence for a list with no model that fits, else its own', () => {
    expect(line(view, { kind: 'listed', models: [], sentence: 'Gemini lists no model that fits here.' })?.text).toBe(
      'Gemini lists no model that fits here.'
    )
    expect(line(view, { kind: 'listed', models: [] })?.text).toBe('Gemini lists no model that fits here.')
  })

  it('shows the studio sentence in the warning tone when asking failed, with Refresh unless asking again cannot help', () => {
    expect(line(view, { kind: 'failed', sentence: 'Gemini refused the saved key.', canRetry: true })).toEqual({
      text: 'Gemini refused the saved key.',
      refresh: true,
      warn: true,
      asking: false
    })
    expect(line(view, { kind: 'failed', sentence: 'There is no Gemini key.', canRetry: false })?.refresh).toBe(false)
  })

  it('says where to save a key when none can be used, whatever was asked before, with no Refresh', () => {
    const none = { ...view, listable: false }
    const expected = { text: "Save a Gemini key in Provider keys to list Gemini's models.", refresh: false, ...quiet }
    expect(line(none)).toEqual(expected)
    expect(line(none, { kind: 'listed', models: ['a'] })).toEqual(expected)
  })

  it('has no line for a setting that is locked or set by the environment', () => {
    expect(line({ ...view, editable: false })).toBeUndefined()
    expect(line({ ...view, editable: false, source: 'environment' })).toBeUndefined()
  })
})

describe('when the studio is asked for a list', () => {
  const view = { ...settingOf(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL'), listable: true }
  const failed: ModelListState = { kind: 'failed', sentence: 'x', canRetry: true }

  it('is when the menu opens and nothing was asked yet', () => {
    expect(shouldAsk(view, LIST_IDLE, false)).toBe(true)
    expect(shouldAsk(view, failed, false)).toBe(false)
    expect(shouldAsk(view, { kind: 'listed', models: [] }, false)).toBe(false)
    expect(shouldAsk(view, { kind: 'asking' }, false)).toBe(false)
  })

  it('is whenever Refresh is pressed, except while the studio is being asked', () => {
    expect(shouldAsk(view, { kind: 'listed', models: ['a'] }, true)).toBe(true)
    expect(shouldAsk(view, failed, true)).toBe(true)
    expect(shouldAsk(view, LIST_IDLE, true)).toBe(true)
    expect(shouldAsk(view, { kind: 'asking' }, true)).toBe(false)
  })

  it('is never for a setting with no key to ask with', () => {
    const none = { ...view, listable: false }
    expect(shouldAsk(none, LIST_IDLE, false)).toBe(false)
    expect(shouldAsk(none, LIST_IDLE, true)).toBe(false)
  })
})

describe('a name chosen and not saved yet, in the menu', () => {
  const view = settingOf(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL')
  const chosen = { GEMINI_LAYOUT_MODEL: 'gemini-draft' }
  const rows = (list: ModelListState, drafts: Record<string, string | null> = chosen) =>
    modelItems(view, drafts, list, 'Gemini', () => undefined).map((i) => [i.label, i.checked, i.note])
  const checked = (list: ModelListState) =>
    rows(list)
      .filter(([, on]) => on)
      .map(([name]) => name)

  it('is an item, and the only one checked, before the provider was asked and while it is asked', () => {
    expect(checked(LIST_IDLE)).toEqual(['gemini-draft'])
    expect(checked({ kind: 'asking' })).toEqual(['gemini-draft'])
    expect(rows(LIST_IDLE)).toEqual([
      ['gemini-4-hydrogen', false, 'Default'],
      ['gemini-draft', true, undefined]
    ])
  })

  it('is an item after a list could not be read', () => {
    expect(checked({ kind: 'failed', sentence: 'No answer.', canRetry: true })).toEqual(['gemini-draft'])
  })

  it('is an item, with the note that the list does not hold it, after an answer that no longer lists it', () => {
    const answer: ModelListState = { kind: 'listed', models: ['gemini-zeta'] }
    expect(checked(answer)).toEqual(['gemini-draft'])
    expect(rows(answer)[1]).toEqual(['gemini-draft', true, "Not in Gemini's list"])
  })

  it('stands once, where the list holds it', () => {
    const answer: ModelListState = { kind: 'listed', models: ['gemini-draft', 'gemini-zeta'] }
    expect(rows(answer).filter(([name]) => name === 'gemini-draft')).toEqual([['gemini-draft', true, undefined]])
  })

  it('is not added twice when it is the default, or the name in use', () => {
    expect(rows(LIST_IDLE, { GEMINI_LAYOUT_MODEL: 'gemini-4-hydrogen' })).toEqual([
      ['gemini-4-hydrogen', true, 'Default']
    ])
    expect(rows(LIST_IDLE, { GEMINI_LAYOUT_MODEL: null })).toEqual([['gemini-4-hydrogen', true, 'Default']])
  })
})

describe('a long list, folded for the kind of the setting', () => {
  const view = settingOf(BLANK_MODELS, 'OPENAI_IMAGE_MODEL')
  const names = [
    'chat-latest',
    'gpt-4.1',
    'gpt-4.1-2025-04-14',
    'gpt-image-1',
    'gpt-image-1-mini',
    'tts-1',
    'whisper-1'
  ]
  const answer: ModelListState = { kind: 'listed', models: names }
  const labels = (drafts = {}, list: ModelListState = answer, expanded = false) =>
    modelItems(view, drafts, list, 'OpenAI', () => undefined, expanded).map((i) => i.label)

  it('shows the default, then the names that look right, then one last row that says how many there are', () => {
    expect(labels()).toEqual(['gpt-image-2.5-sunburst', 'gpt-image-1', 'gpt-image-1-mini', 'All 7 models'])
    const last = modelItems(view, {}, answer, 'OpenAI', () => undefined).at(-1)
    expect(last).toMatchObject({ keepsOpen: true, separatorBefore: true })
  })

  it('runs the expand callback, and not the choice, when that row is chosen', () => {
    const chosen: (string | null)[] = []
    let expanded = 0
    const row = modelItems(
      view,
      {},
      answer,
      'OpenAI',
      (name) => chosen.push(name),
      false,
      () => (expanded += 1)
    ).at(-1)
    row?.onSelect()
    expect([chosen, expanded]).toEqual([[], 1])
  })

  it('shows every name once expanded: a first row to fold again, the likely ones, then the rest in the order listed', () => {
    expect(labels({}, answer, true)).toEqual([
      'gpt-image-2.5-sunburst',
      'Only the 2 that fit',
      'gpt-image-1',
      'gpt-image-1-mini',
      'chat-latest',
      'gpt-4.1',
      'gpt-4.1-2025-04-14',
      'tts-1',
      'whisper-1'
    ])
  })

  it('puts the way back first among the names, keeps the menu open, and hands the focus over both ways', () => {
    const shown = modelItems(view, {}, answer, 'OpenAI', () => undefined, false)
    const all = modelItems(view, {}, answer, 'OpenAI', () => undefined, true)
    const back = all.find((i) => i.label === 'Only the 2 that fit')
    expect(all.indexOf(back!)).toBe(1)
    expect(back).toMatchObject({ keepsOpen: true, separatorBefore: true, takesFocusFrom: 'All 7 models' })
    expect(shown.at(-1)).toMatchObject({ label: 'All 7 models', takesFocusFrom: 'Only the 2 that fit' })
  })

  it('runs the fold callback, and not the choice, when the way back is chosen', () => {
    const chosen: (string | null)[] = []
    let folded = 0
    const row = modelItems(
      view,
      {},
      answer,
      'OpenAI',
      (name) => chosen.push(name),
      true,
      () => undefined,
      () => (folded += 1)
    ).find((i) => i.keepsOpen)
    row?.onSelect()
    expect([chosen, folded]).toEqual([[], 1])
  })

  it('says "fits" for one name and "fit" for two in the way-back row', () => {
    const one: ModelListState = { kind: 'listed', models: ['gpt-image-1', 'chat-latest'] }
    expect(labels({}, one, true)).toContain('Only the 1 that fits')
    expect(labels({}, one, false)).toContain('All 2 models')
    expect(labels({}, answer, true)).toContain('Only the 2 that fit')
  })

  it('offers no way back when nothing was folded away', () => {
    const all: ModelListState = { kind: 'listed', models: ['gpt-image-1', 'gpt-image-1-mini'] }
    expect(labels({}, all, true).some((l) => l.startsWith('Only the'))).toBe(false)
  })

  it('keeps the name in use and a name chosen on top, whatever they look like', () => {
    const inUse = settingOf(savedIn(BLANK_MODELS, 'OPENAI_IMAGE_MODEL', 'whisper-1'), 'OPENAI_IMAGE_MODEL')
    const first = (v: typeof view, drafts = {}) =>
      modelItems(v, drafts, answer, 'OpenAI', () => undefined).map((i) => [i.label, i.checked])
    expect(first(inUse).slice(0, 2)).toEqual([
      ['gpt-image-2.5-sunburst', false],
      ['whisper-1', true]
    ])
    expect(first(view, { OPENAI_IMAGE_MODEL: 'gpt-4.1' }).slice(0, 2)).toEqual([
      ['gpt-image-2.5-sunburst', false],
      ['gpt-4.1', true]
    ])
    expect(labels({ OPENAI_IMAGE_MODEL: 'gpt-4.1' }).filter((l) => l === 'gpt-4.1')).toHaveLength(1)
  })

  it('shows every name, with no last row, when none looks like the kind or all do', () => {
    const none: ModelListState = { kind: 'listed', models: ['chat-latest', 'whisper-1'] }
    expect(labels({}, none)).toEqual(['gpt-image-2.5-sunburst', 'chat-latest', 'whisper-1'])
    const all: ModelListState = { kind: 'listed', models: ['gpt-image-1', 'gpt-image-1-mini'] }
    expect(labels({}, all)).toEqual(['gpt-image-2.5-sunburst', 'gpt-image-1', 'gpt-image-1-mini'])
  })

  it('says both numbers in plain words, and keeps the usual sentence when every name looks right', () => {
    const line = (list: ModelListState, v = view) => listLine({ ...v, listable: true }, list, 'OpenAI')?.text
    expect(line(answer)).toBe('OpenAI lists 7 models. 2 look like picture models.')
    expect(line({ kind: 'listed', models: ['gpt-image-1', 'chat-latest'] })).toBe(
      'OpenAI lists 2 models. 1 looks like a picture model.'
    )
    expect(line({ kind: 'listed', models: ['chat-latest', 'whisper-1'] })).toBe(
      'OpenAI lists 2 models. None look like picture models.'
    )
    expect(line({ kind: 'listed', models: ['gpt-image-1', 'gpt-image-1-mini'] })).toBe(
      'OpenAI lists 2 models that fit here.'
    )
    const language = settingOf(BLANK_MODELS, 'OPENAI_LAYOUT_MODEL')
    expect(line(answer, language)).toBe('OpenAI lists 7 models. 2 look like language models.')
  })
})
