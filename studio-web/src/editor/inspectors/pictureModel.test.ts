import { describe, expect, it } from 'vitest'
import type { ImageLayer, Layer } from '../../api/types'
import { ApiError } from '../../api/http'
import { backdropRoute, landingOn, removeBackgroundPatch, separateRefusal } from './pictureModel'

type Frame = Parameters<typeof removeBackgroundPatch>[0]
type Cut = Parameters<typeof removeBackgroundPatch>[1]

const frame = (over: Partial<Frame> = {}): Frame => ({
  x: 100,
  y: 50,
  width: 400,
  height: 400,
  rotation: 0,
  fit: 'cover',
  crop: { focusX: 0.5, focusY: 0.5, zoom: 1 },
  ...over
})
const cut = (over: Partial<Cut> = {}): Cut => ({
  id: 'ast_cut',
  file: { name: 'c.png', mediaType: 'image/png', width: 200, height: 300, bytes: 1, sha256: 'x', hasAlpha: true },
  cutout: { canvasWidth: 1000, canvasHeight: 500, x: 300, y: 100, ground: '#F5E6D8', pieces: 1 },
  ...over
})

describe('where a cut-out stands in the layer it was cut from', () => {
  it('puts the product where it stood in a filled and cropped picture', () => {
    // 1000 x 500 filling 400 x 400: 0.8 per pixel, 800 x 400, the sides cut by 200 each.
    const p = removeBackgroundPatch(frame(), cut())
    expect(p).toMatchObject({ asset: 'ast_cut', fit: 'contain', crop: { focusX: 0.5, focusY: 0.5, zoom: 1 } })
    expect([p.x, p.y, p.width, p.height]).toEqual([140, 130, 160, 240])
  })

  it('follows the crop of the old picture: zoomed in, and moved to a side', () => {
    // Zoom 2 doubles the scale (1.6 per pixel) and the focus 0.25 puts the picture's quarter point at the box center.
    const p = removeBackgroundPatch(frame({ crop: { focusX: 0.25, focusY: 0.5, zoom: 2 } }), cut())
    // picture 1600 x 800; left = clamp(200 - 0.25 * 1600, 400 - 1600, 0) = -200; top = clamp(200 - 400, 400 - 800, 0) = -200
    expect([p.x, p.y, p.width, p.height]).toEqual([100 - 200 + 480, 50 - 200 + 160, 320, 480])
  })

  it('puts the product where it stood in a picture shown whole, centered in its box', () => {
    // 1000 x 500 whole in 400 x 400: 0.4 per pixel, 400 x 200, 100 down.
    const p = removeBackgroundPatch(frame({ fit: 'contain' }), cut())
    expect([p.x, p.y, p.width, p.height]).toEqual([220, 190, 80, 120])
  })

  it('keeps the box of a layer that is turned', () => {
    const p = removeBackgroundPatch(frame({ rotation: 15 }), cut())
    expect(p).toEqual({ asset: 'ast_cut', fit: 'contain', crop: { focusX: 0.5, focusY: 0.5, zoom: 1 } })
  })

  it('keeps the box of a cut-out that carries no facts', () => {
    expect(removeBackgroundPatch(frame(), cut({ cutout: undefined }))).not.toHaveProperty('width')
  })

  it('takes off a mask and an outline that framed the old picture, and leaves them alone when there are none', () => {
    const framed = removeBackgroundPatch(
      frame({
        mask: { shape: 'ellipse', cornerRadius: 0 } as ImageLayer['mask'],
        stroke: { color: '#fff', width: 2 } as ImageLayer['stroke']
      }),
      cut()
    )
    expect(framed).toHaveProperty('mask', undefined)
    expect(framed).toHaveProperty('stroke', undefined)
    expect(removeBackgroundPatch(frame(), cut())).not.toHaveProperty('mask')
    expect(removeBackgroundPatch(frame(), cut())).not.toHaveProperty('stroke')
  })

  it('rounds the box to hundredths', () => {
    const p = removeBackgroundPatch(
      frame({ width: 333, height: 333 }),
      cut({ cutout: { canvasWidth: 997, canvasHeight: 991, x: 13, y: 17, pieces: 1 } })
    )
    for (const n of [p.x, p.y, p.width, p.height]) expect(Math.round((n as number) * 100) / 100).toBe(n)
  })
})

describe('where a backdrop made from the rail goes', () => {
  const image = (id: string, link?: ImageLayer['link']): Layer =>
    ({ id, type: 'image', link, name: id }) as unknown as Layer
  const shape = (id: string): Layer => ({ id, type: 'shape', name: id }) as unknown as Layer

  it('replaces the picture of the Backdrop in a creative shown as a product and a backdrop', () => {
    const route = backdropRoute([shape('background'), image('backdrop', 'backdrop'), image('product', 'product')])
    expect(route).toMatchObject({ kind: 'replace', layer: { id: 'backdrop' } })
  })

  it('adds nothing under a Hero that is one photograph: the person is offered the separation', () => {
    expect(backdropRoute([shape('background'), image('hero', 'hero')])).toMatchObject({
      kind: 'separate',
      hero: { id: 'hero' }
    })
  })

  it('adds a layer of its own to a creative that has neither', () => {
    expect(backdropRoute([shape('background'), image('sticker')])).toEqual({ kind: 'add' })
    expect(backdropRoute([])).toEqual({ kind: 'add' })
  })

  it('reads the Backdrop first when a creative somehow holds both', () => {
    expect(backdropRoute([image('hero', 'hero'), image('backdrop', 'backdrop')]).kind).toBe('replace')
  })
})

describe('opening the editor on a layer', () => {
  it('names the layer to land on and keeps everything else in the address', () => {
    expect(landingOn('http://localhost:7070/campaigns/golden/edit/syrup/social-square/en', 'product')).toBe(
      'http://localhost:7070/campaigns/golden/edit/syrup/social-square/en?layer=product'
    )
    expect(landingOn('http://localhost:7070/c/e?x=1#top', 'product')).toBe(
      'http://localhost:7070/c/e?x=1&layer=product#top'
    )
  })
  it('replaces a layer the address already named', () => {
    expect(landingOn('http://localhost:7070/c/e?layer=hero', 'product')).toBe('http://localhost:7070/c/e?layer=product')
  })
})

describe('separateRefusal', () => {
  const refusal = (code: 'cannot_cut_out' | 'already_separate' | 'not_found') =>
    new ApiError({ status: code === 'not_found' ? 404 : 409, code, message: 'The studio says ' + code })
  it("reads a photograph the studio could not cut the product out of as a refusal, with the studio's own words", () => {
    expect(separateRefusal(refusal('cannot_cut_out'))).toEqual({
      kind: 'refused',
      message: 'The studio says cannot_cut_out'
    })
  })
  it('reads a picture that is already separate as nothing left to do', () => {
    expect(separateRefusal(refusal('already_separate'))).toEqual({
      kind: 'already',
      message: 'The studio says already_separate'
    })
  })
  it("reads any other studio answer, or an error that is not the studio's, as a failure with its words", () => {
    expect(separateRefusal(refusal('not_found'))).toEqual({ kind: 'failed', message: 'The studio says not_found' })
    expect(separateRefusal(new Error('boom'))).toEqual({ kind: 'failed', message: 'boom' })
    expect(separateRefusal('odd')).toEqual({ kind: 'failed', message: 'Something went wrong.' })
  })
})
