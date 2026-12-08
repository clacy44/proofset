import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { cell } from './testing'
import {
  CREATIVE_STATE_ORDER,
  CREATIVE_STATES,
  creativeStateCount,
  needReviewWords,
  creativeStateOfCell,
  creativeStateOfState,
  creativeStateOfWorst,
  type ServerState
} from './creativeState'
import { StateBadge } from './StateBadge'
import { CELL_STATES } from '../campaign-page/creatives/matrixModel'
import { REVIEW_STATES } from '../review/reviewModel'

describe('how many need review', () => {
  it('says "1 needs review" for one and "N need review" for any other count', () => {
    expect(needReviewWords(1)).toBe('1 needs review')
    expect(needReviewWords(2)).toBe('2 need review')
    expect(needReviewWords(60)).toBe('60 need review')
    expect(needReviewWords(0)).toBe('0 need review')
  })
})

describe('the vocabulary', () => {
  it('has the five words, each once', () => {
    expect(CREATIVE_STATE_ORDER.map((k) => CREATIVE_STATES[k].label)).toEqual([
      'To fix',
      'To look at',
      'Needs review',
      'Ready',
      'Approved'
    ])
    expect(new Set(CREATIVE_STATE_ORDER.map((k) => CREATIVE_STATES[k].icon)).size).toBe(5)
    for (const k of CREATIVE_STATE_ORDER) expect(CREATIVE_STATES[k].key).toBe(k)
  })

  it('gives a tone and a shape to each, so a state reads without its colour', () => {
    expect(CREATIVE_STATES.toFix).toMatchObject({ tone: 'block', icon: 'square' })
    expect(CREATIVE_STATES.toLookAt).toMatchObject({ tone: 'warn', icon: 'triangle' })
    expect(CREATIVE_STATES.ready).toMatchObject({ tone: 'ok', icon: 'ring' })
    expect(CREATIVE_STATES.approved).toMatchObject({ tone: 'ok', icon: 'check' })
    expect(CREATIVE_STATES.needsReview).toMatchObject({ tone: 'quiet', icon: 'dot' })
  })

  it('puts a count before the word', () => {
    expect(creativeStateCount('toFix', 3)).toBe('3 To fix')
  })
})

