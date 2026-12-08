/*
 * The sprite protocol of contract D.4, client side. A sprite is one layer drawn alone by the server; the browser
 * places it with CSS. This store decides what to fetch and when, keeps the answers in an LRU under the client key,
 * and tells each layer what to show.
 *
 *  - Position, rotation, opacity, visibility and order never reach this store's key, so they never fetch.
 *  - While a new sprite is pending the last good one stays, stretched to the new box; after 300 ms the layer shows
 *    that it is waiting.
 *  - Typing: debounce 150 ms. Dragging a size: one request in flight per layer, a new one at most every 120 ms,
 *    and a final one at once when the pointer goes up.
 *  - A response is stored under its own key and shown only if that key is still the layer's current key; asking
 *    for a newer key aborts the previous request of that layer.
 */
import { renderLayer as renderLayerRequest, type LayerSpriteResponse } from '../../../api/rendering'
import { isAbortError } from '../../../api/http'
import type { Artboard, Layer, LayerMetrics, RenderLayerRequest, RenderScale } from '../../../api/types'
import { Lru, spriteKey } from './spriteKey'

/*
 * The studio answers a request that accepts only image/png with an empty 406 when the layer is invalid, hiding its
 * 422 problem list. Accepting JSON as well gets the JSON error.
 */
const ACCEPT = { Accept: 'image/png, application/json' }

/** How the change that wants a sprite came about. */
export type FetchMode = 'immediate' | 'type' | 'drag'

export const DEBOUNCE_TYPING_MS = 150
export const THROTTLE_DRAG_MS = 120
export const PENDING_OUTLINE_MS = 300
export const SPRITE_CACHE_SIZE = 300

/** A drawn layer, kept relative to the layer's box so it stays valid when the layer moves. */
export interface SpriteEntry {
  url: string
  /** Set when the cache let it go; the URL is revoked once no layer shows it. */
  evicted?: boolean
  metrics: LayerMetrics
  /** The sprite's offset and size relative to the layer's own box when it was drawn. */
  ox: number
  oy: number
  w: number
  h: number
  /** The layer's box size when it was drawn: the stretch is measured against it. */
  boxW: number
  boxH: number
}

export interface SpriteSlot {
  /** The sprite on show: the one for the current key, or the last good one while the new one is pending. */
  shown: SpriteEntry | null
  /** The key that sprite was drawn for. */
  shownKey: string | null
  /** The key the layer is at now. */
  wantedKey: string | null
  /** True once a request has been outstanding for 300 ms. */
  pending: boolean
  /** The server's reason, when the last request for the current key failed. */
  error: string | null
}

const EMPTY: SpriteSlot = Object.freeze({
  shown: null,
  shownKey: null,
  wantedKey: null,
  pending: false,
  error: null
}) as SpriteSlot

export type SpriteFetcher = (
  campaignId: string,
  body: RenderLayerRequest,
  signal: AbortSignal
) => Promise<LayerSpriteResponse | null>

export interface SpriteStoreOptions {
  campaignId: string
  locale: string
  fetcher?: SpriteFetcher
  now?: () => number
  makeUrl?: (blob: Blob) => string
  revokeUrl?: (url: string) => void
  cacheSize?: number
  /** Called with the metrics of a sprite when it is put on show. */
  onMetrics?: (m: LayerMetrics) => void
}

interface Inflight {
  key: string
  ctl: AbortController
}

interface Work {
  layer: Layer
  key: string
  scale: RenderScale
  artboard: Artboard
  brandRevision: number
  timer: ReturnType<typeof setTimeout> | undefined
  inflight: Inflight | null
  lastStart: number
  pendingTimer: ReturnType<typeof setTimeout> | undefined
}

export class SpriteStore {
  private readonly cache: Lru<string, SpriteEntry>
  private readonly slots = new Map<string, SpriteSlot>()
  private readonly work = new Map<string, Work>()
  private readonly listeners = new Map<string, Set<() => void>>()
  private readonly all = new Set<() => void>()
  private readonly fetcher: SpriteFetcher
  private readonly now: () => number
  private readonly makeUrl: (b: Blob) => string
  private readonly revokeUrl: (u: string) => void
  private disposed = false
  /** Counts requests actually sent, for the tests and the status line. */
  sent = 0

  constructor(private readonly opts: SpriteStoreOptions) {
    this.fetcher = opts.fetcher ?? ((cid, body, signal) => renderLayerRequest(cid, body, { signal, headers: ACCEPT }))
    this.now = opts.now ?? (() => Date.now())
    this.makeUrl = opts.makeUrl ?? ((b) => URL.createObjectURL(b))
    this.revokeUrl = opts.revokeUrl ?? ((u) => URL.revokeObjectURL(u))
    this.cache = new Lru(opts.cacheSize ?? SPRITE_CACHE_SIZE, (_k, entry) => this.release(entry))
  }

