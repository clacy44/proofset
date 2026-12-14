import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { ModelPick, type ModelPickProps } from './ModelPick'
import { LIST_IDLE, MODELS_IDLE } from './modelsModel'
import { BLANK_MODELS, savedIn, settingOf, withSetting } from './modelsTesting'

const none = () => undefined
const LONG = 'gemini-4-hydrogen-pro-preview-0425-with-a-name-that-is-longer-than-the-button-can-be'
const listable = settingOf(withSetting(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', { listable: true }), 'GEMINI_LAYOUT_MODEL')
const html = (over: Partial<ModelPickProps> = {}) =>
  renderToStaticMarkup(
    <ModelPick
      view={listable}
      drafts={{}}
      list={LIST_IDLE}
      phase={MODELS_IDLE}
      busy={false}
      onChoose={none}
      onAsk={none}
      {...over}
    />
  )

describe('a model setting', () => {
  it('reads the name in use on its button, in the mono face, with Default beside it when it is the default', () => {
    const out = html()
    expect(out).toContain('<span class="model-pick-name">gemini-4-hydrogen</span>')
    expect(out).toContain('<span class="model-pick-mark">Default</span>')
    expect(out).toContain('aria-label="Language model: gemini-4-hydrogen, the default"')
    expect(out).toContain('Language model')
  })

  it('reads a name that is not the default with no mark', () => {
    const view = settingOf(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', 'gemini-test-1'), 'GEMINI_LAYOUT_MODEL')
    const out = html({ view })
    expect(out).toContain('<span class="model-pick-name">gemini-test-1</span>')
    expect(out).not.toContain('model-pick-mark')
    expect(out).toContain('aria-label="Language model: gemini-test-1"')
  })

  it('holds a long name whole, in the button and in its name, with nothing to cut it', () => {
    const view = settingOf(savedIn(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL', LONG), 'GEMINI_LAYOUT_MODEL')
    const out = html({ view })
    expect(LONG.length).toBeGreaterThan(60)
    expect(out).toContain('<span class="model-pick-name">' + LONG + '</span>')
    expect(out).toContain('aria-label="Language model: ' + LONG + '"')
    expect(out).not.toContain('\u2026')
  })

  it('says before asking that the list comes when it is opened, with Refresh, when a key can be used', () => {
    const out = html()
    expect(out).toContain('role="status"')
    expect(out).toContain('Gemini&#x27;s models are listed when you open this list.')
    expect(out).toContain('>Refresh<')
  })

  it('says where to save a key, with no Refresh, when none can be used', () => {
    const out = html({ view: settingOf(BLANK_MODELS, 'GEMINI_LAYOUT_MODEL') })
    expect(out).toContain('Save a Gemini key in Provider keys to list Gemini&#x27;s models.')
    expect(out).not.toContain('Refresh')
  })

  it('has a disabled button and no list line when the studio cannot change it', () => {
    const out = html({ view: { ...listable, editable: false } })
    expect(out).toMatch(/<button[^>]*aria-haspopup="menu"[^>]*disabled/)
    expect(out).not.toContain('model-list')
    expect(out).not.toContain('Refresh')
  })

  it('has a disabled button and Refresh while a request runs', () => {
    const out = html({ busy: true })
    expect(out).toMatch(/<button[^>]*aria-haspopup="menu"[^>]*disabled/)
    expect(out).toMatch(/<button[^>]*disabled[^>]*>Refresh</)
  })
})
