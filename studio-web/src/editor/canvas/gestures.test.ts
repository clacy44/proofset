import { describe, expect, it } from 'vitest'
import { layerIdFromStack } from './gestures'

/** An element that is, or sits inside, the drawing of the layer with this id (or none). */
const el = (layerId?: string) => ({
  closest: (sel: string) => (layerId && sel === '[data-layer-id]' ? { dataset: { layerId } } : null)
})

describe('the layer a double click is over', () => {
  it('is the first layer in the stack under the pointer, topmost first', () => {
    expect(layerIdFromStack([el(), el('headline'), el('background')])).toBe('headline')
  })
  it('is found when the event target was the stage itself: the stage is not a layer, the stack under the point is', () => {
    expect(layerIdFromStack([el()])).toBeNull() // what the captured target alone gives
    expect(layerIdFromStack([el(), el('cta')])).toBe('cta') // what the stack under the pointer gives
  })
  it('is null over empty ground and for an empty stack', () => {
    expect(layerIdFromStack([el(), el()])).toBeNull()
    expect(layerIdFromStack([])).toBeNull()
  })
})
