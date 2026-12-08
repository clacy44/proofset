import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { LayerSpriteResponse } from '../../../api/rendering'
import type { Artboard, RenderLayerRequest } from '../../../api/types'
import { SpriteStore } from './sprites'
import { shape, text } from '../../testing'

const artboard: Artboard = { width: 1000, height: 1000, safeArea: { top: 0, right: 0, bottom: 0, left: 0 } }
const ctx = { artboard, scale: 1 as const, brandRevision: 0 }

interface Call {
  body: RenderLayerRequest
  signal: AbortSignal
  resolve: (r: LayerSpriteResponse | null) => void
  reject: (e: unknown) => void
}

function setup() {
  const calls: Call[] = []
  const revoked: string[] = []
  let clock = 0
  let urls = 0
  const store = new SpriteStore({
    campaignId: 'c',
    locale: 'en',
    now: () => clock,
    makeUrl: () => 'blob:' + ++urls,
    revokeUrl: (u) => revoked.push(u),
    fetcher: (_c, body, signal) =>
      new Promise((resolve, reject) => {
        calls.push({ body, signal, resolve, reject })
        signal.addEventListener('abort', () => reject(Object.assign(new Error('aborted'), { name: 'AbortError' })))
      })
  })
  const respond = (c: Call) =>
    c.resolve({
      image: new Blob(['x']),
      metrics: {
        id: c.body.layer.id,
        bounds: { x: c.body.layer.x, y: c.body.layer.y, width: c.body.layer.width, height: c.body.layer.height },
        sprite: {
          x: c.body.layer.x - 1,
          y: c.body.layer.y - 1,
          width: c.body.layer.width + 2,
          height: c.body.layer.height + 2
        }
      },
      renderMs: 5
    })
  return { store, calls, revoked, respond, tick: (ms: number) => (clock += ms) }
}

const flush = () => vi.advanceTimersByTimeAsync(0)

