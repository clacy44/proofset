import { describe, expect, it } from 'vitest'
import type { LinearFill } from '../../api/types'
import {
  addStop,
  changeMode,
  createRecentStore,
  defaultLinear,
  defaultStroke,
  describeColor,
  fillMode,
  gradientCss,
  moveStop,
  normalizeHex,
  pickerValue,
  pushRecent,
  removeStop,
  resolveColor,
  rgbaOf,
  tokenOf
} from './colorModel'

const TOKENS = { primary: '#472914', accent: '#ff7a1a', onAccent: '#472914' }

describe('colour references', () => {
  it('reads a brand token and nothing else', () => {
    expect(tokenOf('brand:onAccent')).toBe('onAccent')
    expect(tokenOf('#FFFFFF')).toBeNull()
  })

  it('reads what a person types as a hex colour', () => {
    expect(normalizeHex('ff7a1a')).toBe('#FF7A1A')
    expect(normalizeHex(' #ff7a1a ')).toBe('#FF7A1A')
    expect(normalizeHex('f80')).toBe('#FF8800')
    expect(normalizeHex('#ff7a1a80')).toBe('#FF7A1A80')
    expect(normalizeHex('ff7a')).toBeNull()
    expect(normalizeHex('zzzzzz')).toBeNull()
    expect(normalizeHex('')).toBeNull()
  })

  it('resolves a token through the brand and a hex as itself', () => {
    expect(resolveColor('brand:accent', TOKENS)).toBe('#FF7A1A')
    expect(resolveColor('brand:surface', TOKENS)).toBeUndefined()
    expect(resolveColor('brand:accent', undefined)).toBeUndefined()
    expect(resolveColor('#abcdef', TOKENS)).toBe('#ABCDEF')
    expect(resolveColor('nonsense', TOKENS)).toBeUndefined()
  })

  it('names a brand colour by its role and a custom one by its hex', () => {
    expect(describeColor('brand:onPrimary', TOKENS)).toEqual({
      name: 'Text on brand',
      hex: undefined,
      token: 'onPrimary'
    })
    expect(describeColor('brand:primary', TOKENS)).toEqual({ name: 'Brand', hex: '#472914', token: 'primary' })
    expect(describeColor('#ff7a1a', TOKENS)).toEqual({ name: '#FF7A1A', hex: '#FF7A1A', token: null })
  })

  it('makes CSS colours', () => {
    expect(rgbaOf('#FF7A1A')).toBe('rgba(255, 122, 26, 1)')
    expect(rgbaOf('#FF7A1A', 0.5)).toBe('rgba(255, 122, 26, 0.5)')
    expect(rgbaOf('#FF7A1A80', 1)).toBe('rgba(255, 122, 26, 0.502)')
    expect(pickerValue('#FF7A1A80')).toBe('#ff7a1a')
    expect(pickerValue(undefined)).toBe('#000000')
  })
})

describe('recent colours', () => {
  it('puts the latest first, keeps each once and stops at eight', () => {
    let list: string[] = []
    for (const c of ['#000001', '#000002', '#000003']) list = pushRecent(list, c)
    expect(list).toEqual(['#000003', '#000002', '#000001'])
    expect(pushRecent(list, '#000001')).toEqual(['#000001', '#000003', '#000002'])
    let many: string[] = []
    for (let i = 0; i < 12; i++) many = pushRecent(many, '#0000' + (10 + i))
    expect(many).toHaveLength(8)
    expect(many[0]).toBe('#000021')
  })

  it('is kept in storage and read back, ignoring junk', () => {
    const mem = new Map<string, string>()
    const storage = {
      getItem: (k: string) => mem.get(k) ?? null,
      setItem: (k: string, v: string) => void mem.set(k, v)
    }
    const a = createRecentStore(storage)
    let heard = 0
    a.subscribe(() => heard++)
    a.remember('#ff7a1a')
    a.remember('#FF7A1A') // the same colour again changes nothing
    a.remember('brand:primary') // a token is not a custom colour
    expect(a.get()).toEqual(['#FF7A1A'])
    expect(heard).toBe(1)
    expect(createRecentStore(storage).get()).toEqual(['#FF7A1A'])
    mem.set('studio.editor.recentColors', '[1, "#00FF00", "nope"]')
    expect(createRecentStore(storage).get()).toEqual(['#00FF00'])
    mem.set('studio.editor.recentColors', 'not json')
    expect(createRecentStore(storage).get()).toEqual([])
    expect(createRecentStore(undefined).get()).toEqual([])
  })
})

