import { describe, expect, it } from 'vitest'
import type { JobEvent, JobKind, JobStatus, JobSummary } from '../api/types'
import {
  counterText,
  designProgress,
  elapsedMs,
  findActiveJob,
  findLastEnded,
  foldJob,
  formatElapsed,
  fractionOf,
  lastSeq,
  mergeEvents,
  stageLabel
} from './jobView'

let seq = 0
const ev = (type: string, message: string, over: Partial<JobEvent> = {}): JobEvent => ({
  seq: ++seq,
  at: '2026-12-05T05:26:22.000Z',
  type,
  message,
  ...over
})
const reset = () => {
  seq = 0
}

/** The events of a real export of two creatives, as the server sent them. */
function exportOfTwo(): JobEvent[] {
  reset()
  return [
    ev('queued', 'The job is waiting for its turn.'),
    ev('started', 'The job started.'),
    ev('warning', 'nope/x/en: This creative does not exist; create it first.', {
      stage: 'export',
      data: { key: 'nope/x/en' }
    }),
    ev('stageStarted', 'Drawing 2 creatives.', { stage: 'export' }),
    ev('creativeDone', 'Exported a/b/en.', {
      stage: 'export',
      data: { key: 'a/b/en', file: 'f1.jpg', revision: 1, bytes: 10, index: 1, total: 2 }
    }),
    ev('creativeDone', 'Exported a/c/en.', {
      stage: 'export',
      data: { key: 'a/c/en', file: 'f2.jpg', revision: 1, bytes: 20, index: 2, total: 2 }
    }),
    ev('stageStarted', 'Packing the ZIP.', { stage: 'package' }),
    ev('stageFinished', 'Exported 2 creatives.', { stage: 'package' }),
    ev('finished', 'The job finished.')
  ]
}

describe('foldJob', () => {
  it('draws only the stages that emitted something, in the order they did', () => {
    const view = foldJob(exportOfTwo())
    expect(view.stages.map((s) => s.id)).toEqual(['export', 'package'])
    expect(foldJob([ev('queued', 'waiting'), ev('started', 'go')]).stages).toEqual([])
  })

  it('reads the counter from index and total, and the stage state from started and finished', () => {
    const view = foldJob(exportOfTwo())
    expect(view.stages[0]).toMatchObject({
      label: 'Exporting the creatives',
      counter: { done: 2, total: 2 },
      state: 'done'
    })
    expect(view.stages[1]).toMatchObject({ summary: 'Exported 2 creatives.', state: 'done' })
    expect(view.counter).toEqual({ done: 2, total: 2 })
    expect(view.phase).toBe('succeeded')
    expect(view.headline).toBe('Finished')
  })

  it('keeps a warning that arrives before its stage opens as a warning, not as a stage', () => {
    const view = foldJob(exportOfTwo())
    expect(view.warnings).toEqual([
      {
        seq: 3,
        message: 'nope/x/en: This creative does not exist; create it first.',
        stage: 'export',
        key: 'nope/x/en'
      }
    ])
  })

  it('shows a running stage with a counter while the job runs', () => {
    reset()
    const view = foldJob(
      [
        ev('started', 's'),
        ev('stageStarted', 'x', { stage: 'export' }),
        ev('creativeDone', 'one', { stage: 'export', data: { index: 1, total: 60 } })
      ],
      'running'
    )
    expect(view.phase).toBe('running')
    expect(view.stages[0]).toMatchObject({ state: 'running', counter: { done: 1, total: 60 } })
    expect(view.headline).toBe('Exporting the creatives')
    expect(fractionOf(view.counter)).toBeCloseTo(1 / 60)
    expect(counterText(view.counter!)).toBe('1 of 60')
  })

  it('counts creatives without an index one by one, and says "done" while the total is unknown', () => {
    reset()
    const view = foldJob([
      ev('stageStarted', 'x', { stage: 'composeAndCheck' }),
      ev('creativeDone', 'a', { stage: 'composeAndCheck' }),
      ev('creativeDone', 'b', { stage: 'composeAndCheck' })
    ])
    expect(view.counter).toEqual({ done: 2, total: undefined })
    expect(fractionOf(view.counter)).toBeUndefined()
    expect(counterText(view.counter!)).toBe('2 done')
  })

  it('reports a failed creative with its reason, and a failed job with its own message', () => {
    reset()
    const view = foldJob(
      [
        ev('started', 's'),
        ev('stageStarted', 'x', { stage: 'export' }),
        ev('creativeFailed', 'Could not export a/b/en.', {
          stage: 'export',
          data: { key: 'a/b/en', reason: 'the file could not be written' }
        }),
        ev('failed', 'The export stopped.')
      ],
      'failed',
      'The export stopped.'
    )
    expect(view.failures.map((f) => f.message)).toEqual([
      'Could not export a/b/en. the file could not be written',
      'The export stopped.'
    ])
    expect(view.stages[0]?.state).toBe('stopped')
    expect(view.headline).toBe('The export stopped.')
  })

  it('does not repeat a reason the sentence already holds', () => {
    reset()
    const view = foldJob([
      ev('creativeFailed', 'a/b/en: the layout does not fit', {
        stage: 'composeAndCheck',
        data: { reason: 'the layout does not fit' }
      })
    ])
    expect(view.failures[0]?.message).toBe('a/b/en: the layout does not fit')
  })

  it('marks an open stage stopped when the job was cancelled, and takes the status over the events', () => {
    reset()
    const events = [
      ev('started', 's'),
      ev('stageStarted', 'x', { stage: 'export' }),
      ev('cancelled', 'The job was cancelled.')
    ]
    const view = foldJob(events)
    expect(view.phase).toBe('cancelled')
    expect(view.stages[0]?.state).toBe('stopped')
    expect(foldJob(events, 'running').phase).toBe('running')
    expect(foldJob([ev('queued', 'q')], 'queued').phase).toBe('waiting')
    expect(foldJob([ev('queued', 'q')], 'queued').headline).toBe('Waiting for its turn')
  })

  it('files stage details under their stage and puts a stage-less creative under the open one', () => {
    reset()
    const view = foldJob([
      ev('stageStarted', 'x', { stage: 'resolveHeroes' }),
      ev('heroResolved', 'Hero for a is ready.', { data: { productId: 'a' } }),
      ev('creativeDone', 'x', { data: { index: 1, total: 1 } })
    ])
    expect(view.stages).toHaveLength(1)
    expect(view.stages[0]?.notes.map((n) => n.message)).toEqual(['Hero for a is ready.'])
    expect(view.stages[0]?.counter).toEqual({ done: 1, total: 1 })
  })

  it('names the creative from productId, formatId and locale when the event has no key', () => {
    reset()
    const view = foldJob([
      ev('creativeFailed', 'No fit.', {
        stage: 'composeAndCheck',
        data: { productId: 'p', formatId: 'f', locale: 'en', reason: 'too long' }
      })
    ])
    expect(view.failures[0]?.key).toBe('p/f/en')
  })
})

