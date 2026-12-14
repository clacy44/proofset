import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { slotsFromEvents, slotWords } from './layoutModel'

// The layoutMended event as the studio builds it (LayoutDesign.mendedEvent): stage "ask", the message "Layout N: the studio corrected the answer before judging it. " and the sentences,
// data index, attempt, layoutId (only when the layout was saved by that call), "sentences" and "mends" (shape is null for the name). It is told before the layoutSaved or layoutRefused of its layout.
let seq = 0
const ev = (type: string, message: string, data?: JobEvent['data'], stage?: string): JobEvent => ({
  seq: ++seq,
  at: '2026-12-07T09:00:00.000Z',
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
const TALL = 'tall: the text area was made 10 wide, as the rules ask.'
const PORTRAIT = 'portrait: the text area was made 10 wide, as the rules ask.'
const SIZE = 'tall: the picture window was made larger, from 12 to 24 cells, to meet the size floor.'
const mended = (index: number, attempt: number, sentences: string[], layoutId?: string) =>
  ev(
    'layoutMended',
    'Layout ' + index + ': the studio corrected the answer before judging it. ' + sentences.join(' '),
    {
      index,
      attempt,
      ...(layoutId ? { layoutId } : {}),
      sentences,
      mends: sentences.map((sentence) => ({ shape: sentence.split(':')[0]!, kind: 'decorCrossesWords', sentence }))
    },
    'ask'
  )
const saved = (index: number, name: string) =>
  ev(
    'layoutSaved',
    'Layout ' + index + ' is ready: ' + name + '.',
    { layoutId: 'made-' + index, index, name, attempts: 1 },
    'ask'
  )
const refused = (index: number, final: boolean) =>
  ev(
    'layoutRefused',
    'Layout ' + index + ' was refused: tall picture: the window is too small',
    { index, attempt: 1, final, stage: 'rules', problems: ['tall picture: the window is too small'] },
    'ask'
  )

describe('what the studio corrected, in the slots of the job', () => {
  it('puts the sentences of a layoutMended event, as the server said them, on the slot of its index', () => {
    const slots = slotsFromEvents([...start(), called(1), mended(1, 1, [TALL, PORTRAIT])])
    expect(slots.map((s) => s.mended)).toEqual([[TALL, PORTRAIT], undefined, undefined])
    expect(slots.map((s) => s.state)).toEqual(['checking', 'asking', 'asking'])
  })

  it('keeps the shape each sentence was made in, beside the sentences, across the calls', () => {
    const slots = slotsFromEvents([
      ...start(),
      called(1),
      mended(1, 1, [TALL]),
      refused(1, false),
      called(1),
      mended(1, 2, [PORTRAIT]),
      saved(1, 'Arch')
    ])
    expect(slots[0]!.mendShapes).toEqual(['tall', 'portrait'])
  })

  it('keeps no shapes when the event said none, and pads the shapes of the first call when only the second said them', () => {
    const events = [...start(), called(1)]
    const plain = ev(
      'layoutMended',
      'Layout 1: the studio fixed it. ' + TALL,
      { index: 1, attempt: 1, sentences: [TALL] },
      'ask'
    )
    expect(slotsFromEvents([...events, plain])[0]!.mendShapes).toBeUndefined()
    const later = slotsFromEvents([...events, plain, called(1), mended(1, 2, [PORTRAIT])])
    expect(later[0]!.mended).toEqual([TALL, PORTRAIT])
    expect(later[0]!.mendShapes).toEqual([undefined, 'portrait'])
  })

  it('keeps the sentences when the layout is then saved (the event names its layout id), and the slot is ready', () => {
    const slots = slotsFromEvents([...start(), called(2), mended(2, 1, [SIZE], 'made-2'), saved(2, 'Door')])
    expect(slotWords(slots[1]!.state)).toBe('Ready')
    expect(slots[1]!.mended).toEqual([SIZE])
    expect(slots[1]!.layoutId).toBe('made-2')
    expect(slots[0]!.mended).toBeUndefined()
  })

  it("keeps the sentences when the layout is refused after the correction (no layoutId in the event), and the reasons are the refusal's", () => {
    const slots = slotsFromEvents([...start(), called(1), mended(1, 1, [TALL]), refused(1, true)])
    expect(slots[0]!.state).toBe('refused')
    expect(slots[0]!.mended).toEqual([TALL])
    expect(slots[0]!.reasons).toEqual(['tall picture: the window is too small'])
  })

  it('keeps the corrections of the first call when a second call follows, and adds those of the second, in order', () => {
    const slots = slotsFromEvents([
      ...start(),
      called(1),
      mended(1, 1, [TALL]),
      refused(1, false),
      called(1),
      mended(1, 2, [PORTRAIT]),
      saved(1, 'Arch')
    ])
    expect(slots[0]!.state).toBe('ready')
    expect(slots[0]!.mended).toEqual([TALL, PORTRAIT])
  })

  it('tells layouts apart by their index when the events interleave', () => {
    const slots = slotsFromEvents([...start(), called(1), called(2), mended(2, 1, [SIZE]), mended(1, 1, [TALL])])
    expect(slots.map((s) => s.mended)).toEqual([[TALL], [SIZE], undefined])
  })

  it('uses the whole message as the lead and lists nothing when an event carries no sentences, and ignores an event whose index is not a slot', () => {
    const message = 'Layout 1: the studio corrected the answer before judging it. ' + TALL
    const bare = ev('layoutMended', message, { index: 1, attempt: 1 }, 'ask')
    const slots = slotsFromEvents([...start(), called(1), bare])
    expect(slots.map((s) => s.mended)).toEqual([undefined, undefined, undefined])
    expect(slots.map((s) => s.mendedLead)).toEqual([message, undefined, undefined])
    expect(slotsFromEvents([...start(), mended(9, 1, [TALL]), mended(0, 1, [TALL])]).map((s) => s.mended)).toEqual([
      undefined,
      undefined,
      undefined
    ])
  })

  it("takes the lead from the event, in the server's words without the layout's number and with a capital, and keeps the first lead", () => {
    const fixed = ev(
      'layoutMended',
      'Layout 2: the studio fixed the answer. ' + TALL,
      { index: 2, attempt: 1, sentences: [TALL] },
      'ask'
    )
    const again = ev(
      'layoutMended',
      'Layout 2: the studio changed its mind. ' + PORTRAIT,
      { index: 2, attempt: 2, sentences: [PORTRAIT] },
      'ask'
    )
    const slots = slotsFromEvents([...start(), called(2), fixed])
    expect(slots[1]!.mendedLead).toBe('The studio fixed the answer.')
    expect(slots[1]!.mended).toEqual([TALL])
    expect(slots[0]!.mendedLead).toBeUndefined()
    const twice = slotsFromEvents([...start(), called(2), fixed, again])
    expect(twice[1]!.mendedLead).toBe('The studio fixed the answer.')
    expect(twice[1]!.mended).toEqual([TALL, PORTRAIT])
  })
})
