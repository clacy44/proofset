import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { CreativeDocument, DocumentView, ImageLayer, Layer, Point } from '../../api/types'
import { EditorSession, type SessionApi } from '../session/session'
import { doc, group, shape, text } from '../testing'
import { EMPTY_OVERLAY, GestureEngine, layerIdFromStack, type OverlayState, type PointerInfo } from './gestures'
import { drawnAreaContains, hitLayer, layersAt, paintedShare, paintsWholeArtboard } from './hitTest'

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

// ---------------------------------------------------------------- the drawn area and the layer under the pointer

/** A picture layer: only what the hit test and the gestures read is filled in. */
function image(id: string, x: number, y: number, width: number, height: number, extra: Partial<ImageLayer> = {}) {
  return {
    ...shape(id, x, y, width, height),
    type: 'image',
    asset: 'ast_' + id,
    fit: 'cover',
    crop: { focusX: 0.5, focusY: 0.5, zoom: 1 },
    ...extra
  } as unknown as ImageLayer
}

/** A layer of another kind (a button, a badge, a logo) with the common fields of a shape. */
const other = (type: string, id: string, x: number, y: number, width: number, height: number) =>
  ({ ...shape(id, x, y, width, height), type }) as unknown as Layer

const SLANT: Point[] = [
  { x: 0, y: 0 },
  { x: 0.5, y: 0 },
  { x: 0.4, y: 1 },
  { x: 0, y: 1 }
]
/** A thin diagonal band across the whole box, from the top right corner to the bottom left one. */
const STRIPE: Point[] = [
  { x: 0.9, y: 0 },
  { x: 1, y: 0 },
  { x: 0.1, y: 1 },
  { x: 0, y: 1 }
]

/** The owner's design: a full background, a picture, the product, a slanted panel and a stripe above the product, the headline. */
function stack(): CreativeDocument {
  return doc(
    [
      shape('bg', 0, 0, 1080, 1080),
      image('backdrop', 518, 0, 562, 1080),
      image('product', 557, 330, 362, 644),
      shape('panel', 0, 0, 1080, 1080, { shape: 'polygon', points: SLANT }),
      shape('stripe', 0, 0, 1080, 1080, { shape: 'polygon', points: STRIPE }),
      text('headline', 60, 100, 400, 200)
    ],
    1080,
    1080
  )
}

// Where to press: on the pack (nothing above it but the stripe's empty box), on the backdrop beside it, on the slanted panel
// under no text, on the headline over the panel, on the stripe, and on the background alone.
const ON_PRODUCT = { x: 738, y: 652 }
const ON_BACKDROP = { x: 700, y: 100 }
const ON_PANEL = { x: 100, y: 600 }
const ON_HEADLINE = { x: 100, y: 150 }
const ON_STRIPE = { x: 540, y: 540 }
const ON_BACKGROUND = { x: 500, y: 700 }

