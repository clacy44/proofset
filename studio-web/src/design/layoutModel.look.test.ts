import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { slotsFromEvents, slotWords } from './layoutModel'

// The events of a layout job as the studio sends them: the look at a finished design is a layoutLooked event of the candidate, before its layoutSaved.
let seq = 0
const ev = (type: string, message: string, data?: JobEvent['data'], stage?: string): JobEvent => ({
  seq: ++seq,
  at: '2026-12-06T09:00:00.000Z',
  type,
  message,
  ...(stage ? { stage } : {}),
  ...(data ? { data } : {})
})
const start = () => {
  seq = 0
  return [
    ev('started', 'The job started.'),
    ev(
      'stageStarted',
      'Asking Gemini for 3 layouts.',
      { count: 3, provider: 'gemini', model: 'gemini-3.8-flash', promptVersion: 1 },
      'ask'
    )
  ]
}
const called = (index: number) =>
  ev('providerCall', 'Gemini returned a layout in 0.2 s.', {
    provider: 'gemini',
    model: 'gemini-3.8-flash',
    purpose: 'layout',
    index,
    attempt: 1,
    ms: 213,
    ok: true
  })
const looked = (index: number, message: string) =>
  ev('layoutLooked', message, { index, outcome: 'clean', faults: [] }, 'ask')
const saved = (index: number, name: string) =>
  ev(
    'layoutSaved',
    'Layout ' + index + ' is ready: ' + name + '.',
    { layoutId: 'made-' + index, index, name, attempts: 1 },
    'ask'
  )
const SAID = 'Looked at layout 1 in 3 sizes and saw nothing wrong.'

describe('the look at a layout, in the slots of the job', () => {
  it('puts the sentence of a layoutLooked event on the slot of its index', () => {
    const slots = slotsFromEvents([...start(), called(1), looked(1, SAID)])
    expect(slots.map((s) => s.look)).toEqual([SAID, undefined, undefined])
  })

  it('keeps the sentence when the layout is then saved, and the slot is ready', () => {
    const slots = slotsFromEvents([...start(), called(1), looked(1, SAID), saved(1, 'Arch')])
    expect(slotWords(slots[0]!.state)).toBe('Ready')
    expect(slots[0]!.look).toBe(SAID)
    expect(slots[0]!.name).toBe('Arch')
    expect(slots[1]!.look).toBeUndefined()
  })

  it('leaves a slot without a sentence when the look was not made (no layoutLooked event)', () => {
    const slots = slotsFromEvents([...start(), called(2), saved(2, 'Door')])
    expect(slots.map((s) => s.look)).toEqual([undefined, undefined, undefined])
    expect(slots[1]!.state).toBe('ready')
  })

  it('changes no slot for the provider call of the look itself (index 0, not ok)', () => {
    const lookCall = ev('providerCall', 'Gemini did not answer the look.', {
      provider: 'gemini',
      model: 'gemini-3.8-flash',
      purpose: 'layout',
      kind: 'look',
      index: 0,
      attempt: 1,
      ok: false,
      error: 'No.'
    })
    const slots = slotsFromEvents([...start(), called(1), lookCall])
    expect(slots.map((s) => s.state)).toEqual(['checking', 'asking', 'asking'])
    expect(slots.map((s) => s.error)).toEqual([undefined, undefined, undefined])
  })

  it('ignores a look whose index is not one of the slots', () => {
    const slots = slotsFromEvents([...start(), looked(9, SAID), looked(0, SAID)])
    expect(slots.map((s) => s.look)).toEqual([undefined, undefined, undefined])
  })
})
