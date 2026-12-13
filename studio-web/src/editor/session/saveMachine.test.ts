import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { INITIAL_SAVE, reduceSave, Saver, saveLabel, saveReason, type SaveOutcome, type SaveState } from './saveMachine'

describe('reduceSave', () => {
  it('goes saved, unsaved, saving, saved', () => {
    let s: SaveState = INITIAL_SAVE
    expect(saveLabel(s)).toBe('Saved')
    s = reduceSave(s, { type: 'edit' })
    expect(saveLabel(s)).toBe('Unsaved changes')
    s = reduceSave(s, { type: 'start' })
    expect(saveLabel(s)).toBe('Saving')
    s = reduceSave(s, { type: 'ok' })
    expect(saveLabel(s)).toBe('Saved')
  })

  it('an edit during a save leaves it unsaved afterwards', () => {
    let s = reduceSave(reduceSave(INITIAL_SAVE, { type: 'edit' }), { type: 'start' })
    s = reduceSave(s, { type: 'edit' })
    expect(s.status).toBe('saving')
    s = reduceSave(s, { type: 'ok' })
    expect(s.status).toBe('unsaved')
  })

  it('a failure says why', () => {
    const s = reduceSave(reduceSave(INITIAL_SAVE, { type: 'start' }), {
      type: 'fail',
      kind: 'invalid',
      reason: '2 problems',
      problems: ['a', 'b']
    })
    expect(saveLabel(s)).toBe('Not saved')
    expect(saveReason(s)).toBe('2 problems')
    expect(saveReason(INITIAL_SAVE)).toBeUndefined()
    expect(s.problems).toEqual(['a', 'b'])
  })

  it('a reload clears everything', () => {
    const s = reduceSave(reduceSave(INITIAL_SAVE, { type: 'edit' }), { type: 'reload' })
    expect(s).toEqual(INITIAL_SAVE)
  })
})

describe('Saver', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  function make(outcomes: SaveOutcome[], opts: { busy?: () => boolean } = {}) {
    const states: SaveState[] = []
    const calls: number[] = []
    let n = 0
    const conflicts: string[] = []
    const saver = new Saver({
      send: async () => {
        calls.push(Date.now())
        return outcomes[Math.min(n++, outcomes.length - 1)] as SaveOutcome
      },
      busy: opts.busy,
      onState: (s) => states.push(s),
      onConflict: (m) => conflicts.push(m)
    })
    return { saver, states, calls, conflicts }
  }

  it('saves 800 ms after the last commit, not before', async () => {
    const { saver, calls } = make([{ type: 'ok' }])
    saver.markDirty()
    await vi.advanceTimersByTimeAsync(700)
    saver.markDirty()
    await vi.advanceTimersByTimeAsync(700)
    expect(calls.length).toBe(0)
    await vi.advanceTimersByTimeAsync(150)
    expect(calls.length).toBe(1)
    expect(saver.current.status).toBe('saved')
  })

  it('sends one more request for an edit made while saving', async () => {
    let release: (o: SaveOutcome) => void = () => undefined
    const calls: number[] = []
    const saver = new Saver({
      send: () => {
        calls.push(1)
        return new Promise<SaveOutcome>((r) => (release = r))
      },
      onState: () => undefined
    })
    saver.markDirty()
    await vi.advanceTimersByTimeAsync(800)
    expect(saver.current.status).toBe('saving')
    saver.markDirty()
    release({ type: 'ok' })
    await vi.advanceTimersByTimeAsync(0)
    expect(saver.current.status).toBe('unsaved')
    release = () => undefined
    await vi.advanceTimersByTimeAsync(800)
    expect(calls.length).toBe(2)
  })

  it('waits while a gesture is open', async () => {
    let busy = true
    const { saver, calls } = make([{ type: 'ok' }], { busy: () => busy })
    saver.markDirty()
    await vi.advanceTimersByTimeAsync(1500)
    expect(calls.length).toBe(0)
    busy = false
    await vi.advanceTimersByTimeAsync(300)
    expect(calls.length).toBe(1)
  })

  it('a 409 shows the failure and tells the person to reload', async () => {
    const { saver, conflicts } = make([{ type: 'conflict', message: 'updated elsewhere' }])
    saver.markDirty()
    await vi.advanceTimersByTimeAsync(800)
    expect(saver.current.status).toBe('failed')
    expect(saver.current.kind).toBe('conflict')
    expect(conflicts).toEqual(['updated elsewhere'])
    saver.reloaded()
    expect(saver.current.status).toBe('saved')
  })

  it('a 422 keeps the problems and tries again after the next edit', async () => {
    const { saver, calls } = make([
      { type: 'invalid', message: '1 problem', problems: ['text is empty'] },
      { type: 'ok' }
    ])
    saver.markDirty()
    await vi.advanceTimersByTimeAsync(800)
    expect(saver.current.kind).toBe('invalid')
    expect(saver.current.problems).toEqual(['text is empty'])
    expect(calls.length).toBe(1)
    await vi.advanceTimersByTimeAsync(5000)
    expect(calls.length).toBe(1) // no automatic retry for a document the server refused
    saver.markDirty()
    await vi.advanceTimersByTimeAsync(800)
    expect(calls.length).toBe(2)
    expect(saver.current.status).toBe('saved')
  })

  it('a network failure is retried on its own', async () => {
    const { saver, calls } = make([{ type: 'network', message: 'offline' }, { type: 'ok' }])
    saver.markDirty()
    await vi.advanceTimersByTimeAsync(800)
    expect(saver.current.kind).toBe('network')
    await vi.advanceTimersByTimeAsync(5100)
    expect(calls.length).toBe(2)
    expect(saver.current.status).toBe('saved')
  })

  it('flush sends at once', async () => {
    const { saver, calls } = make([{ type: 'ok' }])
    saver.markDirty()
    await saver.flush()
    expect(calls.length).toBe(1)
    expect(saver.current.status).toBe('saved')
  })

  it('flush with nothing pending sends nothing', async () => {
    const { saver, calls } = make([{ type: 'ok' }])
    await saver.flush()
    expect(calls.length).toBe(0)
  })
})
