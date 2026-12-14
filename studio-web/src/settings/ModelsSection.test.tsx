import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { ModelSettingsView } from '../api/models'
import { DeliverySectionView } from './DeliverySection'
import { DELIVERY_IDLE } from './deliveryModel'
import { ModelsSectionView, type ModelLists, type ModelsSectionViewProps } from './ModelsSection'
import { MODELS_IDLE, type ModelsPhase } from './modelsModel'
import { BLANK_MODELS, savedIn, withSetting } from './modelsTesting'

const none = () => undefined
const idle = { designs: MODELS_IDLE, gemini: MODELS_IDLE, openai: MODELS_IDLE }
const html = (view: ModelSettingsView | undefined, over: Partial<ModelsSectionViewProps> = {}) =>
  renderToStaticMarkup(
    <ModelsSectionView
      view={view}
      onRetry={none}
      drafts={{}}
      phases={idle}
      onDraft={none}
      onSave={none}
      lists={{}}
      onAsk={none}
      {...over}
    />
  )
const inputs = (out: string) => out.match(/<input[^>]*>/g) ?? []
const wells = (out: string) => out.split('<section class="key-sec"').slice(1)

describe('the Models part, while the studio is read', () => {
  it('shows its heading and sentence, then the reading line', () => {
    const out = html(undefined)
    expect(out).toContain('>Models<')
    expect(out).toContain('Which models Proofset asks, and how long they think.')
    expect(out).toMatch(/<p class="settings-reading" role="status">.*Reading the settings/s)
    expect(out).not.toContain('key-sec')
  })

  it('says the read failed, with the studio sentence and a way to try again', () => {
    const out = html(undefined, { error: 'Proofset could not be reached.' })
    expect(out).toContain('The settings could not be read. Proofset could not be reached.')
    expect(out).toContain('>Try again<')
    expect(out).not.toContain('Reading the settings')
  })
})

