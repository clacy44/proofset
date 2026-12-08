import { describe, expect, it } from 'vitest'
import type { ReviewResult } from '../api/types'
import { cell } from '../shared/testing'
import {
  applyFilter,
  approvable,
  buildRows,
  approvedBeforeLine,
  countBy,
  footerKind,
  needsReviewSentence,
  nextToApprove,
  needsReviewKeys,
  reviewButton,
  reviewState,
  staleBecause,
  staleSentence,
  staleTally,
  stateKeyOf,
  tallyStates
} from './reviewModel'
import { reasonLine } from './outcomeWords'

const result = (over: Partial<ReviewResult> = {}): ReviewResult => ({
  key: 'pancake/story/en',
  revision: 1,
  reviewedAt: '2026-12-05T06:00:00Z',
  worst: 'pass',
  outcomes: [],
  ...over
})

describe('reviewState', () => {
  it('reads a current review by its worst outcome', () => {
    expect(reviewState(cell({ worst: 'blocking' }), undefined)).toBe('blocked')
    expect(reviewState(cell({ worst: 'warning' }), undefined)).toBe('warning')
    expect(reviewState(cell({ worst: 'notChecked' }), undefined)).toBe('notChecked')
    expect(reviewState(cell({ worst: 'pass' }), undefined)).toBe('passed')
    expect(reviewState(cell({ worst: 'info' }), undefined)).toBe('passed')
  })

  it('never reads something that could not be checked as passed or as a fault', () => {
    const s = reviewState(cell({ worst: 'notChecked' }), undefined)
    expect(['passed', 'blocked', 'warning']).not.toContain(s)
  })

  it('tells a creative never reviewed from one edited since, and waits for the answer', () => {
    expect(reviewState(cell(), undefined)).toBe('unknown')
    expect(reviewState(cell(), null)).toBe('notReviewed')
    expect(reviewState(cell(), result({ stale: true, worst: 'pass' }))).toBe('outOfDate')
  })

  it('counts an approval only while it counts: the matrix says approved only then', () => {
    expect(reviewState(cell({ worst: 'notChecked', approved: true }), undefined)).toBe('approved')
    expect(reviewState(cell({ worst: null, approved: true }), undefined)).toBe('approved')
    // an approval that exists but no longer counts: the review (or the lack of one) says what the creative is
    expect(
      reviewState(
        cell({ worst: null, approved: false, approvalStale: true }),
        result({ stale: true, staleReason: 'creativeChanged' })
      )
    ).toBe('outOfDate')
    expect(reviewState(cell({ worst: null, approved: false, approvalStale: true }), null)).toBe('outOfDate')
    expect(reviewState(cell({ worst: 'warning', approved: false, approvalStale: true }), undefined)).toBe('warning')
  })

  it('reads a null worst as no review that counts, never as passed', () => {
    expect(reviewState(cell({ worst: null }), undefined)).toBe('unknown')
    expect(reviewState(cell({ worst: null }), null)).toBe('notReviewed')
    expect(
      reviewState(cell({ worst: null }), result({ stale: true, staleReason: 'brandKitChanged', worst: 'pass' }))
    ).toBe('outOfDate')
  })

  it('leaves out a creative that does not exist', () => {
    expect(reviewState(cell({ exists: false }), undefined)).toBeUndefined()
  })
})

