import { describe, expect, it } from 'vitest'
import { barLift } from './saveBarLift'

describe('barLift: where the toasts stand above a save bar', () => {
  it('is the bar\'s height and its 12 px gap when the bar sticks to the foot of the window', () => {
    expect(barLift(1290, 1222)).toBe(68)
    expect(barLift(900, 832)).toBe(68)
  })

  it('is more when a page scrolled to its end shows the bar higher, after the last field (2320 x 1290: the bar at 1182)', () => {
    expect(barLift(1290, 1182)).toBe(108)
  })

  it('reads the place the bar comes to rest at while it slides in (translated down by 72 px) or out', () => {
    expect(barLift(1290, 1294, 72)).toBe(68)
    expect(barLift(1290, 1182 + 30, 30)).toBe(108)
  })

  it('is whole pixels, never negative and never not-a-number', () => {
    expect(barLift(900, 832.4)).toBe(68)
    expect(barLift(900, 1000)).toBe(0)
    expect(barLift(900, Number.NaN)).toBe(0)
  })
})
