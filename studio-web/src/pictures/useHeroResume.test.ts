import { describe, expect, it } from 'vitest'
import { mkItem } from '../activity/testing'
import { placeOf } from '../activity/activityModel'
import { resumeOf, resumeState } from '../activity/resume'
import { heroJobOf } from './useHeroResume'

const origin = { surface: 'picturesSheet', path: '/campaigns/c1/generate?product=p1&well=backdrop' } as const

describe('the job a notice brings back to a sheet of Product pictures', () => {
  it('is found for the well the job was started from', () => {
    const item = mkItem({
      job: { id: 'g1', kind: 'generateHero', status: 'succeeded' },
      origin: { ...origin, purpose: 'background', well: 'backdrop' }
    })
    const place = placeOf(item)
    expect(place?.path).toBe('/campaigns/c1/generate?product=p1&well=backdrop')
    expect(heroJobOf(resumeOf(place?.state), 'backdrop')).toBe('g1')
  })
  it('is ignored by the sheet of the other well and by the other surfaces', () => {
    const intent = resumeOf(resumeState({ jobId: 'g1', surface: 'picturesSheet', purpose: 'product', well: 'product' }))
    expect(heroJobOf(intent, 'backdrop')).toBeUndefined()
    expect(
      heroJobOf(resumeOf(resumeState({ jobId: 'g2', surface: 'editorAdd', purpose: 'hero' })), 'product')
    ).toBeUndefined()
  })
  it('is nothing without an intent', () => {
    expect(heroJobOf(undefined, 'product')).toBeUndefined()
  })
})
