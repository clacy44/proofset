import { describe, expect, it } from 'vitest'
import type { Asset } from '../api/types'
import type { Dependent } from '../api/types'
import {
  creativeCount,
  elsewhereLine,
  filterAssets,
  followingAsset,
  groupUsage,
  kindCounts,
  languageMarks,
  languagesOf,
  nameList,
  normalizeTags,
  NO_ASSET_FILTER,
  parseTags,
  partitionRemoval,
  percent,
  pickerList,
  pruneSelection,
  roleWord,
  sharedTags,
  sizesOf,
  splitExtension,
  tagCounts,
  usageTitle,
  usedInSummary
} from './library'
import { heroBadge, providerLine, sourceJoin, sourceLine } from './kinds'

function asset(over: Partial<Asset> & Pick<Asset, 'id'>): Asset {
  return {
    name: over.id + '.png',
    kind: 'packshot',
    brandId: 'migasol',
    tags: [],
    description: '',
    status: 'active',
    file: {
      name: over.id + '.png',
      mediaType: 'image/png',
      width: 100,
      height: 100,
      bytes: 10,
      sha256: 'x',
      hasAlpha: false
    },
    provenance: { origin: 'uploaded', derivedFrom: [], placeholder: false, createdAt: 't' },
    createdAt: 't',
    updatedAt: 't',
    ...over
  }
}

const items = [
  asset({ id: 'a', kind: 'packshot', tags: ['pack', 'hero'] }),
  asset({ id: 'b', kind: 'hero', tags: ['hero', 'syrup'] }),
  asset({ id: 'c', kind: 'hero', tags: [] }),
  asset({ id: 'd', kind: 'logo', tags: ['logo'] })
]

describe('filters and counts', () => {
  it('filters by kind and tag together', () => {
    expect(filterAssets(items, NO_ASSET_FILTER)).toHaveLength(4)
    expect(filterAssets(items, { kind: 'hero', tag: '' }).map((a) => a.id)).toEqual(['b', 'c'])
    expect(filterAssets(items, { kind: 'all', tag: 'hero' }).map((a) => a.id)).toEqual(['a', 'b'])
    expect(filterAssets(items, { kind: 'hero', tag: 'hero' }).map((a) => a.id)).toEqual(['b'])
    expect(filterAssets(items, { kind: 'cutout', tag: '' })).toEqual([])
  })

  it('counts kinds in the usual order and leaves out empty ones', () => {
    expect(kindCounts(items)).toEqual([
      { kind: 'packshot', count: 1 },
      { kind: 'hero', count: 2 },
      { kind: 'logo', count: 1 }
    ])
  })

  it('counts tags, most used first', () => {
    expect(tagCounts(items)).toEqual([
      { tag: 'hero', count: 2 },
      { tag: 'logo', count: 1 },
      { tag: 'pack', count: 1 },
      { tag: 'syrup', count: 1 }
    ])
  })
})

describe('tags as typed', () => {
  it('trims, lower-cases, drops hashes, empties and repeats', () => {
    expect(parseTags(' #Syrup, family ,, kitchen,family ,#  ')).toEqual(['syrup', 'family', 'kitchen'])
    expect(parseTags('')).toEqual([])
  })
})

describe('names', () => {
  it('splits a file name from its extension', () => {
    expect(splitExtension('migasol-pack.png')).toEqual({ stem: 'migasol-pack', ext: '.png' })
    expect(splitExtension('archive.tar.gz')).toEqual({ stem: 'archive.tar', ext: '.gz' })
    expect(splitExtension('noextension')).toEqual({ stem: 'noextension', ext: '' })
    expect(splitExtension('.hidden')).toEqual({ stem: '.hidden', ext: '' })
  })
})

const hero = (campaignId: string, productId: string): Dependent => ({
  type: 'campaignHero',
  label: 'x',
  role: 'hero',
  campaignId,
  campaignName: 'Camp ' + campaignId,
  productId,
  productName: 'Prod ' + productId
})
const creative = (campaignId: string, productId: string, formatId: string, locale: string): Dependent => ({
  type: 'document',
  label: 'Creative a/b/c in the campaign',
  role: 'creative',
  campaignId,
  campaignName: 'Camp ' + campaignId,
  productId,
  productName: 'Prod ' + productId,
  formatId,
  formatName: 'Size ' + formatId,
  locale,
  key: productId + '/' + formatId + '/' + locale
})
const logo: Dependent = { type: 'brandLogo', label: 'x', role: 'brandLogo', brandId: 'b1', brandName: 'Larkwell' }

