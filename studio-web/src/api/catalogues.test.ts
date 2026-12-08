import { afterEach, describe, expect, it, vi } from 'vitest'
import { fontFileUrl } from './catalogues'

afterEach(() => vi.unstubAllGlobals())

describe('fonts', () => {
  it('addresses the file of a bundled face, encoding the family', () => {
    expect(fontFileUrl('Inter', 400)).toBe('/api/fonts/Inter/400')
    expect(fontFileUrl('Playfair Display', 700)).toBe('/api/fonts/Playfair%20Display/700')
  })
})
