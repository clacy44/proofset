import { readdirSync, readFileSync } from 'node:fs'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'
import { KEY_PROVIDERS } from '../api/keys'
import { SettingsDialog } from './SettingsDialog'
import { KeySectionView, type KeySectionViewProps } from './KeySection'
import {
  ACCEPTED,
  fromEnvironment,
  fromEnvironmentUnusable,
  GEMINI,
  OPENAI,
  PHOTOROOM,
  REFUSED,
  saved,
  UNREACHED
} from './testing'
import { IDLE, type Phase } from './settingsModel'
import { saveAndCheck, removeSavedKey, type KeyApi, type FlowHooks } from './settingsFlow'

const none = () => undefined
const html = (view: KeySectionViewProps['view'], over: Partial<KeySectionViewProps> = {}) =>
  renderToStaticMarkup(
    <KeySectionView
      view={view}
      phase={IDLE}
      replacing={false}
      value=""
      onValue={none}
      onSave={none}
      onCheck={none}
      onReplace={none}
      onCancelReplace={none}
      onRemove={none}
      {...over}
    />
  )
const field = (out: string) => /<input[^>]*>/.exec(out)?.[0] ?? ''

describe('the key field', () => {
  it('is a password input that no autofill or password manager is asked to keep, with no name and no value', () => {
    const input = field(html(GEMINI))
    expect(input).toContain('type="password"')
    expect(input).toMatch(/autoComplete="off"/i)
    expect(input).toContain('spellCheck="false"')
    expect(input).toMatch(/autoCapitalize="off"/i)
    expect(input).toContain('data-1p-ignore')
    expect(input).toContain('data-lpignore="true"')
    expect(input).not.toMatch(/\sname=/)
    expect(input).not.toMatch(/value="[^"]+"/)
    // the form that holds it does not offer to remember either, and the field shows no count of characters
    expect(html(GEMINI)).toMatch(/<form[^>]*autoComplete="off"/i)
    expect(html(GEMINI)).not.toContain('class="cnt')
  })
})

describe('each section, from what the studio reports', () => {
  it('a provider with no key: the status, what the key is for, the field and Save and check', () => {
    const out = html(GEMINI)
    expect(out).toContain('Not set up')
    expect(out).toContain('Designs, translations and pictures made with Gemini use this key.')
    expect(out).toContain('Gemini API key')
    expect(out).toContain('Paste the key. It goes to Proofset on this computer once and is not shown again.')
    expect(out).toContain('Save and check')
    expect(out).not.toContain('Remove')
    expect(html(OPENAI)).toContain('OpenAI API key')
  })

  it('a saved key: Key saved, Check, Replace and Remove, and no field until Replace', () => {
    const out = html(saved(GEMINI))
    expect(out).toContain('Key saved')
    for (const word of ['Check', 'Replace', 'Remove']) expect(out).toContain('>' + word + '<')
    expect(out).not.toContain('<input')
    const replacing = html(saved(GEMINI), { replacing: true })
    expect(replacing).toContain('<input')
    expect(replacing).toContain('Save and check')
    expect(replacing).toContain('>Cancel<')
    expect(replacing).not.toContain('>Remove<')
  })

  it('a saved key that cannot be used says so, opens the field and offers Remove', () => {
    const out = html({ ...saved(GEMINI), usable: false })
    expect(out).toContain('Key cannot be used')
    expect(out).toContain(
      'The saved key has a character a key cannot have (a space, a curly quote or an invisible character, often from copying it). Replace it.'
    )
    expect(out).toContain('<input')
    expect(out).toContain('>Remove<')
  })

  it('a key from the environment has no field, no Save and no Remove, only Check, and names the variable and the file', () => {
    const out = html(fromEnvironment(OPENAI, true))
    expect(out).toContain('Set outside Proofset')
    expect(out).toContain('Set by the environment variable OPENAI_API_KEY.')
    expect(out).toContain('The settings file also holds an OpenAI key, which is not used while the variable is set.')
    expect(out).toContain('>Check<')
    for (const absent of ['<input', 'Save and check', 'Remove', 'Replace']) expect(out).not.toContain(absent)
    expect(html(fromEnvironment(OPENAI, false))).not.toContain('also holds')
  })

  it('a key from the environment that cannot be used says which variable to correct, in the line style of the other notes', () => {
    const out = html(fromEnvironmentUnusable(OPENAI))
    expect(out).toContain(
      '<p class="key-note key-note-warn">The environment variable OPENAI_API_KEY holds a character a key cannot have. Correct the variable and restart Proofset.</p>'
    )
    expect(out).toContain('Set outside Proofset')
    expect(out).toContain('Set by the environment variable OPENAI_API_KEY.')
    // nothing to change here and nothing to check: the key cannot be sent
    for (const absent of ['<input', 'Save and check', 'Remove', 'Replace', '>Check<']) expect(out).not.toContain(absent)
    // a usable environment key, and a file key that cannot be used, do not get this sentence
    expect(html(fromEnvironment(OPENAI))).not.toContain('holds a character')
    expect(html({ ...saved(OPENAI), usable: false })).not.toContain('holds a character')
  })

  it('a studio that cannot change keys shows its reason and no field', () => {
    const reason =
      'Keys cannot be saved here: the settings file is inside a folder the studio stores, serves or starts from. Start the studio from another folder.'
    const out = html({ ...GEMINI, editable: false, lockedReason: reason })
    expect(out).toContain('Cannot be changed here')
    expect(out).toContain(reason)
    for (const absent of ['<input', 'Save and check', 'Remove']) expect(out).not.toContain(absent)
  })
})