describe('events', () => {
  it('drops an event already held and keeps sequence order', () => {
    reset()
    const a = ev('started', 'a')
    const b = ev('stageStarted', 'b', { stage: 'export' })
    const held = mergeEvents([], [b])
    const merged = mergeEvents(held, [a, b])
    expect(merged.map((e) => e.seq)).toEqual([1, 2])
    expect(mergeEvents(merged, [a])).toBe(merged)
    expect(lastSeq(merged)).toBe(2)
    expect(lastSeq([])).toBe(-1)
  })

  it('writes a stage this build does not know in sentence case', () => {
    expect(stageLabel('resolveHeroes')).toBe('Getting the product pictures')
    expect(stageLabel('composeAndCheck')).toBe('Creating and checking the creatives')
    expect(stageLabel('uploadFiles')).toBe('Upload files')
    expect(['cutout', 'photoroom', 'backdrop', 'layers'].map(stageLabel)).toEqual([
      'Cutting out the product',
      'Asking Photoroom',
      'Making the backdrop',
      'Setting the two layers'
    ])
    expect(['generate', 'import', 'review', 'seed'].map(stageLabel)).toEqual([
      'Making the pictures',
      'Saving the creatives',
      'Reviewing the creatives',
      'Preparing the demo content'
    ])
    expect(stageLabel('')).toBe('Working')
  })
})

