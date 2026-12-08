import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeLayerMetrics, renderLayer } from './rendering'
import { ApiError } from './http'
import type { Artboard, LayerMetrics, ShapeLayer } from './types'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('layer sprites (D.4)', () => {
  const metrics: LayerMetrics = {
    id: 'headline',
    bounds: { x: 10, y: 20, width: 300, height: 90 },
    sprite: { x: 9, y: 19, width: 303, height: 93 },
    text: {
      fontSize: 64,
      lines: 2,
      contentHeight: 150,
      baselines: [60, 130],
      lineWidths: [280, 190],
      overflow: false,
      missingGlyphs: false,
      fontFallback: false
    }
  }
  const encode = (m: LayerMetrics) => {
    const bytes = new TextEncoder().encode(JSON.stringify(m))
    let s = ''
    for (const b of bytes) s += String.fromCharCode(b)
    return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  }
  const artboard: Artboard = { width: 1080, height: 1080, safeArea: { top: 65, right: 65, bottom: 65, left: 65 } }
  const layer: ShapeLayer = {
    type: 'shape',
    id: 'sun',
    name: 'Sun',
    x: 0,
    y: 0,
    width: 10,
    height: 10,
    rotation: 0,
    opacity: 1,
    visible: true,
    locked: false,
    overrides: [],
    shape: 'arch',
    cornerRadius: 0,
    points: []
  }

  it('decodes the metrics header, including non-ASCII ids', () => {
    expect(decodeLayerMetrics(encode(metrics))).toEqual(metrics)
    const unicode = { ...metrics, id: 'título-ñ' }
    expect(decodeLayerMetrics(encode(unicode)).id).toBe('título-ñ')
  })

  it('returns the image, the metrics and the render time', async () => {
    stubFetch(
      () =>
        new Response(new Uint8Array([137, 80, 78, 71]), {
          status: 200,
          headers: { 'Content-Type': 'image/png', 'X-Layer-Metrics': encode(metrics), 'X-Render-Ms': '41' }
        })
    )
    const sprite = await renderLayer('c', { locale: 'en', artboard, layer, scale: 1 })
    expect(sprite?.metrics).toEqual(metrics)
    expect(sprite?.renderMs).toBe(41)
    expect(sprite?.image.size).toBe(4)
  })

  it('answers null for a group (204)', async () => {
    stubFetch(() => new Response(null, { status: 204 }))
    await expect(renderLayer('c', { locale: 'en', artboard, layer, scale: 1 })).resolves.toBeNull()
  })

  it('maps a 413 to too_large', async () => {
    stubFetch(() => json(413, { error: { code: 'too_large', message: 'Over 16 megapixels.' } }))
    const e = (await renderLayer('c', { locale: 'en', artboard, layer, scale: 2 }).catch(
      (err: unknown) => err
    )) as ApiError
    expect(e.code).toBe('too_large')
  })
})
