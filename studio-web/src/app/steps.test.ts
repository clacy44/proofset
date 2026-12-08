import { describe, expect, it } from 'vitest'
import type { Format } from '../api/types'
import { nextStep } from './nextStep'
import { computeSteps, designAddress, firstCreative, productsWithHero, type StepKey } from './steps'
import { tallyOf } from './tally'
import { cell, counts, matrix, view } from '../shared/testing'

const state = (steps: ReturnType<typeof computeSteps>, key: StepKey) => steps.find((s) => s.key === key)!

describe('computeSteps', () => {
  it('reads each step from the campaign data', () => {
    const v = view({
      counts: counts({ documents: 8, expected: 8, blocking: 1, warnings: 1, approved: 5, reviewed: 8 })
    })
    const steps = computeSteps({ view: v, exportCount: 0 })
    expect(steps.map((s) => s.key)).toEqual(['brief', 'assets', 'design', 'review', 'export'])
    expect(state(steps, 'brief')).toMatchObject({ done: true, text: 'Complete' })
    expect(state(steps, 'assets')).toMatchObject({ done: true, text: '2/2 pictures' })
    expect(state(steps, 'design')).toMatchObject({ done: true, text: '8 creatives' })
    expect(state(steps, 'review')).toMatchObject({
      done: false,
      attention: true,
      text: '1 to fix',
      detail: '1 to fix, 5 of 8 approved, 1 warning'
    })
    // the export page exports what is approved while another creative is to fix, so the step is not locked by it (W3.1)
    expect(state(steps, 'export')).toMatchObject({ locked: false, text: '5 approved', detail: '5 approved' })
    expect(state(steps, 'export').lockedReason).toBeUndefined()
  })

  it('gives only a locked step a reason', () => {
    const steps = computeSteps({ view: view({ counts: counts({ approved: 2, reviewed: 8 }) }), exportCount: 0 })
    expect(steps.filter((s) => s.locked)).toEqual([])
    for (const s of steps) expect(s.lockedReason).toBeUndefined()
  })

  it('locks export only while nothing is created: the export page also exports what is not approved (W3.1, C1)', () => {
    const exp = (v: ReturnType<typeof view>, exports = 0) =>
      state(computeSteps({ view: v, exportCount: exports }), 'export')
    // nothing created
    expect(exp(view({ counts: counts({ documents: 0 }) }))).toMatchObject({
      locked: true,
      text: 'Waiting',
      lockedReason: 'Create creatives first'
    })
    // created, nothing approved: open, reading "0 approved", no reason; the page offers All and Selected as well
    const none = exp(view({ counts: counts({ approved: 0, reviewed: 8 }) }))
    expect(none).toMatchObject({ locked: false, state: 'todo', text: '0 approved', detail: '0 approved' })
    expect(none.lockedReason).toBeUndefined()
    // created, nothing approved, exports exist: the count of exports, still open
    expect(exp(view({ counts: counts({ approved: 0, reviewed: 8 }) }), 3)).toMatchObject({
      locked: false,
      text: '3 exports'
    })
    // one creative to fix and thirty approved: the export page exports them, so the step is open and says how many
    const some = view({ counts: counts({ documents: 31, expected: 31, blocking: 1, approved: 30, reviewed: 31 }) })
    expect(exp(some)).toMatchObject({
      locked: false,
      state: 'todo',
      text: '30 approved',
      detail: '30 approved',
      done: false
    })
    expect(exp(some).lockedReason).toBeUndefined()
    expect(exp(some, 2)).toMatchObject({ locked: false, text: '2 exports' })
  })

  it('counts the products that have a hero, by what the studio says each hero is', () => {
    const v = view({ heroes: { pancake: 'photo', syrup: 'none' } })
    const steps = computeSteps({ view: v, exportCount: 0 })
    expect(state(steps, 'assets')).toMatchObject({ done: false, warn: false, text: '1/2 pictures' })
    expect(productsWithHero(v, 'none')).toEqual([{ id: 'syrup', name: 'Syrup' }])
    expect(
      state(
        computeSteps({ view: view({ heroes: { pancake: 'generated', syrup: 'photo' } }), exportCount: 0 }),
        'assets'
      )
    ).toMatchObject({ done: true, text: '2/2 pictures' })
  })

  it('does not count a stand-in as a finished hero: amber "1 stand-in", no check', () => {
    const v = view({ heroes: { pancake: 'photo', syrup: 'standIn' } })
    expect(state(computeSteps({ view: v, exportCount: 0 }), 'assets')).toMatchObject({
      done: false,
      warn: true,
      attention: false,
      text: '1 stand-in',
      detail: '1 of 2 products has a stand-in picture'
    })
    expect(
      state(
        computeSteps({ view: view({ heroes: { pancake: 'standIn', syrup: 'standIn' } }), exportCount: 0 }),
        'assets'
      )
    ).toMatchObject({ done: false, warn: true, text: '2 stand-ins', detail: '2 of 2 products have stand-in pictures' })
    // a stand-in the person chose is a picture in the fraction; the amber says one is among them (W2.9)
    expect(
      state(computeSteps({ view: view({ heroes: { pancake: 'standIn', syrup: 'none' } }), exportCount: 0 }), 'assets')
    ).toMatchObject({
      done: false,
      warn: true,
      text: '1/2 pictures',
      detail: '1 of 2 products have a picture, 1 stand-in among them'
    })
    expect(
      state(computeSteps({ view: view({ heroes: { pancake: 'photo', syrup: 'none' } }), exportCount: 0 }), 'assets')
    ).toMatchObject({ warn: false, text: '1/2 pictures' })
  })

  it('names a product with no name by its position, never by its identifier', () => {
    const v = view({
      campaign: {
        brief: {
          ...view().campaign.brief,
          products: [
            { id: 'p-1f3a', name: '  ', description: '' },
            { id: 'p-2', name: 'Syrup', description: '' }
          ]
        }
      },
      heroes: { 'p-1f3a': 'none', 'p-2': 'photo' }
    })
    expect(productsWithHero(v, 'none')).toEqual([{ id: 'p-1f3a', name: 'Product 1' }])
  })

  it('tells a quiet draft what is left, and a campaign with creatives what is to fix (ruling G6)', () => {
    const draft = view({ problems: ['a', 'b'], counts: counts({ documents: 0 }) })
    expect(state(computeSteps({ view: draft, exportCount: 0 }), 'brief')).toMatchObject({
      done: false,
      attention: true,
      text: '2 left',
      detail: '2 things left in the brief'
    })
    const one = view({ problems: ['a'], counts: counts({ documents: 0 }) })
    expect(state(computeSteps({ view: one, exportCount: 0 }), 'brief')).toMatchObject({
      text: '1 left',
      detail: '1 thing left in the brief'
    })
    const made = view({ problems: ['a', 'b'], counts: counts({ documents: 8 }) })
    expect(state(computeSteps({ view: made, exportCount: 0 }), 'brief')).toMatchObject({
      text: '2 to fix',
      detail: '2 things to fix in the brief'
    })
    for (const v of [draft, one, made])
      expect(state(computeSteps({ view: v, exportCount: 0 }), 'brief').text.length).toBeLessThanOrEqual(14)
  })

  it('locks design while the brief has problems and review while nothing is created', () => {
    const v = view({
      problems: ['at least two products are required, but the brief has 1'],
      counts: counts({ documents: 0 })
    })
    const steps = computeSteps({ view: v, exportCount: 0 })
    expect(state(steps, 'brief')).toMatchObject({
      done: false,
      attention: true,
      text: '1 left',
      detail: '1 thing left in the brief'
    })
    expect(state(steps, 'design')).toMatchObject({
      locked: true,
      text: 'Waiting',
      detail: 'Waits for the brief',
      lockedReason: 'Finish the brief first'
    })
    expect(state(steps, 'review')).toMatchObject({ locked: true, lockedReason: 'Create creatives first' })
    expect(state(steps, 'export')).toMatchObject({ text: 'Waiting', detail: 'Nothing to export yet' })
  })

  it('marks the step being looked at as current and keeps its own facts', () => {
    const steps = computeSteps({ view: view(), exportCount: 0 }, 'assets')
    expect(state(steps, 'assets').state).toBe('current')
    expect(state(steps, 'assets').done).toBe(true)
    expect(state(steps, 'brief').state).toBe('done')
  })

  it('reports failed layouts as attention on design', () => {
    const v = view({ counts: counts({ documents: 6, failed: 2 }) })
    expect(state(computeSteps({ view: v, exportCount: 0 }), 'design')).toMatchObject({
      done: false,
      attention: true,
      text: '2 failed',
      detail: '6 created, 2 failed'
    })
  })

  it('finishes export only when everything is approved and exported', () => {
    const v = view({ counts: counts({ approved: 8 }) })
    expect(state(computeSteps({ view: v, exportCount: 0 }), 'export')).toMatchObject({
      done: false,
      text: '8 approved'
    })
    expect(state(computeSteps({ view: v, exportCount: 2 }), 'export')).toMatchObject({ done: true, text: '2 exports' })
    expect(state(computeSteps({ view: v, exportCount: 2 }), 'review')).toMatchObject({
      done: true,
      text: 'All approved'
    })
  })
})

