import { describe, expect, it } from 'vitest'
import { cell } from '../../shared/testing'
import { creativeStateTally } from './CampaignFile'

const zero = { toFix: 0, toLookAt: 0, ready: 0, approved: 0, needsReview: 0 }

describe('creativeStateTally', () => {
  it('counts a creative nobody could check as "To look at", the same as the creatives pane', () => {
    expect(creativeStateTally([cell({ worst: 'notChecked' })])).toEqual({ ...zero, toLookAt: 1 })
  })

  it('counts a warning as "To look at"', () => {
    expect(creativeStateTally([cell({ worst: 'warning' })])).toEqual({ ...zero, toLookAt: 1 })
  })

  it('counts a blocking check as "To fix"', () => {
    expect(creativeStateTally([cell({ worst: 'blocking' })])).toEqual({ ...zero, toFix: 1 })
  })

  it('counts a passed review as "Ready"', () => {
    expect(creativeStateTally([cell({ worst: 'pass' })])).toEqual({ ...zero, ready: 1 })
  })

  it('counts a creative with no review as "Needs review"', () => {
    expect(creativeStateTally([cell({ worst: null })])).toEqual({ ...zero, needsReview: 1 })
  })

  it('counts an approved creative as "Approved"', () => {
    expect(creativeStateTally([cell({ approved: true, worst: 'pass' })])).toEqual({ ...zero, approved: 1 })
  })

  it('counts a review that no longer counts as "Needs review", not as passed', () => {
    expect(creativeStateTally([{ ...cell({ worst: 'pass' }), reviewStale: true }])).toEqual({ ...zero, needsReview: 1 })
  })

  it('does not count a creative that does not exist', () => {
    expect(creativeStateTally([cell({ exists: false })])).toEqual(zero)
  })

  it('adds up across a mix, so the states add up to the creatives that exist', () => {
    const cells = [
      cell({ key: 'a', worst: 'notChecked' }),
      cell({ key: 'b', worst: 'warning' }),
      cell({ key: 'c', worst: 'blocking' }),
      cell({ key: 'd', worst: 'pass' }),
      cell({ key: 'e', exists: false }),
    ]
    expect(creativeStateTally(cells)).toEqual({ ...zero, toLookAt: 2, toFix: 1, ready: 1 })
  })
})
