import { describe, expect, it } from 'vitest'
import { ctaPreset, detectCtaPreset } from './ctaPresets'
import {
  ADD_PRESETS,
  buildImageLayer,
  buildLayer,
  buildLogoLayer,
  freeName,
  insertLayer,
  placeBox,
  readableColor,
  safeRect
} from './newLayers'
import { doc, shape, text } from '../testing'
import type { ImageLayer } from '../../api/types'

const base = () =>
  doc([
    shape('background', 0, 0, 1000, 1000, { slot: 'background' }),
    shape('halo', 100, 100, 300, 300),
    text('h', 100, 500, 400, 100, { slot: 'headline', link: 'headline' })
  ])

describe('the colour of new type', () => {
  const tokens = { ink: '#0C3B49', onPrimary: '#FFFFFF', primary: '#0C3B49' }
  const onGround = (fill: string) =>
    readableColor(
      doc([shape('ground', 0, 0, 1000, 1000, { fill: { type: 'solid', color: fill } })]),
      { x: 40, y: 400, width: 300, height: 100 },
      tokens
    )
  it('is the ink on a light ground and the on-primary colour on a dark one', () => {
    expect(onGround('#F3EFE7')).toBe('brand:ink')
    expect(onGround('brand:primary')).toBe('brand:onPrimary')
    expect(onGround('#0C3B49')).toBe('brand:onPrimary')
  })
  it('is the ink with nothing under it, under a picture, or with no brand colours', () => {
    expect(readableColor(doc([]), { x: 0, y: 0, width: 100, height: 100 }, tokens)).toBe('brand:ink')
    expect(readableColor(base(), { x: 0, y: 0, width: 100, height: 100 }, undefined)).toBe('brand:ink')
    expect(
      readableColor(
        doc([
          shape('bg', 0, 0, 1000, 1000, { fill: { type: 'solid', color: '#000000' } }),
          { ...text('pic', 0, 0, 500, 500), type: 'image' } as never
        ]),
        { x: 0, y: 0, width: 100, height: 100 },
        tokens
      )
    ).toBe('brand:ink')
  })
  it('follows a polygon: dark inside the panel, the ink outside it', () => {
    const panel = shape('panel', 0, 0, 1000, 1000, {
      shape: 'polygon',
      points: [
        { x: 0, y: 0 },
        { x: 0.5, y: 0 },
        { x: 0.3, y: 1 },
        { x: 0, y: 1 }
      ],
      fill: { type: 'solid', color: 'brand:primary' }
    })
    const d = doc([shape('bg', 0, 0, 1000, 1000, { fill: { type: 'solid', color: '#F3EFE7' } }), panel])
    expect(readableColor(d, { x: 50, y: 400, width: 300, height: 100 }, tokens)).toBe('brand:onPrimary')
    expect(readableColor(d, { x: 600, y: 400, width: 300, height: 100 }, tokens)).toBe('brand:ink')
  })
  it('ignores type already on the design: only a ground counts', () => {
    const d = doc([
      shape('ground', 0, 0, 1000, 1000, { fill: { type: 'solid', color: 'brand:primary' } }),
      text('t', 0, 300, 600, 300)
    ])
    expect(readableColor(d, { x: 40, y: 400, width: 300, height: 100 }, tokens)).toBe('brand:onPrimary')
  })
  it('is given to a new text layer', () => {
    const d = doc([shape('ground', 0, 0, 1000, 1000, { fill: { type: 'solid', color: 'brand:primary' } })])
    expect((buildLayer(d, 'text:body', undefined, tokens) as { color: string }).color).toBe('brand:onPrimary')
    expect((buildLayer(d, 'text:body') as { color: string }).color).toBe('brand:ink')
  })
})

