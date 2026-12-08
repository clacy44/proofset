/** Aligning and distributing layers. */
import type { CreativeDocument, Layer } from '../../../api/types'
import { unionRects, type Rect } from '../../canvas/geometry'
import { layerById, topLevelSelection, layerBounds, recomputeGroupBoxes, moveLayers } from './basics'

export type AlignMode = 'left' | 'hcenter' | 'right' | 'top' | 'vmiddle' | 'bottom'

/** Aligns the selection to its own outer rectangle, or to the artboard when only one thing is selected. */
export function alignLayers(doc: CreativeDocument, ids: readonly string[], mode: AlignMode): CreativeDocument {
  const top = topLevelSelection(doc, ids)
  if (top.length === 0) return doc
  const rects = new Map(top.map((id) => [id, layerBounds(layerById(doc, id) as Layer)]))
  const frame: Rect =
    top.length === 1
      ? { x: 0, y: 0, width: doc.artboard.width, height: doc.artboard.height }
      : (unionRects([...rects.values()]) as Rect)
  let next = doc
  for (const id of top) {
    const r = rects.get(id) as Rect
    let dx = 0
    let dy = 0
    if (mode === 'left') dx = frame.x - r.x
    if (mode === 'hcenter') dx = frame.x + frame.width / 2 - (r.x + r.width / 2)
    if (mode === 'right') dx = frame.x + frame.width - (r.x + r.width)
    if (mode === 'top') dy = frame.y - r.y
    if (mode === 'vmiddle') dy = frame.y + frame.height / 2 - (r.y + r.height / 2)
    if (mode === 'bottom') dy = frame.y + frame.height - (r.y + r.height)
    next = moveLayers(next, [id], dx, dy)
  }
  return recomputeGroupBoxes(next)
}

/** Spreads three or more layers so the gaps between them are equal, keeping the outer two where they are. */
export function distributeLayers(doc: CreativeDocument, ids: readonly string[], axis: 'x' | 'y'): CreativeDocument {
  const top = topLevelSelection(doc, ids)
  if (top.length < 3) return doc
  const items = top
    .map((id) => ({ id, r: layerBounds(layerById(doc, id) as Layer) }))
    .sort((a, b) => (axis === 'x' ? a.r.x - b.r.x : a.r.y - b.r.y))
  const size = (r: Rect) => (axis === 'x' ? r.width : r.height)
  const start = (r: Rect) => (axis === 'x' ? r.x : r.y)
  const first = items[0] as (typeof items)[number]
  const last = items[items.length - 1] as (typeof items)[number]
  const span = start(last.r) + size(last.r) - start(first.r)
  const gap = (span - items.reduce((s, it) => s + size(it.r), 0)) / (items.length - 1)
  let cursor = start(first.r)
  let next = doc
  for (const it of items) {
    const d = cursor - start(it.r)
    next = moveLayers(next, [it.id], axis === 'x' ? d : 0, axis === 'y' ? d : 0)
    cursor += size(it.r) + gap
  }
  return recomputeGroupBoxes(next)
}
