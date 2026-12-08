import { describe, expect, it } from 'vitest'
import { FILTER_STATES } from '../review/reviewModel'
import { tallyOf } from './tally'
import { counts } from '../shared/testing'

describe('the top bar tally', () => {
  const states = (
    c: Partial<Record<'toFix' | 'toLookAt' | 'ready' | 'approved' | 'needsReview', number>>,
    unknown = 0
  ) => ({
    total: 0,
    counts: { toFix: 0, toLookAt: 0, ready: 0, approved: 0, needsReview: 0, ...c },
    unknown
  })

  it('reads "Not reviewed" of creatives nobody has reviewed, with no state beside it', () => {
    expect(tallyOf(counts({ documents: 60, reviewed: 0 }), states({ needsReview: 60 }), 0)).toEqual({
      creatives: 60,
      review: 'notReviewed',
      states: [],
      needReview: 0
    })
  })

  it('reads "N need review" of creatives whose review is out of date, never "Not reviewed" (W3.3)', () => {
    // a brand kit save made all 60 reviews stale: none counts, all are on record
    const t = tallyOf(counts({ documents: 60, reviewed: 0 }), { ...states({ needsReview: 60 }), total: 60 }, 60)
    expect(t).toEqual({ creatives: 60, review: 'states', states: [], needReview: 60 })
    // some current results and some out of date: the states, then how many need a review
    const mixed = tallyOf(
      counts({ documents: 60, reviewed: 30 }),
      { ...states({ ready: 30, needsReview: 30 }), total: 60 },
      60
    )
    expect(mixed.review).toBe('states')
    expect(mixed.states).toEqual([
      { key: 'toFix', count: 0 },
      { key: 'ready', count: 30 }
    ])
    expect(mixed.needReview).toBe(30)
  })

  it('says only how many there are while the stored reviews are unread, never "Not reviewed"', () => {
    expect(tallyOf(counts({ documents: 60, reviewed: 0 }), states({ needsReview: 60 }))).toEqual({
      creatives: 60,
      review: 'states',
      states: [],
      needReview: 0
    })
    expect(tallyOf(counts({ documents: 60, reviewed: 0 }), undefined, 60)).toEqual({
      creatives: 60,
      review: 'states',
      states: [],
      needReview: 0
    })
  })

  it('counts nothing when nothing is made', () => {
    expect(tallyOf(counts({ documents: 0, reviewed: 0 }))).toMatchObject({ creatives: 0, review: 'none', states: [] })
  })

  it('says only how many there are until the matrix and the reviews have been read', () => {
    expect(tallyOf(counts({ documents: 60, reviewed: 60 }))).toEqual({
      creatives: 60,
      review: 'states',
      states: [],
      needReview: 0
    })
  })

  it('uses the review screen\'s states in its order, and shows a zero for "To fix" as the review screen does', () => {
    const t = tallyOf(counts({ documents: 60, reviewed: 60 }), states({ toLookAt: 15, ready: 40, approved: 5 }))
    expect(t.states).toEqual([
      { key: 'toFix', count: 0 },
      { key: 'toLookAt', count: 15 },
      { key: 'ready', count: 40 },
      { key: 'approved', count: 5 }
    ])
    expect(t.needReview).toBe(0)
    expect(FILTER_STATES).toEqual(t.states.map((s) => s.key))
  })

  it('leaves out a state nobody is in, except "To fix", and never says "issues"', () => {
    const t = tallyOf(counts({ documents: 60, reviewed: 60 }), states({ toFix: 2, ready: 58 }))
    expect(t.states).toEqual([
      { key: 'toFix', count: 2 },
      { key: 'ready', count: 58 }
    ])
    expect(JSON.stringify(t)).not.toMatch(/issue/i)
  })

  it('counts a creative with no review that counts, or whose review has not been read, as needing one', () => {
    expect(tallyOf(counts({ documents: 60, reviewed: 50 }), states({ ready: 50, needsReview: 10 })).needReview).toBe(10)
    expect(tallyOf(counts({ documents: 60, reviewed: 50 }), states({ ready: 50, needsReview: 8 }, 2)).needReview).toBe(
      10
    )
  })
})