describe('time', () => {
  const job = {
    createdAt: '2026-12-05T05:26:20.000Z',
    startedAt: '2026-12-05T05:26:22.000Z',
    finishedAt: '2026-12-05T05:26:30.500Z'
  }
  it('runs from started to finished, from created while it waits, to now while it runs', () => {
    expect(elapsedMs(job, 0)).toBe(8500)
    expect(elapsedMs({ createdAt: job.createdAt }, Date.parse('2026-12-05T05:26:25.000Z'))).toBe(5000)
    expect(
      elapsedMs({ createdAt: job.createdAt, startedAt: job.startedAt }, Date.parse('2026-12-05T05:26:21.000Z'))
    ).toBe(0)
    expect(elapsedMs({ createdAt: 'not a date' }, 0)).toBeUndefined()
  })
  it('writes seconds and minutes', () => {
    expect(formatElapsed(400)).toBe('0.4 s')
    expect(formatElapsed(8500)).toBe('9 s')
    expect(formatElapsed(65_000)).toBe('1 min 05 s')
    expect(formatElapsed(723_000)).toBe('12 min 03 s')
  })
})

describe('findLastEnded', () => {
  const j = (id: string, kind: JobKind, status: JobStatus): JobSummary => ({
    id,
    kind,
    campaignId: 'c',
    status,
    request: {},
    createdAt: 'x'
  })
  it('is the newest job of the kind that has ended, however it ended, and not one that still runs', () => {
    const list = [
      j('job_4', 'produce', 'running'),
      j('job_3', 'export', 'succeeded'),
      j('job_2', 'produce', 'cancelled'),
      j('job_1', 'produce', 'succeeded')
    ]
    expect(findLastEnded(list, 'produce')?.id).toBe('job_2')
    expect(findLastEnded(list, 'export')?.id).toBe('job_3')
    expect(findLastEnded([j('job_5', 'produce', 'queued')], 'produce')).toBeUndefined()
    expect(findLastEnded([], 'produce')).toBeUndefined()
  })
})

describe('findActiveJob', () => {
  const j = (id: string, kind: 'export' | 'produce', status: 'queued' | 'running' | 'succeeded') => ({
    id,
    kind,
    campaignId: 'c',
    status,
    request: {},
    createdAt: 'x'
  })
  it('picks the newest unfinished job of the kind', () => {
    const list = [j('job_3', 'produce', 'running'), j('job_2', 'export', 'succeeded'), j('job_1', 'export', 'queued')]
    expect(findActiveJob(list, 'export')?.id).toBe('job_1')
    expect(findActiveJob(list, 'produce')?.id).toBe('job_3')
    expect(findActiveJob([j('job_2', 'export', 'succeeded')], 'export')).toBeUndefined()
  })
})

describe('foldJob with the total the page started the job for', () => {
  const production = (n: number): JobEvent[] => {
    reset()
    const out = [ev('started', 's'), ev('stageStarted', 'x', { stage: 'composeAndCheck' })]
    for (let i = 0; i < n; i++) out.push(ev('creativeDone', 'made ' + i, { stage: 'composeAndCheck' }))
    return out
  }
  it('counts "15 of 30" when the events carry no total, and the bar is determinate', () => {
    const view = foldJob(production(15), 'running', undefined, 30)
    expect(view.counter).toEqual({ done: 15, total: 30 })
    expect(counterText(view.counter!)).toBe('15 of 30')
    expect(fractionOf(view.counter)).toBe(0.5)
  })
  it('keeps "15 done" without the hint, and keeps the studio\'s own total over the hint', () => {
    expect(counterText(foldJob(production(15), 'running').counter!)).toBe('15 done')
    reset()
    const own = foldJob(
      [
        ev('stageStarted', 'x', { stage: 'export' }),
        ev('creativeDone', 'one', { stage: 'export', data: { index: 1, total: 60 } })
      ],
      'running',
      undefined,
      30
    )
    expect(own.counter).toEqual({ done: 1, total: 60 })
  })
  it('does not invent a total smaller than what is done, and adds nothing before anything was made', () => {
    expect(foldJob(production(5), 'running', undefined, 3).counter).toEqual({ done: 5 })
    expect(foldJob(production(0), 'running', undefined, 30).counter).toBeUndefined()
  })
})

// ---------------------------------------------------------------- the design step of a production

/** The events of a production whose design the model makes, as the studio sends them: the wrapper stage "design", and inside it the stages the maker has ("ask" and "prove", and the calls that name none). */
const designStart = (count = 3) => [
  ev('queued', 'The job is waiting for its turn.'),
  ev('started', 'The job started.'),
  ev('stageStarted', 'Designing the creatives from the brief and the brand kit.', {
    stage: 'design',
    data: { count, provider: 'gemini', model: 'gemini-3.8-flash' }
  }),
  ev('stageStarted', 'Asking Gemini for ' + count + ' designs.', {
    stage: 'ask',
    data: { count, provider: 'gemini', model: 'gemini-3.8-flash' }
  })
]
const called = (index: number, ok = true) =>
  ev('providerCall', 'Gemini returned a design.', {
    data: {
      provider: 'gemini',
      model: 'gemini-3.8-flash',
      purpose: 'layout',
      index,
      attempt: 1,
      ok,
      ...(ok ? {} : { error: 'No.' })
    }
  })
