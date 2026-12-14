import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { faceFamily, forgetFace, loadFace } from './fontFaces'

/** A FontFace that loads at once, and the document's font set that holds what is added to it. */
const registered = new Set<FontFace>()
const made: { family: string; source: string }[] = []

beforeEach(() => {
  registered.clear()
  made.length = 0
  class StubFace {
    constructor(
      readonly family: string,
      readonly source: string
    ) {
      made.push({ family, source })
    }
    load() {
      return Promise.resolve(this)
    }
  }
  vi.stubGlobal('FontFace', StubFace)
  vi.stubGlobal('document', {
    fonts: {
      add: (f: FontFace) => registered.add(f),
      delete: (f: FontFace) => registered.delete(f)
    }
  })
})
afterEach(() => vi.unstubAllGlobals())

describe('the face a font is registered under', () => {
  it('names the studio font by its family and a kit font by the kit and its family', () => {
    expect(faceFamily('Fraunces')).toBe('studio-Fraunces')
    expect(faceFamily('Fraunces', 'copper-wren')).toBe('studio-copper_2d_wren_2f_Fraunces')
  })

  it('never reads a kit font as a studio family of the same words, or two families as one', () => {
    expect(faceFamily('Sans', 'acme')).not.toBe(faceFamily('acme Sans'))
    expect(faceFamily('A-B')).not.toBe(faceFamily('A.B'))
    expect(faceFamily('One Two')).not.toBe(faceFamily('One_20_Two'))
  })

  it('holds only what a browser reads as one family, whatever the family is called', () => {
    expect(faceFamily("O'Neil 3D", 'north-star-2')).toMatch(/^[A-Za-z_-][A-Za-z0-9_-]*$/)
  })
})

describe('loading faces', () => {
  it('keeps a kit font and a studio font of one name apart, each from its own address', async () => {
    expect(await loadFace('Twin', 400)).toBe(true)
    expect(await loadFace('Twin', 400, 'copper-wren')).toBe(true)
    expect(await loadFace('Twin', 400, 'north-star')).toBe(true)
    expect(made.map((m) => m.source)).toEqual([
      'url("/api/fonts/Twin/400")',
      'url("/api/fonts/Twin/400?brandId=copper-wren")',
      'url("/api/fonts/Twin/400?brandId=north-star")'
    ])
    expect(registered.size).toBe(3)
  })

  it('registers a family with digits and an apostrophe under a name every browser reads', async () => {
    await loadFace("O'Neil 3D", 400)
    expect(made[0]?.family).toBe(faceFamily("O'Neil 3D"))
    expect(made[0]?.family).toMatch(/^[A-Za-z][A-Za-z0-9_-]*$/)
  })

  it('asks for a face once', async () => {
    await loadFace('Once', 400, 'copper-wren')
    await loadFace('Once', 400, 'copper-wren')
    expect(made).toHaveLength(1)
  })

  it('forgets a removed face: it leaves the browser, and a font added again is loaded afresh', async () => {
    await loadFace('Gone', 700, 'copper-wren')
    expect(registered.size).toBe(1)
    forgetFace('Gone', 700, 'copper-wren')
    expect(registered.size).toBe(0)
    await loadFace('Gone', 700, 'copper-wren')
    expect(made).toHaveLength(2)
    expect(registered.size).toBe(1)
  })

  it("forgets only the kit's face, not a studio face of the same name", async () => {
    await loadFace('Keep', 400)
    await loadFace('Keep', 400, 'copper-wren')
    forgetFace('Keep', 400, 'copper-wren')
    expect(registered.size).toBe(1)
  })

  it('does not register a face that was forgotten while it was loading', async () => {
    const loading = loadFace('Late', 400, 'copper-wren')
    forgetFace('Late', 400, 'copper-wren')
    expect(await loading).toBe(false)
    expect(registered.size).toBe(0)
  })
})
