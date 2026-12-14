import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { InfoTip } from '../ui'
import { ProofNotes, PROOF_WORDS } from './ProofNotes'

const html = (notes: string[], sizes = 17) => renderToStaticMarkup(<ProofNotes proof={{ sizes, notes }} />)
/** What a reader of the markup would read: its tags taken away. */
const textOf = (markup: string) => markup.replace(/<[^>]*>/g, '').replaceAll('&#x27;', "'")
const notes = (markup: string) =>
  [...markup.matchAll(/<span class="lm-proof-note" role="listitem">((?:<span[^>]*>[^<]*<\/span>)+)<\/span>/g)].map(
    (m) => textOf(m[1]!)
  )

describe('what the check found at a design\u2019s sizes', () => {
  it('lists each sentence on a row of its own under a plain heading', () => {
    const out = html([
      'At 12 of 17 sizes: The plate is held away from the frame\u2019s edges.',
      'At 2 of 17 sizes the legal line is left out with copy at the limits: not enough room.'
    ])
    expect(out).toContain('What the check found at 17 sizes')
    expect(out.match(/role="listitem"/g)).toHaveLength(2)
    expect(notes(out)).toEqual([
      'At 12 of 17 sizes: The plate is held away from the frame\u2019s edges.',
      'At 2 of 17 sizes the legal line is left out with copy at the limits: not enough room.'
    ])
    expect(out).not.toContain(PROOF_WORDS.none)
  })

  it('says there is nothing to report when the check found nothing', () => {
    const out = html([])
    expect(out).toContain('What the check found at 17 sizes')
    expect(out).toContain('Nothing to report at any size.')
    expect(out).not.toContain('role="list"')
  })

  it('puts the size first with its pixels and the parts of its brackets, then the finding in ink and its reason after it', () => {
    const old = 'Square social 1080\u00d71080 (square, en, campaign copy): badge is left out: too small for its words'
    const out = html([old])
    expect(out).toContain('<span class="lm-proof-name">Square social</span>')
    expect(out).toContain('<span class="lm-proof-px">1080\u00d71080</span>')
    expect(out).toContain('<span class="lm-proof-tag">square</span><span class="lm-proof-tag">en</span>')
    expect(out).toContain('<span class="lm-proof-tag">campaign copy</span>')
    expect(out).toContain('<span class="lm-fnd-head">badge is left out</span>')
    expect(out).toContain('<span class="lm-fnd-why">too small for its words</span>')
    expect(notes(out)).toEqual([old])
  })

  it('counts no sizes with nothing to report: the notes cannot say which sizes were quiet', () => {
    const out = html([
      'Leaderboard 728\u00d790 (strip, en, limit copy): eyebrow is left out: this layout has no place for the eyebrow',
      'Billboard 970\u00d7250 (wide, en, campaign copy): badge is left out: too small for its words'
    ])
    expect(textOf(out)).not.toContain('nothing to report')
    expect(out).not.toContain('lm-proof-quiet')
  })

  it('reads each row as the studio\u2019s note, whatever the parts of its brackets', () => {
    const two = 'Leaderboard 728\u00d790 (strip, en): eyebrow is left out: this layout has no place for the eyebrow'
    const three =
      'Billboard 970\u00d7250 (wide, en, campaign copy): headline is squeezed: it is set 2 steps smaller than the plan asks'
    const four =
      'Half page 300\u00d7600 (tall, en, de, campaign and limit copy): badge is left out: too small for its words'
    const plain = 'At 12 of 17 sizes the legal line is left out with copy at the limits: not enough room.'
    const all = [two, three, four, plain]
    const out = html(all)
    expect([...notes(out)].sort()).toEqual([...all].sort())
    expect(notes(out)).toEqual([two, three, four, plain])
  })

  it('keeps the size above a block for the eye only, since each row carries it', () => {
    expect(html(['Leaderboard 728\u00d790 (strip, en): badge is left out: small'])).toContain(
      '<span class="lm-proof-size" aria-hidden="true">'
    )
  })

  it('says the size in the singular for one', () => {
    expect(html([], 1)).toContain('What the check found at 1 size<')
  })

  it('says nothing for a design that was not checked at any size', () => {
    expect(html([], 0)).toBe('')
  })

  it('is a region the keyboard can scroll, named by its heading', () => {
    const out = html(['A sentence.'])
    expect(out).toContain('role="region" aria-label="What the check found at 17 sizes" tabindex="0"')
  })

  it('shows text only: a sentence with markup in it is not markup', () => {
    expect(html(['<b>bold</b>'])).toContain('&lt;b&gt;bold&lt;/b&gt;')
  })
})

describe('the card\u2019s count of sizes', () => {
  it('opens the same list from its own words', () => {
    const out = renderToStaticMarkup(
      <InfoTip label="17 sizes checked" text="17 sizes checked" className="lm-proof-tip">
        <ProofNotes proof={{ sizes: 17, notes: ['One.'] }} />
      </InfoTip>
    )
    expect(out).toContain('aria-label="About 17 sizes checked"')
    expect(out).toContain('infotip-txt')
    expect(out).toMatch(/<button[^>]*>17 sizes checked<\/button>/)
    expect(out).toContain('One.')
  })
})
