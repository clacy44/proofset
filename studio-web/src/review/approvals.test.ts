import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/http'
import type { Approval, CheckOutcome } from '../api/types'
import { approveOneByOne, refusalOf } from './approvals'

const api = (status: number, code: ApiError['code'], message: string, details?: ApiError['details']) =>
  new ApiError({ status, code, message, details })
const blocking: CheckOutcome = {
  check: 'required_content',
  status: 'blocking',
  message: 'The logo is hidden.',
  layerId: 'logo'
}

describe('refusalOf', () => {
  it('says a creative that was not reviewed cannot be approved yet', () => {
    expect(refusalOf(api(409, 'not_reviewed', 'x'))).toMatchObject({
      kind: 'notReviewed',
      text: expect.stringContaining('has not been reviewed')
    })
  })

  it('lists the blocking outcomes the studio returned', () => {
    const r = refusalOf(
      api(409, 'blocking_issues', 'x', { outcomes: [blocking, { check: 'a', status: 'warning', message: 'w' }] })
    )
    expect(r).toMatchObject({
      kind: 'blocking',
      text: 'This creative has something to fix, so it cannot be approved yet. Fix it first:'
    })
    expect(r.kind === 'blocking' && r.outcomes).toEqual([blocking])
  })

  it('says things to fix when there are several, and never "blocking"', () => {
    const r = refusalOf(
      api(409, 'blocking_issues', 'x', { outcomes: [blocking, { ...blocking, layerId: 'headline' }] })
    )
    expect(r.text).toBe('This creative has things to fix, so it cannot be approved yet. Fix these first:')
    expect(r.text).not.toMatch(/block/i)
  })

  it('says the creative changed, and what to do', () => {
    expect(refusalOf(api(409, 'revision_conflict', 'x', { currentRevision: 3 }))).toMatchObject({
      kind: 'changed',
      text: expect.stringContaining('Review it again')
    })
  })

  it("gives anything else as the studio's own message", () => {
    expect(refusalOf(api(500, 'internal', 'The disk is full.'))).toEqual({ kind: 'other', text: 'The disk is full.' })
    expect(refusalOf(new Error('Network down')).text).toBe('Network down')
  })
})

describe('approveOneByOne', () => {
  const target = (p: string, revision = 1) => ({
    ref: { campaignId: 'c', productId: p, formatId: 'f', locale: 'en' },
    revision
  })
  const ok = (): Approval => ({ key: 'k', revision: 1, approvedAt: 'now', note: '' })

  it('approves in order, one at a time, with the revision that was reviewed', async () => {
    const seen: string[] = []
    const progress: number[] = []
    const out = await approveOneByOne(
      [target('a', 2), target('b', 5)],
      (d) => progress.push(d),
      async (ref, revision) => {
        seen.push(ref.productId + '@' + revision)
        return ok()
      }
    )
    expect(seen).toEqual(['a@2', 'b@5'])
    expect(progress).toEqual([1, 2])
    expect(out).toEqual({ approved: ['a/f/en', 'b/f/en'], refused: [] })
  })

  it('goes on after a refusal and reports each one the studio refused', async () => {
    const out = await approveOneByOne([target('a'), target('b'), target('c')], undefined, async (ref) => {
      if (ref.productId === 'b') throw api(409, 'blocking_issues', 'x', { outcomes: [blocking] })
      return ok()
    })
    expect(out.approved).toEqual(['a/f/en', 'c/f/en'])
    expect(out.refused).toHaveLength(1)
    expect(out.refused[0]).toMatchObject({ key: 'b/f/en', refusal: { kind: 'blocking' } })
  })
})
