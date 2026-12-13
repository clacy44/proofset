import { describe, expect, it } from 'vitest'
import type { ImageLayer } from '../../../api/types'
import { Lru, spriteKey, stableStringify } from './spriteKey'
import { shape, text } from '../../testing'

describe('stableStringify', () => {
  it('does not depend on key order', () => {
    expect(stableStringify({ b: 1, a: { d: 2, c: 3 } })).toBe(stableStringify({ a: { c: 3, d: 2 }, b: 1 }))
  })
  it('keeps array order and drops undefined fields', () => {
    expect(stableStringify([1, 2])).not.toBe(stableStringify([2, 1]))
    expect(stableStringify({ a: undefined, b: 1 })).toBe(stableStringify({ b: 1 }))
  })
})

describe('spriteKey', () => {
  const base = text('headline', 10, 20, 300, 100, { text: 'Make mornings golden' })

  it('is the same when only position, rotation, opacity, visibility, lock, name or links change', () => {
    const k = spriteKey(base, 1, 0, 'en')
    const moved = {
      ...base,
      x: 500,
      y: 600,
      rotation: 12,
      opacity: 0.4,
      visible: false,
      locked: true,
      name: 'Other',
      id: 'x',
      slot: 'y',
      link: 'headline' as const,
      overrides: ['x'],
      groupId: 'g'
    }
    expect(spriteKey(moved, 1, 0, 'en')).toBe(k)
  })

  it('changes with the text, the size of the box, the style, the scale, the brand revision and the locale', () => {
    const k = spriteKey(base, 1, 0, 'en')
    expect(spriteKey({ ...base, text: 'Other' }, 1, 0, 'en')).not.toBe(k)
    expect(spriteKey({ ...base, width: 301 }, 1, 0, 'en')).not.toBe(k)
    expect(spriteKey({ ...base, height: 101 }, 1, 0, 'en')).not.toBe(k)
    expect(spriteKey({ ...base, color: '#FF0000' }, 1, 0, 'en')).not.toBe(k)
    expect(spriteKey(base, 2, 0, 'en')).not.toBe(k)
    expect(spriteKey(base, 1, 1, 'en')).not.toBe(k)
    expect(spriteKey(base, 1, 0, 'es-MX')).not.toBe(k)
  })

  it("changes with a picture layer's shadow, and a picture without one keeps the key it had", () => {
    const picture: ImageLayer = {
      type: 'image',
      id: 'product',
      name: 'Product',
      x: 0,
      y: 0,
      width: 200,
      height: 300,
      rotation: 0,
      opacity: 1,
      visible: true,
      locked: false,
      overrides: [],
      asset: 'a1',
      fit: 'contain',
      crop: { focusX: 0.5, focusY: 0.5, zoom: 1 }
    }
    const shadow = { color: '#000000', dx: 0, dy: 13, blur: 32, opacity: 0.28 }
    const k = spriteKey(picture, 1, 0, 'en')
    expect(spriteKey({ ...picture, shadow }, 1, 0, 'en')).not.toBe(k)
    expect(spriteKey({ ...picture, shadow: { ...shadow, blur: 40 } }, 1, 0, 'en')).not.toBe(
      spriteKey({ ...picture, shadow }, 1, 0, 'en')
    )
    expect(spriteKey({ ...picture, shadow: undefined }, 1, 0, 'en')).toBe(k)
  })

  it("changes with a picture layer's tone, and a picture without one keeps the key it had", () => {
    const picture: ImageLayer = {
      type: 'image',
      id: 'hero',
      name: 'Hero',
      x: 0,
      y: 0,
      width: 200,
      height: 300,
      rotation: 0,
      opacity: 1,
      visible: true,
      locked: false,
      overrides: [],
      asset: 'a1',
      fit: 'cover',
      crop: { focusX: 0.5, focusY: 0.5, zoom: 1 }
    }
    const k = spriteKey(picture, 1, 0, 'en')
    const mono = spriteKey({ ...picture, tone: { mode: 'mono' } }, 1, 0, 'en')
    expect(mono).not.toBe(k)
    expect(spriteKey({ ...picture, tone: { mode: 'tinted', tint: '#FF0000' } }, 1, 0, 'en')).not.toBe(mono)
    expect(spriteKey({ ...picture, tone: { mode: 'tinted', tint: '#FF0000', amount: 40 } }, 1, 0, 'en')).not.toBe(
      spriteKey({ ...picture, tone: { mode: 'tinted', tint: '#FF0000' } }, 1, 0, 'en')
    )
    expect(spriteKey({ ...picture, tone: undefined }, 1, 0, 'en')).toBe(k)
  })

  it('starts with the layer type, so two types never collide', () => {
    expect(spriteKey(shape('a', 0, 0, 10, 10), 1, 0, 'en').startsWith('shape|')).toBe(true)
    expect(spriteKey(base, 1, 0, 'en').startsWith('text|')).toBe(true)
  })
})

describe('Lru', () => {
  it('drops the least recently used entry and tells the person', () => {
    const gone: string[] = []
    const lru = new Lru<string, number>(2, (k) => gone.push(k))
    lru.set('a', 1)
    lru.set('b', 2)
    lru.get('a')
    lru.set('c', 3)
    expect(gone).toEqual(['b'])
    expect(lru.keys()).toEqual(['a', 'c'])
  })
  it('replacing an entry evicts the old value', () => {
    const gone: number[] = []
    const lru = new Lru<string, number>(2, (_k, v) => gone.push(v))
    lru.set('a', 1)
    lru.set('a', 2)
    expect(gone).toEqual([1])
    expect(lru.get('a')).toBe(2)
  })
  it('holds 300 sprites by default of the editor', () => {
    const lru = new Lru<number, number>(300)
    for (let i = 0; i < 400; i++) lru.set(i, i)
    expect(lru.size).toBe(300)
    expect(lru.has(99)).toBe(false)
    expect(lru.has(100)).toBe(true)
  })
})
