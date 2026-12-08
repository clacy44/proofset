import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { designProgress, foldJob } from './jobView'

let seq = 0
const ev = (type: string, message: string, over: Partial<JobEvent> = {}): JobEvent => ({
  seq: ++seq,
  at: '2026-12-06T05:26:22.000Z',
  type,
  message,
  ...over
})

/**
 * The events of a production whose model designs, in the order the studio sends them since the pictures come first: the copy, the legal check, the hero pictures
 * (the picture provider's call has no stage, and one that failed has no index), then the design, then the creatives. The view needs no change for it.
 */
function picturesThenDesign(): JobEvent[] {
  seq = 0
  return [
    ev('queued', 'The job is waiting for its turn.'),
    ev('started', 'The job started.'),
    ev('stageStarted', 'Localising the copy.', { stage: 'localize' }),
    ev('stageFinished', 'The copy is localised (3 ms).', { stage: 'localize' }),
    ev('stageStarted', 'Checking the copy for prohibited words.', { stage: 'legalCheck' }),
    ev('stageFinished', 'The legal check is done (2 ms).', { stage: 'legalCheck' }),
    ev('stageStarted', 'Finding or generating the hero pictures.', { stage: 'resolveHeroes' }),
    ev('heroStarted', 'Looking for the hero picture of Hot Cake Mix (1:1).', {
      stage: 'resolveHeroes',
      data: { productId: 'hot-cake-mix', shape: '1:1' }
    }),
    ev('providerCall', 'Gemini did not return a picture after 2 s: the model refused.', {
      data: { provider: 'gemini', shape: '1:1', ms: 2000, ok: false }
    }),
    ev('providerCall', 'Gemini returned a picture in 8 s.', {
      data: { provider: 'gemini', shape: '1:1', ms: 8000, ok: true }
    }),
    ev('heroResolved', 'The hero picture of Hot Cake Mix (1:1) is generated now (8000 ms).', {
      stage: 'resolveHeroes',
      data: { productId: 'hot-cake-mix', shape: '1:1', source: 'generatedNow' }
    }),
    ev('stageFinished', 'The hero pictures are ready (8010 ms).', { stage: 'resolveHeroes' }),
    ev('stageStarted', 'Designing the creatives from the brief and the brand kit.', {
      stage: 'design',
      data: { count: 3, provider: 'gemini', model: 'gemini-3.8-flash' }
    }),
    ev('stageStarted', 'Asking Gemini for 3 designs.', {
      stage: 'ask',
      data: { count: 3, provider: 'gemini', model: 'gemini-3.8-flash' }
    }),
    ev('providerCall', 'Gemini returned a design.', {
      data: { provider: 'gemini', model: 'gemini-3.8-flash', purpose: 'layout', index: 1, attempt: 1, ok: true }
    }),
    ev('layoutSaved', 'Design 1 is ready.', {
      stage: 'ask',
      data: { layoutId: 'made-1', index: 1, name: 'D1', attempts: 1 }
    })
  ]
}

describe('a production whose model designs makes its pictures first', () => {
  it('lists the stages in the order they started, with the pictures done while the design runs', () => {
    const view = foldJob(picturesThenDesign(), 'running')
    expect(view.stages.map((s) => [s.id, s.state])).toEqual([
      ['localize', 'done'],
      ['legalCheck', 'done'],
      ['resolveHeroes', 'done'],
      ['design', 'running'],
      ['ask', 'running']
    ])
  })

  it("files the picture provider's calls, the one that failed and the one that did not, under the hero pictures", () => {
    const view = foldJob(picturesThenDesign(), 'running')
    const heroes = view.stages.find((s) => s.id === 'resolveHeroes')
    expect(heroes?.notes.map((n) => n.message)).toEqual([
      'Looking for the hero picture of Hot Cake Mix (1:1).',
      'Gemini did not return a picture after 2 s: the model refused.',
      'Gemini returned a picture in 8 s.',
      'The hero picture of Hot Cake Mix (1:1) is generated now (8000 ms).'
    ])
    expect(view.stages.find((s) => s.id === 'design')?.notes).toEqual([])
  })

  it('counts only the designs, not the picture calls that came before them', () => {
    const events = picturesThenDesign()
    expect(designProgress(events)).toEqual({ done: 1, count: 3 })
    expect(foldJob(events, 'running').headline).toBe('Designing the creatives \u00b7 1 of 3 done')
  })
})
