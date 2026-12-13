import { describe, expect, it } from 'vitest'
import { mkJob } from '../activity/testing'
import { deliveredExportOf, exportToFollow, exportToShow } from './useAttachedExport'

const exporting = (over = {}) =>
  mkJob({ id: 'ex1', kind: 'export', status: 'running', request: { selection: 'approved', format: 'jpeg' }, ...over })

describe('the export the screen follows when it opens', () => {
  it('is the export that is running, with the header its card gets', () => {
    expect(exportToFollow([exporting()])).toEqual({ id: 'ex1', title: 'Exporting approved creatives as JPEG' })
  })
  it('is a queued export too', () => {
    expect(exportToFollow([exporting({ status: 'queued' })])?.id).toBe('ex1')
  })
  it('is nothing when the export has ended, when another kind of job runs, or before the jobs are known', () => {
    expect(exportToFollow([exporting({ status: 'succeeded' })])).toBeUndefined()
    expect(exportToFollow([mkJob({ kind: 'produce' })])).toBeUndefined()
    expect(exportToFollow([])).toBeUndefined()
    expect(exportToFollow(undefined)).toBeUndefined()
  })
})

describe('the job a notice took the person back to', () => {
  it('is shown when it is an export, running or ended, that the card does not hold yet', () => {
    expect(exportToShow({ id: 'ex1', kind: 'export' }, undefined)).toBe(true)
    expect(exportToShow({ id: 'ex1', kind: 'export' }, 'ex0')).toBe(true)
  })
  it('is not shown again when the card already holds it, and not when it is another kind of job', () => {
    expect(exportToShow({ id: 'ex1', kind: 'export' }, 'ex1')).toBe(false)
    expect(exportToShow({ id: 'p1', kind: 'produce' }, undefined)).toBe(false)
  })
})

describe('the export a delivery notice took the person to', () => {
  it('is the export the delivery was for', () => {
    expect(deliveredExportOf({ kind: 'deliver', request: { exportId: 'exp_000000000001' } })).toBe('exp_000000000001')
  })
  it('is nothing for another kind of job, or a delivery that names none', () => {
    expect(deliveredExportOf({ kind: 'export', request: { exportId: 'exp_1' } })).toBeUndefined()
    expect(deliveredExportOf({ kind: 'deliver', request: {} })).toBeUndefined()
    expect(deliveredExportOf({ kind: 'deliver', request: { exportId: '' } })).toBeUndefined()
    expect(deliveredExportOf({ kind: 'deliver', request: { exportId: 3 } })).toBeUndefined()
  })
  it('is not an export to follow: the card holds exports only', () => {
    expect(exportToShow({ id: 'd1', kind: 'deliver' }, undefined)).toBe(false)
  })
})
