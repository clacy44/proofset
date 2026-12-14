import { describe, expect, it } from 'vitest'
import { proofNoteText, proofView } from './proofModel'

const LEADERBOARD_EYEBROW =
  'Leaderboard 728\u00d790 (strip, en, limit copy): eyebrow is left out: this layout has no place for the eyebrow'
const LEADERBOARD_BADGE =
  'Leaderboard 728\u00d790 (strip, en, campaign and limit copy): badge is left out: too small for its words'
const WASH =
  "Billboard 970\u00d7250 (wide, en, campaign copy): The wash is drawn at 36 percent of the swath's color, not 14: at 14 it is 1.10 to 1 against the ground, under the 1.30 to 1 a wash needs."
const TIMES = 'Square social 1080\u00d71080 (square, en, campaign copy): badge is left out: too small for its words'
const COUNT = 'At 12 of 17 sizes the legal line is left out with copy at the limits: not enough room.'

describe('the notes of a check, taken apart by size', () => {
  it('reads a size, its pixels and the parts of its brackets, and cuts the finding at its first colon', () => {
    const { blocks } = proofView([WASH])
    expect(blocks).toEqual([
      {
        size: { name: 'Billboard', pixels: '970\u00d7250', tags: ['wide', 'en', 'campaign copy'] },
        findings: [
          {
            head: "The wash is drawn at 36 percent of the swath's color, not 14",
            reason: 'at 14 it is 1.10 to 1 against the ground, under the 1.30 to 1 a wash needs.'
          }
        ]
      }
    ])
  })

  it('reads the multiplication sign of a size as the studio writes it', () => {
    expect(proofView([TIMES]).blocks[0]!.size).toEqual({
      name: 'Square social',
      pixels: '1080\u00d71080',
      tags: ['square', 'en', 'campaign copy']
    })
  })

  it('shows a note whole when the words before its pixels cannot be a size\u2019s name, unless its brackets give the shape', () => {
    const grid = proofView(['Grid 3x3 (bold): hero'])
    expect(grid.blocks).toHaveLength(1)
    expect(grid.blocks[0]!.size).toBeUndefined()
    expect(grid.blocks[0]!.findings).toEqual([{ head: 'Grid 3x3 (bold)', reason: 'hero' }])
    expect(proofView(['Banner 2 300x250 (square, en): badge is left out: small']).blocks[0]!.size?.name).toBe(
      'Banner 2'
    )
  })

  it('never reads a quoted name as a size, though its brackets give the shape of its pixels', () => {
    const { blocks } = proofView(['"Grid 3x3 (square): Summer" is not a size: it is a name.'])
    expect(blocks).toHaveLength(1)
    expect(blocks[0]!.size).toBeUndefined()
    expect(proofNoteText(undefined, blocks[0]!.findings[0]!)).toBe(
      '"Grid 3x3 (square): Summer" is not a size: it is a name.'
    )
  })

  it('still reads a size written with the letter x', () => {
    expect(
      proofView(['Billboard 970x250 (wide, en, campaign copy): badge is left out: small']).blocks[0]!.size
    ).toEqual({
      name: 'Billboard',
      pixels: '970x250',
      tags: ['wide', 'en', 'campaign copy']
    })
  })

  it('puts the notes of one size and one set of brackets in one block, in the order of the first, and keeps another set apart', () => {
    const { blocks } = proofView([
      LEADERBOARD_EYEBROW,
      WASH,
      LEADERBOARD_EYEBROW.replace('eyebrow', 'badge'),
      LEADERBOARD_BADGE
    ])
    expect(blocks.map((b) => [b.size?.name, b.size?.tags.join('+'), b.findings.length])).toEqual([
      ['Leaderboard', 'strip+en+limit copy', 2],
      ['Billboard', 'wide+en+campaign copy', 1],
      ['Leaderboard', 'strip+en+campaign and limit copy', 1]
    ])
  })

  it('puts a note that names no size in a block with no size, cut at its first colon, and every other kind whole', () => {
    const { blocks } = proofView([COUNT, 'And 3 more sentences told once for the design are not shown here.'])
    expect(blocks).toHaveLength(1)
    expect(blocks[0]!.size).toBeUndefined()
    expect(blocks[0]!.findings).toEqual([
      { head: 'At 12 of 17 sizes the legal line is left out with copy at the limits', reason: 'not enough room.' },
      { head: 'And 3 more sentences told once for the design are not shown here.' }
    ])
  })

  it('gives every note back word for word', () => {
    const notes = [COUNT, LEADERBOARD_EYEBROW, WASH, TIMES, LEADERBOARD_BADGE, 'A plain sentence.']
    const said = proofView(notes).blocks.flatMap((b) => b.findings.map((f) => proofNoteText(b.size, f)))
    expect([...said].sort()).toEqual([...notes].sort())
  })
})
