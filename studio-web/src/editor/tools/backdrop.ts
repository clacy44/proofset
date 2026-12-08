/** The two backdrop entries of the add menu applied to a document, and how much of a layer the layers above it cover. */
import type { CreativeDocument, ShapeLayer } from '../../api/types'
import { coversArtboard, effectiveStates, patchLayers, sameValue } from '../layers/ops/basics'
import { backdrop, backdropFill, covers, insertLayer } from './newLayers'

/**
 * The creative's own background: the shape of its background slot, else the bottom layer when that is a shape that covers the
 * artboard. A background that is a picture is not one a fill can change, so it answers undefined.
 */
export function backgroundLayerOf(doc: CreativeDocument): ShapeLayer | undefined {
  const slotted = doc.layers.find((l) => l.slot === 'background' && !l.groupId)
  const bottom = slotted ?? doc.layers.find((l) => !l.groupId)
  return bottom && bottom.type === 'shape' && coversArtboard(doc, bottom) ? bottom : undefined
}

/**
 * "Background colour" and "Gradient" of the add menu. The creative already has a background layer, so a second full-size shape
 * would sit under the picture and the colour panel and show nothing: the fill of the background layer is changed instead (and the
 * layer shown, if it was hidden). Only a creative with no background layer gets a new one. `id` is the layer that was changed or
 * made, `added` says which.
 */
export function applyBackdrop(
  doc: CreativeDocument,
  preset: 'background' | 'gradient'
): { doc: CreativeDocument; id: string; added: boolean } {
  const bg = backgroundLayerOf(doc)
  if (!bg) {
    const layer = backdrop(doc, preset)
    return { doc: insertLayer(doc, layer), id: layer.id, added: true }
  }
  const fill = backdropFill(preset)
  if (sameValue(bg.fill, fill) && bg.visible) return { doc, id: bg.id, added: false }
  return { doc: patchLayers(doc, [bg.id], () => ({ fill, visible: true })), id: bg.id, added: false }
}

/**
 * The share of a layer's box that layers above it cover (0 to 1): sampled on a grid of points, counting only layers that are
 * shown, at least half opaque, and pictures or filled shapes (type is mostly air, a group is only a frame).
 */
export function coveredShare(doc: CreativeDocument, id: string): number {
  const at = doc.layers.findIndex((l) => l.id === id)
  const me = doc.layers[at]
  if (!me) return 0
  const eff = effectiveStates(doc)
  const above = doc.layers
    .slice(at + 1)
    .filter(
      (l) =>
        (l.type === 'image' || (l.type === 'shape' && l.fill !== undefined)) &&
        l.opacity >= 0.5 &&
        (eff.get(l.id)?.visible ?? l.visible)
    )
  if (above.length === 0) return 0
  const N = 24
  let covered = 0
  for (let i = 0; i < N; i++) {
    for (let j = 0; j < N; j++) {
      const x = me.x + ((i + 0.5) / N) * me.width
      const y = me.y + ((j + 0.5) / N) * me.height
      if (above.some((l) => covers(l, x, y))) covered++
    }
  }
  return covered / (N * N)
}

/** The words of the toast for a backdrop that most of the layers above it hide. */
export const BACKDROP_BEHIND_WORDS =
  'Backdrop added behind the photograph. To put a backdrop behind the product, select the photograph and choose Separate product and backdrop.'

/** True when most of the layer is under layers above it, so that the new backdrop hardly shows. */
export function isMostlyCovered(doc: CreativeDocument, id: string): boolean {
  return coveredShare(doc, id) > 0.5
}
