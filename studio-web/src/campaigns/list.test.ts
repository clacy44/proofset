import { describe, expect, it } from 'vitest'
import { cell, counts, matrix, summary } from '../shared/testing'
import {
  campaignIdFor,
  copyName,
  numberedName,
  filterCampaigns,
  filterOf,
  isValidId,
  NO_FILTER,
  pickCoverCells,
  slugify,
  sortCampaigns,
  statusFor,
  uniqueId
} from './list'

const list = [
  summary({
    id: 'golden',
    name: 'Golden Mornings',
    brandId: 'migasol',
    brandName: 'MigaSol',
    status: 'inProduction',
    counts: counts({ blocking: 1 }),
    updatedAt: '2026-03-01T00:00:00Z'
  }),
  summary({
    id: 'summer',
    name: 'Summer Refresh',
    brandId: 'larkwell',
    brandName: 'Larkwell',
    status: 'approved',
    updatedAt: '2026-02-01T00:00:00Z'
  }),
  summary({
    id: 'sunny',
    name: 'Sunny Days',
    brandId: 'larkwell',
    brandName: 'Larkwell',
    status: 'draft',
    updatedAt: '2026-02-20T00:00:00Z'
  }),
  summary({
    id: 'winter',
    name: 'Winter Warmers',
    brandId: 'migasol',
    brandName: 'MigaSol',
    status: 'archived',
    archived: true,
    updatedAt: '2025-02-01T00:00:00Z'
  }),
  summary({
    id: 'fresh',
    name: 'Fresh one',
    brandId: 'migasol',
    brandName: 'MigaSol',
    status: 'ready',
    updatedAt: '2026-02-25T00:00:00Z'
  })
]

describe('filters', () => {
  it('maps every status to one of four filters', () => {
    expect(list.map(filterOf)).toEqual(['review', 'approved', 'draft', 'archived', 'draft'])
  })

  it('filters by brand, status and text together', () => {
    expect(filterCampaigns(list, NO_FILTER)).toHaveLength(5)
    expect(filterCampaigns(list, { ...NO_FILTER, brandId: 'larkwell' }).map((c) => c.id)).toEqual(['summer', 'sunny'])
    expect(filterCampaigns(list, { ...NO_FILTER, status: 'draft' }).map((c) => c.id)).toEqual(['sunny', 'fresh'])
    expect(filterCampaigns(list, { q: 'REFRESH', brandId: 'all', status: 'any' }).map((c) => c.id)).toEqual(['summer'])
    expect(filterCampaigns(list, { q: 'migasol', brandId: 'all', status: 'archived' }).map((c) => c.id)).toEqual([
      'winter'
    ])
    expect(filterCampaigns(list, { q: 'nothing like this', brandId: 'all', status: 'any' })).toEqual([])
  })

  it('orders blocked work first, the archive last, newest first inside a group', () => {
    expect(sortCampaigns(list).map((c) => c.id)).toEqual(['golden', 'summer', 'fresh', 'sunny', 'winter'])
  })
})

describe('stamps', () => {
  it('holds a campaign with blocking issues and passes the others through', () => {
    expect(statusFor(list[0]!)).toBe('blocked')
    expect(statusFor(summary({ status: 'inProduction' }))).toBe('review')
    expect(statusFor(list[1]!)).toBe('approved')
    expect(statusFor(list[4]!)).toBe('draft')
    expect(statusFor(list[3]!)).toBe('archived')
  })
})

describe('identifiers', () => {
  it("slugifies to the contract's pattern", () => {
    expect(slugify('Golden Mornings!')).toBe('golden-mornings')
    expect(slugify('  Ma\u00f1anas de verano \u2014 2026  ')).toBe('mananas-de-verano-2026')
    expect(slugify('***')).toBe('')
    expect(slugify('a'.repeat(100))).toHaveLength(64)
  })

  it('builds a campaign id from brand and name and makes it unique', () => {
    expect(campaignIdFor('migasol', 'Golden Mornings', new Set())).toBe('migasol-golden-mornings')
    expect(campaignIdFor('migasol', 'Golden Mornings', new Set(['migasol-golden-mornings']))).toBe(
      'migasol-golden-mornings-2'
    )
    expect(campaignIdFor('migasol', '???', new Set())).toBe('migasol-campaign')
    expect(isValidId(campaignIdFor('migasol', 'x'.repeat(200), new Set()))).toBe(true)
  })

  it('keeps a numbered suffix inside 64 characters', () => {
    const long = 'a'.repeat(64)
    const next = uniqueId(long, new Set([long]))
    expect(next).toHaveLength(64)
    expect(next.endsWith('-2')).toBe(true)
  })

  it('validates identifiers as the server does, including Windows device names', () => {
    expect(isValidId('summer-refresh')).toBe(true)
    for (const bad of ['', 'Summer', 'a--b', '-a', 'a-', 'con', 'nul', 'com1', 'lpt9', 'a b', 'x'.repeat(65)])
      expect(isValidId(bad)).toBe(false)
  })

  it('names a copy, and a copy of a copy', () => {
    expect(copyName('Golden Mornings')).toBe('Golden Mornings copy')
    expect(copyName('Golden Mornings copy', ['Golden Mornings copy'])).toBe('Golden Mornings copy 2')
    expect(copyName('Golden Mornings copy 2', ['Golden Mornings copy', 'Golden Mornings copy 2'])).toBe(
      'Golden Mornings copy 3'
    )
  })

  it('numbers a fresh name when one is taken, ignoring case and the space round a name', () => {
    expect(numberedName('Brand campaign', [])).toBe('Brand campaign')
    expect(numberedName('Brand campaign', ['Other'])).toBe('Brand campaign')
    expect(numberedName('Brand campaign', [' brand CAMPAIGN '])).toBe('Brand campaign 2')
    expect(numberedName('Brand campaign', ['Brand campaign', 'Brand campaign 2', 'Brand campaign 4'])).toBe(
      'Brand campaign 3'
    )
  })
})

describe('pickCoverCells', () => {
  const cells = [
    cell({ key: 'p/story/en', productId: 'p', formatId: 'story', locale: 'en' }),
    cell({ key: 'p/social-square/en', productId: 'p', formatId: 'social-square', locale: 'en' }),
    cell({ key: 'p/story/es', productId: 'p', formatId: 'story', locale: 'es' }),
    cell({ key: 'q/skyscraper/en', productId: 'q', formatId: 'skyscraper', locale: 'en' }),
    cell({ key: 'p/leaderboard/en', productId: 'p', formatId: 'leaderboard', locale: 'en', exists: false }),
    cell({ key: 'p/billboard/en', productId: 'p', formatId: 'billboard', locale: 'en' })
  ]
  const m = { ...matrix(cells), products: [{ id: 'p', name: 'P', description: '' }], locales: ['en', 'es'] }

  it('takes the first product in the first locale, preferred formats first, and only creatives that exist', () => {
    expect(pickCoverCells(m).map((c) => c.key)).toEqual(['p/story/en', 'p/social-square/en', 'p/billboard/en'])
    expect(pickCoverCells(m, 1).map((c) => c.key)).toEqual(['p/story/en'])
  })

  it('is empty without a matrix or without creatives', () => {
    expect(pickCoverCells(undefined)).toEqual([])
    expect(pickCoverCells(matrix([cell({ exists: false })]))).toEqual([])
  })
})