describe('usage, grouped', () => {
  const thirty = [
    hero('c1', 'p1'),
    ...['s1', 's2', 's3'].flatMap((f) => ['en', 'es-MX'].map((l) => creative('c1', 'p1', f, l))),
    creative('c1', 'p2', 's1', 'en'),
    hero('c2', 'p1')
  ]

  it('makes one group per campaign and product, with the creatives behind it, in the server order', () => {
    const { groups, brands } = groupUsage(thirty)
    expect(groups.map(usageTitle)).toEqual([
      'Camp c1 \u00b7 Prod p1',
      'Camp c1 \u00b7 Prod p2',
      'Camp c2 \u00b7 Prod p1'
    ])
    expect(groups[0]!.creatives).toHaveLength(6)
    expect(groups[0]!.creatives[1]).toEqual({
      key: 'p1/s1/es-MX',
      formatName: 'Size s1',
      formatId: 's1',
      locale: 'es-MX'
    })
    expect(brands).toEqual([])
  })

  it('names the role and counts the creatives', () => {
    const { groups } = groupUsage(thirty)
    expect(groups.map(roleWord)).toEqual(['Flat picture', 'In creatives', 'Flat picture'])
    expect(roleWord({ ...groups[0]!, reference: true })).toBe('Flat picture and reference')
    expect(roleWord({ ...groups[0]!, hero: false, reference: true })).toBe('Reference')
    expect([creativeCount(1), creativeCount(30)]).toEqual(['1 creative', '30 creatives'])
  })

  it('names the languages of the creatives, never their codes', () => {
    const { groups } = groupUsage(thirty)
    expect(languagesOf(groups[0]!.creatives)).toBe('English and Spanish (Mexico)')
    expect(languagesOf(groups[1]!.creatives)).toBe('English')
    expect(languagesOf([])).toBe('')
  })

  it('keeps a removed product and a removed size readable, and brand kits apart', () => {
    const { groups, brands } = groupUsage([
      { ...creative('c1', 'gone', 's1', 'en'), productName: undefined, formatName: undefined },
      logo,
      { type: 'brandReference', label: 'x', role: 'other', brandId: 'b2', brandName: 'MigaSol' }
    ])
    expect(groups[0]!.productName).toBe('Removed product')
    expect(groups[0]!.creatives[0]!.formatName).toBeUndefined()
    expect(brands).toEqual([
      { brandId: 'b1', brandName: 'Larkwell', role: 'brandLogo' },
      { brandId: 'b2', brandName: 'MigaSol', role: 'other' }
    ])
  })

  it('draws one entry to a size, its languages in the order the server listed them', () => {
    const { groups } = groupUsage(thirty)
    const sizes = sizesOf(groups[0]!.creatives)
    expect(sizes.map((s) => s.id)).toEqual(['s1', 's2', 's3'])
    expect(sizes.map((s) => s.formatName)).toEqual(['Size s1', 'Size s2', 'Size s3'])
    expect(sizes.map((s) => s.creatives.length)).toEqual([2, 2, 2])
    expect(sizes.map((s) => s.creatives.map((c) => c.key))).toEqual([
      ['p1/s1/en', 'p1/s1/es-MX'],
      ['p1/s2/en', 'p1/s2/es-MX'],
      ['p1/s3/en', 'p1/s3/es-MX']
    ])
    expect(sizesOf([])).toEqual([])
  })

  it('keeps the order in which sizes first appear, even when the server interleaves them', () => {
    const mixed = [
      creative('c1', 'p1', 's2', 'en'),
      creative('c1', 'p1', 's1', 'en'),
      creative('c1', 'p1', 's2', 'es-MX')
    ].map((d) => groupUsage([d]).groups[0]!.creatives[0]!)
    expect(sizesOf(mixed).map((s) => [s.id, s.creatives.length])).toEqual([
      ['s2', 2],
      ['s1', 1]
    ])
  })

  it('keeps a removed size as a size of its own, and reads a missing size id from the key', () => {
    const { groups } = groupUsage([
      { ...creative('c1', 'p1', 'gone', 'en'), formatName: undefined },
      creative('c1', 'p1', 's1', 'en'),
      { ...creative('c1', 'p1', 'gone', 'es-MX'), formatName: undefined }
    ])
    const sizes = sizesOf(groups[0]!.creatives)
    expect(sizes.map((s) => [s.id, s.formatName, s.creatives.length])).toEqual([
      ['gone', undefined, 2],
      ['s1', 'Size s1', 1]
    ])
    expect(sizesOf([{ key: 'p1/old/en', locale: 'en' }]).map((s) => s.id)).toEqual(['old'])
  })

  it('marks each language by its short name, and by its full name only when two of a group share one', () => {
    const { groups } = groupUsage(thirty)
    expect([...languageMarks(groups[0]!.creatives)]).toEqual([
      ['en', 'English'],
      ['es-MX', 'Spanish']
    ])
    const two = [
      creative('c1', 'p1', 's1', 'es-MX'),
      creative('c1', 'p1', 's1', 'es-ES'),
      creative('c1', 'p1', 's1', 'en')
    ].map((d) => groupUsage([d]).groups[0]!.creatives[0]!)
    expect([...languageMarks(two)]).toEqual([
      ['es-MX', 'Spanish (Mexico)'],
      ['es-ES', 'Spanish (Spain)'],
      ['en', 'English']
    ])
    expect(languageMarks([]).size).toBe(0)
  })

  it('says in one line what keeps a picture from being deleted', () => {
    expect(usedInSummary([])).toBe('')
    expect(usedInSummary(thirty)).toBe('Used in 2 campaigns')
    expect(usedInSummary([hero('c1', 'p1')])).toBe('Used in 1 campaign')
    expect(usedInSummary([hero('c1', 'p1'), logo])).toBe('Used in 1 campaign and a brand kit')
    expect(usedInSummary([logo])).toBe('Used in a brand kit')
  })

  it('keeps upload progress between 0 and 100', () => {
    expect([percent(-1), percent(0.4), percent(0.999), percent(3)]).toEqual([0, 40, 100, 100])
  })
})

