import { describe, expect, it } from 'vitest'
import type { BrandInput } from '../../api/types'
import {
  campaignsUsing,
  draftOf,
  foldVoice,
  inUseSentence,
  IN_USE_RULE,
  isDirty,
  nextKitAfter,
  usedByText
} from './draft'
import { colorOf, withDerivedColors } from './colors'
import { summary } from '../../shared/testing'

const brand: BrandInput = {
  name: 'MigaSol',
  textColor: '#FFFFFF',
  accentColor: '#E9A21E',
  imageStyle: '',
  promptTemplate: '',
  prohibitedWords: ['free'],
  prohibitedWordsByLocale: { 'es-MX': ['gratis'] },
  colors: { primary: '#4A2410', secondary: '#E9A21E', surface: '#FBF2E1', ink: '#2B1608', onAccent: '#2B1608' },
  template: 'orbit',
  formats: [],
  adCopy: {}
}

describe('changes and use', () => {
  it('knows when the form differs from the server, whatever the key order', () => {
    const view = {
      id: 'migasol',
      brand,
      meta: {
        id: 'migasol',
        name: 'MigaSol',
        revision: 1,
        logoAssets: { primary: 'a' },
        voice: '',
        tone: '',
        guidelines: '',
        approvedMessaging: [],
        packagingReferences: [],
        referenceImagery: [],
        createdAt: 't',
        updatedAt: 't'
      },
      tokens: {},
      display: { family: 'x', weight: 400, italic: false },
      text: { family: 'x', weight: 400, italic: false }
    }
    const a = draftOf(view)
    const b = draftOf(view)
    expect(isDirty(a, b)).toBe(false)
    b.brand = { ...b.brand, name: 'Other' }
    expect(isDirty(a, b)).toBe(true)
    const reordered = {
      meta: a.meta,
      brand: Object.fromEntries(Object.entries(a.brand).reverse()) as unknown as BrandInput
    }
    expect(isDirty(a, reordered)).toBe(false)
  })

  it("never puts the studio's own kit instance into a draft, so no save sends it", () => {
    const view = {
      id: 'migasol',
      brand,
      meta: {
        id: 'migasol',
        name: 'MigaSol',
        revision: 1,
        instance: 'inst-1',
        logoAssets: { primary: 'a' },
        voice: '',
        tone: '',
        guidelines: '',
        approvedMessaging: [],
        packagingReferences: [],
        referenceImagery: [],
        createdAt: 't',
        updatedAt: 't'
      },
      tokens: {},
      display: { family: 'x', weight: 400, italic: false },
      text: { family: 'x', weight: 400, italic: false }
    }
    expect('instance' in draftOf(view).meta).toBe(false)
    expect(view.meta.instance).toBe('inst-1')
  })

  it('counts the campaigns that use a brand kit', () => {
    const list = [
      summary({ id: 'a', brandId: 'migasol' }),
      summary({ id: 'b', brandId: 'larkwell' }),
      summary({ id: 'c', brandId: 'migasol', archived: true })
    ]
    expect(campaignsUsing(list, 'migasol').map((c) => c.id)).toEqual(['a', 'c'])
    expect([usedByText(0), usedByText(1), usedByText(3)]).toEqual([
      'Not used by any campaign yet',
      'Used by 1 campaign',
      'Used by 3 campaigns'
    ])
  })
  it('fills the colors a brand does not hold from the derived tokens, without changing a brand that has its own', () => {
    const derived = withDerivedColors(
      { ...brand, colors: undefined },
      { primary: '#111111', secondary: '#222222', surface: '#333333', ink: '#444444', onAccent: '#555555' }
    )
    expect(colorOf(derived, 'surface')).toBe('#333333')
    expect(withDerivedColors(brand, { primary: '#000000' })).toBe(brand)
  })
})

describe('voice and tone, one field', () => {
  const meta = {
    id: 'k',
    name: 'K',
    revision: 3,
    sealRevision: 2,
    instance: 'inst',
    logoAssets: { primary: 'a' },
    voice: 'Warm and plain',
    tone: 'Friendly',
    guidelines: 'g',
    approvedMessaging: ['One line'],
    packagingReferences: ['p1'],
    referenceImagery: ['r1'],
    createdAt: 't',
    updatedAt: 't'
  }
  const view = {
    id: 'k',
    brand,
    meta,
    tokens: {},
    display: { family: 'x', weight: 400, italic: false },
    text: { family: 'x', weight: 400, italic: false }
  }

  it('joins a tone to the voice on its own line, and a tone the voice already says is not repeated', () => {
    expect(foldVoice('Warm and plain', 'Friendly')).toBe('Warm and plain\nFriendly')
    expect(foldVoice('', 'Friendly')).toBe('Friendly')
    expect(foldVoice('Warm and friendly', 'Friendly')).toBe('Warm and friendly')
    expect(foldVoice('Warm', '  ')).toBe('Warm')
  })

  it('loads a kit with its tone folded into the voice and saves the tone back empty, keeping what the page does not show', () => {
    const d = draftOf(view)
    expect(d.meta.voice).toBe('Warm and plain\nFriendly')
    expect(d.meta.tone).toBe('')
    expect(d.meta.packagingReferences).toEqual(['p1'])
    expect(d.meta.referenceImagery).toEqual(['r1'])
    expect('sealRevision' in d.meta).toBe(false)
    expect(view.meta.tone).toBe('Friendly')
  })

  it('is not dirty just because the tone was folded', () => {
    expect(isDirty(draftOf(view), draftOf(view))).toBe(false)
  })
})

describe('deleting a brand kit', () => {
  it('says which campaigns use the kit, and the rule', () => {
    expect(inUseSentence('MigaSol', [{ name: 'Golden Mornings', archived: false }])).toBe(
      'MigaSol is used by 1 campaign: Golden Mornings.'
    )
    expect(
      inUseSentence('Larkwell', [
        { name: 'Summer refresh', archived: false },
        { name: 'Spring launch', archived: false }
      ])
    ).toBe('Larkwell is used by 2 campaigns: Summer refresh, Spring launch.')
    expect(IN_USE_RULE).toBe('A brand kit that campaigns use cannot be deleted.')
  })

  it('marks an archived campaign, which the Campaigns page does not list among the live ones', () => {
    expect(
      inUseSentence('MigaSol', [
        { name: 'Golden Mornings', archived: false },
        { name: 'Summer Refresh', archived: true }
      ])
    ).toBe('MigaSol is used by 2 campaigns: Golden Mornings, Summer Refresh (archived).')
    expect(inUseSentence('MigaSol', [{ name: 'Old', archived: true }])).toBe(
      'MigaSol is used by 1 campaign: Old (archived).'
    )
  })

  it('opens the next kit after a delete, the previous one for the last, and none when it was the only one', () => {
    expect(nextKitAfter(['a', 'b', 'c'], 'a')).toBe('b')
    expect(nextKitAfter(['a', 'b', 'c'], 'b')).toBe('c')
    expect(nextKitAfter(['a', 'b', 'c'], 'c')).toBe('b')
    expect(nextKitAfter(['a'], 'a')).toBeUndefined()
    expect(nextKitAfter([], 'a')).toBeUndefined()
    expect(nextKitAfter(['a', 'b'], 'zzz')).toBe('a')
  })
})
