import { describe, expect, it } from 'vitest'
import { arrowTarget, FOLD_ROWS, foldDesigns, foldWords } from './designModel'

const designs = (n: number) => Array.from({ length: n }, (_, i) => ({ id: 'd' + (i + 1) }))
const ids = (l: { id: string }[]) => l.map((t) => t.id)

describe('twelve standard designs in rows', () => {
  it('shows two rows and holds the rest back', () => {
    expect(FOLD_ROWS).toBe(2)
    const f = foldDesigns(designs(12), 3, undefined, false)
    expect(ids(f.shown)).toEqual(['d1', 'd2', 'd3', 'd4', 'd5', 'd6'])
    expect(f).toMatchObject({ hidden: 6, foldable: true, open: false, canFold: true })
    expect(foldDesigns(designs(12), 2, undefined, false).shown).toHaveLength(4)
    expect(foldDesigns(designs(12), 4, undefined, false).shown).toHaveLength(8)
  })

  it('shows everything once opened, and can fold again', () => {
    const f = foldDesigns(designs(12), 3, undefined, true)
    expect(f.shown).toHaveLength(12)
    expect(f).toMatchObject({ hidden: 0, foldable: true, open: true, canFold: true })
  })

  it('draws a list whole when folding would hide less than a row, or nothing', () => {
    expect(foldDesigns(designs(4), 2, undefined, false)).toMatchObject({ foldable: false, open: true, hidden: 0 })
    expect(foldDesigns(designs(8), 3, undefined, false).shown).toHaveLength(8) // 8 - 6 = 2 hidden: fewer than a row of 3
    expect(foldDesigns(designs(9), 3, undefined, false).shown).toHaveLength(6) // 3 hidden: a whole row
    expect(foldDesigns(designs(12), 6, undefined, false).foldable).toBe(false) // twelve fit in the two rows of six
    expect(foldDesigns([], 3, undefined, false)).toMatchObject({ shown: [], foldable: false })
  })

  it('never hides the chosen design: past the fold the whole list is drawn and cannot be folded', () => {
    const f = foldDesigns(designs(12), 3, 'd10', false)
    expect(f.shown).toHaveLength(12)
    expect(f).toMatchObject({ foldable: true, open: true, canFold: false })
    expect(foldDesigns(designs(12), 3, 'd6', false).shown).toHaveLength(6) // the last drawn card is still drawn
    expect(foldDesigns(designs(12), 3, 'd7', false).shown).toHaveLength(12)
    expect(foldDesigns(designs(12), 3, 'not-there', false).shown).toHaveLength(6)
    expect(foldDesigns(designs(12), 3, '', false).shown).toHaveLength(6) // nothing chosen (the model designs)
  })

  it('never rearranges: the order given is the order drawn', () => {
    const f = foldDesigns(designs(12), 3, 'd9', true)
    expect(ids(f.shown)).toEqual(ids(designs(12)))
  })

  it('reads a width of no columns as one', () => {
    expect(foldDesigns(designs(12), 0, undefined, false).shown).toHaveLength(2)
  })

  it('says how many there are on the control that shows them, and "Show fewer" on the one that puts them away', () => {
    expect(foldWords(12, false)).toBe('Show all 12 standard designs')
    expect(foldWords(12, true)).toBe('Show fewer')
  })
})

describe('arrow keys in the group of cards', () => {
  it('goes on with Right and Down, back with Left and Up, to the ends with Home and End', () => {
    expect(arrowTarget(6, 2, 'ArrowRight')).toBe(3)
    expect(arrowTarget(6, 2, 'ArrowDown')).toBe(3)
    expect(arrowTarget(6, 2, 'ArrowLeft')).toBe(1)
    expect(arrowTarget(6, 2, 'ArrowUp')).toBe(1)
    expect(arrowTarget(6, 2, 'Home')).toBe(0)
    expect(arrowTarget(6, 2, 'End')).toBe(5)
  })

  it('stops at the ends (the caller draws the rest of a folded list at the last card)', () => {
    expect(arrowTarget(6, 5, 'ArrowRight')).toBe(5)
    expect(arrowTarget(6, 0, 'ArrowLeft')).toBe(0)
  })

  it('leaves every other key alone, and an empty group', () => {
    expect(arrowTarget(6, 2, 'Enter')).toBeUndefined()
    expect(arrowTarget(6, 2, ' ')).toBeUndefined()
    expect(arrowTarget(6, 2, 'Tab')).toBeUndefined()
    expect(arrowTarget(0, 0, 'ArrowRight')).toBeUndefined()
  })
})
