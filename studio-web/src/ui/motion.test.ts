import { afterEach, describe, expect, it, vi } from 'vitest'
import { prefersReducedMotion } from './motion'

afterEach(() => vi.unstubAllGlobals())

describe('prefersReducedMotion', () => {
  it('is false where there is no window to ask', () => {
    expect(prefersReducedMotion()).toBe(false)
  })
  it('is false where the window cannot answer media queries', () => {
    vi.stubGlobal('window', {})
    expect(prefersReducedMotion()).toBe(false)
  })
  it('asks for the reduced-motion query and returns its answer', () => {
    const matchMedia = vi.fn((query: string) => ({ matches: query === '(prefers-reduced-motion: reduce)' }))
    vi.stubGlobal('window', { matchMedia })
    expect(prefersReducedMotion()).toBe(true)
    expect(matchMedia).toHaveBeenCalledWith('(prefers-reduced-motion: reduce)')
    vi.stubGlobal('window', { matchMedia: () => ({ matches: false }) })
    expect(prefersReducedMotion()).toBe(false)
  })
})
