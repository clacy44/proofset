import { describe, expect, it } from 'vitest'
import { CACHE_LIMIT, LoadQueue, PreviewCache } from './previewCache'

describe('the cache of drawn previews', () => {
  it('keeps 48 and revokes the oldest object URL when the 49th arrives', () => {
    const revoked: string[] = []
    const cache = new PreviewCache(CACHE_LIMIT, (u) => void revoked.push(u))
    for (let i = 0; i < 49; i++) cache.set('k' + i, { url: 'blob:' + i, shows: 'candidate' })
    expect(CACHE_LIMIT).toBe(48)
    expect(cache.size).toBe(48)
    expect(revoked).toEqual(['blob:0'])
    expect(cache.get('k0')).toBeUndefined()
    expect(cache.get('k48')?.url).toBe('blob:48')
  })

  it('lets go of the one used longest ago, not the one stored first', () => {
    const revoked: string[] = []
    const cache = new PreviewCache(2, (u) => void revoked.push(u))
    cache.set('a', { url: 'blob:a', shows: 'candidate' })
    cache.set('b', { url: 'blob:b', shows: 'candidate' })
    cache.get('a')
    cache.set('c', { url: 'blob:c', shows: 'own' })
    expect(revoked).toEqual(['blob:b'])
    expect(cache.get('a')?.url).toBe('blob:a')
    expect(cache.get('c')?.shows).toBe('own')
  })

  it('revokes the URL it replaces, and every one when it is cleared', () => {
    const revoked: string[] = []
    const cache = new PreviewCache(5, (u) => void revoked.push(u))
    cache.set('a', { url: 'blob:1', shows: 'candidate' })
    cache.set('a', { url: 'blob:2', shows: 'candidate' })
    expect(revoked).toEqual(['blob:1'])
    cache.set('b', { url: 'blob:3', shows: 'candidate' })
    cache.clear()
    expect(revoked.sort()).toEqual(['blob:1', 'blob:2', 'blob:3'])
    expect(cache.size).toBe(0)
  })

  it('revokes through URL.revokeObjectURL unless told otherwise', () => {
    const original = URL.revokeObjectURL
    const seen: string[] = []
    URL.revokeObjectURL = (u: string) => void seen.push(u)
    try {
      const cache = new PreviewCache(1)
      cache.set('a', { url: 'blob:a', shows: 'candidate' })
      cache.set('b', { url: 'blob:b', shows: 'candidate' })
    } finally {
      URL.revokeObjectURL = original
    }
    expect(seen).toEqual(['blob:a'])
  })
})

describe('the queue of loads', () => {
  const gate = () => {
    let open!: () => void
    const done = new Promise<void>((r) => (open = r))
    return { open, done }
  }

  it('runs no more than two at once and starts the rest in the order they were asked for', async () => {
    const queue = new LoadQueue()
    const started: number[] = []
    let now = 0
    let most = 0
    const gates = [0, 1, 2, 3, 4].map(gate)
    const runs = gates.map((g, i) =>
      queue.run(async () => {
        started.push(i)
        now++
        most = Math.max(most, now)
        await g.done
        now--
        return i
      })
    )
    await Promise.resolve()
    expect(started).toEqual([0, 1])
    expect(queue.queued).toBe(3)
    gates[0]?.open()
    await runs[0]
    await Promise.resolve()
    expect(started).toEqual([0, 1, 2])
    for (const g of gates) g.open()
    expect(await Promise.all(runs)).toEqual([0, 1, 2, 3, 4])
    expect(started).toEqual([0, 1, 2, 3, 4])
    expect(most).toBe(2)
    expect(queue.active).toBe(0)
  })

  it('never starts a load that was cancelled while it waited, and frees the place of one that failed', async () => {
    const queue = new LoadQueue(1)
    const first = gate()
    const started: string[] = []
    const a = queue.run(async () => {
      started.push('a')
      await first.done
      throw new Error('boom')
    })
    const stop = new AbortController()
    const b = queue.run(async () => void started.push('b'), stop.signal)
    const c = queue.run(async () => void started.push('c'))
    stop.abort()
    await expect(b).rejects.toMatchObject({ name: 'AbortError' })
    first.open()
    await expect(a).rejects.toThrow('boom')
    await c
    expect(started).toEqual(['a', 'c'])
  })

  it('refuses at once a load whose request is already cancelled', async () => {
    const stop = new AbortController()
    stop.abort()
    await expect(new LoadQueue().run(async () => 1, stop.signal)).rejects.toMatchObject({ name: 'AbortError' })
  })
})
