import { describe, expect, it } from 'vitest'
import { JOB_EVENT_TYPES, type JobEvent } from '../api/types'
import { designProgress, foldJob, noteTone, notesLabel, notesTone } from './jobView'

// The layoutMended event as the studio builds it (LayoutDesign.mendedEvent): stage "ask", the message "Layout N: the studio corrected the answer before judging it. " and the sentences,
// data index, attempt, layoutId (only when the layout was saved by that call), "sentences" and "mends" (shape is null for the name). It is told before the layoutSaved or layoutRefused of its layout.
const at = '2026-12-07T09:00:00.000Z'
const LEAD = 'Layout 1: the studio corrected the answer before judging it.'
const SIZE = 'tall: the picture window was made larger, from 12 to 24 cells, to meet the size floor.'
const TALL = 'tall: the text area was made 10 wide, as the rules ask.'
const PORTRAIT = 'portrait: the text area was made 10 wide, as the rules ask.'
const mended = (seq: number, index: number, sentences: string[], layoutId?: string): JobEvent => ({
  seq,
  at,
  type: 'layoutMended',
  stage: 'ask',
  message: 'Layout ' + index + ': the studio corrected the answer before judging it. ' + sentences.join(' '),
  data: {
    index,
    attempt: 1,
    ...(layoutId ? { layoutId } : {}),
    sentences,
    mends: sentences.map((sentence) => ({ shape: 'tall', kind: 'windowSize', sentence }))
  }
})
const open: JobEvent[] = [
  { seq: 1, at, type: 'started', message: 'The job started.' },
  {
    seq: 2,
    at,
    type: 'stageStarted',
    stage: 'design',
    message: 'Designing the creatives from the brief and the brand kit.',
    data: { count: 3, provider: 'gemini', model: 'gemini-3.8-flash' }
  },
  {
    seq: 3,
    at,
    type: 'stageStarted',
    stage: 'ask',
    message: 'Asking Gemini for 3 designs.',
    data: { count: 3, provider: 'gemini', model: 'gemini-3.8-flash' }
  }
]
const saved = (seq: number, index: number): JobEvent => ({
  seq,
  at,
  type: 'layoutSaved',
  stage: 'ask',
  message: 'Layout ' + index + ' is ready: D' + index + '.',
  data: { layoutId: 'made-' + index, index, name: 'D' + index, attempts: 1 }
})

describe('the event types the page knows', () => {
  it('lists layoutMended before layoutSaved, the order the studio tells them in', () => {
    expect(JOB_EVENT_TYPES).toContain('layoutMended')
    expect(JOB_EVENT_TYPES.indexOf('layoutMended')).toBeLessThan(JOB_EVENT_TYPES.indexOf('layoutSaved'))
  })
})

describe("foldJob: what the studio corrected in a design, in the production's design step", () => {
  it("tells it with the warnings, as the server's lead with its sentences as the detail", () => {
    const view = foldJob([...open, mended(4, 1, [SIZE], 'made-1'), saved(5, 1)], 'running')
    expect(view.warnings).toHaveLength(1)
    expect(view.warnings[0]).toMatchObject({ seq: 4, message: LEAD, detail: SIZE, stage: 'ask' })
  })

  it("keeps every sentence of one event, in the server's order, in one line", () => {
    const view = foldJob([...open, mended(4, 1, [TALL, PORTRAIT])], 'running')
    expect(view.warnings).toHaveLength(1)
    expect(view.warnings[0]!.detail).toBe(TALL + ' ' + PORTRAIT)
  })

  it('keeps the whole message when it does not end with the sentences it carries', () => {
    const odd: JobEvent = {
      seq: 4,
      at,
      type: 'layoutMended',
      stage: 'ask',
      message: 'The studio corrected layout 1.',
      data: { index: 1, attempt: 1, sentences: [SIZE] }
    }
    const view = foldJob([...open, odd], 'running')
    expect(view.warnings[0]).toMatchObject({ message: 'The studio corrected layout 1.' })
    expect(view.warnings[0]!.detail).toBeUndefined()
  })

  it('is told once however often it came, and does not count a design as done', () => {
    const e = mended(4, 2, [SIZE])
    const view = foldJob([...open, e, e], 'running')
    expect(view.warnings).toHaveLength(1)
    expect(designProgress([...open, e])).toEqual({ done: 0, count: 3 })
    expect(view.headline).toBe('Designing the creatives \u00b7 0 of 3 done')
  })

  it('does not take the place of the warning that follows a refusal', () => {
    const refusal: JobEvent = {
      seq: 5,
      at,
      type: 'layoutRefused',
      stage: 'ask',
      message: 'Layout 1 was refused: tall picture: the window is too small',
      data: { index: 1, attempt: 1, final: false, stage: 'rules' }
    }
    const asking: JobEvent = {
      seq: 6,
      at,
      type: 'warning',
      stage: 'ask',
      message: 'Layout 1: asking again with the reasons.',
      data: { index: 1 }
    }
    const view = foldJob([...open, mended(4, 1, [TALL]), refusal, asking], 'running')
    expect(view.warnings.map((w) => w.message)).toEqual([LEAD, 'Layout 1: asking again with the reasons.'])
    expect(view.warnings[1]!.detail).toBe('tall picture: the window is too small')
  })
})

describe('a correction is not a warning', () => {
  const warning: JobEvent = {
    seq: 5,
    at,
    type: 'warning',
    stage: 'ask',
    message: 'Layout 2: asking again with the reasons.',
    data: { index: 2 }
  }
  const warn = (view: ReturnType<typeof foldJob>) => view.warnings.filter((n) => n.kind !== 'mended')

  it('gives the correction a kind and a warning none', () => {
    const view = foldJob([...open, mended(4, 1, [SIZE]), warning], 'running')
    expect(view.warnings.map((n) => n.kind)).toEqual(['mended', undefined])
    expect(warn(view)).toHaveLength(1)
  })

  it('words the label from what is there: only warnings as before', () => {
    const view = foldJob([...open, warning], 'running')
    expect(notesLabel(view.warnings)).toBe('1 warning')
    expect(notesLabel([...view.warnings, ...view.warnings])).toBe('2 warnings')
  })

  it('words the label from what is there: only corrections', () => {
    expect(notesLabel(foldJob([...open, mended(4, 1, [SIZE])], 'running').warnings)).toBe('1 correction')
    expect(notesLabel(foldJob([...open, mended(4, 1, [SIZE]), mended(5, 2, [TALL])], 'running').warnings)).toBe(
      '2 corrections'
    )
  })

  it('words the label from what is there: both', () => {
    const w = { ...warning, seq: 6 }
    expect(notesLabel(foldJob([...open, mended(4, 1, [SIZE]), w, mended(7, 3, [TALL])], 'running').warnings)).toBe(
      '1 warning, 2 corrections'
    )
    expect(notesLabel(foldJob([...open, mended(4, 1, [SIZE]), w, { ...w, seq: 8 }], 'running').warnings)).toBe(
      '2 warnings, 1 correction'
    )
  })

  it('shows a correction in the neutral tone, and the list amber only when it holds a warning', () => {
    const view = foldJob([...open, mended(4, 1, [SIZE]), warning], 'running')
    expect(noteTone(view.warnings[0]!)).toBe('neutral')
    expect(noteTone(view.warnings[1]!)).toBe('warn')
    expect(notesTone(view.warnings)).toBe('warn')
    expect(notesTone(view.warnings.slice(0, 1))).toBe('neutral')
    expect(notesTone([])).toBe('neutral')
  })
})
