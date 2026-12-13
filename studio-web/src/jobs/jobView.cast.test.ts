import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { foldJob } from './jobView'

let seq = 0
const ev = (type: string, stage?: string, data?: JobEvent['data']): JobEvent => ({
  seq: ++seq,
  at: '2026-12-07T09:00:00.000Z',
  type,
  message: '',
  ...(stage ? { stage } : {}),
  ...(data ? { data } : {})
})

describe('the headline while the model chooses the systems', () => {
  const production = (cast: boolean) => {
    seq = 0
    return [
      ev('started'),
      ev('stageStarted', 'design', { count: 3 }),
      ev('stageStarted', 'ask', { count: 3, path: 'directed', ...(cast ? { cast: 'model' } : {}) })
    ]
  }

  it('says so in the production card\u2019s own words, after the stage\u2019s name', () => {
    expect(foldJob(production(true), 'running').headline).toBe(
      'Designing the creatives \u00b7 choosing a system for each design'
    )
  })

  it('says it alone for a job that has no design stage', () => {
    seq = 0
    const events = [ev('started'), ev('stageStarted', 'ask', { count: 3, cast: 'model' })]
    expect(foldJob(events, 'running').headline).toBe('Choosing a system for each design')
  })

  it('goes back to the design count once the cast is told or a candidate starts', () => {
    const told = [...production(true), ev('layoutsCast', 'ask', { by: 'model', cells: [] })]
    expect(foldJob(told, 'running').headline).toBe('Designing the creatives \u00b7 0 of 3 done')
  })

  it('shows nothing of it for a job whose ask stage names no cast', () => {
    expect(foldJob(production(false), 'running').headline).toBe('Designing the creatives \u00b7 0 of 3 done')
  })
})
