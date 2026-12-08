import { describe, expect, it } from 'vitest'
import {
  clampWidth,
  currentWidth,
  limitsFor,
  readWidth,
  SPLITTER_BIG_STEP,
  SPLITTER_STEP,
  widthForDrag,
  widthForKey,
  writeWidth,
  type SplitterSpec
} from './splitterModel'

const spec: SplitterSpec = {
  min: 320,
  maxShare: 0.5,
  fallback: (v) => Math.min(450, Math.max(360, Math.round(v * 0.28)))
}
const wide = limitsFor(spec, 2320)

/** A store that behaves like localStorage, or throws like one that is blocked. */
function memory(initial: Record<string, string> = {}, blocked = false) {
  const data = new Map(Object.entries(initial))
  const fail = () => {
    if (blocked) throw new Error('blocked')
  }
  return {
    data,
    getItem: (k: string) => (fail(), data.get(k) ?? null),
    setItem: (k: string, v: string) => (fail(), void data.set(k, v)),
    removeItem: (k: string) => (fail(), void data.delete(k))
  }
}

describe('splitter limits', () => {
  it('allows up to the share of the window and never less than the minimum', () => {
    expect(limitsFor(spec, 2320)).toEqual({ min: 320, max: 1160 })
    expect(limitsFor(spec, 1440)).toEqual({ min: 320, max: 720 })
    expect(limitsFor(spec, 1001)).toEqual({ min: 320, max: 500 })
    // a window too small for half of it: the limits meet instead of crossing
    expect(limitsFor(spec, 500)).toEqual({ min: 320, max: 320 })
  })

  it('clamps to the limits in whole pixels', () => {
    expect(clampWidth(100, wide)).toBe(320)
    expect(clampWidth(5000, wide)).toBe(1160)
    expect(clampWidth(400.6, wide)).toBe(401)
    expect(clampWidth(Number.NaN, wide)).toBe(320)
    expect(clampWidth(Number.POSITIVE_INFINITY, wide)).toBe(320)
  })

  it('uses the default for the window until a width is chosen, and clamps a chosen width again in a smaller window', () => {
    expect(currentWidth(undefined, spec, 2320)).toBe(450)
    expect(currentWidth(undefined, spec, 1440)).toBe(403)
    expect(currentWidth(undefined, spec, 1000)).toBe(360)
    expect(currentWidth(900, spec, 2320)).toBe(900)
    expect(currentWidth(900, spec, 1440)).toBe(720)
    expect(currentWidth(900, spec, 700)).toBe(350)
    expect(currentWidth(200, spec, 2320)).toBe(320)
  })
})

describe('splitter keys and drag', () => {
  it('moves by a step with the arrows and by a larger one with Shift', () => {
    expect(widthForKey('ArrowRight', 450, wide)).toBe(450 + SPLITTER_STEP)
    expect(widthForKey('ArrowLeft', 450, wide)).toBe(450 - SPLITTER_STEP)
    expect(widthForKey('ArrowRight', 450, wide, true)).toBe(450 + SPLITTER_BIG_STEP)
    expect(widthForKey('ArrowLeft', 450, wide, true)).toBe(450 - SPLITTER_BIG_STEP)
  })

  it('stops at the limits and goes to them with Home and End', () => {
    expect(widthForKey('ArrowLeft', 330, wide)).toBe(320)
    expect(widthForKey('ArrowRight', 1150, wide)).toBe(1160)
    expect(widthForKey('Home', 700, wide)).toBe(320)
    expect(widthForKey('End', 700, wide)).toBe(1160)
  })

  it('leaves other keys alone', () => {
    for (const key of ['ArrowUp', 'ArrowDown', 'Tab', 'Enter', ' ', 'a'])
      expect(widthForKey(key, 450, wide)).toBeUndefined()
  })

  it('follows the pointer from where the drag began, inside the limits', () => {
    expect(widthForDrag(450, 450, 500, wide)).toBe(500)
    expect(widthForDrag(450, 450, 400, wide)).toBe(400)
    expect(widthForDrag(450, 450, 0, wide)).toBe(320)
    expect(widthForDrag(450, 450, 9999, wide)).toBe(1160)
  })
})

describe('the remembered width', () => {
  it('reads what was stored, and nothing for a missing, empty or stray value', () => {
    expect(readWidth(memory({ k: '612' }), 'k')).toBe(612)
    expect(readWidth(memory(), 'k')).toBeUndefined()
    expect(readWidth(memory({ k: '' }), 'k')).toBeUndefined()
    expect(readWidth(memory({ k: 'wide' }), 'k')).toBeUndefined()
    expect(readWidth(memory({ k: '-40' }), 'k')).toBeUndefined()
    expect(readWidth(memory({ k: '0' }), 'k')).toBeUndefined()
    expect(readWidth(undefined, 'k')).toBeUndefined()
  })

  it('writes a whole number, and forgets the choice when given none', () => {
    const store = memory()
    writeWidth(store, 'k', 612.4)
    expect(store.data.get('k')).toBe('612')
    writeWidth(store, 'k', undefined)
    expect(store.data.has('k')).toBe(false)
  })

  it('never throws when the store is blocked', () => {
    const blocked = memory({ k: '500' }, true)
    expect(readWidth(blocked, 'k')).toBeUndefined()
    expect(() => writeWidth(blocked, 'k', 500)).not.toThrow()
    expect(() => writeWidth(blocked, 'k', undefined)).not.toThrow()
    expect(() => writeWidth(undefined, 'k', 500)).not.toThrow()
  })
})