describe('the three provider keys', () => {
  const views = [PHOTOROOM, GEMINI, OPENAI]
  const ordered = KEY_PROVIDERS.map((p) => views.find((v) => v.provider === p)!)
  const out = ordered.map((v) => html(v)).join('')

  it('are three sections, Gemini then OpenAI then Photoroom', () => {
    expect(out.match(/class="key-sec/g)).toHaveLength(3)
    const at = ['Gemini API key', 'OpenAI API key', 'Photoroom API key'].map((label) => out.indexOf(label))
    expect(at.every((i) => i >= 0)).toBe(true)
    expect([...at].sort((a, b) => a - b)).toEqual(at)
  })

  it('show the Photoroom key as not set up, with what it is used for', () => {
    const photoroom = html(PHOTOROOM)
    expect(photoroom).toContain('Not set up')
    expect(photoroom).toContain('Photoroom API key')
    expect(photoroom).toContain('each uses one image of the Photoroom account, and Check uses none.')
  })
})

describe('the line under the buttons', () => {
  const v = saved(GEMINI, 3)
  const live = (phase: Phase, view = v) => /<p class="key-live[^"]*"[^>]*>(.*?)<\/p>/.exec(html(view, { phase }))
  const text = (phase: Phase, view = v) => (live(phase, view)?.[1] ?? '').replace(/<[^>]+>/g, '')

  it('is a polite status that says what is happening and what the studio answered', () => {
    expect(html(v)).toMatch(/<p class="key-live"[^>]*role="status"[^>]*aria-live="polite"/)
    expect(text({ kind: 'saving' })).toBe('Saving\u2026')
    expect(text({ kind: 'saved' })).toBe('Saved.')
    expect(text({ kind: 'checking' })).toBe('Asking Gemini whether it accepts the key\u2026')
    expect(text({ kind: 'removed' })).toBe('Removed.')
  })

  it('shows the three answers of a check in their tones, as the studio worded them', () => {
    const tones = [
      [ACCEPTED(v), 'key-live-ok'],
      [REFUSED(v), 'key-live-block'],
      [UNREACHED(v), 'key-live-warn']
    ] as const
    for (const [result, tone] of tones) {
      const out = html(v, { phase: { kind: 'checked', result } })
      expect(out).toContain(tone)
      expect(out).toContain(result.sentence)
    }
  })

  it('can take the focus by script but not by the Tab key, so the flow can move it there after a save', () => {
    expect(html(v)).toMatch(/<p class="key-live"[^>]*tabindex="-1"/i)
  })

  it('shows no answer of a check of an older key', () => {
    expect(text({ kind: 'checked', result: ACCEPTED(saved(GEMINI, 2)) })).toBe('')
  })

  it('puts a refusal of the key under the field and a failed save in a notice that says what was not done', () => {
    const refusal: Phase = {
      kind: 'failed',
      action: 'save',
      message: 'Paste the key first.',
      field: true,
      reached: true
    }
    const out = html(GEMINI, { phase: refusal })
    expect(out).toContain('aria-invalid="true"')
    expect(out).toContain('Paste the key first.')
    expect(out).not.toContain('The key was not saved.')
    const sentence =
      'The key could not be saved: Proofset&#x27;s settings file could not be written. Nothing was changed.'
    const notice = html(GEMINI, {
      phase: { kind: 'failed', action: 'save', message: sentence.replace('&#x27;', "'"), field: false, reached: true }
    })
    expect(notice).toContain(sentence)
    expect(notice).not.toContain('The key was not saved.')
    expect(notice).not.toContain('aria-invalid')
    const gone = html(GEMINI, { phase: { kind: 'failed', action: 'save', message: 'x', field: false, reached: false } })
    expect(gone).toContain('The key was not saved. Proofset could not be reached.')
  })

  it('keeps the buttons from being pressed while a request runs, and keeps Save from being pressed with nothing typed', () => {
    expect(html(saved(GEMINI), { phase: { kind: 'checking' } })).toMatch(/<button[^>]*disabled[^>]*>.*?Replace/s)
    expect(html(GEMINI)).toMatch(/<button[^>]*type="submit"[^>]*disabled/)
    expect(html(GEMINI, { value: 'x' })).not.toMatch(/<button[^>]*type="submit"[^>]*disabled/)
  })
})

describe('the dialog', () => {
  it('holds nothing while it is closed', () => {
    const out = renderToStaticMarkup(<SettingsDialog open={false} onClose={none} />)
    expect(out).toContain('<dialog')
    expect(out).not.toContain('Settings')
    expect(out).not.toContain('<input')
  })

  it('opens with its title, the provider keys heading and the sentence on what a saved key is', () => {
    const out = renderToStaticMarkup(<SettingsDialog open onClose={none} />)
    expect(out).toContain('<h3')
    expect(out).toContain('>Settings<')
    expect(out).toContain('Provider keys')
    expect(out).toContain(
      'A key you save is kept in Proofset&#x27;s settings file on this computer and is never shown again, not even in part.'
    )
    expect(out).toContain('Photoroom when you ask it to cut a product out.')
    expect(out).toContain('Reading the settings')
    expect(out).toContain('>Close<')
  })

  it('shows Provider keys, Models, Delivery webhook and Fonts, in that order', () => {
    const out = renderToStaticMarkup(<SettingsDialog open onClose={none} />)
    const at = ['>Provider keys<', '>Models<', '>Delivery webhook<', '>Fonts<'].map((heading) => out.indexOf(heading))
    expect(at.every((i) => i > 0)).toBe(true)
    expect([...at].sort((a, b) => a - b)).toEqual(at)
  })
})

describe('where the typed key may go', () => {
  const here = new URL('.', import.meta.url)
  const sources = [
    ...readdirSync(here)
      .filter((n) => /\.(ts|tsx)$/.test(n) && !/\.test\.|^testing\./.test(n))
      .map((n) => new URL(n, here)),
    new URL('../api/keys.ts', import.meta.url),
    new URL('../app/SettingsButton.tsx', import.meta.url)
  ]

  it('is written by no file of the dialog to storage, the console, an address or a cookie', () => {
    expect(sources.length).toBeGreaterThan(5)
    for (const url of sources) {
      const code = readFileSync(url, 'utf8')
      expect(code, url.pathname).not.toMatch(
        /localStorage|sessionStorage|indexedDB|document\.cookie|console\.|location\.|history\.|navigator\.|postMessage|BroadcastChannel/
      )
    }
  })

  it('is never written to storage or the console while a save, a check and a removal run', async () => {
    const spies = [
      vi.spyOn(console, 'log'),
      vi.spyOn(console, 'info'),
      vi.spyOn(console, 'warn'),
      vi.spyOn(console, 'error'),
      vi.spyOn(console, 'debug')
    ]
    const store = { setItem: vi.fn(), getItem: vi.fn(), removeItem: vi.fn() }
    vi.stubGlobal('localStorage', store)
    vi.stubGlobal('sessionStorage', store)
    const api: KeyApi = {
      saveKey: async () => saved(GEMINI),
      removeKey: async () => GEMINI,
      checkKey: async () => ACCEPTED(saved(GEMINI))
    }
    const hooks: FlowHooks = { phase: none, view: none }
    await saveAndCheck(api, 'gemini', 'fake-not-a-key-000000000000', hooks)
    await removeSavedKey(api, 'gemini', hooks)
    expect(store.setItem).not.toHaveBeenCalled()
    expect(spies.map((s) => s.mock.calls.length)).toEqual([0, 0, 0, 0, 0])
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })
})
