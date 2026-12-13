import { afterEach, describe, expect, it } from 'vitest'
import { offerReplaceResume, REPLACE_RESUME_WAIT_MS, takeReplaceResume } from './replaceResume'

const request = { layerId: 'l1', purpose: 'hero', jobId: 'g1' } as const

afterEach(() => {
  takeReplaceResume('l1')
  takeReplaceResume('l2')
})

describe('the request to open the sheet of an image layer on a job', () => {
  it('is taken once by the layer it was left for', () => {
    offerReplaceResume(request, 1000)
    expect(takeReplaceResume('l1', 1001)).toEqual(request)
    expect(takeReplaceResume('l1', 1002)).toBeUndefined()
  })
  it('is not taken by another layer, and stays for the right one', () => {
    offerReplaceResume(request, 1000)
    expect(takeReplaceResume('l2', 1001)).toBeUndefined()
    expect(takeReplaceResume('l1', 1002)).toEqual(request)
  })
  it('is replaced by a newer request', () => {
    offerReplaceResume(request, 1000)
    offerReplaceResume({ ...request, jobId: 'g2' }, 1001)
    expect(takeReplaceResume('l1', 1002)?.jobId).toBe('g2')
  })
  it('is gone when the layer took too long to appear', () => {
    offerReplaceResume(request, 1000)
    expect(takeReplaceResume('l1', 1000 + REPLACE_RESUME_WAIT_MS + 1)).toBeUndefined()
    expect(takeReplaceResume('l1', 1000 + REPLACE_RESUME_WAIT_MS + 2)).toBeUndefined()
  })
  it('is nothing before one is left', () => {
    expect(takeReplaceResume('l1')).toBeUndefined()
  })
})