describe('the review step', () => {
  const review = (v: ReturnType<typeof view>, m?: ReturnType<typeof matrix>) =>
    state(computeSteps({ view: v, matrix: m, exportCount: 0 }), 'review')

  it('says how far approval has come, the worst thing first', () => {
    expect(review(view({ counts: counts({ documents: 60, expected: 60, approved: 12, reviewed: 60 }) }))).toMatchObject(
      { text: '12/60 approved', detail: '12 of 60 approved' }
    )
    expect(
      review(view({ counts: counts({ documents: 60, expected: 60, approved: 12, blocking: 1, reviewed: 60 }) }))
    ).toMatchObject({ text: '1 to fix', attention: true })
    expect(review(view({ counts: counts({ approved: 8, reviewed: 8 }) }))).toMatchObject({
      text: 'All approved',
      done: true
    })
    expect(review(view({ counts: counts({ warnings: 4, reviewed: 8 }) }))).toMatchObject({ text: '4 warnings' })
  })

  it("says so when some creatives have no current review, from the studio's own count", () => {
    const v = view({ counts: counts({ documents: 3, expected: 3, reviewed: 1 }) })
    expect(review(v)).toMatchObject({ text: '2 need review', detail: '0 of 3 approved, 2 without a current review' })
    expect(review(view({ counts: counts({ documents: 3, expected: 3, reviewed: 0 }) }))).toMatchObject({
      text: 'Not reviewed',
      detail: 'Not reviewed'
    })
  })

  it('reads "Not reviewed" and "reviewed, nothing to fix" apart, without the matrix', () => {
    expect(review(view({ counts: counts({ reviewed: 0 }) }))).toMatchObject({ text: 'Not reviewed' })
    expect(review(view({ counts: counts({ reviewed: 8 }) }))).toMatchObject({ text: '0 approved' })
  })
})

