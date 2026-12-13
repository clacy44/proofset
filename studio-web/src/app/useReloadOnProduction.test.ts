import { describe, expect, it } from 'vitest'
import { isProductionDone } from '../activity/isProductionDone'
import { mkItem } from '../activity/testing'

describe('the productions that make a campaign screen read the campaign again', () => {
  it('counts a production of this campaign that succeeded', () => {
    expect(isProductionDone(mkItem({ job: { kind: 'produce', status: 'succeeded', campaignId: 'c1' } }), 'c1')).toBe(
      true
    )
  })
  it('does not count another campaign, a failed or cancelled production, or another kind of job', () => {
    expect(isProductionDone(mkItem({ job: { kind: 'produce', status: 'succeeded', campaignId: 'c2' } }), 'c1')).toBe(
      false
    )
    expect(isProductionDone(mkItem({ job: { kind: 'produce', status: 'failed', campaignId: 'c1' } }), 'c1')).toBe(false)
    expect(isProductionDone(mkItem({ job: { kind: 'produce', status: 'cancelled', campaignId: 'c1' } }), 'c1')).toBe(
      false
    )
    expect(
      isProductionDone(mkItem({ job: { kind: 'designLayout', status: 'succeeded', campaignId: 'c1' } }), 'c1')
    ).toBe(false)
  })
})
