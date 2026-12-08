/*
 * The client's cache key for a layer sprite (contract D.4), and the small LRU that holds the sprites.
 *
 * key = type | stableStringify(layer without id, name, slot, groupId, x, y, rotation, opacity, visible, locked, link,
 * overrides) | scale | brandRevision | locale
 *
 * Position, rotation, opacity, visibility and order are applied by the browser with CSS, so changing them never
 * changes the key and never fetches. Content, style and the size of the box do.
 */
import type { Layer } from '../../../api/types'

/** The properties the browser applies itself, or that do not change what is drawn. */
export const KEY_EXCLUDED: readonly string[] = [
  'id',
  'name',
  'slot',
  'groupId',
  'x',
  'y',
  'rotation',
  'opacity',
  'visible',
  'locked',
  'link',
  'overrides',
]

/** JSON with object keys in sorted order, so equal values always give equal text. */
export function stableStringify(value: unknown): string {
  if (value === undefined) return 'null'
  if (value === null || typeof value !== 'object') return JSON.stringify(value) ?? 'null'
  if (Array.isArray(value)) return '[' + value.map((v) => stableStringify(v)).join(',') + ']'
  const obj = value as Record<string, unknown>
  const keys = Object.keys(obj)
    .filter((k) => obj[k] !== undefined)
    .sort()
  return '{' + keys.map((k) => JSON.stringify(k) + ':' + stableStringify(obj[k])).join(',') + '}'
}

export function spriteKey(layer: Layer, scale: number, brandRevision: number, locale: string): string {
  const rest: Record<string, unknown> = {}
  for (const [k, v] of Object.entries(layer)) {
    if (k === 'type' || KEY_EXCLUDED.includes(k)) continue
    rest[k] = v
  }
  return [layer.type, stableStringify(rest), scale, brandRevision, locale].join('|')
}

/** A least-recently-used map; the oldest entry leaves first, and onEvict hears of it. */
export class Lru<K, V> {
  private readonly map = new Map<K, V>()

  constructor(
    readonly capacity: number,
    private readonly onEvict?: (key: K, value: V) => void,
  ) {}

  get size(): number {
    return this.map.size
  }

  has(key: K): boolean {
    return this.map.has(key)
  }

  /** Reads an entry and marks it as the most recently used. */
  get(key: K): V | undefined {
    const v = this.map.get(key)
    if (v === undefined) return undefined
    this.map.delete(key)
    this.map.set(key, v)
    return v
  }

  set(key: K, value: V): void {
    if (this.map.has(key)) {
      const old = this.map.get(key) as V
      this.map.delete(key)
      if (old !== value) this.onEvict?.(key, old)
    }
    this.map.set(key, value)
    while (this.map.size > this.capacity) {
      const first = this.map.keys().next()
      if (first.done) break
      const v = this.map.get(first.value) as V
      this.map.delete(first.value)
      this.onEvict?.(first.value, v)
    }
  }

  clear(): void {
    for (const [k, v] of this.map) this.onEvict?.(k, v)
    this.map.clear()
  }

  keys(): K[] {
    return [...this.map.keys()]
  }
}
