/** The pure part of seeing a picture in the real layout: what is asked of the studio, the keys of the answers, and the words. */
import type { CreativeRef } from '../../api/http'
import type { CreativeDocument, Format, Matrix, PicturePreviewQuery, ProductMedia, RenderScale } from '../../api/types'
import { previewFormats } from '../../design/layoutModel'
import { DEFAULT_CROP } from '../../editor/canvas/crop/crop'
import { patchLayers } from '../../editor/layers/ops/basics'

export type PreviewRole = PicturePreviewQuery['role']

/** The size of a creative as the preview words and the frames need it. */
export type PreviewFormat = Pick<Format, 'id' | 'name' | 'width' | 'height'>

/** "Use in this creative": the editor's own document with the candidate put on one layer, drawn as sent. */
export interface HereTarget {
  kind: 'here'
  campaignId: string
  locale: string
  document: CreativeDocument
  layerId: string
}

/** "Use for every format": the studio changes the campaign's media in memory and builds the creative. */
export interface EveryTarget {
  kind: 'every'
  campaignId: string
  productId: string
  locale: string
  role: PreviewRole
  /** The campaign revision: a picture used elsewhere changes it, and the old previews no longer apply. */
  revision: number
}

export type PreviewTarget = HereTarget | EveryTarget

export type PreviewView = 'alone' | 'layout'

// ---------------------------------------------------------------- the words (exact)

export const NOTHING_SAVED = 'Nothing is saved until you use one.'
export const NO_CREATIVES = 'No creatives yet. Shown in the layout the campaign uses, built from the brief now.'
export const NO_LAYOUT = 'The layout can be shown once the brief is complete.'
export const PLAIN_BACKDROP = 'No backdrop yet: shown on the plain backdrop the studio makes when you use it.'
export const PLACING = 'Placing it in the layout'
export const NOT_PLACED = 'Not placed: '
export const KEEPS_OWN = 'This creative keeps its own picture.'
export const OTHER_SIZES = 'Other sizes, if used for every format'

/** "Half page 300 × 600". */
export const sizeWords = (f: Pick<Format, 'name' | 'width' | 'height'>): string =>
  f.name + ' ' + f.width + ' \u00d7 ' + f.height

export interface CaptionFacts {
  target: PreviewTarget
  where: 'editor' | 'campaign'
  /** The product has at least one creative. Always true in the editor. */
  creatives: boolean
  format: Pick<Format, 'name' | 'width' | 'height'>
}

/** The line under the pictures' header while they are shown in the layout. */
export function layoutCaption(f: CaptionFacts): string {
  if (f.target.kind === 'here') return 'In this creative, ' + sizeWords(f.format) + '. ' + NOTHING_SAVED
  if (f.where === 'editor') return 'As every format would show it. ' + sizeWords(f.format) + '. ' + NOTHING_SAVED
  return f.creatives ? 'In ' + sizeWords(f.format) + '. ' + NOTHING_SAVED : NO_CREATIVES
}

// ---------------------------------------------------------------- what is asked, and the key of the answer

/** The document with the candidate on the layer, as the Use path would patch it. No asset: the document as it is. */
export function patchedDocument(doc: CreativeDocument, layerId: string, assetId: string | undefined): CreativeDocument {
  if (assetId === undefined) return doc
  return patchLayers(doc, [layerId], () => ({ asset: assetId, crop: { ...DEFAULT_CROP } }))
}

/** FNV-1a, 32 bits, as eight hex digits. */
export function fnv1a(text: string): string {
  let h = 0x811c9dc5
  for (let i = 0; i < text.length; i++) {
    h ^= text.charCodeAt(i)
    h = Math.imul(h, 0x01000193)
  }
  return (h >>> 0).toString(16).padStart(8, '0')
}

/**
 * What identifies one drawn preview. For every format that is the campaign revision with the product, role, size and
 * picture; for this creative it is a hash of the document as sent, so an edit changes it.
 */
export function previewKey(
  target: PreviewTarget,
  assetId: string | undefined,
  format: Pick<Format, 'id'>,
  scale: RenderScale
): string {
  if (target.kind === 'every') {
    return JSON.stringify([
      'every',
      target.campaignId,
      target.revision,
      target.productId,
      target.locale,
      target.role,
      format.id,
      assetId ?? null,
      scale
    ])
  }
  const hash = fnv1a(JSON.stringify(patchedDocument(target.document, target.layerId, assetId)))
  return JSON.stringify(['here', target.campaignId, target.locale, scale, hash])
}

/**
 * The picture a tile draws. A candidate is its own. The Current tile of this creative is the document as it is; the Current
 * tile of every format is the picture the product has now, which the studio draws like any candidate.
 */
export function previewAssetId(target: PreviewTarget, assetId: string, isCurrent: boolean): string | undefined {
  return isCurrent && target.kind === 'here' ? undefined : assetId
}

/** The frame of a preview: the shape of the creative, but never thinner than 3 to 5. */
export const frameRatio = (f: Pick<Format, 'width' | 'height'>): number => Math.max(f.width / f.height, 0.6)

