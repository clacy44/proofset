import { describe, expect, it } from 'vitest'
import { nearest } from './numbers'

describe('nearest', () => {
  it('picks the closest choice', () => {
    expect(nearest(600, [400, 700, 900])).toBe(700)
    expect(nearest(800, [400, 700, 900])).toBe(700)
    expect(nearest(500, [500, 700, 800])).toBe(500)
  })
  it('keeps the first of two equally near choices, the lighter one in a sorted list', () => {
    expect(nearest(500, [400, 600])).toBe(400)
    expect(nearest(400, [500, 700, 800])).toBe(500)
  })
  it('gives the wanted number back when there is nothing to choose from', () => {
    expect(nearest(650, [])).toBe(650)
  })
})
