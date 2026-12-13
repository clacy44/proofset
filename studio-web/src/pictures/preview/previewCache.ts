/** What a sheet keeps of the previews it has drawn, and how many it asks for at once. */
import type { PreviewShows } from '../../api/previews'

/** One drawn preview: the object URL of its PNG and what it shows. */
export interface CachedPreview {
  url: string
  shows: PreviewShows
}

/** The most previews a sheet keeps. */
export const CACHE_LIMIT = 48

/** The most previews a sheet asks the studio for at once. */
export const IN_FLIGHT_LIMIT = 2

/** The object URLs of the drawn previews, least recently used first out; a URL that leaves is revoked. */
export class PreviewCache {
  private readonly entries = new Map<string, CachedPreview>()
  private readonly limit: number
  private readonly revoke: (url: string) => void

  constructor(limit: number = CACHE_LIMIT, revoke: (url: string) => void = (url) => URL.revokeObjectURL(url)) {
    this.limit = limit
    this.revoke = revoke
  }

  get size(): number {
    return this.entries.size
  }

  /** The preview of a key, which then counts as the most recently used. */
  get(key: string): CachedPreview | undefined {
    const hit = this.entries.get(key)
    if (hit) {
      this.entries.delete(key)
      this.entries.set(key, hit)
    }
    return hit
  }

  set(key: string, entry: CachedPreview): void {
    const old = this.entries.get(key)
    if (old && old.url !== entry.url) this.revoke(old.url)
    this.entries.delete(key)
    this.entries.set(key, entry)
    while (this.entries.size > this.limit) {
      const oldest = this.entries.keys().next().value as string
      const gone = this.entries.get(oldest)
      this.entries.delete(oldest)
      if (gone) this.revoke(gone.url)
    }
  }

  clear(): void {
    for (const e of this.entries.values()) this.revoke(e.url)
    this.entries.clear()
  }
}

const aborted = (): Error => new DOMException('The request was cancelled.', 'AbortError')

/** Runs loads in the order they were asked for, no more than `limit` at once. A load that is cancelled while it waits never starts. */
export class LoadQueue {
  private readonly limit: number
  private running = 0
  private readonly waiting: (() => void)[] = []

  constructor(limit: number = IN_FLIGHT_LIMIT) {
    this.limit = limit
  }

  get active(): number {
    return this.running
  }

  get queued(): number {
    return this.waiting.length
  }

  run<T>(task: () => Promise<T>, signal?: AbortSignal): Promise<T> {
    if (signal?.aborted) return Promise.reject(aborted())
    return new Promise<T>((resolve, reject) => {
      const start = () => {
        signal?.removeEventListener('abort', onAbort)
        this.running++
        new Promise<T>((done) => done(task())).then(resolve, reject).finally(() => {
          this.running--
          this.pump()
        })
      }
      const onAbort = () => {
        const at = this.waiting.indexOf(start)
        if (at >= 0) this.waiting.splice(at, 1)
        reject(aborted())
      }
      signal?.addEventListener('abort', onAbort, { once: true })
      this.waiting.push(start)
      this.pump()
    })
  }

  private pump(): void {
    while (this.running < this.limit && this.waiting.length > 0) this.waiting.shift()?.()
  }
}
