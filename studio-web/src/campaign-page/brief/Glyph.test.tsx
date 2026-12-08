import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { BrandView } from '../../api/types'
import { Glyph, GLYPH_IDS, hasGlyph } from './Glyph'

const kit = (tokens: Record<string, string>): BrandView => ({ tokens }) as unknown as BrandView
const MIGASOL = kit({ surface: '#FBF3E4', primary: '#2E4A3F', secondary: '#C9A24B', accent: '#D9531E' })
const LARKWELL = kit({ surface: '#EEF2F7', primary: '#14213D', secondary: '#5C7AEA', accent: '#F4A300' })
const draw = (id: string, brand?: BrandView) => renderToStaticMarkup(<Glyph id={id} brand={brand} />)

describe('the drawing of a standard design', () => {
  it("knows the twelve designs of the studio, in the studio's order, and no other id", () => {
    expect(GLYPH_IDS).toEqual([
      'diagonal',
      'orbit',
      'arch',
      'fullbleed',
      'quiet-arcs',
      'swiss-grid',
      'poster-type',
      'gallery-mat',
      'mid-band',
      'quarter-disc',
      'ticket-stub',
      'bottom-shelf'
    ])
    expect(GLYPH_IDS.every(hasGlyph)).toBe(true)
    expect(hasGlyph('some-future-design')).toBe(false)
    expect(hasGlyph('constructor')).toBe(false)
  })

  it("is 120 by 80, hidden from the screen reader (the card's name says which)", () => {
    for (const id of GLYPH_IDS)
      expect(draw(id, MIGASOL)).toMatch(/^<svg viewBox="0 0 120 80" width="120" height="80" aria-hidden="true">/)
  })

  it('gives each of the twelve its own drawing, in the same kit and in another', () => {
    for (const brand of [MIGASOL, LARKWELL, undefined])
      expect(new Set(GLYPH_IDS.map((id) => draw(id, brand))).size).toBe(12)
  })

  it("is drawn in the brand kit's colors, and in other colors for another kit", () => {
    for (const id of GLYPH_IDS) {
      const mine = draw(id, MIGASOL)
      expect(mine).toContain('#FBF3E4')
      expect(mine).toContain('#2E4A3F')
      expect(mine).not.toContain('#14213D')
      expect(draw(id, LARKWELL)).toContain('#14213D')
    }
  })

  it('uses the secondary color where the design has one, and never fails on a kit that has none', () => {
    expect(draw('swiss-grid', MIGASOL)).toContain('#C9A24B')
    expect(draw('quarter-disc', MIGASOL)).toContain('#C9A24B')
    const bare = kit({ surface: '#FFFFFF', primary: '#000000', accent: '#FF0000' })
    for (const id of GLYPH_IDS) expect(draw(id, bare)).toContain('#FF0000')
  })

  it('draws the default colors before a brand kit is chosen', () => {
    expect(draw('orbit')).toContain('#1F3D3A')
  })

  it('gives an id it does not know a neutral drawing (a picture block and lines of text) that is none of the twelve', () => {
    const neutral = draw('some-future-design', MIGASOL)
    expect(neutral).toContain('<rect')
    expect(neutral).toContain('<polygon')
    for (const id of GLYPH_IDS) expect(draw(id, MIGASOL)).not.toBe(neutral)
    expect(draw('another-new-one', MIGASOL)).toBe(neutral)
  })
})