describe('fills', () => {
  it('changes mode and carries the colour over', () => {
    expect(fillMode(undefined)).toBe('none')
    expect(changeMode({ type: 'solid', color: 'brand:accent' }, 'none', 'brand:ink')).toBeUndefined()
    expect(changeMode(undefined, 'solid', 'brand:ink')).toEqual({ type: 'solid', color: 'brand:ink' })
    const lin = changeMode({ type: 'solid', color: 'brand:accent' }, 'linear', 'brand:ink') as LinearFill
    expect(lin.type).toBe('linear')
    expect(lin.stops.map((s) => s.color)).toEqual(['brand:accent', 'brand:accent'])
    expect(lin.stops.map((s) => s.opacity)).toEqual([1, 0])
    expect(changeMode(lin, 'solid', 'brand:ink')).toEqual({ type: 'solid', color: 'brand:accent' })
    expect(changeMode(lin, 'linear', 'brand:ink')).toBe(lin)
  })

  it('adds a stop in the widest gap and never beyond four', () => {
    let stops = defaultLinear('brand:primary').stops
    stops = addStop(stops)
    expect(stops.map((s) => s.offset)).toEqual([0, 0.5, 1])
    stops = addStop(stops)
    expect(stops.map((s) => s.offset)).toEqual([0, 0.25, 0.5, 1])
    expect(addStop(addStop(stops))).toHaveLength(4)
  })

  it('keeps two stops at least', () => {
    const two = defaultLinear('brand:primary').stops
    expect(removeStop(two, 0)).toHaveLength(2)
    expect(removeStop(addStop(two), 1)).toHaveLength(2)
  })

  it('moves a stop only between its neighbours', () => {
    const stops = addStop(defaultLinear('brand:primary').stops)
    expect(moveStop(stops, 1, 0.8).map((s) => s.offset)).toEqual([0, 0.8, 1])
    expect(moveStop(stops, 1, 5).map((s) => s.offset)).toEqual([0, 1, 1])
    expect(moveStop(stops, 1, -3).map((s) => s.offset)).toEqual([0, 0, 1])
    expect(moveStop(stops, 0, 0.7).map((s) => s.offset)).toEqual([0.5, 0.5, 1])
    expect(moveStop(stops, 2, 0.2)[2]?.offset).toBe(0.5)
  })

  it('draws a gradient with the contract angle (0 is left to right, 90 top to bottom)', () => {
    const fill: LinearFill = {
      type: 'linear',
      angle: 90,
      stops: [
        { offset: 0, color: 'brand:accent', opacity: 1 },
        { offset: 1, color: '#000000', opacity: 0.5 }
      ]
    }
    expect(gradientCss(fill, TOKENS)).toBe('linear-gradient(180deg, rgba(255, 122, 26, 1) 0%, rgba(0, 0, 0, 0.5) 100%)')
    expect(gradientCss({ ...fill, angle: 0 }, TOKENS)).toMatch(/^linear-gradient\(90deg/)
  })
})

describe('strokes', () => {
  it('starts as a hairline scaled to the artboard', () => {
    expect(defaultStroke('brand:ink', 1080)).toEqual({ color: 'brand:ink', width: 4 })
    expect(defaultStroke('brand:ink', 90)).toEqual({ color: 'brand:ink', width: 1 })
  })
})
