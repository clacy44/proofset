import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import {
  castFromEvents,
  castFromView,
  castPending,
  cutText,
  photographWords,
  styleWords,
  systemWords,
  CAST_TEXT_MAX
} from './castModel'
import { slotsFromEvents } from './layoutModel'

// The events as the studio tells them (Casting.told and DirectedAsk.putDirected): one layoutsCast event with a cell for each place, and a candidateStarted event for each candidate.
let seq = 0
const ev = (type: string, data?: JobEvent['data'], stage?: string, message = ''): JobEvent => ({
  seq: ++seq,
  at: '2026-12-07T09:00:00.000Z',
  type,
  message,
  ...(stage ? { stage } : {}),
  ...(data ? { data } : {})
})
const PHOTO = 'photo.end "top" and photo.upright "left"'
const cell = (skeleton: string) => ({
  skeleton,
  riders: 'paint',
  ground: 'a dark ground',
  photograph: PHOTO,
  'type contrast': 'a large headline over small text'
})
const place = (index: number, by: string, style: string, reason?: string) => ({
  index,
  by,
  style,
  cell: cell('a split with a diagonal edge'),
  ...(reason ? { reason } : {})
})
const start = () => {
  seq = 0
  return [
    ev('started'),
    ev('stageStarted', { count: 3, provider: 'gemini', model: 'm', path: 'directed' }, 'ask'),
    ev('providerCall', { index: 0, attempt: 1, kind: 'cast', ok: true, ms: 4100 })
  ]
}
const startedEvent = (index: number, cast: string, style: string, reason?: string) =>
  ev(
    'candidateStarted',
    { index, path: 'directed', style, cell: cell('a split with a diagonal edge'), cast, ...(reason ? { reason } : {}) },
    'ask'
  )

describe('castFromEvents', () => {
  it('reads a cast the studio kept whole: the model chose every place, each with its reason', () => {
    const events = [
      ...start(),
      ev(
        'layoutsCast',
        {
          by: 'model',
          cells: [
            place(1, 'model', 'bold', 'Loud for a sale.'),
            place(2, 'model', 'geometric', 'Calm.'),
            place(3, 'model', 'photoLed', 'The photo sells.')
          ]
        },
        'ask'
      ),
      startedEvent(1, 'model', 'bold', 'Loud for a sale.')
    ]
    const cast = castFromEvents(events)
    expect([...cast.keys()]).toEqual([1, 2, 3])
    expect(cast.get(1)).toEqual({
      by: 'model',
      reason: 'Loud for a sale.',
      notes: [],
      system:
        'bold, a split with a diagonal edge, paint, a dark ground, photograph at the top of wide sizes and at the left of tall sizes, a large headline over small text'
    })
    expect(cast.get(3)?.reason).toBe('The photo sells.')
  })

  it('reads a cast with one place replaced: the studio chose it, has no reason, and keeps its note', () => {
    const note = 'Layout 2 was given to the studio: its style is already the style of layout 1.'
    const events = [
      ...start(),
      ev(
        'layoutsCast',
        {
          by: 'both',
          cells: [
            place(1, 'model', 'bold', 'Loud.'),
            place(2, 'studio', 'editorial'),
            place(3, 'model', 'photoLed', 'Photo.')
          ],
          notes: [note]
        },
        'ask'
      )
    ]
    const cast = castFromEvents(events)
    expect(cast.get(1)?.by).toBe('model')
    expect(cast.get(2)).toMatchObject({ by: 'studio', notes: [note] })
    expect(cast.get(2)?.reason).toBeUndefined()
    expect(cast.get(3)?.notes).toEqual([])
  })

  it('reads a cast the studio made whole after a failed call: every place is the studio\u2019s, with the note', () => {
    const note = 'The studio chose all 3 layouts because the call failed.'
    const events = [
      ev('stageStarted', { count: 3, provider: 'gemini', path: 'directed' }, 'ask'),
      ev('providerCall', { index: 0, kind: 'cast', ok: false, error: 'HTTP 500' }),
      ev(
        'layoutsCast',
        {
          by: 'studio',
          cells: [place(1, 'studio', 'bold'), place(2, 'studio', 'editorial'), place(3, 'studio', 'geometric')],
          notes: [note]
        },
        'ask'
      ),
      startedEvent(1, 'studio', 'bold')
    ]
    const cast = castFromEvents(events)
    expect([...cast.values()].map((c) => c.by)).toEqual(['studio', 'studio', 'studio'])
    expect(cast.get(1)?.notes).toEqual([note])
  })

  it('finds nothing in a job that was not cast', () => {
    seq = 0
    const events = [
      ev('started'),
      ev('stageStarted', { count: 3, path: 'directed' }, 'ask'),
      ev('candidateStarted', { index: 1, path: 'directed', style: 'bold', cell: cell('a split') }, 'ask')
    ]
    expect(castFromEvents(events).size).toBe(0)
    expect(castFromEvents([]).size).toBe(0)
    for (const s of slotsFromEvents(events, 3)) expect(s.cast).toBeUndefined()
  })

  it('cuts a reason of 300 characters to 200 and keeps markup characters as they are', () => {
    const long = '<b>Bold</b> & "loud" ' + 'x'.repeat(300)
    const cast = castFromEvents([
      ...start(),
      ev('layoutsCast', { by: 'model', cells: [place(1, 'model', 'bold', long)] }, 'ask')
    ])
    const reason = cast.get(1)?.reason ?? ''
    expect(Array.from(reason)).toHaveLength(CAST_TEXT_MAX)
    expect(reason.startsWith('<b>Bold</b> & "loud" x')).toBe(true)
    expect(reason.endsWith('\u2026')).toBe(true)
  })
})