  private shownByAny(entry: SpriteEntry): boolean {
    for (const s of this.slots.values()) if (s.shown === entry) return true
    return false
  }

  /** An evicted sprite's URL is revoked unless a layer still shows it; then it goes when the layer lets it go. */
  private release(entry: SpriteEntry): void {
    entry.evicted = true
    if (!this.shownByAny(entry)) this.revokeUrl(entry.url)
  }

  // ---------------------------------------------------------------- reading

  slot(id: string): SpriteSlot {
    return this.slots.get(id) ?? EMPTY
  }

  subscribe(id: string, fn: () => void): () => void {
    let set = this.listeners.get(id)
    if (!set) this.listeners.set(id, (set = new Set()))
    set.add(fn)
    return () => set.delete(fn)
  }

  /** Hears of every change, for the "all sprites have arrived" test of the first paint. */
  subscribeAll(fn: () => void): () => void {
    this.all.add(fn)
    return () => this.all.delete(fn)
  }

  private setSlot(id: string, next: Partial<SpriteSlot>): void {
    const prev = this.slot(id)
    const merged = { ...prev, ...next }
    if (
      merged.shown === prev.shown &&
      merged.shownKey === prev.shownKey &&
      merged.wantedKey === prev.wantedKey &&
      merged.pending === prev.pending &&
      merged.error === prev.error
    )
      return
    const old = prev.shown
    this.slots.set(id, merged)
    if (old && old !== merged.shown && old.evicted && !this.shownByAny(old)) this.revokeUrl(old.url)
    for (const fn of this.listeners.get(id) ?? []) fn()
    for (const fn of this.all) fn()
  }

  /** True when every layer asked for has the sprite of its current key on show, or has failed. */
  settled(ids: readonly string[]): boolean {
    return ids.every((id) => {
      const s = this.slot(id)
      return (s.wantedKey !== null && s.shownKey === s.wantedKey) || s.error !== null
    })
  }

  private isCurrent(id: string): boolean {
    const s = this.slot(id)
    return s.shownKey !== null && s.shownKey === s.wantedKey
  }

  // ---------------------------------------------------------------- asking

  private readonly keyMemo = new WeakMap<Layer, { scale: number; rev: number; key: string }>()

  /** The client key of a layer, remembered per layer object: most edits leave most layers untouched. */
  private keyFor(layer: Layer, scale: number, rev: number): string {
    const m = this.keyMemo.get(layer)
    if (m && m.scale === scale && m.rev === rev) return m.key
    const key = spriteKey(layer, scale, rev, this.opts.locale)
    this.keyMemo.set(layer, { scale, rev, key })
    return key
  }

  /** The layer is at this state now; make sure its sprite is on show or on its way. */
  want(
    layer: Layer,
    ctx: { artboard: Artboard; scale: RenderScale; brandRevision: number },
    mode: FetchMode = 'immediate'
  ): void {
    if (this.disposed || layer.type === 'group') return
    const key = this.keyFor(layer, ctx.scale, ctx.brandRevision)
    const slot = this.slot(layer.id)
    const w = this.work.get(layer.id)
    if (slot.wantedKey === key && !(slot.error && mode === 'immediate')) {
      // Nothing new for this layer, unless a quicker answer is wanted than the one scheduled.
      if (w) {
        w.layer = layer
        w.artboard = ctx.artboard
        if (mode === 'immediate' && w.timer !== undefined && !w.inflight) this.fire(layer.id)
      }
      return
    }
    const work: Work = w ?? {
      layer,
      key,
      scale: ctx.scale,
      artboard: ctx.artboard,
      brandRevision: ctx.brandRevision,
      timer: undefined,
      inflight: null,
      lastStart: -Infinity,
      pendingTimer: undefined
    }
    work.layer = layer
    work.key = key
    work.scale = ctx.scale
    work.artboard = ctx.artboard
    work.brandRevision = ctx.brandRevision
    this.work.set(layer.id, work)

    const cached = this.cache.get(key)
    if (cached) {
      this.clearTimers(work)
      if (work.inflight && work.inflight.key !== key) {
        work.inflight.ctl.abort()
        work.inflight = null
      }
      this.setSlot(layer.id, { shown: cached, shownKey: key, wantedKey: key, pending: false, error: null })
      this.opts.onMetrics?.(cached.metrics)
      return
    }

    this.setSlot(layer.id, { wantedKey: key, error: null })
    if (work.pendingTimer === undefined) {
      work.pendingTimer = setTimeout(() => {
        work.pendingTimer = undefined
        if (this.slot(layer.id).wantedKey === work.key && !this.isCurrent(layer.id))
          this.setSlot(layer.id, { pending: true })
      }, PENDING_OUTLINE_MS)
    }

    let delay = 0
    if (mode === 'type') delay = DEBOUNCE_TYPING_MS
    if (mode === 'drag') delay = Math.max(0, work.lastStart + THROTTLE_DRAG_MS - this.now())
    if (mode === 'type' && work.timer !== undefined) {
      clearTimeout(work.timer)
      work.timer = undefined
    }
    if (mode === 'immediate' && work.timer !== undefined) {
      clearTimeout(work.timer)
      work.timer = undefined
    }
    if (work.timer === undefined) {
      if (delay === 0) this.fire(layer.id)
      else work.timer = setTimeout(() => this.fire(layer.id), delay)
    }
  }

