import { describe, expect, it } from 'vitest'
import { keptLine, refusedOnlyForStandIns, sheetProductIds } from './Production'

describe('a refusal that is only about stand-ins the person chose', () => {
  it('is one when every refused product has a stand-in as its chosen picture', () => {
    expect(refusedOnlyForStandIns(['maple-granola'], ['maple-granola', 'cinnamon-oat-bar'])).toBe(true)
    expect(refusedOnlyForStandIns(['maple-granola', 'cinnamon-oat-bar'], ['cinnamon-oat-bar', 'maple-granola'])).toBe(
      true
    )
  })
  it('is not one when a product with no picture at all is among them', () => {
    expect(refusedOnlyForStandIns(['maple-granola', 'plain-oat'], ['maple-granola'])).toBe(false)
    expect(refusedOnlyForStandIns(['plain-oat'], [])).toBe(false)
  })
  it('is not one when the studio named no product', () => {
    expect(refusedOnlyForStandIns(undefined, ['maple-granola'])).toBe(false)
    expect(refusedOnlyForStandIns([], ['maple-granola'])).toBe(false)
  })
})

describe('the products a refusal sheet asks about', () => {
  it('leaves out the stand-ins the person chose when that leaves one', () => {
    expect(sheetProductIds(['a', 'b'], ['a'])).toEqual(['b'])
  })
  it('keeps them when they are all there is', () => {
    expect(sheetProductIds(['a'], ['a'])).toEqual(['a'])
  })
  it('is empty when the studio named none', () => {
    expect(sheetProductIds([], [])).toEqual([])
  })
})

describe('what a cancelled production says it kept', () => {
  it('says nothing until the campaign was read again', () => {
    expect(keptLine(undefined)).toBeUndefined()
  })
  it("says none were kept, from the studio's own count of creatives", () => {
    expect(keptLine(0)).toBe('None of them were kept.')
  })
  it('says how many were kept when the cancel came after they were saved', () => {
    expect(keptLine(1)).toBe('1 creative was kept.')
    expect(keptLine(30)).toBe('30 creatives were kept.')
  })
})