describe('slotsFromEvents with a cast', () => {
  it('gives each slot its cast, and the candidate\u2019s own event wins', () => {
    const events = [
      ...start(),
      ev(
        'layoutsCast',
        { by: 'model', cells: [place(1, 'model', 'bold', 'First.'), place(2, 'model', 'geometric', 'Second.')] },
        'ask'
      ),
      startedEvent(2, 'studio', 'editorial')
    ]
    const slots = slotsFromEvents(events, 3)
    expect(slots[0]?.cast?.reason).toBe('First.')
    expect(slots[1]?.cast?.by).toBe('studio')
    expect(slots[1]?.cast?.system.startsWith('editorial,')).toBe(true)
    expect(slots[2]?.cast).toBeUndefined()
  })
})

describe('castPending', () => {
  const ask = (data: JobEvent['data']) => {
    seq = 0
    return [ev('started'), ev('stageStarted', { count: 3, path: 'directed', ...data }, 'ask')]
  }

  it('is true while the ask stage says the model will cast and nothing has started or been told', () => {
    const asking = ask({ cast: 'model' })
    expect(castPending(asking)).toBe(true)
    expect(slotsFromEvents(asking, 3).every((s) => s.casting === true)).toBe(true)
  })

  it('is never true for a job whose ask stage says nothing of a cast, whatever its path', () => {
    const asking = ask({})
    expect(castPending(asking)).toBe(false)
    expect(slotsFromEvents(asking, 3).some((s) => s.casting)).toBe(false)
    expect(castPending([ev('stageStarted', { count: 3, cast: 'studio' }, 'ask')])).toBe(false)
  })

  it('ends with the cast, the first candidate or the end of the job', () => {
    for (const after of [
      ev('layoutsCast', { by: 'studio', cells: [] }),
      ev('candidateStarted', { index: 1 }),
      ev('cancelled')
    ])
      expect(castPending([...ask({ cast: 'model' }), after])).toBe(false)
  })

  it('is false for a job that has not asked', () => {
    seq = 0
    expect(castPending([ev('started')])).toBe(false)
  })
})

describe('the note of a place the studio chose', () => {
  const general = 'The studio chose 2 of the 3 layouts.'
  it('is the place\u2019s own note, from the cast cell or from the candidate; the cast\u2019s notes are the fallback only', () => {
    const events = [
      ...start(),
      ev(
        'layoutsCast',
        {
          by: 'both',
          cells: [
            { ...place(1, 'studio', 'bold'), note: 'Layout 1: its style repeated layout 2.' },
            place(2, 'studio', 'editorial'),
            place(3, 'model', 'photoLed', 'Photo.')
          ],
          notes: [general]
        },
        'ask'
      ),
      ev(
        'candidateStarted',
        { index: 2, cast: 'studio', style: 'editorial', cell: cell('a split'), note: 'Layout 2: refused.' },
        'ask'
      )
    ]
    const cast = castFromEvents(events)
    expect(cast.get(1)?.notes).toEqual(['Layout 1: its style repeated layout 2.'])
    expect(cast.get(2)?.notes).toEqual(['Layout 2: refused.'])
    const without = castFromEvents(events.filter((e) => e.type !== 'candidateStarted'))
    expect(without.get(2)?.notes).toEqual([general])
    expect(without.get(3)?.notes).toEqual([])
  })
})

