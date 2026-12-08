import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { designProgress, foldJob } from './jobView'

let seq = 0
const ev = (type: string, message: string, over: Partial<JobEvent> = {}): JobEvent => ({
  seq: ++seq,
  at: '2026-12-06T09:00:00.000Z',
  type,
  message,
  ...over
})
const open = () => {
  seq = 0
  return [
    ev('queued', 'The job is waiting for its turn.'),
    ev('started', 'The job started.'),
    ev('stageStarted', 'Designing the creatives from the brief and the brand kit.', {
      stage: 'design',
      data: { count: 3, provider: 'gemini', model: 'gemini-3.8-flash' }
    }),
    ev('stageStarted', 'Asking Gemini for 3 designs.', {
      stage: 'ask',
      data: { count: 3, provider: 'gemini', model: 'gemini-3.8-flash' }
    })
  ]
}
const LOOK = 'Looked at layout 1 in 3 sizes and saw nothing wrong.'
const looked = (index: number) =>
  ev('layoutLooked', LOOK, { stage: 'ask', data: { index, outcome: 'clean', faults: [] } })
const saved = (index: number) =>
  ev('layoutSaved', 'Design ' + index + ' is ready.', {
    stage: 'ask',
    data: { layoutId: 'made-' + index, index, name: 'D' + index, attempts: 1 }
  })

describe('the look at a design, in the progress of a production', () => {
  it("shows the studio's sentence as a detail of the stage it names", () => {
    const view = foldJob([...open(), looked(1)], 'running')
    const ask = view.stages.find((s) => s.id === 'ask')
    expect(ask?.notes.map((n) => n.message)).toEqual([LOOK])
  })

  it('does not count a design as done for its look: only the save does', () => {
    const events = [...open(), looked(1)]
    expect(designProgress(events)).toEqual({ done: 0, count: 3 })
    expect(designProgress([...events, saved(1)])).toEqual({ done: 1, count: 3 })
    expect(foldJob([...events, saved(1)], 'running').headline).toBe('Designing the creatives \u00b7 1 of 3 done')
  })
})