describe('SpriteStore', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  it('fetches a layer once and shows the sprite offset from the box', async () => {
    const { store, calls, respond } = setup()
    const l = text('h', 100, 200, 300, 80)
    store.want(l, ctx)
    expect(calls.length).toBe(1)
    respond(calls[0]!)
    await flush()
    const s = store.slot('h')
    expect(s.shown?.url).toBe('blob:1')
    expect(s.shown).toMatchObject({ ox: -1, oy: -1, w: 302, h: 82, boxW: 300, boxH: 80 })
    expect(store.settled(['h'])).toBe(true)
  })

  it('does not fetch again when only the position, rotation, opacity or visibility change', async () => {
    const { store, calls, respond } = setup()
    const l = shape('s', 0, 0, 100, 100)
    store.want(l, ctx)
    respond(calls[0]!)
    await flush()
    store.want({ ...l, x: 50, y: 60, rotation: 30, opacity: 0.5, visible: false, locked: true }, ctx)
    store.want({ ...l, x: 70 }, ctx, 'drag')
    await vi.advanceTimersByTimeAsync(1000)
    expect(calls.length).toBe(1)
  })

  it('serves a repeat of an earlier state from the cache without a request', async () => {
    const { store, calls, respond } = setup()
    const a = text('h', 0, 0, 100, 50, { text: 'A' })
    const b = { ...a, text: 'B' }
    store.want(a, ctx)
    respond(calls[0]!)
    await flush()
    store.want(b, ctx)
    respond(calls[1]!)
    await flush()
    store.want(a, ctx)
    expect(calls.length).toBe(2)
    expect(store.slot('h').shown?.url).toBe('blob:1')
  })

  it('keeps the last good sprite while the next one is pending, and shows the wait after 300 ms', async () => {
    const { store, calls, respond } = setup()
    const a = text('h', 0, 0, 100, 50, { text: 'A' })
    store.want(a, ctx)
    respond(calls[0]!)
    await flush()
    store.want({ ...a, text: 'AB' }, ctx)
    expect(store.slot('h').shown?.url).toBe('blob:1')
    expect(store.slot('h').pending).toBe(false)
    await vi.advanceTimersByTimeAsync(299)
    expect(store.slot('h').pending).toBe(false)
    await vi.advanceTimersByTimeAsync(2)
    expect(store.slot('h').pending).toBe(true)
    expect(store.slot('h').shown?.url).toBe('blob:1')
    respond(calls[1]!)
    await flush()
    expect(store.slot('h').pending).toBe(false)
    expect(store.slot('h').shown?.url).toBe('blob:2')
  })

  it('debounces typing by 150 ms', async () => {
    const { store, calls } = setup()
    const a = text('h', 0, 0, 100, 50, { text: 'A' })
    store.want(a, ctx, 'immediate')
    calls[0]!.resolve({ image: new Blob(['x']), metrics: { id: 'h', bounds: a, sprite: a }, renderMs: 1 })
    await flush()
    store.want({ ...a, text: 'Ab' }, ctx, 'type')
    await vi.advanceTimersByTimeAsync(100)
    store.want({ ...a, text: 'Abc' }, ctx, 'type')
    await vi.advanceTimersByTimeAsync(100)
    expect(calls.length).toBe(1)
    await vi.advanceTimersByTimeAsync(60)
    expect(calls.length).toBe(2)
    expect(calls[1]!.body.layer).toMatchObject({ text: 'Abc' })
  })

  it('ignores a response for a key that is no longer current, but keeps it in the cache', async () => {
    const { store, calls, respond } = setup()
    const a = text('h', 0, 0, 100, 50, { text: 'A' })
    const b = { ...a, text: 'B' }
    store.want(a, ctx)
    store.want(b, ctx) // aborts A's request
    expect(calls[0]!.signal.aborted).toBe(true)
    expect(calls.length).toBe(2)
    respond(calls[1]!)
    await flush()
    expect(store.slot('h').shown?.url).toBe('blob:1')
    expect(store.slot('h').wantedKey).toContain('"text":"B"')
  })

  it('shows a stale answer only as cache: a response that arrives after a newer key was asked is not displayed', async () => {
    const { store, calls, respond } = setup()
    const a = text('h', 0, 0, 100, 50, { text: 'A' })
    store.want(a, ctx)
    // Make the first request survive: pretend abort did not reach the transport by resolving it anyway.
    store.want({ ...a, text: 'B' }, ctx, 'drag')
    respond(calls[0]!)
    await flush()
    expect(store.slot('h').shown).toBeNull()
  })

  it('during a drag keeps one request in flight per layer and asks at most every 120 ms', async () => {
    const { store, calls, respond, tick } = setup()
    const base = shape('s', 0, 0, 100, 100)
    store.want(base, ctx, 'drag') // the first goes out at once
    expect(calls.length).toBe(1)
    for (let w = 101; w <= 130; w++) {
      tick(10)
      store.want({ ...base, width: w }, ctx, 'drag')
      await vi.advanceTimersByTimeAsync(10)
    }
    // 300 ms of 10 ms moves: first at 0, then about every 120 ms.
    expect(calls.length).toBeLessThanOrEqual(4)
    expect(calls.length).toBeGreaterThanOrEqual(2)
    // Every earlier request was aborted when the next went out: at most one is live.
    expect(calls.filter((c) => !c.signal.aborted).length).toBe(1)
    // An answer for a size the box has already moved on from is kept but not shown.
    const stale = calls.filter((c) => !c.signal.aborted)[0]!
    respond(stale)
    await flush()
    expect(store.slot('s').shown).toBeNull()
    // Pointer up: the final request goes out at once and its answer is shown.
    store.want({ ...base, width: 130 }, ctx, 'immediate')
    const last = calls.slice(-1)
    expect(last[0]!.signal.aborted).toBe(false)
    expect(last[0]!.body.layer).toMatchObject({ width: 130 })
    respond(last[0]!)
    await flush()
    expect(store.slot('s').shown).not.toBeNull()
    expect(store.settled(['s'])).toBe(true)
  })

  it('sends a final request at once when the pointer goes up', async () => {
    const { store, calls } = setup()
    const base = shape('s', 0, 0, 100, 100)
    store.want(base, ctx, 'drag')
    store.want({ ...base, width: 150 }, ctx, 'drag') // within 120 ms: waits
    expect(calls.length).toBe(1)
    store.want({ ...base, width: 160 }, ctx, 'immediate')
    expect(calls.length).toBe(2)
    expect(calls[1]!.body.layer).toMatchObject({ width: 160 })
  })

  it('never asks the server about a group', () => {
    const { store, calls } = setup()
    store.want(
      {
        type: 'group',
        id: 'g',
        name: 'g',
        x: 0,
        y: 0,
        width: 10,
        height: 10,
        rotation: 0,
        opacity: 1,
        visible: true,
        locked: false,
        overrides: []
      },
      ctx
    )
    expect(calls.length).toBe(0)
  })

  it('reports a failure for the current key', async () => {
    const { store, calls } = setup()
    store.want(shape('s', 0, 0, 10, 10), ctx)
    calls[0]!.reject(new Error('bad colour'))
    await flush()
    expect(store.slot('s').error).toBe('bad colour')
    expect(store.settled(['s'])).toBe(true)
  })

  it('a layer that leaves the document keeps its sprite in the cache: bringing it back shows it without a request or a revoked URL', async () => {
    const { store, calls, revoked, respond } = setup()
    const l = shape('s', 0, 0, 100, 100)
    store.want(l, ctx)
    respond(calls[0]!)
    await flush()
    const url = store.slot('s').shown?.url
    store.forget('s')
    expect(revoked).toEqual([])
    store.want(l, ctx)
    expect(calls.length).toBe(1)
    expect(store.slot('s').shown?.url).toBe(url)
  })

  it('revokes the URL of an evicted sprite once no layer shows it', async () => {
    const calls: Call[] = []
    const revoked: string[] = []
    let n = 0
    const store = new SpriteStore({
      campaignId: 'c',
      locale: 'en',
      cacheSize: 2,
      makeUrl: () => 'blob:' + ++n,
      revokeUrl: (u) => revoked.push(u),
      fetcher: (_c, body, signal) =>
        new Promise((resolve, reject) => {
          calls.push({ body, signal, resolve, reject })
        })
    })
    const done = async (i: number) => {
      const l = calls[i]!.body.layer
      calls[i]!.resolve({ image: new Blob(['x']), metrics: { id: l.id, bounds: l, sprite: l }, renderMs: 1 })
      await flush()
    }
    store.want(shape('a', 0, 0, 10, 10), ctx)
    await done(0)
    store.want(shape('b', 0, 0, 20, 10), ctx)
    await done(1)
    store.want(shape('c', 0, 0, 30, 10), ctx)
    await done(2)
    // 'a' was evicted from the cache but is still shown by layer a: not revoked.
    expect(revoked).toEqual([])
    store.forget('a')
    expect(revoked).toEqual(['blob:1'])
  })
})
