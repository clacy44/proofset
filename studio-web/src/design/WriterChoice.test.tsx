import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { GEMINI_OFF, GEMINI_ON, OPENAI_OFF, OPENAI_ON } from '../shared/pickerTesting'
import { WriterChoice, type WriterChoiceProps } from './WriterChoice'

const none = () => undefined
const html = (over: Partial<WriterChoiceProps> = {}) =>
  renderToStaticMarkup(
    <WriterChoice
      canAsk
      provider="gemini"
      model="gemini-4-hydrogen"
      providers={[GEMINI_ON, OPENAI_OFF]}
      onChoose={none}
      {...over}
    />
  )

describe('who writes the designs, beside the action', () => {
  it('is the quiet line of today with one key', () => {
    expect(html()).toBe('<span class="lm-writer">Gemini \u00b7 gemini-4-hydrogen</span>')
    expect(html({ providers: [GEMINI_OFF, OPENAI_ON], provider: 'openai', model: 'gpt-6.2-sol' })).toBe(
      '<span class="lm-writer">OpenAI \u00b7 gpt-6.2-sol</span>'
    )
  })

  it('is the quiet line while the providers are being read', () => {
    expect(html({ providers: undefined })).toBe('<span class="lm-writer">Gemini \u00b7 gemini-4-hydrogen</span>')
  })

  it('says why not, in the same span, when a design cannot be asked for', () => {
    expect(html({ canAsk: false, reason: 'Needs a Gemini key', providers: [GEMINI_ON, OPENAI_ON] })).toBe(
      '<span class="lm-writer">Needs a Gemini key</span>'
    )
  })

  it('is the picker, and no quiet line, with both keys', () => {
    const out = html({ providers: [GEMINI_ON, OPENAI_ON] })
    expect(out).not.toContain('lm-writer')
    expect(out).toContain('aria-label="Gemini \u00b7 gemini-4-hydrogen, writes these designs"')
  })

  it('shows the provider that was picked, and waits while a request starts', () => {
    const out = html({ providers: [GEMINI_ON, OPENAI_ON], chosen: 'openai', disabled: true })
    expect(out).toContain('OpenAI \u00b7 gpt-6.2-sol')
    expect(out).toMatch(/<button[^>]*disabled/)
  })
})