const proving = (index: number) =>
  ev('stageStarted', 'Checking design ' + index + ' on 5 sizes.', { stage: 'prove', data: { index, sizes: 5 } })
const saved = (index: number) =>
  ev('layoutSaved', 'Design ' + index + ' is ready.', {
    stage: 'ask',
    data: { layoutId: 'made-' + index, index, name: 'D' + index, attempts: 1 }
  })
const refused = (index: number, final: boolean) =>
  ev('layoutRefused', 'Design ' + index + ' was refused.', {
    stage: 'ask',
    data: { index, attempt: 1, final, stage: 'rules', problems: ['x'] }
  })

describe("a production that could not design (the studio's events for a fallback)", () => {
  const sentence =
    'The model did not design these creatives because Gemini is not set up for designs. The creatives use the standard design Arch.'
  const events = () => {
    reset()
    return [
      ev('started', 'Started.'),
      ev('stageStarted', 'Designing the creatives from the brief and the brand kit.', {
        stage: 'design',
        data: { count: 3 }
      }),
      ev('warning', sentence, { stage: 'design', data: { reason: 'unavailable', templateId: 'arch' } }),
      ev('stageFinished', 'The creatives use the standard design Arch.', {
        stage: 'design',
        data: { outcome: 'fallback', reason: 'unavailable', templateId: 'arch', name: 'Arch', candidates: [] }
      }),
      ev('stageStarted', 'Preparing.', { stage: 'localize' })
    ]
  }
  it("says the studio's sentence once, as a warning, and moves on to the next stage", () => {
    const view = foldJob(events(), 'running')
    expect(view.warnings.map((w) => w.message)).toEqual([sentence])
    expect(view.failures).toEqual([])
    expect(view.stages.map((s) => [s.id, s.state])).toEqual([
      ['design', 'done'],
      ['localize', 'running']
    ])
    expect(view.headline).toBe('Preparing the languages')
  })
  it('counts no design as done while the stage is open (nothing was asked for)', () => {
    expect(designProgress(events().slice(0, 3))).toEqual({ done: 0, count: 3 })
    expect(foldJob(events().slice(0, 3), 'running').headline).toBe('Designing the creatives \u00b7 0 of 3 done')
  })
})