describe('out of date, and why', () => {
  it("names the studio's reason in the sentence the screens show", () => {
    expect(staleSentence('creativeChanged')).toBe('Out of date: the creative changed since this review')
    expect(staleSentence('brandKitChanged')).toBe('Out of date: the brand kit changed since this review')
  })
  it('does not make a reason up when the studio gave none', () => {
    expect(staleSentence(undefined)).toBe('Out of date since this review')
  })
  it('tallies the stale results by their reason, and says it in a clause', () => {
    const t = staleTally([
      result({ stale: true, staleReason: 'brandKitChanged' }),
      result({ stale: true, staleReason: 'brandKitChanged' }),
      result({ stale: true, staleReason: 'creativeChanged' }),
      result()
    ])
    expect(t).toEqual({ total: 3, creative: 1, brandKit: 2, other: 0 })
    expect(staleBecause(t)).toBe('1 because the creative changed, 2 because the brand kit changed')
    expect(staleBecause(staleTally([result({ stale: true, staleReason: 'brandKitChanged' })]))).toBe(
      'the brand kit changed'
    )
    expect(staleBecause(staleTally([result({ stale: true, staleReason: 'creativeChanged' })]))).toBe(
      'the creative changed'
    )
  })
  it('puts the reason in the line under a creative that needs a review, in the words of the vocabulary', () => {
    const row = {
      cell: cell({ worst: null }),
      state: 'outOfDate' as const,
      result: result({ stale: true, staleReason: 'brandKitChanged' })
    }
    expect(reasonLine(row)).toBe('The brand kit changed since the review.')
    expect(reasonLine({ ...row, cell: cell({ worst: null, approvalStale: true }) })).toBe(
      'The brand kit changed since the review. The approval no longer counts.'
    )
  })
  it('says an approval that no longer counts once, and makes no reason up', () => {
    expect(needsReviewSentence('creativeChanged', false)).toBe('Changed since the review.')
    expect(needsReviewSentence('creativeChanged', true)).toBe(
      'Changed since the review. The approval no longer counts.'
    )
    expect(needsReviewSentence(undefined, false)).toBe('Needs a new review.')
  })
})

describe('the summary', () => {
  const cells = [
    cell({ key: 'a/s/en', productId: 'a', worst: 'blocking' }),
    cell({ key: 'a/s/es', productId: 'a', locale: 'es', worst: 'warning' }),
    cell({ key: 'b/s/en', productId: 'b', worst: 'notChecked' }),
    cell({ key: 'b/s/es', productId: 'b', locale: 'es', worst: 'pass' }),
    cell({ key: 'c/s/en', productId: 'c', worst: 'info' }),
    cell({ key: 'c/s/es', productId: 'c', locale: 'es', worst: 'pass', approved: true }),
    cell({ key: 'd/s/en', productId: 'd' }),
    cell({ key: 'd/s/es', productId: 'd', locale: 'es' }),
    cell({ key: 'e/s/en', productId: 'e', exists: false })
  ]
  cells.forEach((c, i) => (cells[i] = { ...c, revision: 1 }))
  const lookup = (k: string) => (k === 'd/s/es' ? result({ stale: true }) : k === 'd/s/en' ? null : undefined)

  it('lists what needs a person first, then the matrix order', () => {
    const rows = buildRows(cells, lookup)
    expect(rows.map((r) => r.state)).toEqual([
      'blocked',
      'warning',
      'notChecked',
      'outOfDate',
      'notReviewed',
      'passed',
      'passed',
      'approved'
    ])
  })

  it('offers "Approve all that passed" only for a current pass or note, and "Review again" for exactly the ones that need a review', () => {
    const rows = buildRows(cells, lookup)
    expect(approvable(rows).map((r) => r.cell.key)).toEqual(['b/s/es', 'c/s/en'])
    expect(needsReviewKeys(rows)).toEqual(['d/s/es', 'd/s/en'])
    // A creative with a warning or something not checked is never in the bulk set.
    expect(approvable(rows).every((r) => r.cell.worst === 'pass' || r.cell.worst === 'info')).toBe(true)
  })

  it('filters by state, product and language, together', () => {
    const rows = buildRows(cells, lookup)
    expect(applyFilter(rows, { state: 'ready' }).map((r) => r.cell.key)).toEqual(['b/s/es', 'c/s/en'])
    expect(applyFilter(rows, { state: 'toLookAt' }).map((r) => r.cell.key)).toEqual(['a/s/es', 'b/s/en'])
    expect(applyFilter(rows, { state: 'needsReview' }).map((r) => r.cell.key)).toEqual(['d/s/es', 'd/s/en'])
    expect(applyFilter(rows, { locale: 'es' }).map((r) => r.cell.key)).toEqual(['a/s/es', 'd/s/es', 'b/s/es', 'c/s/es'])
    expect(applyFilter(rows, { productId: 'c', locale: 'en' }).map((r) => r.cell.key)).toEqual(['c/s/en'])
    expect([...countBy(rows, (r) => r.cell.locale)]).toEqual([
      ['en', 4],
      ['es', 4]
    ])
  })
})