  private clearTimers(work: Work): void {
    if (work.timer !== undefined) clearTimeout(work.timer)
    work.timer = undefined
    if (work.pendingTimer !== undefined) clearTimeout(work.pendingTimer)
    work.pendingTimer = undefined
  }

  private fire(id: string): void {
    const work = this.work.get(id)
    if (!work || this.disposed) return
    if (work.timer !== undefined) {
      clearTimeout(work.timer)
      work.timer = undefined
    }
    const key = work.key
    if (this.cache.has(key)) {
      this.want(work.layer, { artboard: work.artboard, scale: work.scale, brandRevision: work.brandRevision })
      return
    }
    if (work.inflight) {
      if (work.inflight.key === key) return
      work.inflight.ctl.abort() // a newer key was asked for: the old request is stale
    }
    const ctl = new AbortController()
    work.inflight = { key, ctl }
    work.lastStart = this.now()
    this.sent++
    const body: RenderLayerRequest = {
      locale: this.opts.locale,
      artboard: work.artboard,
      layer: work.layer,
      scale: work.scale
    }
    const layerAtRequest = work.layer
    this.fetcher(this.opts.campaignId, body, ctl.signal).then(
      (res) => {
        if (this.disposed || ctl.signal.aborted) return
        if (work.inflight?.ctl === ctl) work.inflight = null
        if (!res) return // a group: nothing to draw
        const entry: SpriteEntry = {
          url: this.makeUrl(res.image),
          metrics: res.metrics,
          ox: res.metrics.sprite.x - layerAtRequest.x,
          oy: res.metrics.sprite.y - layerAtRequest.y,
          w: res.metrics.sprite.width,
          h: res.metrics.sprite.height,
          boxW: layerAtRequest.width,
          boxH: layerAtRequest.height
        }
        this.cache.set(key, entry) // stored under its own key whether or not it is still wanted
        if (this.slot(id).wantedKey === key) {
          if (work.pendingTimer !== undefined) clearTimeout(work.pendingTimer)
          work.pendingTimer = undefined
          this.setSlot(id, { shown: entry, shownKey: key, pending: false, error: null })
          this.opts.onMetrics?.(entry.metrics)
        } else if (work.key !== key && !work.inflight && work.timer === undefined) {
          this.fire(id) // the answer is stale and nothing newer is on its way: ask for the current key
        }
      },
      (err: unknown) => {
        if (this.disposed || isAbortError(err) || ctl.signal.aborted) return
        if (work.inflight?.ctl === ctl) work.inflight = null
        if (this.slot(id).wantedKey === key) {
          if (work.pendingTimer !== undefined) clearTimeout(work.pendingTimer)
          work.pendingTimer = undefined
          this.setSlot(id, {
            pending: false,
            error: err instanceof Error ? err.message : 'The layer could not be drawn.'
          })
        }
      }
    )
  }

  /** Forgets a layer that left the document: aborts its request and drops its slot. */
  forget(id: string): void {
    const w = this.work.get(id)
    if (w) {
      this.clearTimers(w)
      w.inflight?.ctl.abort()
      this.work.delete(id)
    }
    if (this.slots.has(id)) {
      const s = this.slots.get(id) as SpriteSlot
      this.slots.delete(id)
      // The sprite stays in the cache (the layer may come back, as with Restore or undo); only a sprite the cache has
      // already let go is revoked, and only when no other layer shows it.
      if (s.shown?.evicted && !this.shownByAny(s.shown)) this.revokeUrl(s.shown.url)
      for (const fn of this.listeners.get(id) ?? []) fn()
      for (const fn of this.all) fn()
    }
  }

  /** Forgets every layer not in the list. */
  keepOnly(ids: ReadonlySet<string>): void {
    for (const id of [...this.work.keys()]) if (!ids.has(id)) this.forget(id)
    for (const id of [...this.slots.keys()]) if (!ids.has(id)) this.forget(id)
  }

  dispose(): void {
    this.disposed = true
    for (const w of this.work.values()) {
      this.clearTimers(w)
      w.inflight?.ctl.abort()
    }
    this.work.clear()
    this.slots.clear()
    this.cache.clear()
  }
}