describe('new layers', () => {
  it('are free copies: no slot, no link, no overrides', () => {
    const d = base()
    for (const p of ADD_PRESETS) {
      const l = buildLayer(d, p.id)
      expect(l.slot, p.id).toBeUndefined()
      expect(l.link, p.id).toBeUndefined()
      expect(l.overrides, p.id).toEqual([])
      expect(l.visible && !l.locked && l.rotation === 0 && l.opacity === 1, p.id).toBe(true)
    }
  })

  it('get ids no other layer has, even when added twice', () => {
    let d = base()
    const seen = new Set(d.layers.map((l) => l.id))
    for (let i = 0; i < 5; i++) {
      const l = buildLayer(d, 'text:headline')
      expect(seen.has(l.id)).toBe(false)
      seen.add(l.id)
      d = insertLayer(d, l)
    }
  })

  it('are centred in the safe area and sized by the artboard', () => {
    const d = base()
    const safe = safeRect(d)
    const l = buildLayer(d, 'shape:rect')
    expect(l.x + l.width / 2).toBeCloseTo(safe.x + safe.width / 2, 1)
    expect(l.y + l.height / 2).toBeCloseTo(safe.y + safe.height / 2, 1)
    const big = doc([], 2160, 2160)
    expect(buildLayer(big, 'shape:rect').width / buildLayer(doc([], 1080, 1080), 'shape:rect').width).toBeCloseTo(2, 1)
  })

  it('stay inside the artboard whatever the click', () => {
    const d = base()
    const b = placeBox(d, 200, 100, { at: { x: 995, y: 5 } })
    expect(b.x + b.width).toBeLessThanOrEqual(1000)
    expect(b.y).toBeGreaterThanOrEqual(0)
    const dragged = placeBox(d, 200, 100, { rect: { x: 40, y: 60, width: 300, height: 120 } })
    expect(dragged).toEqual({ x: 40, y: 60, width: 300, height: 120 })
  })

  it('use brand tokens for colours and fonts, never hex', () => {
    const d = base()
    for (const p of ADD_PRESETS) {
      const json = JSON.stringify(buildLayer(d, p.id))
      expect(json, p.id).not.toMatch(/#[0-9a-fA-F]{3,8}/)
    }
  })

  it('a background or gradient goes just above the backdrop; everything else on top', () => {
    const d = base()
    expect(insertLayer(d, buildLayer(d, 'background')).layers.map((l) => l.id)).toEqual([
      'background',
      'background-2',
      'halo',
      'h'
    ])
    const g = insertLayer(d, buildLayer(d, 'gradient'))
    expect(g.layers[1]?.id).toBe('gradient')
    const t = insertLayer(d, buildLayer(d, 'text:body'))
    expect(t.layers.at(-1)?.id).toBe('body')
  })

  describe('a generated backdrop', () => {
    const file = {
      name: 'b.png',
      mediaType: 'image/png',
      width: 1080,
      height: 1080,
      bytes: 1,
      sha256: '',
      hasAlpha: false
    }
    const backdrop = (d: ReturnType<typeof base>) =>
      buildImageLayer(
        d,
        { id: 'ast_bd', name: 'Generated backdrop', file },
        { rect: { x: 0, y: 0, width: d.artboard.width, height: d.artboard.height } }
      )
    const picture = (id: string, extra: Partial<ImageLayer> = {}): ImageLayer => ({
      type: 'image',
      id,
      name: id,
      x: 0,
      y: 0,
      width: 1000,
      height: 1000,
      rotation: 0,
      opacity: 1,
      visible: true,
      locked: false,
      overrides: [],
      asset: 'ast_x',
      fit: 'cover',
      crop: { focusX: 0.5, focusY: 0.5, zoom: 1 },
      ...extra
    })

    it('covers the whole artboard, whatever the proportions of the picture', () => {
      const d = doc([shape('background', 0, 0, 1000, 600)], 1000, 600)
      const l = backdrop(d)
      expect([l.x, l.y, l.width, l.height]).toEqual([0, 0, 1000, 600])
      expect(l.type === 'image' && l.asset).toBe('ast_bd')
    })

    it('goes directly above the background layer, under everything else', () => {
      const d = base()
      const next = insertLayer(d, backdrop(d))
      expect(next.layers.map((l) => l.id)).toEqual(['background', 'image', 'halo', 'h'])
    })

    it('goes above a backdrop that is already there, so the newest shows', () => {
      const d = base()
      const once = insertLayer(d, backdrop(d))
      const twice = insertLayer(once, { ...backdrop(once), id: 'image-2' })
      expect(twice.layers.map((l) => l.id)).toEqual(['background', 'image', 'image-2', 'halo', 'h'])
    })

    it('does not go over a picture linked to the campaign that itself fills the artboard', () => {
      const d = doc([
        shape('background', 0, 0, 1000, 1000),
        picture('hero', { slot: 'hero', link: 'hero' }),
        text('h', 100, 500, 400, 100)
      ])
      expect(insertLayer(d, backdrop(d)).layers.map((l) => l.id)).toEqual(['background', 'image', 'hero', 'h'])
    })

    it('goes above a background that is a picture of its own, a slot with no link', () => {
      const d = doc([picture('background', { slot: 'background' }), shape('halo', 100, 100, 300, 300)])
      expect(insertLayer(d, backdrop(d)).layers.map((l) => l.id)).toEqual(['background', 'image', 'halo'])
    })

    it('leaves a picture from the library, at most 60 percent of the safe area, on top as before', () => {
      const d = base()
      const img = buildImageLayer(d, { id: 'ast_big', name: 'big.png', file: { ...file, width: 4000, height: 3000 } })
      expect(insertLayer(d, img).layers.at(-1)?.id).toBe('image')
      const tall = buildImageLayer(d, { id: 'ast_tall', name: 'tall.png', file: { ...file, width: 300, height: 1200 } })
      expect(insertLayer(d, tall).layers.at(-1)?.id).toBe('image')
    })
  })

  it('the five button presets differ, and each is recognised again', () => {
    const d = base()
    const seen = new Set<string>()
    for (const id of ['pill', 'pillOutline', 'rounded', 'square', 'ghost'] as const) {
      const l = buildLayer(d, ('cta:' + id) as never)
      if (l.type !== 'cta') throw new Error('not a button')
      seen.add(JSON.stringify([l.fill, l.stroke, l.cornerRadius, l.textColor]))
      expect(detectCtaPreset(l)).toBe(id)
    }
    expect(seen.size).toBe(5)
    expect(ctaPreset('ghost', { height: 80, fontSize: 32 }).fill).toBeUndefined()
    expect(ctaPreset('ghost', { height: 80, fontSize: 32 }).stroke?.width).toBeGreaterThanOrEqual(2)
  })

  it('a badge has one to three lines of at most 24 characters', () => {
    const d = base()
    for (const id of ['badge:circle', 'badge:burst', 'badge:ribbon', 'badge:pill'] as const) {
      const l = buildLayer(d, id)
      if (l.type !== 'badge') throw new Error('not a badge')
      expect(l.lines.length).toBeGreaterThanOrEqual(1)
      expect(l.lines.length).toBeLessThanOrEqual(3)
      for (const s of l.lines) expect(s.length).toBeLessThanOrEqual(24)
    }
  })

  it('an image keeps the proportions of the picture; a logo names its variant', () => {
    const d = base()
    const img = buildImageLayer(d, {
      id: 'ast_1',
      name: 'pack.png',
      file: { name: 'pack.png', mediaType: 'image/png', width: 800, height: 400, bytes: 1, sha256: '', hasAlpha: false }
    })
    expect(img.width / img.height).toBeCloseTo(2, 1)
    expect(img.type === 'image' && img.asset).toBe('ast_1')
    expect(img.name).toBe('pack')
    const logo = buildLogoLayer(d, 'mark')
    expect(logo.type === 'logo' && logo.variant).toBe('mark')
  })

  it('a dragged text box sets the type size from its height', () => {
    const d = base()
    const l = buildLayer(d, 'text:body', { rect: { x: 100, y: 100, width: 400, height: 200 } })
    expect(l.type === 'text' && l.fontSize).toBeGreaterThan(40)
  })
})

describe('names of new layers', () => {
  it('keeps a name that is free', () => {
    expect(freeName(base(), 'Headline')).toBe('Headline')
    expect(buildLayer(base(), 'text:headline').name).toBe('Headline')
  })

  it('adds the first free number to a name that is taken', () => {
    const d = doc([{ ...text('headline', 0, 0, 100, 50), name: 'Headline' }])
    expect(freeName(d, 'Headline')).toBe('Headline 2')
    const two = insertLayer(d, buildLayer(d, 'text:headline'))
    expect(two.layers.map((l) => l.name)).toEqual(['Headline', 'Headline 2'])
    const three = insertLayer(two, buildLayer(two, 'text:headline'))
    expect(three.layers.map((l) => l.name)).toEqual(['Headline', 'Headline 2', 'Headline 3'])
  })

  it('takes the first number that is free, not the next after the last', () => {
    const d = doc([
      { ...text('a', 0, 0, 10, 10), name: 'Headline' },
      { ...text('b', 0, 0, 10, 10), name: 'Headline 3' }
    ])
    expect(freeName(d, 'Headline')).toBe('Headline 2')
  })

  it('counts the name a row shows: a studio-made CTA is a Button', () => {
    const d = doc([{ ...text('cta', 0, 0, 10, 10), type: 'cta', name: 'CTA' } as never])
    expect(buildLayer(d, 'cta:pill').name).toBe('Button 2')
  })

  it('numbers a second Pill button and a second headline alike', () => {
    let d = base()
    for (let i = 0; i < 2; i++) d = insertLayer(d, buildLayer(d, 'cta:pill'))
    expect(d.layers.filter((l) => l.type === 'cta').map((l) => l.name)).toEqual(['Button', 'Button 2'])
  })

  it('calls the circle badge Circle in the menu', () => {
    expect(ADD_PRESETS.find((p) => p.id === 'badge:circle')?.label).toBe('Circle')
  })
})