describe('the review step when reviews are out of date', () => {
  const stale = (key: string, reason: 'creativeChanged' | 'brandKitChanged') => ({
    key,
    revision: 1,
    reviewedAt: '2026-12-05T06:00:00Z',
    worst: 'pass' as const,
    outcomes: [],
    stale: true,
    staleReason: reason
  })
  const v = view({ counts: counts({ documents: 3, expected: 3, reviewed: 0 }) })
  const m = matrix([cell({ key: 'a', worst: null }), cell({ key: 'b', worst: null }), cell({ key: 'c', worst: null })])

  it("counts them in the step text and its detail with the studio's reason", () => {
    const reviews = [stale('a', 'brandKitChanged'), stale('b', 'brandKitChanged'), stale('c', 'brandKitChanged')]
    const step = state(computeSteps({ view: v, matrix: m, exportCount: 0, reviews }), 'review')
    expect(step).toMatchObject({
      text: '3 need review',
      detail: 'Needs review: 3 (the brand kit changed), 0 of 3 approved'
    })
  })

  it('says both reasons when both apply', () => {
    const reviews = [stale('a', 'brandKitChanged'), stale('b', 'creativeChanged')]
    // the third creative has a current review, so only the two stale ones need one
    const v2 = view({ counts: counts({ documents: 3, expected: 3, reviewed: 1 }) })
    expect(state(computeSteps({ view: v2, matrix: m, exportCount: 0, reviews }), 'review').detail).toBe(
      'Needs review: 2 (1 because the creative changed, 1 because the brand kit changed), 0 of 3 approved'
    )
  })

  it("asks for a new review and says why, from the studio's field", () => {
    // the other two creatives have current reviews, so only the stale one needs a new one
    const v1 = view({ counts: counts({ documents: 3, expected: 3, reviewed: 2 }) })
    const next = nextStep({ view: v1, matrix: m, exportCount: 0, reviews: [stale('a', 'brandKitChanged')] })
    expect(next).toMatchObject({
      step: 4,
      title: 'Review 1 creative again',
      why: 'Needs review: the brand kit changed since its review, so it cannot be approved yet.'
    })
  })

  it('counts the creatives nobody reviewed with the stale ones, as the top bar does (one number for one thing)', () => {
    // 60 creatives: 20 reviewed and current, 10 with a stale review on record, 30 with no stored review at all
    const v60 = view({ counts: counts({ documents: 60, expected: 60, reviewed: 20 }) })
    const reviews = Array.from({ length: 10 }, (_, i) => stale('s' + i, 'brandKitChanged'))
    const facts = { view: v60, exportCount: 0, reviews }
    expect(state(computeSteps(facts), 'review')).toMatchObject({
      text: '40 need review',
      detail: 'Needs review: 40 (the brand kit changed), 0 of 60 approved'
    })
    expect(nextStep(facts)).toMatchObject({
      step: 4,
      title: 'Review 40 creatives',
      why: 'Needs review: the brand kit changed since their review, so they cannot be approved yet.'
    })
    // the tally counts the same creatives: the studio's states over the matrix, the unknown ones included
    const t = tallyOf(
      v60.counts,
      { total: 60, counts: { toFix: 0, toLookAt: 0, ready: 20, approved: 0, needsReview: 10 }, unknown: 30 },
      10
    )
    expect(t.needReview).toBe(40)
  })

  it('keeps the old texts when the reviews were not read', () => {
    expect(state(computeSteps({ view: v, matrix: m, exportCount: 0 }), 'review').text).toBe('Not reviewed')
  })
})