describe('the states in the vocabulary', () => {
  const cells = [
    cell({ key: 'a/s/en', productId: 'a', worst: 'blocking' }),
    cell({ key: 'a/s/es', productId: 'a', locale: 'es', worst: 'warning' }),
    cell({ key: 'b/s/en', productId: 'b', worst: 'notChecked' }),
    cell({ key: 'b/s/es', productId: 'b', locale: 'es', worst: 'pass' }),
    cell({ key: 'c/s/en', productId: 'c', worst: 'info' }),
    cell({ key: 'c/s/es', productId: 'c', locale: 'es', worst: 'pass', approved: true }),
    cell({ key: 'd/s/en', productId: 'd' }),
    cell({ key: 'd/s/es', productId: 'd', locale: 'es' })
  ].map((c) => ({ ...c, revision: 1 }))
  const lookup = (k: string) => (k === 'd/s/es' ? result({ stale: true }) : k === 'd/s/en' ? null : undefined)

  it('puts every review state in one of five words', () => {
    expect(stateKeyOf('blocked')).toBe('toFix')
    expect(stateKeyOf('warning')).toBe('toLookAt')
    expect(stateKeyOf('notChecked')).toBe('toLookAt')
    expect(stateKeyOf('passed')).toBe('ready')
    expect(stateKeyOf('approved')).toBe('approved')
    expect(stateKeyOf('notReviewed')).toBe('needsReview')
    expect(stateKeyOf('outOfDate')).toBe('needsReview')
    expect(stateKeyOf('unknown')).toBeUndefined()
  })

  it('counts the creatives by those words, adding up to the creatives', () => {
    const t = tallyStates(buildRows(cells, lookup))
    expect(t.counts).toEqual({ toFix: 1, toLookAt: 2, ready: 2, approved: 1, needsReview: 2 })
    expect(Object.values(t.counts).reduce((a, b) => a + b, 0) + t.unknown).toBe(t.total)
    expect(tallyStates(buildRows(cells, () => undefined)).unknown).toBe(2)
  })

  it('moves "Approve and next" to the next creative that waits for a person, in the order shown', () => {
    const rows = buildRows(cells, lookup) // to fix, warning, not checked, needs review x2, ready x2, approved
    expect(nextToApprove(rows, 'a/s/es')?.cell.key).toBe('b/s/en') // a warning is followed by something not checked
    expect(nextToApprove(rows, 'b/s/en')?.cell.key).toBe('b/s/es') // the ones that need a review are skipped
    expect(nextToApprove(rows, 'b/s/es')?.cell.key).toBe('c/s/en')
    expect(nextToApprove(rows, 'c/s/en')?.cell.key).toBe('a/s/es') // after the last, the search goes on from the top
    expect(nextToApprove(rows, 'gone/s/en')).toBeUndefined()
  })

  it('wraps around to a waiting creative that comes before the selected one, and never returns the row itself', () => {
    const rows = buildRows(cells, lookup)
    const waiting = rows.filter((r) => r.state === 'passed' || r.state === 'warning' || r.state === 'notChecked')
    expect(waiting.length).toBeGreaterThan(1)
    const only = rows.filter((r) => !waiting.includes(r) || r === waiting[0]) // one waiting row, the first
    const last = only[only.length - 1]!
    expect(nextToApprove(only, last.cell.key)?.cell.key).toBe(waiting[0]!.cell.key) // the only waiting row comes before the selected one
    expect(nextToApprove(only, waiting[0]!.cell.key)).toBeUndefined() // it is the only one: nothing else waits
  })
})

