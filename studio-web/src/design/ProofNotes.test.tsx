import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { InfoTip } from '../ui'
import { ProofNotes, PROOF_WORDS } from './ProofNotes'

const html = (notes: string[], sizes = 17) => renderToStaticMarkup(<ProofNotes proof={{ sizes, notes }} />)

describe('what the check found at a design\u2019s sizes', () => {
  it('lists each sentence on a line of its own under a plain heading', () => {
    const out = html([
      'At 12 of 17 sizes: The plate is held away from the frame\u2019s edges.',
      'At 2 of 17 sizes the legal line is left out with copy at the limits: not enough room.'
    ])
    expect(out).toContain('What the check found at 17 sizes')
    expect(out.match(/role="listitem"/g)).toHaveLength(2)
    expect(out).toContain('At 12 of 17 sizes: The plate is held away from the frame\u2019s edges.')
    expect(out).not.toContain(PROOF_WORDS.none)
  })

  it('says there is nothing to report when the check found nothing', () => {
    const out = html([])
    expect(out).toContain('What the check found at 17 sizes')
    expect(out).toContain('Nothing to report at any size.')
    expect(out).not.toContain('role="list"')
  })

  it('shows the older per-size sentences as they are', () => {
    const old = 'Square social 1080\u00d71080 (square, en, campaign copy): badge is left out: too small for its words'
    const out = html([old])
    expect(out).toContain(old)
  })

  it('says the size in the singular for one', () => {
    expect(html([], 1)).toContain('What the check found at 1 size<')
  })

  it('says nothing for a design that was not checked at any size', () => {
    expect(html([], 0)).toBe('')
  })

  it('shows text only: a sentence with markup in it is not markup', () => {
    expect(html(['<b>bold</b>'])).toContain('&lt;b&gt;bold&lt;/b&gt;')
  })
})

describe('the card\u2019s count of sizes', () => {
  it('opens the same list from its own words', () => {
    const out = renderToStaticMarkup(
      <InfoTip label="17 sizes checked" text="17 sizes checked">
        <ProofNotes proof={{ sizes: 17, notes: ['One.'] }} />
      </InfoTip>
    )
    expect(out).toContain('aria-label="About 17 sizes checked"')
    expect(out).toContain('infotip-txt')
    expect(out).toMatch(/<button[^>]*>17 sizes checked<\/button>/)
    expect(out).toContain('One.')
  })
})