describe('castFromView', () => {
  const system = {
    style: 'bold',
    cell: { skeleton: 'a split with a diagonal edge', ground: 'a dark ground', photograph: PHOTO }
  }
  it('reads a saved design the model chose: who, the reason and the system in plain words', () => {
    expect(castFromView({ cast: 'model', castReason: 'Loud.', system })).toEqual({
      by: 'model',
      reason: 'Loud.',
      notes: [],
      system:
        'bold, a split with a diagonal edge, a dark ground, photograph at the top of wide sizes and at the left of tall sizes'
    })
  })

  it('reads a saved design the studio chose, with no reason', () => {
    expect(castFromView({ cast: 'studio', castReason: 'ignored', system })).toMatchObject({ by: 'studio', notes: [] })
    expect(castFromView({ cast: 'studio', system })?.reason).toBeUndefined()
  })

  it('cuts a long reason, and says nothing of a view without a cast', () => {
    expect(Array.from(castFromView({ cast: 'model', castReason: '<i>' + 'z'.repeat(300) })?.reason ?? '')).toHaveLength(
      200
    )
    expect(castFromView({})).toBeUndefined()
    expect(castFromView({ system })).toBeUndefined()
  })

  it('agrees with the events, which the card prefers when both are there', () => {
    const events = [...start(), ev('layoutsCast', { by: 'model', cells: [place(1, 'model', 'bold', 'Loud.')] }, 'ask')]
    const fromEvents = castFromEvents(events).get(1)
    const fromView = castFromView({
      cast: 'model',
      castReason: 'Loud.',
      system: { style: 'bold', cell: cell('a split with a diagonal edge') }
    })
    expect(fromView).toEqual(fromEvents)
  })
})

describe('the words of a system', () => {
  it('says the photograph in plain words and leaves any other phrase as it came', () => {
    expect(photographWords(PHOTO)).toBe('photograph at the top of wide sizes and at the left of tall sizes')
    expect(photographWords('a photograph near the edge')).toBe('a photograph near the edge')
  })

  it('names the style first and leaves out an axis that was not given', () => {
    expect(
      systemWords('bold', { skeleton: 'a split with a diagonal edge', riders: 'paint', ground: 'a dark ground' })
    ).toBe('bold, a split with a diagonal edge, paint, a dark ground')
    expect(systemWords(undefined, undefined)).toBe('')
  })

  it('cuts at the count of characters people see, not of code units', () => {
    expect(cutText('\u{1F600}'.repeat(5), 3)).toBe('\u{1F600}\u{1F600}\u2026')
    expect(cutText('short')).toBe('short')
  })
})

describe('the style in the maker\u2019s words', () => {
  it('says a style the maker has a label for in lower case, and keeps any other as it came', () => {
    expect(styleWords('photoLed')).toBe('photo-led')
    expect(styleWords('editorial')).toBe('editorial')
    expect(styleWords('brutalist')).toBe('brutalist')
    expect(systemWords('photoLed', { skeleton: 'a full photograph with a scrim' })).toBe(
      'photo-led, a full photograph with a scrim'
    )
    expect(systemWords('brutalist', undefined)).toBe('brutalist')
  })

  it('does so for a saved design\u2019s view and for the job\u2019s events alike', () => {
    expect(castFromView({ cast: 'model', system: { style: 'photoLed', cell: cell('a scrim') } })?.system).toMatch(
      /^photo-led, a scrim/
    )
    const events = [ev('layoutsCast', { cells: [place(3, 'model', 'photoLed', 'Photo.')] })]
    expect(castFromEvents(events).get(3)?.system).toMatch(/^photo-led, /)
  })
})
