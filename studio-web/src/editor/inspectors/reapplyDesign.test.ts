import { describe, expect, it } from 'vitest'
import { canReapply, LAID_OUT_AGAIN, laidOutWords } from './reapplyDesign'

describe('what Re-apply design says', () => {
  it('says nothing changed when the layers and the artboard came back the same', () => {
    expect(laidOutWords(true)).toBe('Already laid out: nothing changed.')
  })
  it('says the layout was redone and the hand edits were kept when something differs', () => {
    expect(laidOutWords(false)).toBe('Laid out again. Your own changes were kept.')
  })
  it('never says undo or adapted, in the sentences or the link', () => {
    for (const s of Object.values(LAID_OUT_AGAIN)) expect(s).not.toMatch(/undo|adapt/i)
  })
  it('names the link and says in one plain line what it does and what it keeps', () => {
    expect(LAID_OUT_AGAIN.link).toBe('Re-apply design')
    expect(LAID_OUT_AGAIN.explain).toBe('Fits this size to the design again. Edits are kept.')
  })
  it("keeps the whole sentence as the link's title, so the brief and the brand kit are still said", () => {
    expect(LAID_OUT_AGAIN.full).toBe(
      'Fits this size to the design again, with the latest brief and brand kit. Your own changes are kept.'
    )
  })
  it('is no longer called Lay out again anywhere a person reads', () => {
    for (const s of Object.values(LAID_OUT_AGAIN)) expect(s).not.toMatch(/lay out again/i)
  })
})

describe('which creatives can be laid out again', () => {
  it('offers it for a creative that has an origin', () => {
    expect(canReapply({ origin: { templateId: 'standard' } })).toBe(true)
  })
  it('does not offer it for a creative with no origin: the studio refuses it', () => {
    expect(canReapply({})).toBe(false)
    expect(canReapply({ origin: undefined })).toBe(false)
    expect(canReapply({ origin: null })).toBe(false)
  })
})
