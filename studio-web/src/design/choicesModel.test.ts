import { describe, expect, it } from 'vitest'
import {
  askedWords,
  chooseStyle,
  choicesOf,
  DENSITIES,
  DENSITY_LABELS,
  DENSITY_MEANING,
  recalledChoices,
  rememberChoices,
  STYLE_LABELS,
  STYLE_MEANING,
  STYLES,
  unavailableFor
} from './choicesModel'
import type { LayoutChoicesAnswer } from '../api/types'
import { generateBody } from './layoutModel'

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

describe('the words of the design choices', () => {
  it('has the six styles and three densities the studio knows, each with a label and a sentence', () => {
    expect([...STYLES]).toEqual(['minimal', 'editorial', 'geometric', 'organic', 'bold', 'photoLed'])
    expect([...DENSITIES]).toEqual(['quiet', 'balanced', 'rich'])
    for (const s of STYLES) {
      expect(STYLE_LABELS[s]).toMatch(/^[A-Z]/)
      expect(STYLE_MEANING[s]).toMatch(/\.$/)
    }
    for (const d of DENSITIES) {
      expect(DENSITY_LABELS[d]).toMatch(/^[A-Z]/)
      expect(DENSITY_MEANING[d]).toMatch(/\.$/)
    }
    expect(STYLE_LABELS.photoLed).toBe('Photo-led')
  })
})

describe('what a press sends of the choices', () => {
  it('sends neither when both are Any', () => {
    expect(generateBody('', undefined, {})).toEqual({ count: 3 })
  })
  it('sends only what is chosen, beside the direction', () => {
    expect(generateBody('', undefined, { style: 'geometric' })).toEqual({ count: 3, style: 'geometric' })
    expect(generateBody('', undefined, { density: 'quiet' })).toEqual({ count: 3, density: 'quiet' })
    expect(generateBody(' Big headline ', undefined, { style: 'photoLed', density: 'rich' })).toEqual({
      count: 3,
      direction: 'Big headline',
      style: 'photoLed',
      density: 'rich'
    })
  })
  it('never sends either with a revision', () => {
    const revising = { layoutId: 'made-1', name: 'Harbor' }
    expect(generateBody('Softer', revising, { style: 'bold', density: 'rich' })).toEqual({
      count: 1,
      fromLayoutId: 'made-1',
      direction: 'Softer'
    })
  })
})

describe('what a job was asked for', () => {
  it('is read from its request, and a word the page does not know is left out', () => {
    expect(choicesOf({ count: 3, style: 'organic', density: 'balanced' })).toEqual({
      style: 'organic',
      density: 'balanced'
    })
    expect(choicesOf({ count: 3 })).toEqual({})
    expect(choicesOf({ style: 'photo', density: 4 })).toEqual({})
  })
  it('is said in one line, or not at all', () => {
    expect(askedWords({})).toBeUndefined()
    expect(askedWords({ style: 'photoLed' })).toBe('Photo-led style')
    expect(askedWords({ density: 'quiet' })).toBe('Quiet density')
    expect(askedWords({ style: 'geometric', density: 'quiet' })).toBe('Geometric style, quiet density')
  })
})

describe('the choices kept for a campaign', () => {
  it('stay for that campaign only', () => {
    expect(recalledChoices('c1')).toEqual({})
    rememberChoices('c1', { style: 'bold' })
    expect(recalledChoices('c1')).toEqual({ style: 'bold' })
    expect(recalledChoices('c2')).toEqual({})
  })
})

describe('what the studio does not allow', () => {
  it('is read from its table for the chosen style, and is empty without a table or a style', () => {
    expect(unavailableFor(table, 'minimal')).toEqual({
      rich: 'Minimal designs carry at most one decoration, so they cannot be Rich.'
    })
    expect(unavailableFor(table, 'geometric')).toEqual({})
    expect(unavailableFor(table, undefined)).toEqual({})
    expect(unavailableFor(undefined, 'minimal')).toEqual({})
  })

  it('moves a density the new style does not allow back to Any, with the studio reason', () => {
    expect(chooseStyle({ style: 'geometric', density: 'rich' }, 'minimal', table)).toEqual({
      choices: { style: 'minimal' },
      moved: 'Minimal designs carry at most one decoration, so they cannot be Rich.'
    })
  })

  it('keeps a density the new style allows, and one when there is no table', () => {
    expect(chooseStyle({ density: 'quiet' }, 'minimal', table)).toEqual({
      choices: { style: 'minimal', density: 'quiet' }
    })
    expect(chooseStyle({ density: 'rich' }, 'minimal', undefined)).toEqual({
      choices: { style: 'minimal', density: 'rich' }
    })
    expect(chooseStyle({ style: 'minimal', density: 'rich' }, undefined, table)).toEqual({
      choices: { density: 'rich' }
    })
  })
})
