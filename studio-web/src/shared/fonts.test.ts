import { describe, expect, it } from 'vitest'
import { WEIGHT_WORDS } from './fonts'

describe('WEIGHT_WORDS', () => {
  it('names the nine standard weights, hundred by hundred', () => {
    expect([100, 200, 300, 400, 500, 600, 700, 800, 900].map((w) => WEIGHT_WORDS[w])).toEqual([
      'Thin',
      'Extra light',
      'Light',
      'Regular',
      'Medium',
      'Semibold',
      'Bold',
      'Extra bold',
      'Black'
    ])
  })
  it('has no name for a weight in between', () => {
    expect(WEIGHT_WORDS[450]).toBeUndefined()
  })
})
