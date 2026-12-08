import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { SlotRow } from './LayoutMaker'
import type { Slot } from './layoutModel'

const LOOK = 'Looked at layout 1 in 3 sizes and saw nothing wrong.'
const ready = (over: Partial<Slot> = {}): Slot => ({
  index: 1,
  state: 'ready',
  name: 'Arch',
  reasons: [],
  layoutId: 'made-1',
  ...over
})
const html = (slot: Slot, failedMessage?: string) =>
  renderToStaticMarkup(<SlotRow slot={slot} failedMessage={failedMessage} />)

describe('a ready row of the layout maker', () => {
  it("says what the look came to, in the row's one line", () => {
    const out = html(ready({ look: LOOK }))
    expect(out).toContain('data-state="ready"')
    expect(out).toContain('<p class="lm-slot-why">' + LOOK + '</p>')
  })

  it('has no line when there was no look', () => {
    const out = html(ready())
    expect(out).toContain('data-state="ready"')
    expect(out).not.toContain('lm-slot-why')
  })

  it('shows no look on a row that is not ready', () => {
    expect(html({ index: 1, state: 'checking', reasons: [], look: LOOK })).not.toContain('lm-slot-why')
    expect(html({ index: 1, state: 'stopped', reasons: [], look: LOOK })).not.toContain('lm-slot-why')
  })

  it("shows a failed call's sentence before the look", () => {
    const out = html(ready({ look: LOOK, error: 'Gemini did not answer.' }))
    expect(out).toContain('Gemini did not answer.')
    expect(out).not.toContain(LOOK)
  })
})
