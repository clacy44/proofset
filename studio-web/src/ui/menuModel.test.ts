import { describe, expect, it } from 'vitest'
import {
  arrangeItems,
  nextItem,
  placeMenu,
  refocusIndex,
  TYPEAHEAD_MS,
  typeaheadBuffer,
  typeaheadIndex
} from './menuModel'

describe('arranging items', () => {
  it('puts destructive items last, whatever order they came in', () => {
    const items = [
      { label: 'Delete', tone: 'danger' as const },
      { label: 'Rename' },
      { label: 'Remove picture', tone: 'danger' as const },
      { label: 'Download' }
    ]
    const a = arrangeItems(items)
    expect(a.main.map((i) => i.label)).toEqual(['Rename', 'Download'])
    expect(a.danger.map((i) => i.label)).toEqual(['Delete', 'Remove picture'])
    expect(a.all.map((i) => i.label)).toEqual(['Rename', 'Download', 'Delete', 'Remove picture'])
  })

  it('keeps the order of the usual ones', () => {
    expect(arrangeItems([{ label: 'b' }, { label: 'a' }]).all.map((i) => i.label)).toEqual(['b', 'a'])
  })
})

describe('where the separators go', () => {
  const rules = (items: Parameters<typeof arrangeItems>[0]) => [...arrangeItems(items).rules].sort((x, y) => x - y)

  it('draws none when nothing asks for one', () => {
    expect(rules([{ label: 'a' }, { label: 'b' }])).toEqual([])
    expect(rules([])).toEqual([])
  })

  it('draws one before the first destructive item, when something comes before it', () => {
    expect(rules([{ label: 'a' }, { label: 'b' }, { label: 'Delete', tone: 'danger' }])).toEqual([2])
    expect(rules([{ label: 'Delete', tone: 'danger' }, { label: 'a' }])).toEqual([1])
  })

  it('draws none before a destructive item that is first, or before the first item at all', () => {
    expect(rules([{ label: 'Delete', tone: 'danger' }])).toEqual([])
    expect(rules([{ label: 'Delete', tone: 'danger', separatorBefore: true }])).toEqual([])
    expect(rules([{ label: 'a', separatorBefore: true }, { label: 'b' }])).toEqual([])
  })

  it('draws one before an item that asks for it, in the order shown', () => {
    expect(rules([{ label: 'a' }, { label: 'b' }, { label: 'New', separatorBefore: true }])).toEqual([2])
    expect(rules([{ label: 'a' }, { label: 'New', separatorBefore: true }, { label: 'b' }])).toEqual([1])
  })

  it("draws one rule, not two, where the request meets the destructive group's own", () => {
    const items = [{ label: 'a' }, { label: 'Delete', tone: 'danger' as const, separatorBefore: true }]
    expect(rules(items)).toEqual([1])
  })

  it('counts places in the order shown, not the order given', () => {
    expect(
      rules([{ label: 'Delete', tone: 'danger' }, { label: 'a' }, { label: 'New', separatorBefore: true }])
    ).toEqual([1, 2])
  })

  it('does not change what the keys move through: the rules are not items', () => {
    const a = arrangeItems([
      { label: 'a' },
      { label: 'New', separatorBefore: true },
      { label: 'Delete', tone: 'danger' }
    ])
    expect(a.all.map((i) => i.label)).toEqual(['a', 'New', 'Delete'])
    expect([...a.rules]).toEqual([1, 2])
    expect(nextItem(a.all.length, 0, 'ArrowDown')).toBe(1)
  })
})

describe('moving with keys', () => {
  it('steps down and up, and wraps round the ends', () => {
    expect(nextItem(4, 0, 'ArrowDown')).toBe(1)
    expect(nextItem(4, 3, 'ArrowDown')).toBe(0)
    expect(nextItem(4, 0, 'ArrowUp')).toBe(3)
    expect(nextItem(4, 2, 'ArrowUp')).toBe(1)
  })

  it('starts from the last item on Up when nothing has the focus', () => {
    expect(nextItem(4, -1, 'ArrowUp')).toBe(3)
    expect(nextItem(4, -1, 'ArrowDown')).toBe(0)
  })

  it('goes to the ends on Home and End', () => {
    expect(nextItem(4, 2, 'Home')).toBe(0)
    expect(nextItem(4, 1, 'End')).toBe(3)
  })

  it('leaves other keys and empty menus alone', () => {
    expect(nextItem(4, 1, 'a')).toBeUndefined()
    expect(nextItem(0, 0, 'ArrowDown')).toBeUndefined()
  })
})

