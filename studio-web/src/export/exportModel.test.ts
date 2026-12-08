import { describe, expect, it } from 'vitest'
import type { ExportItem } from '../api/types'
import {
  choices,
  creativeName,
  creativeParts,
  defaultSelection,
  earlierExports,
  exportActionTitle,
  exportTree,
  exportedTitle,
  exportIdOf,
  exportRequest,
  exportTitle,
  finishedExportTitle,
  itemState,
  requestTitle,
  totalBytes,
  unreviewedCount
} from './exportModel'

describe('choices', () => {
  it('offers the approved creatives and every creative, and nothing chosen elsewhere', () => {
    expect(choices({ documents: 60, approved: 0 }).map((c) => c.selection)).toEqual(['approved', 'all'])
    expect(choices({ documents: 60, approved: 12 })).toEqual([
      { selection: 'approved', count: 12 },
      { selection: 'all', count: 60 }
    ])
  })

  it('starts on the approved creatives when there are any, else on everything', () => {
    expect(defaultSelection({ documents: 60, approved: 12 })).toBe('approved')
    expect(defaultSelection({ documents: 60, approved: 0 })).toBe('all')
  })
})

describe('exportRequest', () => {
  it('names the choice and the file type, and nothing else', () => {
    expect(exportRequest('approved', 'png')).toEqual({ selection: 'approved', format: 'png' })
    expect(exportRequest('all', 'jpeg')).toEqual({ selection: 'all', format: 'jpeg' })
  })
})

describe('requestTitle', () => {
  it('words the header of an export found already running from its request', () => {
    expect(requestTitle({ selection: 'keys', keys: ['a', 'b'], format: 'jpeg' })).toBe('Exporting 2 creatives as JPEG')
    expect(requestTitle({ selection: 'approved', format: 'png' })).toBe('Exporting approved creatives as PNG')
    expect(requestTitle({ selection: 'all', format: 'png' })).toBe('Exporting creatives as PNG')
    expect(requestTitle(undefined)).toBe('Exporting creatives as PNG')
  })
})

describe('words', () => {
  it('writes the title of a running export', () => {
    expect(exportTitle(60, 'png')).toBe('Exporting 60 creatives as PNG')
    expect(exportTitle(1, 'jpeg')).toBe('Exporting 1 creative as JPEG')
  })

  it('says how each exported creative stood, in the five words of the review', () => {
    expect(itemState({ approved: true, worst: 'warning' })).toBe('approved')
    expect(itemState({ approved: false, worst: 'notChecked' })).toBe('toLookAt') // it was reviewed: something could not be checked
    expect(itemState({ approved: false, worst: 'warning' })).toBe('toLookAt')
    expect(itemState({ approved: false, worst: 'blocking' })).toBe('toFix')
    expect(itemState({ approved: false, worst: 'pass' })).toBe('ready')
    expect(itemState({ approved: false, worst: 'info' })).toBe('ready')
  })

  it('names a creative by its product, format and language, never by its key', () => {
    const products = new Map([['pancake', 'Classic Pancake Mix']])
    const formats = new Map([['story', 'Vertical story']])
    const language = (l: string) => (l === 'es-MX' ? 'Spanish (Mexico)' : l)
    expect(creativeName('pancake/story/es-MX', products, formats, language)).toBe(
      'Classic Pancake Mix, Vertical story, Spanish (Mexico)'
    )
    expect(creativeName('other/story/en', products, formats, language)).toBe('other, Vertical story, en')
    expect(creativeName('pancake/story', products, formats, language)).toBe('Classic Pancake Mix, Vertical story')
  })

  it('names a creative in two parts for a list: the product, then format and language', () => {
    const products = new Map([['pancake', 'Classic Pancake Mix']])
    const formats = new Map([['story', 'Vertical story']])
    const language = (l: string) => (l === 'es-MX' ? 'Spanish (Mexico)' : l)
    expect(creativeParts('pancake/story/es-MX', products, formats, language)).toEqual({
      product: 'Classic Pancake Mix',
      detail: 'Vertical story \u00b7 Spanish (Mexico)'
    })
    expect(creativeParts('other/story/en', products, formats, language)).toEqual({
      product: 'other',
      detail: 'Vertical story \u00b7 en'
    })
    expect(creativeParts('pancake/story', products, formats, language)).toEqual({
      product: 'Classic Pancake Mix',
      detail: 'Vertical story'
    })
  })

  it('adds up sizes and counts the creatives that were not approved', () => {
    const items = [
      { key: 'a', file: 'a.png', revision: 1, worst: 'pass' as const, approved: true, bytes: 100 },
      { key: 'b', file: 'b.png', revision: 1, worst: 'notChecked' as const, approved: false, bytes: 250 }
    ]
    expect(totalBytes(items)).toBe(350)
    expect(unreviewedCount({ items })).toBe(1)
  })

  it('finds the export a job made', () => {
    expect(exportIdOf({ exportId: 'exp_abc123def456' })).toBe('exp_abc123def456')
    expect(exportIdOf({})).toBeUndefined()
    expect(exportIdOf(undefined)).toBeUndefined()
    expect(exportIdOf({ exportId: 7 })).toBeUndefined()
  })
})