describe('stage texts', () => {
  it('keeps every stage text short enough to show in full', () => {
    const cases = [
      view({ counts: counts({ documents: 8, expected: 8, blocking: 12, warnings: 3, approved: 5 }) }),
      view({ problems: ['a', 'b', 'c'], counts: counts({ documents: 0 }) }),
      view({ counts: counts({ documents: 60, expected: 60, failed: 12, approved: 60 }) })
    ]
    for (const v of cases)
      for (const exports of [0, 12])
        for (const s of computeSteps({ view: v, exportCount: exports })) expect(s.text.length).toBeLessThanOrEqual(14)
  })
})

describe('where the Design step goes', () => {
  const products = [
    { id: 'pancake', name: 'Pancake Mix', description: '' },
    { id: 'syrup', name: 'Syrup', description: '' }
  ]
  const formats = [
    { id: 'story', name: 'Story', group: 'social', width: 1080, height: 1920 },
    { id: 'square', name: 'Square', group: 'social', width: 1080, height: 1080 }
  ] as unknown as Format[]
  const cellAt = (productId: string, formatId: string, locale: string, exists = true) =>
    cell({ key: productId + '/' + formatId + '/' + locale, productId, formatId, locale, exists })
  const grid = (cells: ReturnType<typeof cellAt>[]) => ({ products, formats, locales: ['en', 'es-MX'], cells })

  it('opens the editor on the first creative in product, then size, then language order', () => {
    const cells = [
      cellAt('syrup', 'story', 'en'),
      cellAt('pancake', 'square', 'es-MX'),
      cellAt('pancake', 'square', 'en'),
      cellAt('pancake', 'story', 'en', false)
    ]
    expect(firstCreative(grid(cells))).toEqual({ productId: 'pancake', formatId: 'square', locale: 'en' })
    expect(designAddress('golden', grid(cells))).toBe('/campaigns/golden/editor/pancake/square/en')
  })

  it('does not depend on the order the cells were listed in', () => {
    const cells = [cellAt('pancake', 'story', 'es-MX'), cellAt('pancake', 'story', 'en')]
    expect(firstCreative(grid(cells))).toEqual({ productId: 'pancake', formatId: 'story', locale: 'en' })
    expect(firstCreative(grid([...cells].reverse()))).toEqual({ productId: 'pancake', formatId: 'story', locale: 'en' })
  })

  it('opens the campaign page when no creative exists or the list is not read yet', () => {
    expect(designAddress('golden', grid([cellAt('pancake', 'story', 'en', false)]))).toBe('/campaigns/golden')
    expect(designAddress('golden', grid([]))).toBe('/campaigns/golden')
    expect(designAddress('golden', undefined)).toBe('/campaigns/golden')
  })

  it('escapes the identifiers it puts in the address', () => {
    const odd = {
      products: [{ id: 'a b', name: 'A', description: '' }],
      formats,
      locales: ['en'],
      cells: [cellAt('a b', 'story', 'en')]
    }
    expect(designAddress('x/y', odd)).toBe('/campaigns/x%2Fy/editor/a%20b/story/en')
  })
})
