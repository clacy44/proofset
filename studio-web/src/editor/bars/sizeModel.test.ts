import { describe, expect, it } from 'vitest'
import type { Format, FormatGroup } from '../../api/types'
import { aspectBox, neighbourSize, pixelsOf, sizeGroups, sizeOrder, sizeSpoken } from './sizeModel'

const fmt = (id: string, group: FormatGroup, width: number, height: number): Format => ({
  id,
  name: id.toUpperCase(),
  group,
  width,
  height,
  inDefaultSet: true
})

const formats = [
  fmt('sq', 'social', 1080, 1080),
  fmt('lb', 'display', 728, 90),
  fmt('st', 'social', 1080, 1920),
  fmt('sk', 'display', 160, 600)
]

describe('the order of the sizes', () => {
  it('keeps a group together where its first format sits', () => {
    expect(sizeGroups(formats).map((g) => [g.label, g.formats.map((f) => f.id)])).toEqual([
      ['Social', ['sq', 'st']],
      ['Display', ['lb', 'sk']]
    ])
  })
  it('walks the arrows through the groups in the order of the menu', () => {
    expect(sizeOrder(formats).map((f) => f.id)).toEqual(['sq', 'st', 'lb', 'sk'])
    expect(neighbourSize(formats, 'sq', 1)?.id).toBe('st')
    expect(neighbourSize(formats, 'st', 1)?.id).toBe('lb')
    expect(neighbourSize(formats, 'lb', -1)?.id).toBe('st')
  })
  it('has no neighbour before the first or after the last size, or for a size that is not in the list', () => {
    expect(neighbourSize(formats, 'sq', -1)).toBeUndefined()
    expect(neighbourSize(formats, 'sk', 1)).toBeUndefined()
    expect(neighbourSize(formats, 'gone', 1)).toBeUndefined()
    expect(neighbourSize([], 'sq', 1)).toBeUndefined()
  })
})

describe('the shape of an aspect', () => {
  it('is the longer side at the given length and the other in proportion', () => {
    expect(aspectBox({ width: 1080, height: 1080 })).toEqual({ width: 22, height: 22 })
    expect(aspectBox({ width: 1080, height: 1920 }, 24)).toEqual({ width: 13.5, height: 24 })
  })
  it('never draws a side thinner than three pixels, so a leaderboard is still a bar', () => {
    expect(aspectBox({ width: 728, height: 90 })).toEqual({ width: 22, height: 3 })
    expect(aspectBox({ width: 160, height: 600 }).width).toBeGreaterThanOrEqual(3)
  })
  it('survives a zero side', () => {
    expect(aspectBox({ width: 0, height: 0 })).toEqual({ width: 22, height: 22 })
  })
})

describe('the words for a size', () => {
  it('writes the two sides with a multiplication sign', () => {
    expect(pixelsOf({ width: 1080, height: 1350 })).toBe('1080 \u00d7 1350')
  })
  it('says a size that is not created yet', () => {
    expect(sizeSpoken(formats[1]!, false)).toBe('LB, 728 \u00d7 90, not created yet')
    expect(sizeSpoken(formats[1]!, true)).toBe('LB, 728 \u00d7 90')
  })
})