describe('the footer of a creative', () => {
  const current = (worst: ReviewResult['worst'], over: Partial<ReviewResult> = {}) =>
    result({ revision: 3, worst, ...over })
  const hold = 'Your changes are being saved first.'

  it('is the hold while changes are unsaved, whether the review passes or blocks, so Approve is never offered', () => {
    expect(footerKind({ approved: false, result: current('pass'), revision: 3, hold })).toBe('hold')
    expect(footerKind({ approved: false, result: current('blocking'), revision: 3, hold })).toBe('hold')
    expect(footerKind({ approved: false, result: null, revision: 3, hold })).toBe('hold')
    expect(footerKind({ approved: false, result: current('pass', { stale: true }), revision: 4, hold })).toBe('hold')
  })

  it('stays "approved" for an approval that stands, hold or not', () => {
    expect(footerKind({ approved: true, result: current('pass'), revision: 3, hold })).toBe('approved')
    expect(footerKind({ approved: true, result: undefined, revision: 3 })).toBe('approved')
  })

  it('asks for a review when the review does not count: another revision, out of date, or none', () => {
    expect(footerKind({ approved: false, result: current('pass'), revision: 4 })).toBe('needsReview')
    expect(footerKind({ approved: false, result: current('pass', { stale: true }), revision: 3 })).toBe('needsReview')
    expect(footerKind({ approved: false, result: null, revision: 3 })).toBe('needsReview')
  })

  it('offers nothing while the review is not known yet', () => {
    expect(footerKind({ approved: false, result: undefined, revision: 3 })).toBeUndefined()
    expect(footerKind({ approved: false, result: undefined, revision: 3, hold })).toBeUndefined()
  })

  it('sends a current blocking review to the fix, and lets every other current review be approved', () => {
    expect(footerKind({ approved: false, result: current('blocking'), revision: 3 })).toBe('toFix')
    for (const worst of ['warning', 'notChecked', 'pass', 'info'] as const)
      expect(footerKind({ approved: false, result: current(worst), revision: 3 })).toBe('approvable')
  })

  it('takes the review as current when the revision of the creative is not known', () => {
    expect(footerKind({ approved: false, result: current('pass'), revision: undefined })).toBe('approvable')
  })

  it('says an earlier approval no longer counts only when it does not', () => {
    expect(approvedBeforeLine(true)).toBe('Approved before its last change.')
    expect(approvedBeforeLine(false)).toBeUndefined()
  })
})

describe('the one review button', () => {
  const mk = (keys: string[], over: Record<string, Parameters<typeof cell>[0]> = {}) =>
    keys.map((k) => ({ ...cell({ key: k, productId: k, worst: 'pass', ...(over[k] ?? {}) }), revision: 1 }))
  const none = () => null as ReturnType<typeof result> | null
  const stale = (k: string) => (k === 'x' || k === 'y' ? result({ stale: true }) : undefined)

  it('says "Review again (N)" when some, not all, creatives need a review, and is filled', () => {
    const rows = buildRows(mk(['x', 'a', 'b'], { x: { worst: null } }), stale)
    expect(reviewButton(rows)).toEqual({ mode: 'again', label: 'Review again (1)', primary: true, keys: ['x'] })
  })
  it('counts a creative never reviewed as one that needs a review', () => {
    const rows = buildRows(mk(['x', 'n', 'a'], { x: { worst: null }, n: { worst: null } }), (k) =>
      k === 'x' ? result({ stale: true }) : k === 'n' ? none() : undefined
    )
    expect(reviewButton(rows)).toMatchObject({ mode: 'again', label: 'Review again (2)', keys: ['x', 'n'] })
  })
  it('says "Review all creatives" and is filled when all of them need a review', () => {
    const rows = buildRows(mk(['x', 'y'], { x: { worst: null }, y: { worst: null } }), stale)
    expect(reviewButton(rows)).toEqual({ mode: 'all', label: 'Review all creatives', primary: true, keys: [] })
  })
  it('is secondary when every review is current', () => {
    const rows = buildRows(mk(['a', 'b']), () => undefined)
    expect(reviewButton(rows)).toEqual({ mode: 'all', label: 'Review all creatives', primary: false, keys: [] })
  })
})
