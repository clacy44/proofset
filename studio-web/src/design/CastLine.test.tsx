import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { SlotRow } from './LayoutMaker'
import { CastLine } from './CastLine'
import { cutText, type CastInfo } from './castModel'
import type { Slot } from './layoutModel'

const SYSTEM = 'bold, a split with a diagonal edge, paint, a dark ground'
const model = (reason: string): CastInfo => ({ by: 'model', system: SYSTEM, reason, notes: [] })
const studio: CastInfo = {
  by: 'studio',
  system: SYSTEM,
  notes: ['The studio chose all 3 layouts because the call failed.']
}
const html = (c: CastInfo) => renderToStaticMarkup(<CastLine cast={c} />)

describe('the line that says who chose a design\u2019s system', () => {
  it('names the model, the system in plain words, and the model\u2019s reason marked as its own words', () => {
    const out = html(model('Loud for a sale.'))
    expect(out).toContain('data-cast="model"')
    expect(out).toContain('System chosen by the model: ' + SYSTEM)
    expect(out).toContain('data-model-words')
    expect(out).toContain('The model\u2019s reason')
    expect(out).toContain('The model\u2019s reason:')
    expect(out).toContain('> Loud for a sale.<')
    expect(out).not.toContain('\u201c')
  })

  it('shows the style as the maker labels it, and a reason with its own quotation marks with none added', () => {
    const out = html({ ...model('\u201cTurn it up\u201d calls for yellow type.'), system: 'photo-led, a dark ground' })
    expect(out).toContain('System chosen by the model: photo-led, a dark ground')
    expect(out).toContain('> \u201cTurn it up\u201d calls for yellow type.<')
  })

  it('names the studio and keeps its note behind an information button, with no reason', () => {
    const out = html(studio)
    expect(out).toContain('System chosen by the studio')
    expect(out).toContain('aria-label="About the studio\u2019s choice"')
    expect(out).not.toContain('data-model-words')
  })

  it('names the studio alone when it has no note', () => {
    const out = html({ by: 'studio', system: '', notes: [] })
    expect(out).toContain('System chosen by the studio</p>')
    expect(out).not.toContain('button')
  })

  it('shows a reason with markup characters as text, and 300 characters as 200', () => {
    const raw = '<img src=x onerror=alert(1)> & <b>bold</b> ' + 'y'.repeat(300)
    const out = html(model(cutText(raw)))
    expect(out).not.toContain('<img')
    expect(out).not.toContain('<b>')
    expect(out).toContain('&lt;img src=x onerror=alert(1)&gt; &amp; &lt;b&gt;bold&lt;/b&gt; yyy')
    const reason = /reason:<\/span> ([^<]*)</.exec(out.replace(/&lt;|&gt;|&amp;/g, '?'))?.[1] ?? ''
    expect(Array.from(reason).length).toBeLessThanOrEqual(200)
  })
})

describe('a row of the layout maker that was cast', () => {
  const slot = (over: Partial<Slot>): Slot => ({
    index: 1,
    state: 'ready',
    name: 'Arch',
    reasons: [],
    layoutId: 'made-1',
    ...over
  })
  const row = (s: Slot) => renderToStaticMarkup(<SlotRow slot={s} failedMessage={undefined} />)

  it('says who chose its system', () => {
    expect(row(slot({ cast: model('Loud.') }))).toContain('System chosen by the model: ' + SYSTEM)
  })

  it('says it is choosing a system while the cast call is out', () => {
    const out = row(slot({ state: 'asking', casting: true }))
    expect(out).toContain('Choosing a system\u2026')
    expect(out).not.toContain('Asking\u2026')
  })

  it('shows exactly what it showed before when there is no cast', () => {
    const out = row(slot({ state: 'asking' }))
    expect(out).toContain('Asking\u2026')
    expect(out).not.toContain('lm-cast')
  })
})