describe('selection and tags', () => {
  const shownNow = [asset({ id: 'a', tags: ['x', 'y'] }), asset({ id: 'b', tags: ['y', 'z'] }), asset({ id: 'c' })]

  it('keeps only what is shown, and keeps a picture that has just arrived', () => {
    expect(pruneSelection(['a', 'b'], shownNow)).toEqual(['a', 'b'])
    expect(pruneSelection(['a', 'gone'], shownNow)).toEqual(['a'])
    expect(pruneSelection(['gone'], shownNow)).toEqual([])
    expect(pruneSelection(['new'], shownNow, ['new'])).toEqual(['new'])
    const same = ['a']
    expect(pruneSelection(same, shownNow)).toBe(same)
  })

  it('moves on to the picture that took the place of one that left, else the one before', () => {
    expect(followingAsset(shownNow, 'a')?.id).toBe('b')
    expect(followingAsset(shownNow, 'b')?.id).toBe('c')
    expect(followingAsset(shownNow, 'c')?.id).toBe('b')
    expect(followingAsset([shownNow[0]!], 'a')).toBeUndefined()
    expect(followingAsset(shownNow, 'nope')).toBeUndefined()
  })

  it('finds the tags all of them share and normalizes edited lists', () => {
    expect(sharedTags([shownNow[0]!, shownNow[1]!])).toEqual(['y'])
    expect(sharedTags(shownNow)).toEqual([])
    expect(sharedTags([])).toEqual([])
    expect(normalizeTags(['Beach', '#Sun', ' beach ', ''])).toEqual(['beach', 'sun'])
  })

  it('lists names for a sentence', () => {
    expect(nameList(['a'])).toBe('a')
    expect(nameList(['a', 'b'])).toBe('a and b')
    expect(nameList(['a', 'b', 'c'])).toBe('a, b and c')
    expect(nameList(['a', 'b', 'c', 'd', 'e'])).toBe('a, b, c and 2 more')
  })
})