/** The other sizes the focus view shows: up to three of the usual ones, not the one already shown. */
export function stripFormats<F extends Pick<Format, 'id' | 'width' | 'height'>>(
  formats: readonly F[],
  currentId: string
): F[] {
  return previewFormats(formats)
    .filter((f) => f.id !== currentId)
    .slice(0, 3)
}

/** Runs what a button does after the view has closed, so using a picture never leaves the view open behind a sheet. */
export const closeThen =
  (close: () => void, act: () => void): (() => void) =>
  () => {
    close()
    act()
  }

// ---------------------------------------------------------------- the choice of view

export const VIEW_KEY = 'proofset.pictureView'

export function readView(store: Pick<Storage, 'getItem'> | undefined): PreviewView | undefined {
  try {
    const v = store?.getItem(VIEW_KEY)
    return v === 'alone' || v === 'layout' ? v : undefined
  } catch {
    return undefined
  }
}

export function writeView(store: Pick<Storage, 'setItem'> | undefined, view: PreviewView): void {
  try {
    store?.setItem(VIEW_KEY, view)
  } catch {
    // A full or blocked store only means the choice is not remembered.
  }
}

/** The layout when one can be drawn and nothing else was chosen; the picture alone when it cannot be drawn. */
export const effectiveView = (chosen: PreviewView | undefined, noLayout: string | undefined): PreviewView =>
  noLayout !== undefined ? 'alone' : (chosen ?? 'layout')

// ---------------------------------------------------------------- what a sheet tells the preview

/** Everything the switch, the tiles and the focus view need to know about the place they are in. */
export interface PreviewSetup {
  /** What the tiles draw. */
  target: PreviewTarget
  /** The size the tiles draw; undefined when no layout can be drawn. */
  format: Format | undefined
  /** The picture the creative shows now in the role of this sheet. */
  current: string | undefined
  /** Why the layout cannot be shown; absent when it can. */
  noLayout: string | undefined
  where: 'editor' | 'campaign'
  creatives: boolean
  /** The product has no backdrop: a product picture is shown on the plain one the studio makes when it is used. */
  plainBackdrop: boolean
  /** The focus view's other sizes, drawn as every format would show them; absent when every format is not offered. */
  strip: { target: EveryTarget; formats: Format[] } | undefined
}

export interface EditorSetupInput {
  ref: CreativeRef
  revision: number
  document: CreativeDocument
  /** The layer the picture goes on in "Use in this creative". */
  layerId: string
  role: PreviewRole
  /** The size being edited. */
  format: Format | undefined
  matrix: Matrix | undefined
  /** The picture the layer shows now, when it is of this sheet's kind. */
  current: string | undefined
  /** "Use in this creative" is offered: the tiles draw the document, and every format is only the other sizes. */
  hereOffered: boolean
  everyOffered: boolean
  media: ProductMedia | undefined
}

/** The editor's sheets: the creative being edited is the size; the other sizes come from the matrix. */
export function editorSetup(i: EditorSetupInput): PreviewSetup {
  const every: EveryTarget = {
    kind: 'every',
    campaignId: i.ref.campaignId,
    productId: i.ref.productId,
    locale: i.ref.locale,
    role: i.role,
    revision: i.revision
  }
  const others = i.format ? stripFormats(i.matrix?.formats ?? [], i.format.id) : []
  return {
    target: i.hereOffered
      ? { kind: 'here', campaignId: i.ref.campaignId, locale: i.ref.locale, document: i.document, layerId: i.layerId }
      : every,
    format: i.format,
    current: i.current,
    noLayout: i.format ? undefined : NO_LAYOUT,
    where: 'editor',
    creatives: true,
    plainBackdrop: i.role === 'product' && !i.media?.backdropAssetId,
    strip: i.everyOffered && others.length > 0 ? { target: every, formats: others } : undefined
  }
}

export interface CampaignSetupInput {
  campaignId: string
  revision: number
  productId: string
  role: PreviewRole
  matrix: Matrix | undefined
  current: string | undefined
  media: ProductMedia | undefined
}

/** The campaign page's sheet: the first of the usual preview sizes in the tile, up to two more in the focus view. */
export function campaignSetup(i: CampaignSetupInput): PreviewSetup {
  const formats = i.matrix ? previewFormats(i.matrix.formats) : []
  const locale = i.matrix?.locales[0]
  const target: EveryTarget = {
    kind: 'every',
    campaignId: i.campaignId,
    productId: i.productId,
    locale: locale ?? '',
    role: i.role,
    revision: i.revision
  }
  const usable = formats.length > 0 && locale !== undefined
  return {
    target,
    format: usable ? formats[0] : undefined,
    current: i.current,
    noLayout: usable ? undefined : NO_LAYOUT,
    where: 'campaign',
    creatives: !!i.matrix?.cells.some((c) => c.productId === i.productId && c.exists),
    plainBackdrop: i.role === 'product' && !i.media?.backdropAssetId,
    strip: usable && formats.length > 1 ? { target, formats: formats.slice(1, 3) } : undefined
  }
}