describe('the three wells', () => {
  const out = html(BLANK_MODELS)

  it('are Designs, Gemini and OpenAI, each with its own settings', () => {
    const [designs, gemini, openai] = wells(out)
    expect(wells(out)).toHaveLength(3)
    expect(designs).toContain('>Designs<')
    for (const word of ['Written by', 'Look at each design', 'Record only', 'Gemini', 'OpenAI'])
      expect(designs).toContain(word)
    expect(gemini).toContain('>Gemini<')
    for (const word of ['Language model', 'Thinking effort', 'Picture model', 'Extra high'])
      expect(gemini).toContain(word)
    expect(openai).toContain('>OpenAI<')
    expect(openai).toContain('Translations always use Gemini.')
    expect(openai).toContain('Looks always reason low.')
  })

  it('draw a model name as a list button in the mono face, with the default marked, and no field to type in', () => {
    const [, gemini] = wells(out)
    expect(inputs(out)).toHaveLength(0)
    // the same search finds the fields of the Delivery webhook part
    const delivery = renderToStaticMarkup(
      <DeliverySectionView
        view={{ configured: false, editable: true }}
        phase={DELIVERY_IDLE}
        replacing={false}
        address=""
        onAddress={none}
        secret=""
        onSecret={none}
        onSave={none}
        onTest={none}
        onReplace={none}
        onCancelReplace={none}
        onRemove={none}
      />
    )
    expect(inputs(delivery)).toHaveLength(2)
    expect(gemini?.split('class="mm model-pick"')).toHaveLength(3)
    expect(gemini).toContain('<span class="model-pick-name">gemini-4-hydrogen</span>')
    expect(gemini).toContain('<span class="model-pick-name">gemini-nano-banana-2.1</span>')
    expect(gemini?.split('<span class="model-pick-mark">Default</span>')).toHaveLength(3)
    expect(gemini).toContain('aria-label="Language model: gemini-4-hydrogen, the default"')
    expect(gemini).toContain('aria-label="Picture model: gemini-nano-banana-2.1, the default"')
    expect(gemini).toContain('aria-haspopup="menu"')
    expect(gemini).not.toContain('Default: ')
  })

  it('show the name in use, with no mark when it is not the default', () => {
    const [, gemini] = wells(html(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', 'gemini-test-1')))
    expect(gemini).toContain('<span class="model-pick-name">gemini-test-1</span>')
    expect(gemini).toContain('aria-label="Language model: gemini-test-1"')
    expect(gemini?.split('model-pick-mark')).toHaveLength(2)
  })

  it('show the name chosen and not saved yet, and a request to choose when the studio holds a name it cannot use', () => {
    const chosen = html(BLANK_MODELS, { drafts: { GEMINI_LAYOUT_MODEL: 'gemini-test-2' } })
    expect(wells(chosen)[1]).toContain('<span class="model-pick-name">gemini-test-2</span>')
    const broken = withSetting(BLANK_MODELS, 'OPENAI_IMAGE_MODEL', {
      source: 'file',
      effective: undefined,
      problem: 'OPENAI_IMAGE_MODEL is set to something that is not a model name.'
    })
    const [, , openai] = wells(html(broken))
    expect(openai).toContain('<span class="model-pick-name">Choose a model</span>')
    expect(openai).toContain('aria-label="Picture model: Choose a model"')
    expect(openai).toContain(
      '<p class="key-note key-note-warn">OPENAI_IMAGE_MODEL is set to something that is not a model name.</p>'
    )
  })

  it('show what is in effect as the chosen word', () => {
    const [designs] = wells(html(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_LOOK', 'record')))
    expect(designs).toMatch(/data-value="record"[^>]*>|aria-pressed="true"[^>]*data-value="record"/)
    expect(designs).toMatch(/aria-pressed="true"[^>]*data-value="record"/)
    expect(designs).toMatch(/aria-pressed="true"[^>]*data-value="gemini"/)
  })

  it('leave no word chosen when the studio holds one that is not usable', () => {
    const view = withSetting(BLANK_MODELS, 'GEMINI_LAYOUT_LOOK', {
      source: 'file',
      effective: 'off',
      problem: 'GEMINI_LAYOUT_LOOK is set to a word that is not on, record or off, so no look is made.'
    })
    const [designs] = wells(
      html({
        settings: view.settings.map((s) => (s.setting === 'GEMINI_LAYOUT_LOOK' ? { ...s, effective: undefined } : s))
      })
    )
    expect(designs).toContain('data-unset')
    expect(designs).toContain(
      '<p class="key-note key-note-warn">GEMINI_LAYOUT_LOOK is set to a word that is not on, record or off, so no look is made.</p>'
    )
  })
})

describe('Use default', () => {
  it('is offered only for a choice among words that the settings file holds', () => {
    expect(html(BLANK_MODELS)).not.toContain('Use default')
    const out = html(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_THINKING', 'high'))
    expect(out.split('>Use default<')).toHaveLength(2)
    expect(wells(out)[1]).toContain('>Use default<')
    expect(wells(out)[0]).not.toContain('Use default')
  })

  it('is not offered under a model name, whose list holds the default', () => {
    expect(html(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', 'gemini-test-1'))).not.toContain('Use default')
  })

  it('goes once the reset is waiting for Save, and the help says what Save will do', () => {
    const out = html(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_THINKING', 'high'), {
      drafts: { GEMINI_LAYOUT_THINKING: null }
    })
    expect(out).not.toContain('Use default')
    expect(out).toContain('Goes back to the default when you save.')
  })

  it('shows the default as the name of a model setting that is waiting to go back to it', () => {
    const out = html(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', 'gemini-test-1'), {
      drafts: { GEMINI_LAYOUT_MODEL: null }
    })
    expect(wells(out)[1]).toContain('aria-label="Language model: gemini-4-hydrogen, the default"')
    expect(out).not.toContain('Goes back to the default when you save.')
  })
})

describe('a setting from the environment', () => {
  const view = withSetting(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', {
    source: 'environment',
    editable: false,
    value: 'gemini-env-1',
    effective: 'gemini-env-1',
    listable: true
  })
  const out = html(view)

  it('shows its name on a button that cannot be pressed, with its sentence, no list line and no Use default', () => {
    const gemini = wells(out)[1] ?? ''
    expect(gemini).toMatch(/<button[^>]*aria-label="Language model: gemini-env-1"[^>]*disabled/)
    expect(gemini).toContain('<span class="model-pick-name">gemini-env-1</span>')
    expect(gemini).toContain(
      'Set by the environment variable GEMINI_LAYOUT_MODEL, which Proofset reads before its settings file. Change the variable and restart Proofset to change it.'
    )
    expect(gemini.split('class="model-list"')).toHaveLength(2)
    expect(out).not.toContain('Use default')
  })

  it('leaves the other settings of its well to be changed', () => {
    const gemini = wells(out)[1] ?? ''
    expect(gemini).toMatch(
      /<button[^>]*aria-label="Picture model: gemini-nano-banana-2.1, the default"(?![^>]*disabled)/
    )
    expect(gemini).toContain('>Save<')
  })
})

describe('a studio that cannot change settings here', () => {
  const reason = 'This studio was started without a settings file, so its keys cannot be changed here.'
  const locked: ModelSettingsView = {
    lockedReason: reason,
    settings: BLANK_MODELS.settings.map((s) => ({ ...s, editable: false, listable: true }))
  }
  const out = html(locked)

  it('shows the reason once, under the sentence of the part', () => {
    expect(out.split(reason)).toHaveLength(2)
    expect(out).toContain('<p class="key-note">' + reason + '</p>')
  })

  it('has no Save and no Use default, no list line, every list button and every option disabled', () => {
    expect(out).not.toContain('>Save<')
    expect(out).not.toContain('Use default')
    expect(out).not.toContain('model-list')
    expect(out).not.toContain('>Refresh<')
    expect(inputs(out)).toHaveLength(0)
    const picks = out.match(/<button[^>]*aria-haspopup="menu"[^>]*>/g) ?? []
    expect(picks).toHaveLength(4)
    for (const pick of picks) expect(pick).toContain('disabled')
    const buttons = out.match(/<button[^>]*data-value[^>]*>/g) ?? []
    expect(buttons.length).toBeGreaterThan(0)
    for (const button of buttons) expect(button).toContain('disabled')
  })
})

describe('Save', () => {
  it('is disabled with no change, and can be pressed once something was changed', () => {
    expect(wells(html(BLANK_MODELS))[1]).toMatch(/<button[^>]*type="submit"[^>]*disabled/)
    const changed = html(BLANK_MODELS, { drafts: { GEMINI_LAYOUT_MODEL: 'gemini-test-2' } })
    expect(wells(changed)[1]).not.toMatch(/<button[^>]*type="submit"[^>]*disabled/)
    expect(wells(changed)[2]).toMatch(/<button[^>]*type="submit"[^>]*disabled/)
  })

  it('is disabled while the well saves, with its list buttons and Refresh disabled and its options disabled', () => {
    const saving: ModelsPhase = { kind: 'saving' }
    const view = withSetting(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', { listable: true })
    const out = html(view, {
      drafts: { GEMINI_LAYOUT_MODEL: 'gemini-test-2' },
      phases: { ...idle, gemini: saving }
    })
    const [designs, gemini] = wells(out)
    expect(gemini).toMatch(/<button[^>]*type="submit"[^>]*disabled/)
    expect(gemini).toContain('Saving\u2026')
    for (const pick of gemini?.match(/<button[^>]*aria-haspopup="menu"[^>]*>/g) ?? [])
      expect(pick).toContain('disabled')
    expect(gemini).toMatch(/<button[^>]*disabled[^>]*>Refresh</)
    expect(designs).not.toContain('Saving')
  })

  it('says it was saved in a status line that can take the focus by script', () => {
    const out = html(BLANK_MODELS, { phases: { ...idle, openai: { kind: 'saved' } } })
    expect(wells(out)[2]).toMatch(
      /<p class="key-live" role="status" aria-live="polite" tabindex="-1"[^>]*><span>Saved\. Used from the next request\.<\/span>/
    )
    expect(wells(out)[1]).toMatch(/<p class="key-live" role="status" aria-live="polite" tabindex="-1"[^>]*><\/p>/)
  })
})

describe('a failed save', () => {
  it('puts a refusal that names a field under that field', () => {
    const phase: ModelsPhase = {
      kind: 'failed',
      message:
        'A model name is lower-case letters, digits, dots and hyphens, starts with a letter or a digit, and has at most 64 characters.',
      setting: 'GEMINI_LAYOUT_MODEL',
      reached: true
    }
    const gemini = wells(html(BLANK_MODELS, { phases: { ...idle, gemini: phase } }))[1] ?? ''
    expect(gemini).toContain('<p class="key-note key-note-warn">' + phase.message + '</p>')
    expect(gemini).not.toContain('The models were not saved.')
  })

  it('puts any other refusal in a notice with the studio sentence, and says what was not done only when it was not reached', () => {
    const sentence =
      "The model settings could not be saved: Proofset's settings file could not be written. Nothing was changed."
    const notice = html(BLANK_MODELS, {
      phases: { ...idle, gemini: { kind: 'failed', message: sentence, reached: true } }
    })
    expect(notice).toContain(sentence.replace("'", '&#x27;'))
    const gone = html(BLANK_MODELS, { phases: { ...idle, gemini: { kind: 'failed', message: 'x', reached: false } } })
    expect(gone).toContain('The models were not saved. Proofset could not be reached.')
  })
})

describe('the list of a model setting', () => {
  const listable = (name: string) => withSetting(BLANK_MODELS, name, { listable: true })
  const language = (view: ModelSettingsView, lists: ModelsSectionViewProps['lists'] = {}) =>
    wells(html(view, { lists }))[1] ?? ''
  const lineOf = (well: string) => well.match(/<p class="model-list"[^>]*>.*?<\/p>/s)?.[0] ?? ''

  it('says before asking that the list comes when it is opened, and offers Refresh', () => {
    const line = lineOf(language(listable('GEMINI_LAYOUT_MODEL')))
    expect(line).toContain('role="status"')
    expect(line).toContain('Gemini&#x27;s models are listed when you open this list.')
    expect(line).toContain('>Refresh<')
    expect(line).not.toContain('key-note-warn')
  })

  it('says where to save a key when none can be used, with no Refresh', () => {
    const gemini = language(BLANK_MODELS)
    const line = lineOf(gemini)
    expect(line).toContain('Save a Gemini key in Provider keys to list Gemini&#x27;s models.')
    expect(line).not.toContain('Refresh')
    expect(lineOf(wells(html(BLANK_MODELS))[2] ?? '')).toContain(
      'Save a OpenAI key in Provider keys to list OpenAI&#x27;s models.'
    )
  })

  it('shows a spinner and the asking words while asking, with no Refresh', () => {
    const line = lineOf(language(listable('GEMINI_LAYOUT_MODEL'), { GEMINI_LAYOUT_MODEL: { kind: 'asking' } }))
    expect(line).toContain('Asking Gemini for its models\u2026')
    expect(line).toContain('<span class="spin"')
    expect(line).not.toContain('Refresh')
  })

  it('counts the models that fit once they were listed, and keeps Refresh', () => {
    const lists: ModelLists = { GEMINI_LAYOUT_MODEL: { kind: 'listed', models: ['a', 'b', 'c'] } }
    const line = lineOf(language(listable('GEMINI_LAYOUT_MODEL'), lists))
    expect(line).toContain('Gemini lists 3 models that fit here.')
    expect(line).toContain('>Refresh<')
  })

  it('gives the studio sentence in the warning tone when asking failed, with Refresh unless asking again cannot help', () => {
    const sentence =
      'Gemini refused the saved key, so only the default and the model in use are listed. Check the key in Provider keys.'
    const retry = { GEMINI_LAYOUT_MODEL: { kind: 'failed', sentence, canRetry: true } } as const
    const line = lineOf(language(listable('GEMINI_LAYOUT_MODEL'), retry))
    expect(line).toContain('<span class="model-list-text key-note-warn">' + sentence + '</span>')
    expect(line).toContain('>Refresh<')
    const stop = { GEMINI_LAYOUT_MODEL: { kind: 'failed', sentence, canRetry: false } } as const
    expect(lineOf(language(listable('GEMINI_LAYOUT_MODEL'), stop))).not.toContain('Refresh')
  })

  it('keeps the list of one setting apart from the other', () => {
    const lists: ModelLists = { GEMINI_IMAGE_MODEL: { kind: 'listed', models: ['gemini-flash-image'] } }
    const view = withSetting(listable('GEMINI_LAYOUT_MODEL'), 'GEMINI_IMAGE_MODEL', { listable: true })
    const gemini = language(view, lists)
    expect(gemini).toContain('Gemini lists 1 model that fits here.')
    expect(gemini).toContain('Gemini&#x27;s models are listed when you open this list.')
  })
})
