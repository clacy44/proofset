import { afterEach, describe, expect, it } from 'vitest'
import type { ActivityItem } from '../api/activityTypes'
import { jobAccepted } from '../api/jobAccepted'
import { POLL_ACTIVE_MS, POLL_IDLE_MS } from './activityStore'
import { flush, setup, stopMade } from './storeHarness'
import { mkEvent, mkItem } from './testing'

const running = (id: string, events = [] as ReturnType<typeof mkEvent>[], over: object = {}): ActivityItem =>
  mkItem({ job: { id, status: 'running', events, ...over } })
const ended = (id: string, status: 'succeeded' | 'failed' | 'cancelled' = 'succeeded', seen = false): ActivityItem =>
  mkItem({ job: { id, status, finishedAt: '2026-06-12T10:05:00Z' }, seen })

afterEach(stopMade)

describe('polling', () => {
  it('asks every 2 s while something runs and every 15 s otherwise', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    expect(t.loads).toHaveLength(1)
    expect(t.live().at(-1)?.ms).toBe(POLL_ACTIVE_MS)
    t.next({ items: [ended('a')] })
    t.fire()
    await flush()
    expect(t.loads).toHaveLength(2)
    expect(t.live().at(-1)?.ms).toBe(POLL_IDLE_MS)
  })

  it('does not ask while the page is hidden, and asks at once when it is shown again', async () => {
    const t = setup()
    t.store.start()
    await flush()
    t.flags.hidden = true
    t.fire()
    await flush()
    expect(t.loads).toHaveLength(1)
    expect(t.live().at(-1)?.ms).toBe(POLL_IDLE_MS)
    t.store.visibilityChanged()
    expect(t.loads).toHaveLength(1)
    t.flags.hidden = false
    t.store.visibilityChanged()
    await flush()
    expect(t.loads).toHaveLength(2)
  })

  it('keeps one request in flight and runs one more after it when asked meanwhile', async () => {
    const t = setup()
    t.store.start()
    await flush()
    t.hold()
    const first = t.store.refresh()
    void t.store.refresh()
    void t.store.refresh()
    await flush()
    expect(t.loads).toHaveLength(2) // the initial one and the one in flight: not one per call
    t.release()
    await first
    await flush()
    expect(t.loads).toHaveLength(3) // exactly one more after it
  })

  it('keeps the last state when a poll fails, and waits the idle interval', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    t.next(new Error('network'))
    t.fire()
    await flush()
    expect(t.store.getState().entries).toHaveLength(1)
    expect(t.live().at(-1)?.ms).toBe(POLL_IDLE_MS)
  })

  it('stops asking when stopped, and start twice asks once', async () => {
    const t = setup()
    t.store.start()
    t.store.start()
    await flush()
    expect(t.loads).toHaveLength(1)
    t.store.stop()
    expect(t.live()).toHaveLength(0)
  })

  it('sends the position of each active job and merges the events it gets back without repeats', async () => {
    const e1 = mkEvent(1, 'started')
    const e2 = mkEvent(2, 'stageStarted', { stage: 'composeAndCheck' })
    const e3 = mkEvent(3, 'creativeDone', { stage: 'composeAndCheck', data: { index: 1, total: 4 } })
    const t = setup({ items: [running('a', [e1, e2]), running('b')] })
    t.store.start()
    await flush()
    expect(t.loads[0].size).toBe(0)
    t.next({ items: [running('a', [e2, e3]), running('b')] })
    t.fire()
    await flush()
    expect([...t.loads[1]]).toEqual([['a', 2]])
    const entry = t.store.getState().entries[0]
    expect(entry.events.map((e) => e.seq)).toEqual([1, 2, 3])
    expect(entry.view.counter).toEqual({ done: 1, total: 4 })
  })
})

