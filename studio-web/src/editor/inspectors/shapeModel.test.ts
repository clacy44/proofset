import { describe, expect, it } from 'vitest'
import {
  POLYGON_PRESETS,
  SHAPE_CHOICES,
  maskChoice,
  maskFor,
  maskStyle,
  maxRadius,
  shapeChoice,
  shapePatch
} from './shapeModel'

describe('shape kinds', () => {
  it('writes the kind, its points and its corners together', () => {
    expect(shapePatch('rect', 12)).toEqual({ shape: 'rect', points: [], cornerRadius: 12 })
    expect(shapePatch('ellipse', 12)).toEqual({ shape: 'ellipse', points: [], cornerRadius: 0 })
    expect(shapePatch('arch')).toEqual({ shape: 'arch', points: [], cornerRadius: 0 })
    const tri = shapePatch('triangle')
    expect(tri.shape).toBe('polygon')
    expect(tri.points).toHaveLength(3)
    expect(tri.cornerRadius).toBe(0)
  })

  it('knows each preset again from its points, and calls anything else custom', () => {
    for (const c of SHAPE_CHOICES) {
      const p = shapePatch(c.id, 0)
      expect(shapeChoice(p)).toBe(c.id)
    }
    const template = [
      { x: 0, y: 0 },
      { x: 0.6, y: 0 },
      { x: 0.46, y: 1 },
      { x: 0, y: 1 }
    ]
    expect(shapeChoice({ shape: 'polygon', points: template })).toBe('custom')
    expect(shapeChoice({ shape: 'polygon', points: [] })).toBe('custom')
  })

  it('keeps every preset a valid polygon (3 to 16 points, inside the box)', () => {
    for (const pts of Object.values(POLYGON_PRESETS)) {
      expect(pts.length).toBeGreaterThanOrEqual(3)
      expect(pts.length).toBeLessThanOrEqual(16)
      for (const p of pts) {
        expect(p.x).toBeGreaterThanOrEqual(0)
        expect(p.x).toBeLessThanOrEqual(1)
        expect(p.y).toBeGreaterThanOrEqual(0)
        expect(p.y).toBeLessThanOrEqual(1)
      }
    }
  })

  it('does not hand out the preset arrays themselves', () => {
    const a = shapePatch('triangle').points
    a[0] = { x: 9, y: 9 }
    expect(POLYGON_PRESETS.triangle[0]).toEqual({ x: 0.5, y: 0 })
  })

  it('makes a pill at half the shorter side', () => {
    expect(maxRadius(300, 100)).toBe(50)
    expect(maxRadius(1, 1)).toBe(1)
  })
})

describe('image masks', () => {
  it('maps the document to a choice and back', () => {
    expect(maskChoice(undefined)).toBe('none')
    expect(maskChoice({ shape: 'rect', cornerRadius: 0, points: [] })).toBe('rounded')
    expect(maskChoice({ shape: 'ellipse', cornerRadius: 0, points: [] })).toBe('ellipse')
    expect(maskChoice({ shape: 'arch', cornerRadius: 0, points: [] })).toBe('arch')
    expect(maskChoice({ shape: 'polygon', cornerRadius: 0, points: [] })).toBe('custom')
    expect(maskFor('none', 500, 400)).toBeUndefined()
    expect(maskFor('ellipse', 500, 400)).toEqual({ shape: 'ellipse', cornerRadius: 0, points: [] })
    expect(maskFor('arch', 500, 400)).toEqual({ shape: 'arch', cornerRadius: 0, points: [] })
  })

  it('starts the rounded rectangle with soft corners and keeps a radius already chosen', () => {
    expect(maskFor('rounded', 500, 400)?.cornerRadius).toBe(40)
    expect(maskFor('rounded', 500, 400, { shape: 'rect', cornerRadius: 12, points: [] })?.cornerRadius).toBe(12)
    expect(maskFor('rounded', 500, 400, { shape: 'ellipse', cornerRadius: 0, points: [] })?.cornerRadius).toBe(40)
  })
})

describe('the CSS of a mask', () => {
  it('clips to the shape the server draws', () => {
    expect(maskStyle(undefined, 200, 100)).toEqual({})
    expect(maskStyle({ shape: 'ellipse', cornerRadius: 0, points: [] }, 200, 100)).toEqual({ borderRadius: '50%' })
    expect(maskStyle({ shape: 'rect', cornerRadius: 30, points: [] }, 200, 100)).toEqual({ borderRadius: '30px' })
    expect(maskStyle({ shape: 'rect', cornerRadius: 300, points: [] }, 200, 100)).toEqual({ borderRadius: '50px' })
  })

  it('draws an arch with a semicircle on top, or the top half-ellipse of a box shorter than half its width', () => {
    expect(maskStyle({ shape: 'arch', cornerRadius: 0, points: [] }, 200, 300)).toEqual({
      borderRadius: '100px 100px 0 0 / 100px 100px 0 0'
    })
    expect(maskStyle({ shape: 'arch', cornerRadius: 0, points: [] }, 200, 60)).toEqual({
      borderRadius: '100px 100px 0 0 / 60px 60px 0 0'
    })
  })

  it('clips a polygon by its points', () => {
    const m = {
      shape: 'polygon' as const,
      cornerRadius: 0,
      points: [
        { x: 0.5, y: 0 },
        { x: 1, y: 1 },
        { x: 0, y: 1 }
      ]
    }
    expect(maskStyle(m, 10, 10)).toEqual({ clipPath: 'polygon(50% 0%, 100% 100%, 0% 100%)' })
  })
})