describe('the stages of a production that designs', () => {
  it('names the design stage and the two stages a design is made in', () => {
    expect(stageLabel('design')).toBe('Designing the creatives')
    expect(stageLabel('ask')).toBe('Asking for designs')
    expect(stageLabel('prove')).toBe('Checking the designs')
  })

  it('says how many designs are done while the design stage is open', () => {
    reset()
    const events = [...designStart(), called(1), proving(1), saved(1), called(2)]
    expect(designProgress(events)).toEqual({ done: 1, count: 3 })
    expect(foldJob(events, 'running').headline).toBe('Designing the creatives \u00b7 1 of 3 done')
  })

  it('counts by the design each event names: a later design that finishes first is counted once, not for the ones before it', () => {
    reset()
    expect(designProgress([...designStart(), called(3), proving(3), saved(3)])).toEqual({ done: 1, count: 3 })
    reset()
    expect(foldJob([...designStart(), called(3), proving(3), saved(3)], 'running').headline).toBe(
      'Designing the creatives \u00b7 1 of 3 done'
    )
  })

  it('counts a design once it was saved, refused for good, or its call failed, and not before', () => {
    reset()
    const start = designStart()
    expect(designProgress(start)).toEqual({ done: 0, count: 3 })
    expect(designProgress([...start, called(1), proving(1)])).toEqual({ done: 0, count: 3 })
    expect(designProgress([...start, refused(1, false)])).toEqual({ done: 0, count: 3 })
    expect(designProgress([...start, refused(1, true)])).toEqual({ done: 1, count: 3 })
    expect(designProgress([...start, called(2, false)])).toEqual({ done: 1, count: 3 })
    expect(designProgress([...start, saved(1), saved(1), refused(1, true), refused(2, true), saved(3)])).toEqual({
      done: 3,
      count: 3
    })
  })

  it("reads a design the studio stopped asking for as stopped, with the studio's sentence: counted as settled, shown as a note, never as refused", () => {
    reset()
    const sentence = 'Layout 2 was stopped: another design had passed the checks.'
    const events = [
      ...designStart(),
      called(1),
      proving(1),
      saved(1),
      ev('candidateStopped', sentence, {
        stage: 'ask',
        data: { index: 2, attempt: 1, reason: 'designReady', ms: 4200 }
      })
    ]
    expect(designProgress(events)).toEqual({ done: 2, count: 3 })
    const running = foldJob(events, 'running')
    expect(running.headline).toBe('Designing the creatives \u00b7 2 of 3 done')
    expect(running.warnings.map((w) => w.message)).toEqual([sentence])
    expect(running.failures).toEqual([])
    const ended = foldJob(
      [
        ...events,
        ev('stageFinished', 'Made 1 of 3 designs in 9 s.', { stage: 'design', data: { outcome: 'made' } }),
        ev('finished', 'The job finished.')
      ],
      'succeeded'
    )
    expect(ended.warnings.map((w) => w.message)).toEqual([sentence])
    expect(ended.failures).toEqual([])
  })

  it('counts nothing outside the stage, and nothing from a design the stage did not ask for', () => {
    reset()
    const start = designStart(2)
    const finish = ev('stageFinished', 'The creatives use Diagonal.', {
      stage: 'design',
      data: { outcome: 'fallback' }
    })
    const after = [saved(1), saved(2)]
    expect(designProgress([...start, finish, ...after])).toEqual({ done: 0, count: 2 })
    reset()
    expect(designProgress([...designStart(2), saved(7), saved(0)])).toEqual({ done: 0, count: 2 })
  })

  it('has no progress where the stage did not start or did not say how many', () => {
    reset()
    expect(designProgress([ev('started', 's'), ev('stageStarted', 'x', { stage: 'localize' })])).toBeUndefined()
    expect(designProgress([ev('stageStarted', 'x', { stage: 'design' })])).toBeUndefined()
    expect(designProgress([ev('stageStarted', 'x', { stage: 'design', data: { count: 0 } })])).toBeUndefined()
    expect(designProgress([])).toBeUndefined()
  })

  it('keeps the plain stage name while the stage is open and the studio did not say how many', () => {
    reset()
    expect(
      foldJob([ev('started', 's'), ev('stageStarted', 'Designing.', { stage: 'design' })], 'running').headline
    ).toBe('Designing the creatives')
  })

  it("keeps the design line while the maker's own stages run inside it, and ends them with the stage", () => {
    reset()
    const inside = [
      ...designStart(),
      called(1),
      proving(1),
      saved(1),
      ev('stageFinished', 'Made 1 of 3 designs in 4 s.', { stage: 'ask' })
    ]
    const open = foldJob(inside, 'running')
    expect(open.headline).toBe('Designing the creatives \u00b7 1 of 3 done')
    expect(open.stages.map((s) => [s.id, s.state])).toEqual([
      ['design', 'running'],
      ['ask', 'done'],
      ['prove', 'running']
    ])
    const done = foldJob(
      [
        ...inside,
        ev('stageFinished', 'The creatives use D1.', { stage: 'design', data: { outcome: 'made' } }),
        ev('stageStarted', 'Preparing.', { stage: 'localize' })
      ],
      'running'
    )
    expect(done.stages.map((s) => [s.id, s.state])).toEqual([
      ['design', 'done'],
      ['ask', 'done'],
      ['prove', 'done'],
      ['localize', 'running']
    ])
    expect(done.headline).toBe('Preparing the languages')
  })

  it('does not change what a production without a design step says (positive control)', () => {
    reset()
    const view = foldJob(
      [
        ev('started', 's'),
        ev('stageStarted', 'x', { stage: 'composeAndCheck' }),
        ev('creativeDone', 'a', { stage: 'composeAndCheck', data: { index: 1, total: 4 } })
      ],
      'running'
    )
    expect(view.headline).toBe('Creating and checking the creatives')
    expect(designProgress([ev('started', 's'), ev('stageStarted', 'x', { stage: 'composeAndCheck' })])).toBeUndefined()
  })

  it("draws the maker's own job as before: the last stage that is open names it", () => {
    reset()
    const view = foldJob(
      [ev('started', 's'), ev('stageStarted', 'Asking.', { stage: 'ask', data: { count: 3 } }), proving(1)],
      'running'
    )
    expect(view.headline).toBe('Checking the designs')
  })
})
