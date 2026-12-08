import { describe, expect, it } from 'vitest'
import { accentChoice, accentPatch, DEFAULT_ACCENT_COLOR } from './accentModel'
import { text } from '../testing'
import type { TextLayer } from '../../api/types'

const plain = text('headline', 0, 0, 300, 100) as TextLayer

describe('accentModel', () => {
  it('reads none for a layer with no accent and the line for one with it', () => {
    expect(accentChoice(plain)).toBe('none')
    expect(accentChoice({ ...plain, accent: { line: 'first', color: '#FF0000' } })).toBe('first')
  })

  it('writes no accent for none, so the layer goes without the key', () => {
    const patch = accentPatch({ ...plain, accent: { line: 'last', color: '#FF0000' } }, 'none')
    expect(patch).toEqual({ accent: undefined })
    expect(JSON.stringify({ ...plain, ...patch })).not.toContain('accent')
  })

  it('starts a line with the brand accent colour when there is no colour chosen yet', () => {
    expect(accentPatch(plain, 'last')).toEqual({ accent: { line: 'last', color: 'brand:accent' } })
    expect(DEFAULT_ACCENT_COLOR).toBe('brand:accent')
  })

  it('keeps a chosen colour when the person switches between the first and the last line', () => {
    const chosen = { ...plain, accent: { line: 'last' as const, color: '#00AA00' } }
    expect(accentPatch(chosen, 'first')).toEqual({ accent: { line: 'first', color: '#00AA00' } })
  })
})