describe('the picker list', () => {
  const found = [
    asset({ id: 'p1', kind: 'packshot' }),
    asset({ id: 'h1', kind: 'hero' }),
    asset({ id: 'l1', kind: 'logo' }),
    asset({ id: 'i1', kind: 'icon' })
  ]
  const kinds = ['packshot', 'hero'] as const

  it('offers only the kinds asked for, the current one first', () => {
    expect(pickerList(found, kinds, '').shown.map((a) => a.id)).toEqual(['p1', 'h1'])
    expect(pickerList(found, kinds, '', 'h1').shown.map((a) => a.id)).toEqual(['h1', 'p1'])
  })

  it('lists the current picture even when its kind is not offered, until a search narrows the list', () => {
    expect(pickerList(found, kinds, '', 'l1').shown.map((a) => a.id)).toEqual(['l1', 'p1', 'h1'])
    expect(pickerList([found[2]!], kinds, 'logo', 'l1').shown).toEqual([])
  })

  it('says how many matches were left out, by type', () => {
    expect(pickerList([found[2]!], kinds, 'logo').elsewhere).toHaveLength(1)
    expect(elsewhereLine([found[2]!])).toBe('Found 1 Logo lockup, not offered here.')
    expect(elsewhereLine([found[3]!])).toBe('Found 1 Icon, not offered here.')
    expect(elsewhereLine([found[2]!, found[3]!])).toBe('Found 2 pictures of other types, not offered here.')
    expect(elsewhereLine([found[3]!, asset({ id: 'i2', kind: 'icon' })])).toBe('Found 2 Icons, not offered here.')
  })
})

describe('who a delete reaches', () => {
  const a = asset({ id: 'a' })
  const b = asset({ id: 'b' })
  const c = asset({ id: 'c' })
  const d = asset({ id: 'd' })

  it('splits the pictures into free, in use and not known', () => {
    const usage = new Map<string, Dependent[] | undefined>([
      ['a', []],
      ['b', [hero('c1', 'p1')]],
      ['c', undefined]
    ])
    const { deletable, staying, unknown } = partitionRemoval([a, b, c, d], usage)
    expect(deletable.map((x) => x.id)).toEqual(['a'])
    expect(staying.map((x) => x.id)).toEqual(['b'])
    // c failed to answer, and d was never asked: neither is ever offered for deletion
    expect(unknown.map((x) => x.id)).toEqual(['c', 'd'])
  })

  it('leaves nothing out and keeps the order it was given', () => {
    const usage = new Map<string, Dependent[] | undefined>([
      ['d', []],
      ['c', []],
      ['b', []]
    ])
    const out = partitionRemoval([d, c, b], usage)
    expect(out.deletable.map((x) => x.id)).toEqual(['d', 'c', 'b'])
    expect(out.staying).toEqual([])
    expect(out.unknown).toEqual([])
  })
})

