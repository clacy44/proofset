import { describe, expect, it } from 'vitest'
import { mkJob } from '../activity/testing'
import type { Job } from '../api/types'
import { jobToAttach, runningPictureJob } from './useAttachedJob'

const making = (id: string, request: Job['request'], status: 'running' | 'queued' | 'succeeded' = 'running') =>
  mkJob({ id, kind: 'generateHero', status, request })

describe('the picture job the panel follows when it opens', () => {
  it('is the running job of this product and purpose', () => {
    expect(runningPictureJob([making('g1', { productId: 'p1' })], 'p1', 'hero')).toBe('g1')
    expect(
      runningPictureJob([making('g2', { productId: 'p1', purpose: 'background' }, 'queued')], 'p1', 'background')
    ).toBe('g2')
  })
  it('is nothing for another product, another purpose, an ended job or another kind of job', () => {
    expect(runningPictureJob([making('g1', { productId: 'p2' })], 'p1', 'hero')).toBeUndefined()
    expect(runningPictureJob([making('g1', { productId: 'p1', purpose: 'product' })], 'p1', 'hero')).toBeUndefined()
    expect(runningPictureJob([making('g1', { productId: 'p1' }, 'succeeded')], 'p1', 'hero')).toBeUndefined()
    expect(runningPictureJob([mkJob({ kind: 'produce' })], 'p1', 'hero')).toBeUndefined()
    expect(runningPictureJob([], 'p1', 'hero')).toBeUndefined()
  })
})

describe('the job a notice took the person back to', () => {
  const running = [making('g1', { productId: 'p1' })]
  it('wins over the job that is running', () => {
    expect(jobToAttach('g9', running, 'p1', 'hero')).toBe('g9')
  })
  it('is followed whatever its status or purpose, and even when nothing is running', () => {
    expect(jobToAttach('g9', [], 'p1', 'hero')).toBe('g9')
    expect(jobToAttach('g9', [making('g9', { productId: 'p2' }, 'succeeded')], 'p1', 'background')).toBe('g9')
  })
  it('leaves the old rule alone when there is none', () => {
    expect(jobToAttach(undefined, running, 'p1', 'hero')).toBe('g1')
    expect(jobToAttach(undefined, [], 'p1', 'hero')).toBeUndefined()
  })
})
