import { describe, expect, it } from 'vitest'
import { defaultShadow } from './EffectsSection'

describe('defaultShadow', () => {
  it('is a soft brand-ink shadow that scales with the artboard', () => {
    const a = defaultShadow(1080)
    const b = defaultShadow(2160)
    expect(a.color).toBe('brand:ink')
    expect(a.dx).toBe(0)
    expect(b.blur).toBeCloseTo(a.blur * 2, 5)
    expect(a.opacity).toBeGreaterThan(0)
    expect(a.opacity).toBeLessThanOrEqual(1)
  })
})