describe('provenance words', () => {
  it('says how a flat picture came to be', () => {
    expect(heroBadge(undefined)).toBe('Picture not found')
    expect(heroBadge(asset({ id: 'u', kind: 'packshot' }))).toBe('Uploaded product packshot')
    expect(
      heroBadge(
        asset({
          id: 'g',
          kind: 'hero',
          provenance: { origin: 'generated', derivedFrom: ['x'], placeholder: false, createdAt: 't' }
        })
      )
    ).toBe('Generated from a reference photo')
    expect(
      heroBadge(
        asset({
          id: 'p',
          kind: 'hero',
          provenance: { origin: 'generated', derivedFrom: [], placeholder: true, createdAt: 't' }
        })
      )
    ).toBe('Stand-in picture')
    // a copy of a stand-in is a stand-in too, whatever its origin
    expect(
      heroBadge(
        asset({
          id: 'd',
          kind: 'hero',
          provenance: { origin: 'derived', derivedFrom: ['p'], placeholder: true, createdAt: 't' }
        })
      )
    ).toBe('Stand-in picture')
    expect(
      heroBadge(
        asset({
          id: 'r',
          kind: 'hero',
          provenance: { origin: 'uploaded', derivedFrom: [], placeholder: true, createdAt: 't' }
        })
      )
    ).toBe('Stand-in picture')
    expect(
      heroBadge(
        asset({
          id: 's',
          kind: 'hero',
          provenance: { origin: 'seeded', derivedFrom: [], placeholder: false, createdAt: 't' }
        })
      )
    ).toBe('Demo flat picture')
  })

  it('names the provider and model when they are recorded', () => {
    const gen = asset({
      id: 'g',
      provenance: {
        origin: 'generated',
        derivedFrom: [],
        provider: 'gemini',
        model: 'm-1',
        placeholder: false,
        createdAt: 't'
      }
    })
    expect(providerLine(gen)).toBe('Gemini \u00b7 m-1')
    expect(providerLine(asset({ id: 'u' }))).toBe('Uploaded by you')
    expect(
      providerLine(
        asset({
          id: 'o',
          provenance: { origin: 'generated', derivedFrom: [], placeholder: false, note: 'earlier run', createdAt: 't' }
        })
      )
    ).toBe('earlier run')
  })

  it('says where a picture came from in a few words, and never prints the pipeline note', () => {
    const prov = (over: Partial<Asset['provenance']>): Asset['provenance'] => ({
      origin: 'uploaded',
      derivedFrom: [],
      placeholder: false,
      createdAt: 't',
      ...over
    })
    expect(sourceLine(asset({ id: 'u' }))).toBe('Uploaded')
    expect(
      sourceLine(
        asset({ id: 's', provenance: prov({ origin: 'seeded', note: 'examples/larkwell/assets/x/hero.jpg' }) })
      )
    ).toBe('Demo picture')
    expect(
      sourceLine(
        asset({
          id: 'g',
          provenance: prov({
            origin: 'generated',
            note: 'generated by an earlier pipeline run; provider and model were not recorded'
          })
        })
      )
    ).toBe('Generated')
    expect(
      sourceLine(asset({ id: 'gp', provenance: prov({ origin: 'generated', provider: 'gemini', model: 'm-1' }) }))
    ).toBe('Generated \u00b7 Gemini')
    expect(
      sourceLine(
        asset({ id: 'p', provenance: prov({ origin: 'generated', provider: 'placeholder', placeholder: true }) })
      )
    ).toBe('Generated \u00b7 Stand-in')
    expect(sourceLine(asset({ id: 'd', provenance: prov({ origin: 'derived', derivedFrom: ['u'] }) }))).toBe('Copy')
    // a copy was not made by a provider: the provider is its original's
    expect(
      sourceLine(
        asset({
          id: 'dp',
          provenance: prov({ origin: 'derived', derivedFrom: ['u'], provider: 'gemini', model: 'm-1' })
        })
      )
    ).toBe('Copy')
  })

  it('says that Photoroom cut a cut-out out, and keeps "Copy of" for the studio\'s own', () => {
    const cutout = (provider?: string) =>
      asset({
        id: 'c',
        kind: 'cutout',
        provenance: {
          origin: 'derived',
          derivedFrom: ['p'],
          placeholder: false,
          createdAt: 't',
          ...(provider ? { provider, note: 'Background removed by Photoroom' } : {})
        }
      })
    expect(sourceLine(cutout('photoroom'))).toBe('Cut out by Photoroom')
    expect(sourceJoin(cutout('photoroom'))).toBe('from')
    expect(sourceLine(cutout())).toBe('Copy')
    expect(sourceJoin(cutout())).toBe('of')
  })

  it('joins a copy to its original with "of" and anything made from a picture with "from"', () => {
    const prov = (over: Partial<Asset['provenance']>): Asset['provenance'] => ({
      origin: 'uploaded',
      derivedFrom: [],
      placeholder: false,
      createdAt: 't',
      ...over
    })
    expect(sourceJoin(asset({ id: 'g', provenance: prov({ origin: 'generated', derivedFrom: ['x'] }) }))).toBe('from')
    expect(sourceJoin(asset({ id: 'e', provenance: prov({ origin: 'edited', derivedFrom: ['x'] }) }))).toBe('from')
    expect(sourceJoin(asset({ id: 'd', provenance: prov({ origin: 'derived', derivedFrom: ['x'] }) }))).toBe('of')
  })
})
