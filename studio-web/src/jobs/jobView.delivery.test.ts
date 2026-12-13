import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { foldJob, notesLabel } from './jobView'

const at = '2026-12-12T10:00:00.000Z'
const ev = (seq: number, type: string, message: string, stage?: string, data?: JobEvent['data']): JobEvent => ({
  seq,
  at,
  type,
  message,
  ...(stage ? { stage } : {}),
  ...(data ? { data } : {})
})

describe('the warnings a delivery and an export tell', () => {
  const held = 'tote/1x1/en was held back: Its approval was removed, or given to a newer version, after this export.'
  const delivery = [
    ev(1, 'stageStarted', 'Delivering 3 approved creatives; 1 held back.', 'deliver'),
    ev(2, 'warning', held, 'deliver', { key: 'tote/1x1/en' }),
    ev(3, 'creativeDone', 'Delivered tote/9x16/en.', 'deliver', { key: 'tote/9x16/en', index: 1, total: 2 })
  ]

  it('a creative held back while the delivery ran is one warning on the card, in the studio\u2019s words, and no failure', () => {
    const view = foldJob(delivery, 'running')
    expect(view.warnings.map((w) => w.message)).toEqual([held])
    expect(view.failures).toEqual([])
    expect(notesLabel(view.warnings)).toBe('1 warning')
    // the delivery goes on: the card still counts "1 of 2" and is not stopped by the warning
    expect(view.phase).toBe('running')
    expect(view.counter).toEqual({ done: 1, total: 2 })
    expect(view.stages.map((s) => s.id)).toEqual(['deliver'])
  })

  it('the warning stays a warning when the delivery has succeeded', () => {
    const view = foldJob([...delivery, ev(4, 'stageFinished', 'Summary sent.', 'summary')], 'succeeded')
    expect(view.phase).toBe('succeeded')
    expect(view.warnings).toHaveLength(1)
    expect(view.failures).toEqual([])
  })

  it('the export job\u2019s "delivery was not started" is a warning on its card, and the export still succeeds', () => {
    const sentence = 'The delivery was not started: The studio is busy with other work. Choose Deliver on this export.'
    const events = [
      ev(1, 'stageStarted', 'Exporting.', 'export'),
      ev(2, 'warning', sentence),
      ev(3, 'stageFinished', 'Export written.', 'export')
    ]
    const view = foldJob(events, 'succeeded')
    expect(view.warnings.map((w) => w.message)).toEqual([sentence])
    expect(view.failures).toEqual([])
    expect(view.phase).toBe('succeeded')
    // a warning with no stage opens no stage of its own
    expect(view.stages.map((s) => s.id)).toEqual(['export'])
  })
})