describe('notices', () => {
  it('raises one, and announces it once, for a job that ended with nothing watching it', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    t.next({ items: [ended('a')] })
    t.fire()
    await flush()
    const s = t.store.getState()
    expect(s.noticeIds).toEqual(['a'])
    expect(s.announce?.text).toBe('Creatives created for Summer Refresh.')
    const id = s.announce?.id
    t.next({ items: [ended('a')] })
    t.fire()
    await flush()
    expect(t.store.getState().noticeIds).toEqual(['a'])
    expect(t.store.getState().announce?.id).toBe(id)
  })

  it('marks a job seen without a notice when a surface was watching and the page is visible', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    const unwatch = t.store.watch('a')
    t.next({ items: [ended('a')] })
    t.fire()
    await flush()
    expect(t.store.getState().noticeIds).toEqual([])
    expect(t.sent.seen).toEqual([['a']])
    expect(t.store.getState().entries[0].item.seen).toBe(true)
    expect(t.store.getState().announce).toBeUndefined()
    unwatch()
  })

  it('raises one when the surface that watched has gone', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    t.store.watch('a')()
    t.next({ items: [ended('a')] })
    t.fire()
    await flush()
    expect(t.store.getState().noticeIds).toEqual(['a'])
  })

  it('raises one when the surface watched but the page was hidden as the job ended', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    t.store.watch('a')
    t.flags.hidden = true
    t.next({ items: [ended('a')] })
    await t.store.refresh()
    expect(t.store.getState().noticeIds).toEqual(['a'])
    expect(t.sent.seen).toEqual([])
  })

  it('raises none for a cancelled job, nor for one the studio already says was seen', async () => {
    const t = setup({ items: [running('a'), running('b')] })
    t.store.start()
    await flush()
    t.next({ items: [ended('a', 'cancelled', true), ended('b', 'failed', true)] })
    t.fire()
    await flush()
    expect(t.store.getState().noticeIds).toEqual([])
  })

  it('raises one for work that ended in another window, and none twice', async () => {
    const t = setup({ items: [] })
    t.store.start()
    await flush()
    t.next({ items: [ended('x', 'failed')] })
    t.fire()
    await flush()
    expect(t.store.getState().noticeIds).toEqual(['x'])
  })

  it('on the first answer, raises one for each job not seen and says one sentence for them all', async () => {
    const t = setup({ items: [ended('a'), ended('b', 'failed'), ended('c', 'succeeded', true), running('d')] })
    t.store.start()
    await flush()
    const s = t.store.getState()
    expect([...s.noticeIds].sort()).toEqual(['a', 'b'])
    expect(s.announce?.text).toBe('2 finished while you were away.')
  })

  it('applies a dismiss at once, and keeps it when the send fails and the studio still says unseen', async () => {
    const t = setup({ items: [ended('a')] })
    t.flags.failSeen = true
    t.store.start()
    await flush()
    t.store.dismissNotice('a')
    expect(t.store.getState().noticeIds).toEqual([])
    expect(t.store.getState().entries[0].item.seen).toBe(true)
    await flush()
    t.fire()
    await flush()
    expect(t.store.getState().noticeIds).toEqual([])
    expect(t.sent.seen).toEqual([['a']]) // not sent again
  })

  it('drops a notice the studio now says was seen (a dismiss in another window)', async () => {
    const t = setup({ items: [ended('a')] })
    t.store.start()
    await flush()
    expect(t.store.getState().noticeIds).toEqual(['a'])
    t.next({ items: [ended('a', 'succeeded', true)] })
    t.fire()
    await flush()
    expect(t.store.getState().noticeIds).toEqual([])
  })

  it('clears every finished job at once and sends the ids', async () => {
    const t = setup({ items: [running('r'), ended('a'), ended('b', 'succeeded', true)] })
    t.store.start()
    await flush()
    t.store.clearFinished()
    expect(t.store.getState().entries.map((e) => e.item.job.id)).toEqual(['r'])
    expect(t.store.getState().noticeIds).toEqual([])
    expect(t.sent.dismiss).toEqual([['a', 'b']])
    t.next({ items: [running('r'), ended('a')] })
    t.fire()
    await flush()
    expect(t.store.getState().entries.map((e) => e.item.job.id)).toEqual(['r'])
  })
})

describe('what the page tells it', () => {
  it('sends the origin when a job starts, holds it, and asks now', async () => {
    const t = setup({ items: [] })
    t.store.start()
    await flush()
    const origin = { surface: 'exportPage', path: '/campaigns/c1/export' } as const
    t.next({ items: [running('a')] })
    t.store.started('a', origin)
    await flush()
    expect(t.sent.origin).toEqual([['a', origin]])
    expect(t.loads.length).toBeGreaterThanOrEqual(2)
    expect(t.store.getState().entries[0].item.origin).toEqual(origin)
  })

  it('asks at once when the studio accepts a job, from any surface, and stops asking when stopped', async () => {
    const t = setup({ items: [] })
    t.store.start()
    await flush()
    const before = t.loads.length
    t.next({ items: [running('a')] })
    jobAccepted()
    await flush()
    expect(t.loads.length).toBe(before + 1)
    expect(t.store.getState().entries.map((e) => e.item.job.id)).toEqual(['a'])
    t.store.stop()
    jobAccepted()
    await flush()
    expect(t.loads.length).toBe(before + 1)
  })

  it('counts watchers', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    const one = t.store.watch('a')
    const two = t.store.watch('a')
    one()
    one()
    t.next({ items: [ended('a')] })
    t.fire()
    await flush()
    expect(t.store.getState().noticeIds).toEqual([]) // the second watcher still holds it
    two()
  })

  it('tells the listeners of every job that goes from active to ended', async () => {
    const t = setup({ items: [running('a')] })
    const seen: string[] = []
    t.store.onEnded((i) => seen.push(i.job.id))
    t.store.start()
    await flush()
    t.next({ items: [ended('a')] })
    t.fire()
    await flush()
    expect(seen).toEqual(['a'])
  })

  it('asks the studio to cancel, shows the wait, and reads the list again', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    t.store.cancel('a')
    expect(t.store.getState().cancelling).toEqual(['a'])
    await flush()
    expect(t.sent.cancel).toEqual(['a'])
    expect(t.store.getState().cancelling).toEqual([])
    expect(t.loads.length).toBeGreaterThanOrEqual(2)
  })

  it('ignores "seen" for a job that is still running', async () => {
    const t = setup({ items: [running('a')] })
    t.store.start()
    await flush()
    t.store.markSeen('a')
    expect(t.sent.seen).toEqual([])
  })
})
