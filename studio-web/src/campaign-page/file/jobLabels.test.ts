import { describe, expect, it } from 'vitest'
import { jobStatusLabel } from '../../pictures/generateModel'
import { jobLabel, jobBadge } from './jobLabels'

describe('jobLabel', () => {
  it('names each kind of job in plain words', () => {
    expect(jobLabel({ kind: 'generateHero', request: { productId: 'syrup' } }, () => 'Maple Syrup')).toBe(
      'Flat picture for Maple Syrup'
    )
    expect(jobLabel({ kind: 'generateHero', request: {} })).toBe('Flat picture')
    expect(jobLabel({ kind: 'produce', request: {}, result: { built: 2 } })).toBe('2 creatives created')
    expect(jobLabel({ kind: 'produce', request: {}, result: { built: 1 } })).toBe('1 creative created')
    expect(jobLabel({ kind: 'produce', request: {} })).toBe('Creatives created')
    expect(jobLabel({ kind: 'export', request: {} })).toBe('Export')
  })

  it('calls the maker\'s job "Redesign", and "Revise" when it started from a design a person named', () => {
    expect(jobLabel({ kind: 'designLayout', request: { count: 3 } })).toBe('Redesign')
    expect(jobLabel({ kind: 'designLayout', request: {} })).toBe('Redesign')
    expect(
      jobLabel({ kind: 'designLayout', request: { count: 1, fromLayoutId: 'made-abc', direction: 'Bigger' } })
    ).toBe('Revise')
    expect(jobLabel({ kind: 'designLayout', request: { fromLayoutId: '' } })).toBe('Redesign')
  })

  it('says "No creatives created" when the studio counted none, whatever else it counted (ruling G4)', () => {
    expect(jobLabel({ kind: 'produce', request: {}, result: { built: 0, failed: 3 } })).toBe('No creatives created')
    expect(jobLabel({ kind: 'produce', request: {}, result: { built: 0, blocked: 2 } })).toBe('No creatives created')
    expect(jobLabel({ kind: 'produce', request: {}, result: { built: 0, failed: 0, blocked: 0 } })).toBe(
      'No creatives created'
    )
    expect(jobLabel({ kind: 'produce', request: {}, result: { built: 2 } })).toBe('2 creatives created')
    expect(jobLabel({ kind: 'produce', request: {}, result: { runId: 'r' } })).toBe('Creatives created')
    expect(jobLabel({ kind: 'produce', request: {} })).toBe('Creatives created')
  })

  it('names a production by its status before its count: running, failed and cancelled ones are never "created" (ruling G4)', () => {
    expect(jobLabel({ kind: 'produce', request: {}, status: 'succeeded', result: { built: 2 } })).toBe(
      '2 creatives created'
    )
    expect(jobLabel({ kind: 'produce', request: {}, status: 'succeeded', result: { built: 0, failed: 3 } })).toBe(
      'No creatives created'
    )
    expect(jobLabel({ kind: 'produce', request: {}, status: 'succeeded' })).toBe('Creatives created')
    expect(jobLabel({ kind: 'produce', request: {}, status: 'running' })).toBe('Creating creatives')
    expect(jobLabel({ kind: 'produce', request: {}, status: 'queued' })).toBe('Creating creatives')
    expect(jobLabel({ kind: 'produce', request: {}, status: 'failed' })).toBe('Create creatives')
    expect(jobLabel({ kind: 'produce', request: {}, status: 'cancelled' })).toBe('Create creatives')
    expect(jobLabel({ kind: 'produce', request: {}, status: 'failed', result: { built: 3, failed: 1 } })).toBe(
      '3 creatives created'
    )
  })

  it('names a hero job by the product when the lookup knows it, and by nothing when it does not (ruling G3)', () => {
    const job = { kind: 'generateHero' as const, request: { productId: 'p-1f3a' } }
    expect(jobLabel(job, () => 'Maple Syrup')).toBe('Flat picture for Maple Syrup')
    expect(jobLabel(job, () => '')).toBe('Flat picture')
    expect(jobLabel(job, () => '   ')).toBe('Flat picture')
    expect(jobLabel(job)).toBe('Flat picture')
    expect(jobLabel({ kind: 'generateHero', request: {} }, () => 'Maple Syrup')).toBe('Flat picture')
  })

  it('never shows a product identifier: with no way to name the product, the line names none', () => {
    expect(jobLabel({ kind: 'generateHero', request: { productId: 'maple-style-syrup' } })).toBe('Flat picture')
  })

  it("reads the studio's own count of the creatives a production made (a number, not a list)", () => {
    expect(jobLabel({ kind: 'produce', request: {}, result: { runId: 'r', built: 60, failed: 0, blocked: 30 } })).toBe(
      '60 creatives created'
    )
  })
})

describe('jobBadge', () => {
  it('gives each status of a job one pill, the same on every history', () => {
    expect((['queued', 'running', 'succeeded', 'failed', 'cancelled'] as const).map(jobBadge)).toEqual([
      'processing',
      'processing',
      'approved',
      'blocked',
      'archived'
    ])
  })
})

describe("a job's status on every screen (the campaign file, Product pictures)", () => {
  it('has one word and one pill for each status, the pair both screens draw', () => {
    const statuses = ['queued', 'running', 'succeeded', 'failed', 'cancelled'] as const
    expect(statuses.map((s) => [jobStatusLabel(s), jobBadge(s)])).toEqual([
      ['Waiting', 'processing'],
      ['Working', 'processing'],
      ['Finished', 'approved'],
      ['Failed', 'blocked'],
      ['Cancelled', 'archived']
    ])
  })
})
