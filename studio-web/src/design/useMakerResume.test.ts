import { describe, expect, it } from 'vitest'
import { mkItem } from '../activity/testing'
import { placeOf } from '../activity/activityModel'
import { resumeOf, resumeState } from '../activity/resume'
import { makerJobOf } from './useMakerResume'

const placed = (surface: 'matrixDesign' | 'briefDesign' | 'campaignCreatives', path: string) => {
  const item = mkItem({ job: { id: 'jobA', kind: 'designLayout', status: 'succeeded' }, origin: { surface, path } })
  return placeOf(item)
}

describe('the job a notice brings back to the designs', () => {
  it('is found for the surface the job was started from', () => {
    const place = placed('matrixDesign', '/campaigns/c1')
    expect(place?.path).toBe('/campaigns/c1')
    expect(makerJobOf(resumeOf(place?.state), 'matrixDesign')).toBe('jobA')
    const brief = placed('briefDesign', '/campaigns/c1/brief?focus=design')
    expect(makerJobOf(resumeOf(brief?.state), 'briefDesign')).toBe('jobA')
  })
  it('is ignored by the other surface that shows the maker', () => {
    const place = placed('matrixDesign', '/campaigns/c1')
    expect(makerJobOf(resumeOf(place?.state), 'briefDesign')).toBeUndefined()
    expect(
      makerJobOf(resumeOf(resumeState({ jobId: 'jobB', surface: 'campaignCreatives' })), 'matrixDesign')
    ).toBeUndefined()
  })
  it('is nothing without an intent', () => {
    expect(makerJobOf(undefined, 'matrixDesign')).toBeUndefined()
    expect(makerJobOf(resumeOf(null), 'matrixDesign')).toBeUndefined()
  })
})