describe('what the studio sends today', () => {
  it('maps every review state of the review screen', () => {
    const want: Record<ServerState, string> = {
      blocked: 'toFix',
      warning: 'toLookAt',
      notChecked: 'toLookAt',
      passed: 'ready',
      approved: 'approved',
      notReviewed: 'needsReview',
      outOfDate: 'needsReview'
    }
    for (const s of REVIEW_STATES) expect(creativeStateOfState(s)).toBe(want[s])
  })

  it('maps every created state of the matrix filter', () => {
    const created = CELL_STATES.filter((s) => s !== 'notCreated' && s !== 'failed')
    expect(created.sort()).toEqual([...REVIEW_STATES].sort())
    for (const s of created) expect(CREATIVE_STATES[creativeStateOfState(s as ServerState)]).toBeDefined()
  })

  it('reads the worst outcome of a review that counts', () => {
    expect(creativeStateOfWorst('blocking')).toBe('toFix')
    expect(creativeStateOfWorst('warning')).toBe('toLookAt')
    expect(creativeStateOfWorst('notChecked')).toBe('toLookAt')
    expect(creativeStateOfWorst('pass')).toBe('ready')
    expect(creativeStateOfWorst('info')).toBe('ready')
  })

  it('says needs review for no review, and for a review that no longer counts', () => {
    expect(creativeStateOfWorst(null)).toBe('needsReview')
    expect(creativeStateOfWorst(undefined)).toBe('needsReview')
    expect(creativeStateOfWorst('pass', { stale: true })).toBe('needsReview')
    expect(creativeStateOfWorst('blocking', { stale: true })).toBe('needsReview')
  })

  it('says "To look at" for a value it does not know, in both mappings, rather than throwing', () => {
    expect(creativeStateOfWorst('somethingNew' as never)).toBe('toLookAt')
    expect(creativeStateOfState('somethingNew' as never)).toBe('toLookAt')
    // and a badge for it still draws
    expect(renderToStaticMarkup(<StateBadge state={creativeStateOfState('somethingNew' as never)} />)).toContain(
      'To look at'
    )
  })

  it('lets an approval that counts win, and an approval that does not count lose', () => {
    expect(creativeStateOfWorst('warning', { approved: true })).toBe('approved')
    expect(creativeStateOfWorst(null, { approved: true })).toBe('approved')
    expect(creativeStateOfWorst('pass', { approved: false })).toBe('ready')
  })

  it('reads a matrix cell', () => {
    expect(creativeStateOfCell(cell({ exists: false }))).toBeUndefined()
    expect(creativeStateOfCell(cell({ worst: 'blocking' }))).toBe('toFix')
    expect(creativeStateOfCell(cell({ worst: 'warning' }))).toBe('toLookAt')
    expect(creativeStateOfCell(cell({ worst: 'pass' }))).toBe('ready')
    expect(creativeStateOfCell(cell({ worst: 'pass', approved: true }))).toBe('approved')
    expect(creativeStateOfCell(cell({ worst: null }))).toBe('needsReview')
    expect(creativeStateOfCell(cell({ worst: null, approvalStale: true }))).toBe('needsReview')
    expect(creativeStateOfCell({ ...cell({ worst: 'pass' }), reviewStale: true })).toBe('needsReview')
  })

  it('reads a cell whose approval no longer counts by its review again', () => {
    expect(creativeStateOfCell(cell({ worst: 'blocking', approvalStale: true }))).toBe('toFix')
    expect(creativeStateOfCell(cell({ worst: 'pass', approvalStale: true }))).toBe('ready')
    expect(creativeStateOfCell(cell({ worst: null, approvalStale: true }))).toBe('needsReview')
    expect(creativeStateOfCell(cell({ worst: 'pass', reviewStale: true } as never))).toBe('needsReview')
  })

  it('agrees with the matrix model on every cell it can describe', async () => {
    const { cellState } = await import('../campaign-page/creatives/matrixModel')
    const worsts = ['blocking', 'warning', 'notChecked', 'pass', 'info', null] as const
    let n = 0
    for (const worst of worsts) {
      for (const approved of [true, false]) {
        for (const approvalStale of [true, false]) {
          const c = cell({ worst, approved, approvalStale })
          expect(creativeStateOfCell(c), JSON.stringify({ worst, approved, approvalStale })).toBe(
            creativeStateOfState(cellState(c) as ServerState)
          )
          n++
        }
      }
    }
    expect(n).toBe(24)
  })

  it('differs from the matrix model in one way only: reviewStale on a review that has a result', () => {
    // cellState has no reviewStale flag for a cell with a worst; the creative state does (the review model's own flag).
    expect(creativeStateOfCell({ ...cell({ worst: 'pass' }), reviewStale: true })).toBe('needsReview')
    expect(creativeStateOfCell({ ...cell({ worst: 'blocking' }), reviewStale: true })).toBe('needsReview')
    // an approval that counts still wins
    expect(creativeStateOfCell({ ...cell({ worst: 'pass', approved: true }), reviewStale: true })).toBe('approved')
  })
})

describe('StateBadge', () => {
  it('shows the word with its shape and tone', () => {
    const out = renderToStaticMarkup(<StateBadge state="toFix" />)
    expect(out).toContain('To fix')
    expect(out).toContain('st-block')
    expect(out).toContain('sb-square')
    expect(renderToStaticMarkup(<StateBadge state="ready" />)).toContain('sb-ring')
    expect(renderToStaticMarkup(<StateBadge state="approved" size="lg" />)).toContain('sbadge-lg')
  })

  it("can carry a count with the word, in the vocabulary's own words", () => {
    expect(renderToStaticMarkup(<StateBadge state="toLookAt" count={2} />)).toContain('2 To look at')
    expect(renderToStaticMarkup(<StateBadge state="toFix" count={0} />)).toContain('0 To fix')
    expect(renderToStaticMarkup(<StateBadge state="toFix" />)).not.toMatch(/\d To fix/)
  })
})
