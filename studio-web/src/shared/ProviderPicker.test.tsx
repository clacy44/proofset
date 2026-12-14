import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { ProviderPicker } from './ProviderPicker'
import { bothKeysSet, designChoiceOf, designOptions, PICKER_WORDS, pictureOptions } from './pickerModel'
import { GEMINI_OFF, GEMINI_ON, OPENAI_OFF, OPENAI_ON, PLACEHOLDER } from './pickerTesting'

const none = () => undefined

describe('when a person may choose', () => {
  it('only when both providers have a key', () => {
    expect(bothKeysSet([GEMINI_ON, OPENAI_ON, PLACEHOLDER])).toBe(true)
    expect(bothKeysSet([GEMINI_ON, OPENAI_OFF, PLACEHOLDER])).toBe(false)
    expect(bothKeysSet([GEMINI_OFF, OPENAI_ON, PLACEHOLDER])).toBe(false)
    expect(bothKeysSet([GEMINI_OFF, OPENAI_OFF, PLACEHOLDER])).toBe(false)
    expect(bothKeysSet([PLACEHOLDER])).toBe(false)
    expect(bothKeysSet(undefined)).toBe(false)
  })
})

describe('the providers that can write a design', () => {
  it('lists Gemini then OpenAI with the model each would use', () => {
    expect(designOptions([OPENAI_ON, PLACEHOLDER, GEMINI_ON])).toEqual([
      { id: 'gemini', name: 'Gemini', model: 'gemini-4-hydrogen', disabled: false },
      { id: 'openai', name: 'OpenAI', model: 'gpt-6.2-sol', disabled: false }
    ])
  })

  it('disables a provider whose model name cannot be used, and says where to change it', () => {
    const [gemini, openai] = designOptions([GEMINI_ON, { ...OPENAI_ON, designModel: undefined }])
    expect(gemini?.disabled).toBe(false)
    expect(openai).toEqual({
      id: 'openai',
      name: 'OpenAI',
      disabled: true,
      reason: 'Its model name cannot be used. Change it in Settings, Models.'
    })
    expect(openai?.reason).toBe(PICKER_WORDS.modelUnusable)
  })

  it('falls back from a picked provider that cannot be chosen to the one the studio writes with', () => {
    const list = [{ ...GEMINI_ON, writesLayouts: false }, { ...OPENAI_ON, writesLayouts: true }, PLACEHOLDER]
    expect(designChoiceOf(list)).toEqual({ id: 'openai', model: 'gpt-6.2-sol' })
    expect(designChoiceOf(list, 'gemini')).toEqual({ id: 'gemini', model: 'gemini-4-hydrogen' })
    const broken = [GEMINI_ON, { ...OPENAI_ON, designModel: undefined }, PLACEHOLDER]
    expect(designChoiceOf(broken, 'openai')).toEqual({ id: 'gemini', model: 'gemini-4-hydrogen' })
    const writerBroken = [
      { ...GEMINI_ON, designModel: undefined },
      { ...OPENAI_ON, writesLayouts: false }
    ]
    expect(designChoiceOf(writerBroken)).toEqual({ id: 'openai', model: 'gpt-6.2-sol' })
  })

  it('offers no choice with one key, or when no provider can be chosen', () => {
    expect(designChoiceOf([GEMINI_ON, OPENAI_OFF])).toBeUndefined()
    expect(designChoiceOf(undefined)).toBeUndefined()
    expect(
      designChoiceOf([
        { ...GEMINI_ON, designModel: undefined },
        { ...OPENAI_ON, designModel: undefined }
      ])
    ).toBeUndefined()
  })
})

describe('the providers that can make a picture', () => {
  it('keeps the order of today\u2019s menu and gives the stand-in no model', () => {
    expect(pictureOptions([OPENAI_ON, PLACEHOLDER, GEMINI_ON]).map((o) => [o.id, o.model, o.disabled])).toEqual([
      ['openai', 'gpt-image-2.5-sunburst', false],
      ['placeholder', undefined, false],
      ['gemini', 'gemini-nano-banana-2.1', false]
    ])
    expect(pictureOptions([GEMINI_ON, OPENAI_OFF, PLACEHOLDER]).map((o) => o.id)).toEqual([
      'gemini',
      'placeholder',
      'openai'
    ])
    expect(pictureOptions([GEMINI_ON, OPENAI_OFF, PLACEHOLDER]).at(-1)).toMatchObject({
      disabled: true,
      reason: 'Not set up'
    })
  })
})

describe('the picker', () => {
  const html = (over: Partial<Parameters<typeof ProviderPicker>[0]> = {}) =>
    renderToStaticMarkup(
      <ProviderPicker
        purpose={PICKER_WORDS.designs}
        options={designOptions([GEMINI_ON, OPENAI_ON])}
        value="gemini"
        onChange={none}
        {...over}
      />
    )

  it('reads the line a person already knows on its button, and names what it is for', () => {
    const out = html()
    expect(out).toContain('Gemini \u00b7 gemini-4-hydrogen')
    expect(out).toContain('aria-label="Gemini \u00b7 gemini-4-hydrogen, writes these designs"')
    expect(out).toContain('aria-haspopup="menu"')
    expect(out).not.toContain('disabled')
  })

  it('stacks the provider over the whole model name, with no dot, and keeps the same accessible name', () => {
    const out = html({ stacked: true })
    expect(out).toContain('<span class="pp-line pp-stacked">')
    expect(out).toContain('<span class="pp-provider">Gemini</span>')
    expect(out).toContain('<span class="pp-model">gemini-4-hydrogen</span>')
    expect(out).not.toContain('pp-dot')
    expect(out).toContain('aria-label="Gemini \u00b7 gemini-4-hydrogen, writes these designs"')
  })

  it('keeps the one line with its dot when it is not stacked', () => {
    const out = html()
    expect(out).toContain('<span class="pp-line">')
    expect(out).toContain('pp-dot')
    expect(out).not.toContain('pp-stacked')
  })

  it('shows the stand-in by its name alone, for a picture', () => {
    const out = html({
      purpose: PICKER_WORDS.picture,
      options: pictureOptions([GEMINI_ON, OPENAI_ON, PLACEHOLDER]),
      value: 'placeholder'
    })
    expect(out).toContain('aria-label="Placeholder, makes this picture"')
    expect(out).not.toContain('\u00b7')
  })

  it('holds the provider and the whole model name on its button, with nothing to cut it', () => {
    const model = 'gemini-4-hydrogen-pro-preview-0425-a-name-of-sixty-and-more-characters'
    expect(model.length).toBeGreaterThan(60)
    const out = html({ options: designOptions([{ ...GEMINI_ON, designModel: model }, OPENAI_ON]) })
    expect(out).toContain(
      '<span class="pp-provider">Gemini<span class="pp-dot" aria-hidden="true">\u00b7</span></span>'
    )
    expect(out).toContain('<span class="pp-model">' + model + '</span>')
    expect(out).toContain('aria-label="Gemini \u00b7 ' + model + ', writes these designs"')
    expect(out).not.toContain('\u2026')
  })

  it('lets a model name break after a dot, so that a name longer than the button breaks only at a hyphen or a dot', () => {
    const out = html({ options: designOptions([{ ...GEMINI_ON, designModel: 'gemini-nano-banana-2.1' }, OPENAI_ON]) })
    expect(out).toContain('<span class="pp-model">gemini-nano-banana-2.<wbr/>1</span>')
  })

  it('is disabled when asked', () => {
    expect(html({ disabled: true })).toMatch(/<button[^>]*disabled/)
  })
})
