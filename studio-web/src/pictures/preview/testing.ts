import type { Asset, CreativeDocument, Format, ImageLayer, Matrix } from '../../api/types'
import type { PreviewSetup } from './previewModel'

/** Fixtures of the preview tests. */
export const fmt = (id: string, width: number, height: number, name = id): Format => ({
  id,
  name,
  group: 'social',
  width,
  height,
  inDefaultSet: true
})

export const SQUARE = fmt('social-square', 1080, 1080, 'Social square')
export const HALF_PAGE = fmt('half-page', 300, 600, 'Half page')
export const LANDSCAPE = fmt('social-landscape', 1200, 628, 'Social landscape')
export const STORY = fmt('story', 1080, 1920, 'Story')

export const imageLayer = (id: string, asset: string): ImageLayer => ({
  type: 'image',
  id,
  name: id,
  x: 0,
  y: 0,
  width: 100,
  height: 100,
  rotation: 0,
  opacity: 1,
  visible: true,
  locked: false,
  overrides: [],
  asset,
  fit: 'cover',
  crop: { focusX: 0.2, focusY: 0.8, zoom: 3 }
})

export const documentOf = (...layers: ImageLayer[]): CreativeDocument => ({
  schema: 1,
  revision: 4,
  artboard: { width: 1080, height: 1080, safeArea: { top: 65, right: 65, bottom: 65, left: 65 } },
  layers,
  removedSlots: []
})

export const matrixOf = (formats: Format[], exists = true): Matrix => ({
  products: [],
  formats,
  locales: ['en'],
  cells: formats.map((f) => ({
    key: 'hot-cake-mix/' + f.id + '/en',
    productId: 'hot-cake-mix',
    formatId: f.id,
    locale: 'en',
    exists,
    approved: false,
    approvalStale: false
  }))
})

export const candidate = (id: string): Asset =>
  ({
    id,
    name: 'Candidate ' + id,
    file: { width: 1024, height: 1024, hasAlpha: false },
    provenance: { origin: 'generated' }
  }) as unknown as Asset

/** A sheet that shows its pictures every format, in one size, with two more sizes in the focus view. */
export const everySetup = (over: Partial<PreviewSetup> = {}): PreviewSetup => {
  const target = {
    kind: 'every',
    campaignId: 'c1',
    productId: 'hot-cake-mix',
    locale: 'en',
    role: 'backdrop',
    revision: 7
  } as const
  return {
    target,
    format: SQUARE,
    current: 'asset-now',
    noLayout: undefined,
    where: 'campaign',
    creatives: true,
    plainBackdrop: false,
    strip: { target, formats: [HALF_PAGE, LANDSCAPE] },
    ...over
  }
}
