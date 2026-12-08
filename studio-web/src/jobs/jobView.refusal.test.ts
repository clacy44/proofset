import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { foldJob } from './jobView'

/** Sentences of one real production, as the server sent them (layoutRefused, then the warning that follows it). */
const REFUSED_1 =
  'Layout 1 was refused: tall picture (Half-page 300x600): product 1 is drawn at 18.9% of the artboard; it needs at least 20%; make the window larger'
const REFUSED_2 =
  'Layout 2 was refused: portrait panel 1 (Portrait social 1080x1350): only 50% of it is on the artboard; keep an angular shape inside the artboard or remove it'
const REFUSED_3 =
  'Layout 3 was refused: Vertical story 1080×1920 (tall, en, campaign copy): copy too close: cta and legal are 6.4 px apart'
const ASKING = (n: number) => 'Layout ' + n + ': asking again with the reasons.'

const at = '2026-12-07T06:39:10.000Z'
const refused = (seq: number, index: number, message: string, final = false): JobEvent => ({
  seq,
  at,
  type: 'layoutRefused',
  stage: 'ask',
  message,
  data: { index, attempt: 1, final, stage: 'picture' }
})
const asking = (seq: number, index: number): JobEvent => ({
  seq,
  at,
  type: 'warning',
  stage: 'ask',
  message: ASKING(index),
  data: { index }
})

const R1_REASON = REFUSED_1.replace('Layout 1 was refused: ', '')

describe('foldJob: the reason of a refusal under the line that follows it', () => {
  it('gives the warning the reason of the refusal before it, without adding a line', () => {
    const view = foldJob([refused(19, 1, REFUSED_1), asking(20, 1)])
    expect(view.warnings).toHaveLength(1)
    expect(view.warnings[0]).toMatchObject({ seq: 20, message: ASKING(1), detail: R1_REASON })
    expect(R1_REASON.startsWith('tall picture (Half-page 300x600)')).toBe(true)
  })

  it('keeps a refusal sentence whole when it does not start with the lead', () => {
    const view = foldJob([refused(1, 1, 'The plan was turned down.'), asking(2, 1)])
    expect(view.warnings[0].detail).toBe('The plan was turned down.')
  })

  it('leaves a warning without an index, or without a refusal, as it was', () => {
    const noIndex: JobEvent = { seq: 2, at, type: 'warning', stage: 'ask', message: 'Something to know.' }
    const view = foldJob([refused(1, 1, REFUSED_1), noIndex, asking(3, 2)])
    expect(view.warnings).toHaveLength(2)
    expect(view.warnings[0].detail).toBeUndefined()
    expect(view.warnings[1].detail).toBeUndefined()
  })

  it('does not pair a final refusal', () => {
    const view = foldJob([refused(1, 1, REFUSED_1, true), asking(2, 1)])
    expect(view.warnings).toHaveLength(1)
    expect(view.warnings[0].detail).toBeUndefined()
  })

  it('pairs two refusals of one design with their own warnings, in order', () => {
    const second = 'Layout 1 was refused: the headline is cut off'
    const view = foldJob([refused(1, 1, REFUSED_1), asking(2, 1), refused(3, 1, second), asking(4, 1)])
    expect(view.warnings.map((w) => w.detail)).toEqual([R1_REASON, 'the headline is cut off'])
  })

  it('pairs one refusal with one warning only', () => {
    const view = foldJob([refused(1, 1, REFUSED_1), asking(2, 1), asking(3, 1)])
    expect(view.warnings.map((w) => w.detail)).toEqual([R1_REASON, undefined])
  })

  it('pairs designs by index when their events interleave', () => {
    const view = foldJob([
      refused(1, 1, REFUSED_1),
      refused(2, 2, REFUSED_2),
      refused(3, 3, REFUSED_3),
      asking(4, 2),
      asking(5, 3),
      asking(6, 1)
    ])
    expect(view.warnings.map((w) => w.message)).toEqual([ASKING(2), ASKING(3), ASKING(1)])
    expect(view.warnings.map((w) => w.detail)).toEqual([
      REFUSED_2.replace('Layout 2 was refused: ', ''),
      REFUSED_3.replace('Layout 3 was refused: ', ''),
      R1_REASON
    ])
  })

  it('gives the same result for events out of order and repeated', () => {
    const events = [refused(1, 1, REFUSED_1), asking(2, 1), refused(3, 2, REFUSED_2), asking(4, 2)]
    const once = foldJob(events).warnings
    const shuffled = foldJob([events[3], events[0], events[2], events[1], events[0], events[3]]).warnings
    expect(shuffled).toEqual(once)
    expect(once.map((w) => w.detail)).toEqual([R1_REASON, REFUSED_2.replace('Layout 2 was refused: ', '')])
  })

  it('does not attach a refusal to an indexed warning of another stage', () => {
    const other: JobEvent = {
      seq: 2,
      at,
      type: 'warning',
      stage: 'generate',
      message: 'Picture 1 of 3 was not made: x',
      data: { index: 1 }
    }
    const view = foldJob([refused(1, 1, REFUSED_1), other, asking(3, 1)])
    expect(view.warnings).toHaveLength(2)
    expect(view.warnings[0].detail).toBeUndefined()
    expect(view.warnings[1].detail).toBe(R1_REASON)
  })
})