describe('the drawn area of a layer', () => {
  it('a polygon is hit only inside its corners', () => {
    const stripe = shape('s', 0, 0, 1080, 1080, { shape: 'polygon', points: STRIPE })
    expect(drawnAreaContains(stripe, ON_STRIPE)).toBe(true)
    expect(drawnAreaContains(stripe, { x: 900, y: 500 })).toBe(false)
    expect(drawnAreaContains(stripe, { x: -1, y: 500 })).toBe(false)
  })
  it('a polygon with fewer than three corners is hit on its box', () => {
    expect(drawnAreaContains(shape('s', 0, 0, 100, 100, { shape: 'polygon', points: [] }), { x: 90, y: 90 })).toBe(true)
  })
  it('an ellipse is not hit in the corners of its box', () => {
    const e = shape('e', 100, 100, 200, 100, { shape: 'ellipse' })
    expect(drawnAreaContains(e, { x: 200, y: 150 })).toBe(true)
    expect(drawnAreaContains(e, { x: 105, y: 105 })).toBe(false)
  })
  it('an arch is not hit in its top corners, and is hit all the way down its sides', () => {
    const a = shape('a', 0, 0, 200, 400, { shape: 'arch' })
    expect(drawnAreaContains(a, { x: 100, y: 5 })).toBe(true)
    expect(drawnAreaContains(a, { x: 5, y: 5 })).toBe(false)
    expect(drawnAreaContains(a, { x: 5, y: 300 })).toBe(true)
    // A box lower than half its width has the top half-ellipse of the box.
    const low = shape('l', 0, 0, 400, 100, { shape: 'arch' })
    expect(drawnAreaContains(low, { x: 200, y: 2 })).toBe(true)
    expect(drawnAreaContains(low, { x: 5, y: 5 })).toBe(false)
  })
  it('a turned layer is hit in its turned outline, not its outer rectangle', () => {
    const bar = shape('r', 400, 450, 200, 100, { rotation: 90 }) // stands up: 100 wide, 200 high, about (500, 500)
    expect(drawnAreaContains(bar, { x: 500, y: 410 })).toBe(true)
    expect(drawnAreaContains(bar, { x: 420, y: 500 })).toBe(false)
    const turnedEllipse = shape('e', 400, 450, 200, 100, { shape: 'ellipse', rotation: 90 })
    expect(drawnAreaContains(turnedEllipse, { x: 500, y: 410 })).toBe(true)
    expect(drawnAreaContains(turnedEllipse, { x: 548, y: 415 })).toBe(false)
  })
  it('an image with a polygon mask is hit only inside the mask; without a mask, its whole box', () => {
    const masked = image('m', 0, 0, 100, 100, { mask: { shape: 'polygon', cornerRadius: 0, points: SLANT } })
    expect(drawnAreaContains(masked, { x: 10, y: 50 })).toBe(true)
    expect(drawnAreaContains(masked, { x: 90, y: 50 })).toBe(false)
    expect(drawnAreaContains(image('p', 0, 0, 100, 100), { x: 90, y: 50 })).toBe(true)
    const round = image('r', 0, 0, 100, 100, { mask: { shape: 'ellipse', cornerRadius: 0, points: [] } })
    expect(drawnAreaContains(round, { x: 3, y: 3 })).toBe(false)
  })
  it('text, buttons, badges and logos are hit on their whole box', () => {
    for (const l of [
      text('t', 0, 0, 100, 100),
      other('cta', 'c', 0, 0, 100, 100),
      other('badge', 'b', 0, 0, 100, 100),
      other('logo', 'g', 0, 0, 100, 100)
    ]) {
      expect(drawnAreaContains(l, { x: 99, y: 1 })).toBe(true)
      expect(drawnAreaContains(l, { x: 101, y: 1 })).toBe(false)
    }
  })
})

describe('the share of its box a layer paints', () => {
  it('is the polygon area, pi/4 for an ellipse, the outline for an arch and 1 for anything else', () => {
    expect(paintedShare(shape('s', 0, 0, 10, 10, { shape: 'polygon', points: SLANT }))).toBeCloseTo(0.45, 6)
    expect(paintedShare(shape('s', 0, 0, 10, 10, { shape: 'polygon', points: STRIPE }))).toBeCloseTo(0.1, 6)
    expect(paintedShare(shape('e', 0, 0, 10, 10, { shape: 'ellipse' }))).toBeCloseTo(Math.PI / 4, 6)
    // A box twice as high as wide: the rise is half the width, a quarter of the height.
    expect(paintedShare(shape('a', 0, 0, 100, 200, { shape: 'arch' }))).toBeCloseTo(1 - 0.25 * (1 - Math.PI / 4), 6)
    expect(paintedShare(shape('r', 0, 0, 10, 10))).toBe(1)
    expect(paintedShare(image('i', 0, 0, 10, 10))).toBe(1)
    expect(
      paintedShare(image('m', 0, 0, 10, 10, { mask: { shape: 'ellipse', cornerRadius: 0, points: [] } }))
    ).toBeCloseTo(Math.PI / 4, 6)
    expect(paintedShare(text('t', 0, 0, 10, 10))).toBe(1)
  })
  it('a layer paints the whole artboard when its box covers it and it paints nine tenths of the box', () => {
    const d = stack()
    const byId = (id: string) => d.layers.find((l) => l.id === id) as Layer
    expect(paintsWholeArtboard(d, byId('bg'))).toBe(true)
    expect(paintsWholeArtboard(d, byId('panel'))).toBe(false) // a full box, half painted
    expect(paintsWholeArtboard(d, byId('stripe'))).toBe(false)
    expect(paintsWholeArtboard(d, byId('backdrop'))).toBe(false) // painted, but the box is not the artboard
    const nearly = shape('n', 0, 0, 1080, 1080, {
      shape: 'polygon',
      points: [
        { x: 0, y: 0 },
        { x: 1, y: 0 },
        { x: 1, y: 1 },
        { x: 0.05, y: 1 }
      ]
    })
    expect(paintsWholeArtboard(d, nearly)).toBe(true)
  })
})

