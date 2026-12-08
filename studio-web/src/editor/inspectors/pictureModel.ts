/*
 * What the picture section of the inspector does to turn a picture into parts: where a cut-out stands in the layer that held the
 * picture it was cut from, and where the editor opens after a photograph was separated. Pure: no fetching, no rendering.
 */
import { isApiError } from '../../api/http'
import type { Asset, ImageLayer, Layer } from '../../api/types'
import { errorText } from '../../shared/errors'
import { DEFAULT_CROP, cropGeometry } from '../canvas/crop/crop'

/** The hint under the Hero photograph when the product and its backdrop are one picture. */
export const ONE_PHOTOGRAPH = 'The product and its backdrop are one photograph.'

/** The title of the notice when the studio could not separate the photograph. */
export const CANNOT_SEPARATE = 'This photograph cannot be separated here'

/** The sentence after a background was removed. */
export const BACKGROUND_REMOVED = 'Background removed. The original picture is still in the library.'

/**
 * What a failed separation of a product means: the studio could not cut the product out of the photograph (`refused`, with its own reason),
 * the picture is already separate (`already`: nothing to do, the screen only has to read the campaign again), or anything else stopped it
 * (`failed`). The editor's button and the Product pictures screen both ask this, so they word the refusal alike.
 */
export type SeparateOutcome =
  { kind: 'refused'; message: string } | { kind: 'already'; message: string } | { kind: 'failed'; message: string }

export function separateRefusal(e: unknown): SeparateOutcome {
  if (isApiError(e) && e.code === 'cannot_cut_out') return { kind: 'refused', message: e.message }
  if (isApiError(e) && e.code === 'already_separate') return { kind: 'already', message: e.message }
  return { kind: 'failed', message: errorText(e) }
}

const round2 = (n: number): number => Math.round(n * 100) / 100

/**
 * What changes in a layer when its picture is replaced by the cut-out made from it ("Remove background"): the cut-out, shown whole, in a box
 * that puts the product where it stood in the layer. The cut-out file is the product trimmed, and its facts say where it stood in the picture it
 * was cut from, so its box is that place carried through the way the layer drew the picture: filled and cropped (the server's cropGeometry),
 * or whole. A layer that is turned keeps its box, because the same carrying would have to be turned with it. The window's mask and outline
 * belong to the old picture's frame, so they are taken off: they would cut the product or frame an empty rectangle.
 */
export function removeBackgroundPatch(
  layer: Pick<ImageLayer, 'x' | 'y' | 'width' | 'height' | 'rotation' | 'fit' | 'crop' | 'mask' | 'stroke'>,
  cut: Pick<Asset, 'id' | 'file' | 'cutout'>
): Partial<ImageLayer> {
  const patch: Partial<ImageLayer> = { asset: cut.id, fit: 'contain', crop: { ...DEFAULT_CROP } }
  if (layer.mask) patch.mask = undefined
  if (layer.stroke) patch.stroke = undefined
  const facts = cut.cutout
  if (!facts || layer.rotation !== 0 || facts.canvasWidth <= 0 || facts.canvasHeight <= 0) return patch
  const canvas = { width: facts.canvasWidth, height: facts.canvasHeight }
  const box = { width: layer.width, height: layer.height }
  let scale: number
  let left: number
  let top: number
  if (layer.fit === 'cover') {
    const g = cropGeometry(box, canvas, layer.crop)
    scale = g.scale
    left = g.x
    top = g.y
  } else {
    scale = Math.min(box.width / canvas.width, box.height / canvas.height)
    left = (box.width - canvas.width * scale) / 2
    top = (box.height - canvas.height * scale) / 2
  }
  return {
    ...patch,
    x: round2(layer.x + left + facts.x * scale),
    y: round2(layer.y + top + facts.y * scale),
    width: round2(cut.file.width * scale),
    height: round2(cut.file.height * scale)
  }
}

/** What the rail's generated backdrop does in a creative: replaces the Backdrop layer's picture, offers to separate the one photograph, or is added as a layer of its own. */
export type BackdropRoute =
  { kind: 'replace'; layer: ImageLayer } | { kind: 'separate'; hero: ImageLayer } | { kind: 'add' }

/**
 * Where a backdrop made from the tool rail goes. A creative shown as two layers has a Backdrop layer, and the picture replaces its picture. A
 * creative with the product inside one photograph has a Hero that covers what a new layer under it would show, so nothing is added: the person is
 * told, and offered the way to separate. A creative with neither has no photograph to hide a new layer, which is added as it always was.
 */
export function backdropRoute(layers: readonly Layer[]): BackdropRoute {
  const images = layers.filter((l): l is ImageLayer => l.type === 'image')
  const backdrop = images.find((l) => l.link === 'backdrop')
  if (backdrop) return { kind: 'replace', layer: backdrop }
  const hero = images.find((l) => l.link === 'hero')
  return hero ? { kind: 'separate', hero } : { kind: 'add' }
}

/**
 * The address of the same editor with one layer to land on: the editor selects the layer named by "layer" when it opens (the way the review
 * screen lands on a layer). Anything else in the address stays.
 */
export function landingOn(href: string, layerId: string): string {
  const url = new URL(href)
  url.searchParams.set('layer', layerId)
  return url.toString()
}
