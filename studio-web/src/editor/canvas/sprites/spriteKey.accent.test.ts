import { describe, expect, it } from 'vitest'
import { spriteKey } from './spriteKey'
import { text } from '../../testing'
import type { TextLayer } from '../../../api/types'

describe('spriteKey of a text with an accent', () => {
  const base = text('headline', 10, 20, 300, 100, { text: 'Make mornings golden' }) as TextLayer

  it('changes when only the accent changes, so the sprite is drawn again', () => {
    const k = spriteKey(base, 1, 0, 'en')
    expect(spriteKey({ ...base, accent: { line: 'last', color: 'brand:accent' } }, 1, 0, 'en')).not.toBe(k)
    expect(spriteKey({ ...base, accent: { line: 'first', color: 'brand:accent' } }, 1, 0, 'en')).not.toBe(
      spriteKey({ ...base, accent: { line: 'last', color: 'brand:accent' } }, 1, 0, 'en'),
    )
    expect(spriteKey({ ...base, accent: { line: 'last', color: '#FF0000' } }, 1, 0, 'en')).not.toBe(
      spriteKey({ ...base, accent: { line: 'last', color: 'brand:accent' } }, 1, 0, 'en'),
    )
  })

  it('is the same whether the accent is absent or undefined', () => {
    expect(spriteKey({ ...base, accent: undefined }, 1, 0, 'en')).toBe(spriteKey(base, 1, 0, 'en'))
  })
})
