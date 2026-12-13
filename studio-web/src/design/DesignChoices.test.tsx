import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { DesignChoices, WhyLine } from './DesignChoices'
import type { DesignChoices as Choices } from './choicesModel'
import type { LayoutChoicesAnswer } from '../api/types'

const table: LayoutChoicesAnswer = {
  styles: [
    {
      word: 'minimal',
      densities: ['quiet', 'balanced'],
      unavailable: [{ density: 'rich', why: 'Minimal designs carry at most one decoration, so they cannot be Rich.' }]
    },
    { word: 'geometric', densities: ['quiet', 'balanced', 'rich'], unavailable: [] }
  ],
  densities: ['quiet', 'balanced', 'rich']
}

const html = (value: Choices = {}, disabled = false, answer?: LayoutChoicesAnswer) =>
  renderToStaticMarkup(<DesignChoices value={value} disabled={disabled} table={answer} onChange={() => undefined} />)

/** The radio inputs of one group, each with its checked state, by the word beside it. */
const radios = (out: string) =>
  [...out.matchAll(/<input type="radio"([^>]*)\/><span>([^<]*)<\/span>/g)].map((m) => ({
    word: m[2],
    checked: m[1]!.includes('checked=""'),
    disabled: m[1]!.includes('disabled=""')
  }))

describe('the design choices', () => {
  it('has a Style group and a Density group, each a fieldset with its legend', () => {
    const out = html()
    expect(out.match(/<fieldset/g)).toHaveLength(2)
    expect(out).toContain('<legend class="dc-legend">Style</legend>')
    expect(out).toContain('<legend class="dc-legend">Density</legend>')
  })

  it('lists Any first and checked in each group, then the words', () => {
    const r = radios(html())
    expect(r.map((x) => x.word)).toEqual([
      'Any',
      'Minimal',
      'Editorial',
      'Geometric',
      'Organic',
      'Bold',
      'Photo-led',
      'Any',
      'Quiet',
      'Balanced',
      'Rich'
    ])
    expect(r.filter((x) => x.checked).map((x) => x.word)).toEqual(['Any', 'Any'])
  })

  it('uses one name for the radios of a group and another for the other group', () => {
    const names = [...html().matchAll(/<input type="radio" name="([^"]*)"/g)].map((m) => m[1])
    expect(new Set(names).size).toBe(2)
    expect(names.slice(0, 7).every((n) => n === names[0])).toBe(true)
    expect(names.slice(7).every((n) => n === names[7])).toBe(true)
  })

  it('says with Any that the three designs will differ in style, and says nothing of density', () => {
    const out = html()
    expect(out).toContain('The three designs will differ in style.')
    expect(out.match(/class="dc-meaning"/g)).toHaveLength(1)
  })

  it('checks the chosen words and says what the style means', () => {
    const out = html({ style: 'geometric', density: 'quiet' })
    expect(
      radios(out)
        .filter((x) => x.checked)
        .map((x) => x.word)
    ).toEqual(['Geometric', 'Quiet'])
    expect(out).toContain('A diagonal cut with bands of the brand&#x27;s colors.')
    expect(out).not.toContain('The three designs will differ')
    expect(out.match(/class="dc-meaning"/g)).toHaveLength(2)
  })

  it('describes each group by its sentence, and announces a change of it politely', () => {
    const out = html({ style: 'organic' })
    const id = /<fieldset class="dc-group" aria-describedby="([^"]*)"/.exec(out)?.[1]
    expect(id).toBeTruthy()
    expect(out).toContain('id="' + id + '" class="dc-meaning" aria-live="polite"')
  })

  it('disables every radio while a job runs', () => {
    expect(radios(html({}, true)).every((x) => x.disabled)).toBe(true)
    expect(radios(html()).some((x) => x.disabled)).toBe(false)
  })

  it('disables a density the chosen style does not allow and says why in words under the group', () => {
    const out = html({ style: 'minimal' }, false, table)
    expect(
      radios(out)
        .filter((x) => x.disabled)
        .map((x) => x.word)
    ).toEqual(['Rich'])
    expect(out).toContain(
      '<p class="dc-meaning dc-why" aria-live="polite">Minimal designs carry at most one decoration, so they cannot be Rich.</p>'
    )
    expect(out).toContain('title="Minimal designs carry at most one decoration, so they cannot be Rich."')
  })

  it('disables nothing for a style that allows every density, and with no style chosen', () => {
    expect(radios(html({ style: 'geometric' }, false, table)).some((x) => x.disabled)).toBe(false)
    expect(radios(html({}, false, table)).some((x) => x.disabled)).toBe(false)
    expect(html({}, false, table)).not.toContain('dc-why')
  })

  it('leaves every chip enabled when the choices did not load', () => {
    const out = html({ style: 'minimal', density: 'rich' }, false, undefined)
    expect(radios(out).some((x) => x.disabled)).toBe(false)
    expect(out).not.toContain('dc-why')
  })
})

describe('the line under the density group', () => {
  it('puts what the page moved on its own before the reasons, in one line', () => {
    const out = renderToStaticMarkup(
      <WhyLine moved="Density went back to Any." reasons={['Minimal designs cannot be Rich.']} />
    )
    expect(out).toBe(
      '<p class="dc-meaning dc-why" aria-live="polite">Density went back to Any. Minimal designs cannot be Rich.</p>'
    )
  })

  it('is not there when there is nothing to say', () => {
    expect(renderToStaticMarkup(<WhyLine reasons={[]} />)).toBe('')
  })
})
