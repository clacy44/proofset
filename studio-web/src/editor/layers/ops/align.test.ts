import { describe, expect, it } from 'vitest'
import { alignLayers, distributeLayers } from './align'
import { doc, shape, text } from '../../testing'

const base = () =>
  doc([
    shape('bg', 0, 0, 1000, 1000),
    shape('a', 100, 100, 100, 100),
    text('b', 300, 100, 100, 50),
    shape('c', 500, 100, 100, 100)
  ])

describe('align and distribute', () => {
  it('aligns several layers to the left-most', () => {
    const d = alignLayers(base(), ['a', 'b', 'c'], 'left')
    expect(d.layers.filter((l) => ['a', 'b', 'c'].includes(l.id)).map((l) => l.x)).toEqual([100, 100, 100])
  })
  it('aligns one layer to the artboard', () => {
    const d = alignLayers(base(), ['a'], 'hcenter')
    expect(d.layers.find((l) => l.id === 'a')?.x).toBe(450)
    const e = alignLayers(base(), ['a'], 'bottom')
    expect(e.layers.find((l) => l.id === 'a')?.y).toBe(900)
  })
  it('distributes three layers with equal gaps', () => {
    const d0 = doc([shape('a', 0, 0, 100, 10), shape('b', 120, 0, 100, 10), shape('c', 500, 0, 100, 10)])
    const d = distributeLayers(d0, ['a', 'b', 'c'], 'x')
    expect(d.layers.map((l) => l.x)).toEqual([0, 250, 500])
  })
  it('needs three layers to distribute', () => {
    const d = base()
    expect(distributeLayers(d, ['a', 'b'], 'x')).toBe(d)
  })
})