describe('exportedTitle', () => {
  it('turns the header of a running export into the one of a finished export', () => {
    expect(exportedTitle('Exporting 30 creatives as PNG')).toBe('Exported 30 creatives as PNG')
    expect(exportedTitle('Exporting approved creatives as JPEG')).toBe('Exported approved creatives as JPEG')
    expect(exportedTitle(exportTitle(1, 'jpeg'))).toBe('Exported 1 creative as JPEG')
  })
  it('keeps any other title as it is', () => {
    expect(exportedTitle('Exporting')).toBe('Exported')
    expect(exportedTitle('Export of 3 creatives')).toBe('Export of 3 creatives')
    expect(exportedTitle('')).toBe('')
  })
})

describe('exportActionTitle', () => {
  it('turns the header of a running export into the action', () => {
    expect(exportActionTitle('Exporting 15 creatives as JPEG')).toBe('Export 15 creatives as JPEG')
    expect(exportActionTitle('Exporting')).toBe('Export')
  })
  it('keeps any other title as it is', () => {
    expect(exportActionTitle('Export of 3')).toBe('Export of 3')
  })
})

describe('finishedExportTitle', () => {
  const item = (file: string) => ({ file }) as unknown as ExportItem
  it('reads what is in the ZIP once the record is known', () => {
    expect(
      finishedExportTitle('Exporting 31 creatives as PNG', { items: [item('a.png'), item('b.png')], format: 'png' })
    ).toBe('Exported 2 creatives as PNG')
  })
  it('reads the running title until then', () => {
    expect(finishedExportTitle('Exporting 31 creatives as PNG', undefined)).toBe('Exported 31 creatives as PNG')
  })
})

describe('earlierExports', () => {
  const rec = (id: string) => ({ id })
  it('lists an export once: the one shown above is left out of the earlier ones', () => {
    expect(earlierExports([rec('c'), rec('b'), rec('a')], 'c')).toEqual({ list: [rec('b'), rec('a')], latestId: 'c' })
  })
  it('lists everything when nothing is shown above', () => {
    expect(earlierExports([rec('b'), rec('a')], undefined)).toEqual({ list: [rec('b'), rec('a')], latestId: 'b' })
  })
  it('does not call an earlier one Latest when the newest is the one shown', () => {
    const { list, latestId } = earlierExports([rec('b'), rec('a')], 'b')
    expect(list.map((r) => r.id)).toEqual(['a'])
    expect(list.some((r) => r.id === latestId)).toBe(false)
  })
  it('calls the export shown above Latest while the history has not reloaded to hold it', () => {
    const { list, latestId } = earlierExports([rec('b'), rec('a')], 'c')
    expect({ list, latestId }).toEqual({ list: [rec('b'), rec('a')], latestId: 'c' })
    expect(list.some((r) => r.id === latestId)).toBe(false)
  })
  it('copes with an empty list', () => {
    expect(earlierExports([], 'x')).toEqual({ list: [], latestId: undefined })
  })
})

describe('exportTree', () => {
  const item = (file: string) => ({ key: 'k', file, revision: 1, worst: 'pass' as const, approved: true, bytes: 1 })
  it('groups files by product and then by ratio folder, in the order they come', () => {
    const tree = exportTree([
      item('mix/1x1/a.png'),
      item('mix/9x16/b.png'),
      item('syrup/1x1/c.png'),
      item('mix/1x1/d.png')
    ])
    expect(tree.loose).toEqual([])
    expect(tree.products.map((p) => [p.product, p.count])).toEqual([
      ['mix', 3],
      ['syrup', 1]
    ])
    expect(tree.products[0]?.ratios.map((r) => [r.ratio, r.items.map((i) => i.file)])).toEqual([
      ['1x1', ['mix/1x1/a.png', 'mix/1x1/d.png']],
      ['9x16', ['mix/9x16/b.png']]
    ])
  })
  it('keeps a file without folders apart, as an older export holds them', () => {
    const tree = exportTree([item('c_p_f_1080x1080_en.png'), item('p/only.png')])
    expect(tree.products).toEqual([])
    expect(tree.loose).toHaveLength(2)
  })
})