describe('typing a word', () => {
  const labels = ['Rename', 'Download', 'Duplicate', 'Delete']

  it('builds the word from keys typed close together, and starts again after a pause', () => {
    expect(typeaheadBuffer('', 'D', 0)).toBe('d')
    expect(typeaheadBuffer('d', 'u', 200)).toBe('du')
    expect(typeaheadBuffer('du', 'x', TYPEAHEAD_MS + 1)).toBe('x')
  })

  it('finds the first label that starts with the word, from the current item', () => {
    expect(typeaheadIndex(labels, 0, 'd')).toBe(1)
    expect(typeaheadIndex(labels, 0, 'du')).toBe(2)
    expect(typeaheadIndex(labels, 2, 'del')).toBe(3)
    expect(typeaheadIndex(labels, 0, 'r')).toBe(0)
  })

  it('steps through the items that start with the same letter when it is typed again', () => {
    expect(typeaheadIndex(labels, 1, 'd')).toBe(2)
    expect(typeaheadIndex(labels, 2, 'd')).toBe(3)
    expect(typeaheadIndex(labels, 3, 'd')).toBe(1)
    expect(typeaheadIndex(labels, 1, 'dd')).toBe(2)
  })

  it('finds nothing for a word that matches nothing', () => {
    expect(typeaheadIndex(labels, 0, 'z')).toBeUndefined()
    expect(typeaheadIndex(labels, 0, '')).toBeUndefined()
    expect(typeaheadIndex([], 0, 'a')).toBeUndefined()
  })
})

describe('where the focus goes when its row goes away', () => {
  const asking = ['default', 'in-use', 'Asking Gemini for its models…']

  it('a focused row that goes away hands the focus to the row now at its place, or to the last row', () => {
    expect(refocusIndex(asking, 2, ['default', 'in-use', 'a', 'b'])).toBe(2)
    expect(refocusIndex(asking, 2, ['default', 'a'])).toBe(1)
    expect(refocusIndex(asking, 2, ['default'])).toBe(0)
  })

  it('follows the row with the same label to its new place', () => {
    expect(refocusIndex(['a', 'b', 'c'], 1, ['x', 'y', 'b', 'c'])).toBe(2)
  })

  it('hands the focus to the row that says it takes over from the row that went, before the row at its place', () => {
    expect(refocusIndex(['a', 'b', 'More'], 2, ['a', 'Less', 'b'], [undefined, 'More', undefined])).toBe(1)
    expect(refocusIndex(['a', 'b', 'More'], 2, ['a', 'Less', 'b'], [undefined, 'Other', undefined])).toBe(2)
    expect(refocusIndex(['a', 'b'], 1, ['a', 'b'], [undefined, 'b'])).toBe(1)
  })

  it('takes the first row when the place is not known, and none when no row is left', () => {
    expect(refocusIndex(asking, -1, ['a', 'b'])).toBe(0)
    expect(refocusIndex(asking, 2, [])).toBeUndefined()
  })
})

describe('placing the menu', () => {
  const view = { width: 800, height: 600 }
  const menu = { width: 220, height: 160 }

  it('lines up its right edge with the button, under it', () => {
    expect(placeMenu({ left: 500, top: 100, width: 36, height: 36 }, menu, view, 'end')).toEqual({
      left: 316,
      top: 142
    })
  })

  it('lines up its left edge with the button for align start', () => {
    expect(placeMenu({ left: 100, top: 100, width: 36, height: 36 }, menu, view, 'start')).toEqual({
      left: 100,
      top: 142
    })
  })

  it('goes above the button when there is no room below', () => {
    expect(placeMenu({ left: 500, top: 540, width: 36, height: 36 }, menu, view, 'end')).toEqual({
      left: 316,
      top: 374
    })
  })

  it('stays below when there is no room above either', () => {
    expect(placeMenu({ left: 500, top: 20, width: 36, height: 36 }, { width: 220, height: 590 }, view, 'end').top).toBe(
      62
    )
  })

  it('gets a maxHeight when it fits on neither side, on the side with more room, so its own list can scroll', () => {
    // the window is 600 high; the menu is 590 high: below the button at 20 there are 530 px, above 6
    expect(placeMenu({ left: 500, top: 20, width: 36, height: 36 }, { width: 220, height: 590 }, view, 'end')).toEqual({
      left: 316,
      top: 62,
      maxHeight: 530
    })
    // a button near the foot: 20 px below it, 420 above it
    expect(placeMenu({ left: 500, top: 440, width: 36, height: 36 }, { width: 220, height: 590 }, view, 'end')).toEqual(
      { left: 316, top: 8, maxHeight: 426 }
    )
    // a menu that fits has no maxHeight
    expect(placeMenu({ left: 500, top: 100, width: 36, height: 36 }, menu, view, 'end').maxHeight).toBeUndefined()
  })

  it('never makes a menu shorter than a few rows, whatever the window', () => {
    expect(
      placeMenu(
        { left: 10, top: 20, width: 36, height: 36 },
        { width: 220, height: 400 },
        { width: 800, height: 100 },
        'end'
      ).maxHeight
    ).toBe(96)
  })

  it('stays inside the window at both sides', () => {
    expect(placeMenu({ left: 10, top: 100, width: 36, height: 36 }, menu, view, 'end').left).toBe(8)
    expect(placeMenu({ left: 790, top: 100, width: 36, height: 36 }, menu, view, 'start').left).toBe(572)
  })
})
