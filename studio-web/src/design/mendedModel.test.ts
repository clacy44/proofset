import { describe, expect, it } from 'vitest'
import { findingText, splitFinding } from './findingText'
import { familyLabel, mendedGroups, mendedRow, mendedText, mendShapes } from './mendedModel'
import { shapeOfSize } from './shapeWords'

const SWATH =
  'The wide format leaves out the swath: no corner of the frame keeps it off the words, the button, the logo, the badge and the product.'
const SKYSCRAPER = 'The skyscraper gives the photograph 5 cells, not 4, so that the headline reaches its size.'
const LEADERBOARD =
  'Leaderboard 728x90: columns 5 to 10 hold only color, 40% of the width; put the picture, the words or a shape in them, or make what is next to them larger; the studio drew its own banner for the strip sizes.'
const TALL = 'tall: the text area was made 10 wide, as the rules ask.'
const STORY =
  "The story keeps the legal line inside the safe area: the plan set it 40 px from the bottom edge, under the app's own controls."
const NAME = "The name was shortened to 24 characters: the plan's name was longer than the studio allows."
const NAME_CUT = 'The name had 40 characters; it is cut at a word to "Grid 3x3: Bold Summer", which has 21.'
const TALL_WINDOW = 'tall: the window moved to 3x4: more room'
const ALL = [SWATH, SKYSCRAPER, LEADERBOARD, TALL, STORY, NAME]

describe('a sentence cut at its first colon', () => {
  it('keeps what comes before it as the head and what comes after as the reason', () => {
    expect(splitFinding('Eyebrow is left out: no room: none at all')).toEqual({
      head: 'Eyebrow is left out',
      reason: 'no room: none at all'
    })
  })

  it('does not cut at a colon inside a number, or when nothing follows it', () => {
    expect(splitFinding('The picture is 9:16 and tall')).toEqual({ head: 'The picture is 9:16 and tall' })
    expect(splitFinding('Nothing follows: ')).toEqual({ head: 'Nothing follows: ' })
    expect(splitFinding(': starts with it')).toEqual({ head: ': starts with it' })
  })

  it('gives the sentence back word for word', () => {
    for (const s of [...ALL, 'No colon here.', 'Two: parts: more']) expect(findingText(splitFinding(s))).toBe(s)
  })
})

describe('the shape of a size', () => {
  it('follows the studio\u2019s bounds, each lower bound inclusive', () => {
    expect(shapeOfSize(728, 90)).toBe('strip')
    expect(shapeOfSize(970, 250)).toBe('wide')
    expect(shapeOfSize(1080, 1080)).toBe('square')
    expect(shapeOfSize(1080, 1920)).toBe('tall')
    expect(shapeOfSize(160, 600)).toBe('skyscraper')
    expect(shapeOfSize(1080, 1350)).toBe('portrait')
    expect(shapeOfSize(1200, 628)).toBe('landscape')
    expect(shapeOfSize(500, 100)).toBe('strip')
    expect(shapeOfSize(35, 100)).toBe('tall')
  })
})