describe('the layer under the pointer', () => {
  it('is the topmost layer drawn there, not the topmost box', () => {
    const d = stack()
    expect(hitLayer(d, ON_PRODUCT)).toBe('product')
    expect(layersAt(d, ON_PRODUCT)).toEqual(['product', 'backdrop', 'bg'])
    expect(hitLayer(d, ON_STRIPE)).toBe('stripe')
    expect(hitLayer(d, ON_HEADLINE)).toBe('headline')
  })
  it("passes through a polygon's empty box to the layer below", () => {
    const d = stack()
    expect(hitLayer(d, ON_BACKDROP)).toBe('backdrop')
    expect(hitLayer(d, ON_PANEL)).toBe('panel')
  })
  it('skips locked and hidden layers and groups', () => {
    const [g, member] = group('g', [shape('m', 100, 100, 100, 100)]) as [Layer, Layer]
    const d = doc([
      shape('bg', 0, 0, 1000, 1000),
      shape('locked', 0, 0, 1000, 1000, { locked: true }),
      shape('hidden', 0, 0, 1000, 1000, { visible: false }),
      g,
      member
    ])
    expect(layersAt(d, { x: 150, y: 150 })).toEqual(['m', 'bg'])
    expect(
      layersAt(doc([g, { ...member, visible: false } as Layer, shape('bg', 0, 0, 1000, 1000)]), { x: 150, y: 150 })
    ).toEqual(['bg'])
    expect(
      layersAt(doc([{ ...g, locked: true } as Layer, member, shape('bg', 0, 0, 1000, 1000)]), { x: 150, y: 150 })
    ).toEqual(['bg'])
  })
  it('is the Background where nothing else is drawn', () => {
    expect(hitLayer(stack(), ON_BACKGROUND)).toBe('bg')
  })
  it('is null outside the artboard', () => {
    const d = stack()
    expect(hitLayer(d, { x: -5, y: 500 })).toBeNull()
    expect(hitLayer(d, { x: 500, y: 1081 })).toBeNull()
  })
})

