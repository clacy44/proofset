import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { SlotRow } from './LayoutMaker'
import type { Slot } from './layoutModel'

const TALL = 'tall: the text area was made 10 wide, as the rules ask.'
const PORTRAIT = 'portrait: the text area was made 10 wide, as the rules ask.'
const LEAD = 'The studio fixed the answer.'
const LOOK = 'Looked at layout 1 in 3 sizes and saw nothing wrong.'
const slot = (over: Partial<Slot> = {}): Slot => ({
  index: 1,
  state: 'ready',
  name: 'Arch',
  reasons: [],
  layoutId: 'made-1',
  ...over
})
const said = (over: Partial<Slot> = {}): Slot => slot({ mendedLead: LEAD, ...over })
const html = (s: Slot) => renderToStaticMarkup(<SlotRow slot={s} failedMessage={undefined} />)

describe('a row of the layout maker whose answer the studio corrected', () => {
  it("says that it did, and lists the server's sentences as given", () => {
    const out = html(said({ mended: [TALL, PORTRAIT] }))
    expect(out).toContain('<p>' + LEAD + '</p>')
    expect(out).toContain('<li>' + TALL + '</li><li>' + PORTRAIT + '</li>')
  })

  it('stands with the look of the same layout, before it', () => {
    const out = html(said({ mended: [TALL], look: LOOK }))
    expect(out.indexOf(TALL)).toBeGreaterThan(-1)
    expect(out.indexOf(LOOK)).toBeGreaterThan(out.indexOf(TALL))
  })

  it('stands with the reasons of a refusal, before them', () => {
    const out = html(said({ state: 'refused', mended: [TALL], reasons: ['tall picture: the window is too small'] }))
    expect(out).toContain('data-state="refused"')
    expect(out.indexOf('the window is too small')).toBeGreaterThan(out.indexOf(TALL))
  })

  it('shows nothing of it on a row nothing was corrected in', () => {
    expect(html(slot())).not.toContain('lm-slot-mended')
    expect(html(slot({ mended: [] }))).not.toContain('lm-slot-mended')
  })

  it('shows the lead once, and no list, for an event that carried no sentences', () => {
    const whole = 'Layout 1: the studio corrected the answer before judging it. ' + TALL
    const out = html(slot({ mendedLead: whole }))
    expect(out).toContain('lm-slot-mended')
    expect(out.split(whole).length - 1).toBe(1)
    expect(out).not.toContain('<ul>')
  })
})
