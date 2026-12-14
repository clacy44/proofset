import { afterEach, describe, expect, it, vi } from 'vitest'
import { fontFileUrl, listFonts } from './catalogs'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('fonts', () => {
  it('addresses the file of a bundled face, encoding the family', () => {
    expect(fontFileUrl('Inter', 400)).toBe('/api/fonts/Inter/400')
    expect(fontFileUrl('Playfair Display', 700)).toBe('/api/fonts/Playfair%20Display/700')
  })

  it("names the brand kit in the address of a kit's own face", () => {
    expect(fontFileUrl('Fraunces', 700, 'copper-wren')).toBe('/api/fonts/Fraunces/700?brandId=copper-wren')
  })

  it('asks for the families of the studio, or of the studio and one brand kit', async () => {
    const calls = stubFetch(() => json(200, []))
    await listFonts()
    await listFonts({ brandId: 'copper-wren' })
    expect(calls.map((c) => c.url)).toEqual(['/api/fonts', '/api/fonts?brandId=copper-wren'])
  })
})