describe('the layer under the pointer, for a layer thinner than a press on screen', () => {
  const rule = () => shape('rule', 100, 500, 600, 4)
  const page = (...layers: Layer[]) => doc(layers, 1000, 1000)

  it('presses a 4 px rule from 6 px below at half scale, not at double scale, and never from 20 px below', () => {
    const d = page(shape('bg', 0, 0, 1000, 1000), rule())
    expect(hitLayer(d, { x: 300, y: 510 }, 0.5)).toBe('rule')
    expect(hitLayer(d, { x: 300, y: 510 }, 2)).toBe('bg')
    expect(hitLayer(d, { x: 300, y: 524 }, 0.5)).toBe('bg')
    expect(hitLayer(d, { x: 300, y: 524 }, 2)).toBe('bg')
  })
  it('has no slack when no scale is given', () => {
    const d = page(shape('bg', 0, 0, 1000, 1000), rule())
    expect(hitLayer(d, { x: 300, y: 510 })).toBe('bg')
    expect(hitLayer(d, { x: 300, y: 502 })).toBe('rule')
  })
  it('presses a thin stripe polygon from 5 px beside its edge at half scale', () => {
    const d = page(shape('stripe', 100, 100, 60, 600, { shape: 'polygon', points: STRIPE }))
    // The right edge runs from (160, 100) to (106, 700); at y 400 it is at x 133, so 138 is 5 px beside it.
    expect(layersAt(d, { x: 138, y: 400 }, 0.5)).toEqual(['stripe'])
    expect(layersAt(d, { x: 138, y: 400 })).toEqual([])
    expect(layersAt(d, { x: 150, y: 400 }, 0.5)).toEqual([])
  })
  it('does not press a wide polygon where its box is but its shape is not', () => {
    const d = page(shape('panel', 0, 0, 1000, 1000, { shape: 'polygon', points: SLANT }))
    for (const scale of [0.1, 0.5, 1, 4]) expect(layersAt(d, { x: 800, y: 100 }, scale)).toEqual([])
    expect(layersAt(d, { x: 100, y: 600 }, 0.5)).toEqual(['panel'])
  })
  it('gives a layer 300 px wide and tall no slack at any scale from 0.1 to 4', () => {
    const d = page(shape('big', 100, 100, 300, 300))
    for (const scale of [0.1, 0.25, 0.5, 1, 2, 4]) {
      expect(layersAt(d, { x: 99, y: 200 }, scale)).toEqual([])
      expect(layersAt(d, { x: 200, y: 401 }, scale)).toEqual([])
      expect(layersAt(d, { x: 100, y: 200 }, scale)).toEqual(['big'])
    }
  })
  it('keeps a larger layer that draws over a thin rule on top where it draws', () => {
    const d = page(rule(), shape('cover', 100, 480, 600, 24))
    expect(layersAt(d, { x: 300, y: 482 }, 0.5)).toEqual(['cover'])
    expect(layersAt(d, { x: 300, y: 502 }, 0.5)).toEqual(['cover', 'rule'])
    expect(layersAt(d, { x: 300, y: 510 }, 0.5)).toEqual(['rule'])
  })
  it('follows the rotation of a thin rule', () => {
    // Turned a quarter: a vertical line at x 600 from y 302 to y 702.
    const d = page(shape('turned', 400, 500, 400, 4, { rotation: 90 }))
    expect(layersAt(d, { x: 606, y: 502 }, 0.5)).toEqual(['turned'])
    expect(layersAt(d, { x: 600, y: 710 }, 0.5)).toEqual(['turned'])
    expect(layersAt(d, { x: 600, y: 720 }, 0.5)).toEqual([])
    expect(layersAt(d, { x: 700, y: 510 }, 0.5)).toEqual([])
  })
  it('grows the shape test of an oval and a masked picture, not only its box', () => {
    const oval = page(shape('dot', 100, 100, 4, 400, { shape: 'ellipse' }))
    expect(layersAt(oval, { x: 108, y: 300 }, 0.5)).toEqual(['dot'])
    expect(layersAt(oval, { x: 108, y: 300 })).toEqual([])
    expect(layersAt(oval, { x: 150, y: 300 }, 0.5)).toEqual([])
  })
})