describe('one correction of the studio, taken apart', () => {
  it('reads the shape a sentence begins with, and cuts it at its colon', () => {
    expect(mendedRow(SWATH)).toEqual({
      head: 'The wide format leaves out the swath',
      reason: 'no corner of the frame keeps it off the words, the button, the logo, the badge and the product.',
      family: 'wide'
    })
    expect(mendedRow(SKYSCRAPER)).toEqual({ head: SKYSCRAPER, family: 'skyscraper' })
    expect(mendedRow('The story: it moves the legal line.').family).toBe('tall')
  })

  it('reads a size name with its pixels as the size it speaks of, and its family from the pixels', () => {
    expect(mendedRow(LEADERBOARD)).toEqual({
      size: 'Leaderboard 728x90',
      head: LEADERBOARD.slice('Leaderboard 728x90: '.length),
      family: 'strip'
    })
    expect(mendedRow('Wide skyscraper 160x600: it is cut: too narrow.')).toEqual({
      size: 'Wide skyscraper 160x600',
      head: 'it is cut',
      reason: 'too narrow.',
      family: 'skyscraper'
    })
  })

  it('reads a bare shape word before the colon as the family, and keeps it beside the row', () => {
    expect(mendedRow(TALL)).toEqual({
      shapeLead: 'tall',
      head: 'the text area was made 10 wide, as the rules ask.',
      family: 'tall'
    })
  })

  it('has no family for a sentence that begins with none, and shows it whole but for its first colon', () => {
    expect(mendedRow(NAME)).toEqual({
      head: 'The name was shortened to 24 characters',
      reason: "the plan's name was longer than the studio allows."
    })
  })

  it('files a sentence that begins "The story" under tall when the studio said no shape, and leaves other leading words as they are', () => {
    expect(mendedRow(STORY).family).toBe('tall')
    expect(mendedRow('story: the legal line moved.').family).toBe('story')
    expect(mendedRow('The wide format moves the logo.').family).toBe('wide')
  })

  it('takes no family from the words of a correction the studio said is about the whole design', () => {
    expect(mendedRow(NAME_CUT, null)).toEqual({
      head: 'The name had 40 characters; it is cut at a word to "Grid 3x3',
      reason: 'Bold Summer", which has 21.'
    })
    expect(mendedRow(SWATH, null).family).toBeUndefined()
    expect(mendedRow(TALL, null).shapeLead).toBeUndefined()
  })

  it('reads a size lead with no word from the studio only when its name looks like a size\u2019s name', () => {
    expect(mendedRow(NAME_CUT)).toEqual({
      head: 'The name had 40 characters; it is cut at a word to "Grid 3x3',
      reason: 'Bold Summer", which has 21.'
    })
    expect(mendedGroups([NAME_CUT]).map((g) => g.label)).toEqual(['Whole design'])
    expect(mendedRow('Leaderboard 728x90: columns 5 to 10 hold only color').size).toBe('Leaderboard 728x90')
    expect(mendedRow('Wide skyscraper 160\u00d7600: it is cut.').size).toBe('Wide skyscraper 160\u00d7600')
    const banner = mendedRow('Banner 2 300x250: it is cut.')
    expect(banner.size).toBeUndefined()
    expect(mendedText(banner)).toBe('Banner 2 300x250: it is cut.')
    expect(mendedRow('Banner 2 300x250: it is cut.', 'wide').size).toBe('Banner 2 300x250')
  })

  it('never reads a quoted name as a size, and keeps the family the studio said', () => {
    const quoted = 'The name had 40 characters; it is cut at a word to "Grid 3x3: Summer", which has 21.'
    const row = mendedRow(quoted, 'square')
    expect(row.size).toBeUndefined()
    expect(row.family).toBe('square')
    expect(mendedText(row)).toBe(quoted)
    expect(mendedRow('The \u201cGrid 3x3: Summer\u201d is cut.', 'square').size).toBeUndefined()
    expect(mendedGroups([quoted], ['square']).map((g) => g.label)).toEqual(['Square'])
  })

  it('reads a size lead only up to the first colon', () => {
    expect(mendedRow(TALL_WINDOW, 'tall')).toEqual({
      shapeLead: 'tall',
      head: 'the window moved to 3x4',
      reason: 'more room',
      family: 'tall'
    })
    expect(mendedRow(TALL_WINDOW).size).toBeUndefined()
    expect(mendedRow(TALL_WINDOW).family).toBe('tall')
    expect(mendedRow('Leaderboard 728x90 and more: it moved: far.').size).toBeUndefined()
  })

  it('takes the shape the studio said over what the words suggest', () => {
    expect(mendedRow(STORY, 'tall').family).toBe('tall')
    expect(mendedRow(LEADERBOARD, 'wide').family).toBe('wide')
    expect(mendedRow(NAME, 'square').family).toBe('square')
  })

  it('gives the sentence back word for word', () => {
    for (const s of ALL) expect(mendedText(mendedRow(s))).toBe(s)
  })
})

describe('the corrections grouped by size family', () => {
  it('keeps the families in the order they first appear, and the sentences in the order told', () => {
    const groups = mendedGroups([
      SWATH,
      LEADERBOARD,
      SKYSCRAPER,
      'The wide format moves the logo: it was over the picture.',
      NAME
    ])
    expect(groups.map((g) => [g.label, g.rows.length])).toEqual([
      ['Wide', 2],
      ['Strip', 1],
      ['Skyscraper', 1],
      ['Whole design', 1]
    ])
    expect(groups[0]!.rows.map(mendedText)).toEqual([SWATH, 'The wide format moves the logo: it was over the picture.'])
  })

  it('groups by the shape the studio said where it said so', () => {
    const groups = mendedGroups([STORY, TALL], ['tall', undefined])
    expect(groups.map((g) => [g.label, g.rows.length])).toEqual([['Tall', 2]])
  })

  it('files the server\u2019s name sentence whole under the whole design, and a tall window sentence under tall, with no size label', () => {
    const groups = mendedGroups([NAME_CUT, TALL_WINDOW], [null, 'tall'])
    expect(groups.map((g) => [g.label, g.rows.map(mendedText)])).toEqual([
      ['Whole design', [NAME_CUT]],
      ['Tall', [TALL_WINDOW]]
    ])
    expect(groups.flatMap((g) => g.rows).some((row) => row.size !== undefined)).toBe(false)
  })

  it('shows every sentence once', () => {
    const rows = mendedGroups(ALL).flatMap((g) => g.rows.map(mendedText))
    expect([...rows].sort()).toEqual([...ALL].sort())
  })

  it('labels a family with a capital, and the rest as the design', () => {
    expect(familyLabel('skyscraper')).toBe('Skyscraper')
    expect(familyLabel(undefined)).toBe('Whole design')
  })
})

describe('the shapes an event says its sentences were made in', () => {
  const mends = [
    { shape: 'wide', kind: 'decorCrossesWords', sentence: 'One.' },
    { shape: null, kind: 'name', sentence: 'Two.' },
    { shape: 'strip', kind: 'riderRemoved', sentence: 'Other.' }
  ]

  it('reads the shape of each sentence, null where the event says the whole design, and none where it names another sentence', () => {
    expect(mendShapes(mends, ['One.', 'Two.', 'Three.'])).toEqual(['wide', null, undefined])
  })

  it('reads nothing from an event that carried no mends or carried something else', () => {
    expect(mendShapes(undefined, ['One.'])).toEqual([undefined])
    expect(mendShapes('mends', ['One.'])).toEqual([undefined])
    expect(mendShapes([1, null, ['x']], ['One.', 'Two.', 'Three.'])).toEqual([undefined, undefined, undefined])
  })
})