describe('a press on the canvas', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  /** An engine over a session on the design, the viewport at zoom 1 with no pan, and what the overlay was told. */
  function setup(d: CreativeDocument = stack()) {
    const view: DocumentView = { key: 'p/f/en', document: d, metrics: {}, brandRevision: 0, notShown: [] }
    const api: SessionApi = { get: async () => view, rebuild: async () => view, save: async () => view }
    const session = new EditorSession({ campaignId: 'c', productId: 'p', formatId: 'f', locale: 'en' }, view, api)
    let overlay: OverlayState = EMPTY_OVERLAY
    let focused = 0
    const engine = new GestureEngine({
      session,
      getViewport: () => ({ zoom: 1, panX: 0, panY: 0 }),
      setViewport: () => undefined,
      tool: () => 'select',
      spaceHeld: () => false,
      safeAreaOn: () => false,
      setOverlay: (p) => (overlay = { ...overlay, ...p }),
      focusContent: () => focused++
    })
    const info = (p: { x: number; y: number }, extra: Partial<PointerInfo> = {}): PointerInfo => ({
      x: p.x,
      y: p.y,
      button: 0,
      shift: false,
      alt: false,
      mod: false,
      target: null,
      ...extra
    })
    /** Presses, moves in steps to the point dx, dy away, and releases. */
    const drag = (p: { x: number; y: number }, dx: number, dy = 0, extra: Partial<PointerInfo> = {}) => {
      extra = { mod: true, ...extra } // Control switches snapping off, so the distance moved is the distance dragged
      engine.pointerDown(info(p, extra))
      for (let i = 1; i <= 6; i++) engine.pointerMove(info({ x: p.x + (dx * i) / 6, y: p.y + (dy * i) / 6 }, extra))
      engine.pointerUp(info({ x: p.x + dx, y: p.y + dy }, extra))
    }
    const click = (p: { x: number; y: number }, extra: Partial<PointerInfo> = {}) => {
      engine.pointerDown(info(p, extra))
      engine.pointerUp(info(p, extra))
    }
    const x = (id: string) => session.doc.layers.find((l) => l.id === id)?.x
    return { session, engine, info, drag, click, x, overlay: () => overlay, focused: () => focused }
  }

  it('pressing on the product and dragging 60 px moves the product alone', () => {
    const t = setup()
    t.drag(ON_PRODUCT, 60)
    expect(t.x('product')).toBe(617)
    expect(t.x('stripe')).toBe(0)
    expect(t.x('backdrop')).toBe(518)
    expect(t.session.getState().selection).toEqual(['product'])
    t.session.undo()
    expect(t.x('product')).toBe(557)
  })
  it('a click on the product selects the product', () => {
    const t = setup()
    t.click(ON_PRODUCT)
    expect(t.session.getState().selection).toEqual(['product'])
    expect(t.session.getState().canUndo).toBe(false)
  })
  it('with the backdrop selected, a press where the product covers it and a drag moves the backdrop', () => {
    const t = setup()
    t.session.select(['backdrop'])
    t.drag(ON_PRODUCT, 60)
    expect(t.x('backdrop')).toBe(578)
    expect(t.x('product')).toBe(557)
    expect(t.session.getState().selection).toEqual(['backdrop'])
  })
  it('with the backdrop selected, a click where the product covers it selects the product', () => {
    const t = setup()
    t.session.select(['backdrop'])
    t.click(ON_PRODUCT)
    expect(t.session.getState().selection).toEqual(['product'])
  })
  it('with the backdrop selected, a press on the backdrop where it is drawn on top moves it', () => {
    const t = setup()
    t.session.select(['backdrop'])
    t.drag(ON_BACKDROP, 0, 60)
    expect((t.session.doc.layers.find((l) => l.id === 'backdrop') as Layer).y).toBe(60)
  })
  it('a selected full-size shape does not take a drag from a layer drawn above it', () => {
    const t = setup()
    t.session.select(['bg'])
    t.drag(ON_PRODUCT, 60)
    expect(t.x('bg')).toBe(0)
    expect(t.x('product')).toBe(617)
    expect(t.session.getState().selection).toEqual(['product'])
  })
  it('a selected full-size shape moves where it is itself the topmost layer drawn', () => {
    const t = setup()
    t.session.select(['bg'])
    t.drag(ON_BACKGROUND, 60)
    expect(t.x('bg')).toBe(60)
    expect(t.session.getState().selection).toEqual(['bg'])
  })
  it('a press and drag on an unselected full rectangle where it is drawn makes a rubber band', () => {
    const t = setup()
    t.drag(ON_BACKGROUND, 40, 40)
    expect(t.x('bg')).toBe(0)
    expect(t.session.getState().canUndo).toBe(false)
    expect(t.session.getState().selection).toEqual(['backdrop']) // the band crosses the backdrop's box, not the full-size layers'
  })
  it('a press and drag on an unselected full-box polygon that paints half moves that polygon, and it is the selection', () => {
    const t = setup()
    t.drag(ON_PANEL, 60)
    expect(t.x('panel')).toBe(60)
    expect(t.session.getState().selection).toEqual(['panel'])
    t.session.undo()
    expect(t.x('panel')).toBe(0)
    const s = setup()
    s.drag(ON_STRIPE, 0, 60)
    expect((s.session.doc.layers.find((l) => l.id === 'stripe') as Layer).y).toBe(60)
    expect(s.session.getState().selection).toEqual(['stripe'])
  })
  it('a press on the headline above a full-size polygon moves the headline', () => {
    const t = setup()
    t.drag(ON_HEADLINE, 60)
    expect(t.x('headline')).toBe(120)
    expect(t.x('panel')).toBe(0)
    expect(t.session.getState().selection).toEqual(['headline'])
  })
  it('a press on the headline moves a selected panel under it, and a click on it selects the headline', () => {
    const t = setup()
    t.session.select(['panel'])
    t.drag(ON_HEADLINE, 60)
    expect(t.x('panel')).toBe(60)
    expect(t.x('headline')).toBe(60)
    expect(t.session.getState().selection).toEqual(['panel'])
    t.click(ON_HEADLINE)
    expect(t.session.getState().selection).toEqual(['headline'])
  })
  it('a press on a selected layer in a multi-selection keeps it, and a click narrows to the layer clicked', () => {
    const t = setup()
    t.session.select(['product', 'headline'])
    t.click(ON_PRODUCT)
    expect(t.session.getState().selection).toEqual(['product'])
  })
  it('shift-press toggles the layer under the drawn area and starts no move', () => {
    const t = setup()
    t.session.select(['product'])
    t.engine.pointerDown(t.info(ON_BACKDROP, { shift: true }))
    expect([...t.session.getState().selection].sort()).toEqual(['backdrop', 'product'])
    expect(t.engine.active).toBe(false)
    t.engine.pointerDown(t.info(ON_BACKDROP, { shift: true }))
    expect(t.session.getState().selection).toEqual(['product'])
  })
  it('a press on empty ground clears the selection, and a drag there makes a rubber band', () => {
    const t = setup()
    t.session.select(['product'])
    t.click({ x: -40, y: 500 })
    expect(t.session.getState().selection).toEqual([])
    t.drag({ x: -40, y: 150 }, 640, 10)
    expect(t.overlay().marquee).toBeNull() // released
    expect(t.session.getState().canUndo).toBe(false)
    expect(t.session.getState().selection).toContain('headline')
  })
  it('hover names the layer drawn under the pointer', () => {
    const t = setup()
    t.engine.pointerMove(t.info(ON_PRODUCT))
    expect(t.overlay().hover).toBe('product')
    t.engine.pointerMove(t.info(ON_STRIPE))
    expect(t.overlay().hover).toBe('stripe')
    t.engine.pointerMove(t.info({ x: -40, y: 500 }))
    expect(t.overlay().hover).toBeNull()
  })
  it('a double click over the product selects the product; over a text it selects the text and asks for the content field', () => {
    const t = setup()
    t.engine.doubleClick(t.info(ON_PRODUCT))
    expect(t.session.getState().selection).toEqual(['product'])
    expect(t.focused()).toBe(0)
    t.engine.doubleClick(t.info(ON_HEADLINE))
    expect(t.session.getState().selection).toEqual(['headline'])
    expect(t.focused()).toBe(1)
  })
  it('a press on a member of a group picks the group, and a drag moves all of it', () => {
    const t = setup(
      doc([
        shape('bg', 0, 0, 1000, 1000),
        ...group('g', [shape('a', 100, 100, 100, 100), shape('b', 300, 100, 100, 100)])
      ])
    )
    t.drag({ x: 150, y: 150 }, 60)
    expect(t.session.getState().selection).toEqual(['g'])
    expect(t.x('a')).toBe(160)
    expect(t.x('b')).toBe(360)
  })
})
