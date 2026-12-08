/** Finding, moving and patching layers: the operations the others are built on. A function returns the document it was given when it changes nothing. */
import type { CreativeDocument, GroupLayer, Layer } from '../../../api/types'
import { boundsOf, unionRects, type Rect } from '../../canvas/geometry'

export function isGroup(l: Layer): l is GroupLayer {
  return l.type === 'group'
}

export function layerById(doc: CreativeDocument, id: string): Layer | undefined {
  return doc.layers.find((l) => l.id === id)
}

export function membersOf(doc: CreativeDocument, groupId: string): Layer[] {
  return doc.layers.filter((l) => l.groupId === groupId)
}

/** What a layer is shown as once its group is taken into account: hidden or locked by the group, faded by it. */
export interface EffectiveState {
  visible: boolean
  locked: boolean
  opacity: number
}

export function effectiveStates(doc: CreativeDocument): Map<string, EffectiveState> {
  const groups = new Map<string, Layer>()
  for (const l of doc.layers) if (isGroup(l)) groups.set(l.id, l)
  const out = new Map<string, EffectiveState>()
  for (const l of doc.layers) {
    const g = l.groupId ? groups.get(l.groupId) : undefined
    out.set(l.id, {
      visible: l.visible && (g ? g.visible : true),
      locked: l.locked || (g ? g.locked : false),
      opacity: l.opacity * (g ? g.opacity : 1)
    })
  }
  return out
}

/** The id a click on a layer selects: its group when it has one. */
export function pickTarget(doc: CreativeDocument, id: string): string {
  return layerById(doc, id)?.groupId ?? id
}

/** The ids to act on for a selection: a group stands for itself and its members. */
export function withMembers(doc: CreativeDocument, ids: readonly string[]): Set<string> {
  const out = new Set<string>()
  for (const id of ids) {
    const l = layerById(doc, id)
    if (!l) continue
    out.add(id)
    if (isGroup(l)) for (const m of membersOf(doc, id)) out.add(m.id)
  }
  return out
}

/** The selected ids that still exist, in document order, without members whose group is selected too. */
export function topLevelSelection(doc: CreativeDocument, ids: readonly string[]): string[] {
  const set = new Set(ids)
  return doc.layers.filter((l) => set.has(l.id) && !(l.groupId && set.has(l.groupId))).map((l) => l.id)
}

export function boxOf(l: Layer): Rect & { rotation: number } {
  return { x: l.x, y: l.y, width: l.width, height: l.height, rotation: l.rotation }
}

/** The box of a layer in the world: the rotated box's outer rectangle. */
export function layerBounds(l: Layer): Rect {
  return boundsOf(boxOf(l))
}

/** True when the layer's box covers nearly the whole artboard (90 percent of its area or more): a background. */
export function coversArtboard(doc: CreativeDocument, l: Layer): boolean {
  const b = layerBounds(l)
  return b.width * b.height >= doc.artboard.width * doc.artboard.height * 0.9
}

export function replaceLayers(doc: CreativeDocument, layers: Layer[]): CreativeDocument {
  return { ...doc, layers }
}

/** Applies a patch to the layers with these ids. A patch that changes no value leaves the document as it was. */
export function patchLayers(
  doc: CreativeDocument,
  ids: readonly string[],
  patch: (l: Layer) => Partial<Layer> | null
): CreativeDocument {
  const set = new Set(ids)
  let changed = false
  const layers = doc.layers.map((l) => {
    if (!set.has(l.id)) return l
    const p = patch(l)
    if (!p) return l
    let differs = false
    for (const k of Object.keys(p) as (keyof Layer)[]) {
      if (!sameValue(l[k], (p as Layer)[k])) {
        differs = true
        break
      }
    }
    if (!differs) return l
    changed = true
    return { ...l, ...p } as Layer
  })
  return changed ? replaceLayers(doc, layers) : doc
}

export function sameValue(a: unknown, b: unknown): boolean {
  if (a === b) return true
  if (typeof a !== 'object' || typeof b !== 'object' || a === null || b === null) return false
  return JSON.stringify(a) === JSON.stringify(b)
}

/** The union of the members' boxes becomes the group's box (the server does the same on save). */
export function recomputeGroupBoxes(doc: CreativeDocument): CreativeDocument {
  let layers = doc.layers
  for (const g of doc.layers) {
    if (!isGroup(g)) continue
    const u = unionRects(
      layers.filter((l) => l.groupId === g.id).map((l) => ({ x: l.x, y: l.y, width: l.width, height: l.height }))
    )
    if (!u) continue
    if (u.x === g.x && u.y === g.y && u.width === g.width && u.height === g.height) continue
    layers = layers.map((l) =>
      l.id === g.id ? ({ ...l, x: u.x, y: u.y, width: u.width, height: u.height } as Layer) : l
    )
  }
  return layers === doc.layers ? doc : replaceLayers(doc, layers)
}

/** Moves layers by a distance; a group moves with its members. Locked layers stay. */
export function moveLayers(doc: CreativeDocument, ids: readonly string[], dx: number, dy: number): CreativeDocument {
  if (dx === 0 && dy === 0) return doc
  const eff = effectiveStates(doc)
  const set = withMembers(doc, topLevelSelection(doc, ids))
  const movable = [...set].filter((id) => !eff.get(id)?.locked)
  return patchLayers(doc, movable, (l) => ({ x: l.x + dx, y: l.y + dy }))
}

/** Puts layers at the positions they had in a snapshot, shifted by a distance (used while a drag is in progress). */
export function moveFrom(
  doc: CreativeDocument,
  start: ReadonlyMap<string, Rect>,
  dx: number,
  dy: number
): CreativeDocument {
  return patchLayers(doc, [...start.keys()], (l) => {
    const s = start.get(l.id)
    return s ? { x: s.x + dx, y: s.y + dy } : null
  })
}

/** The boxes of the layers a move would carry (the selection, groups expanded to their members), by id. */
export function snapshotMovable(doc: CreativeDocument, ids: readonly string[]): Map<string, Rect> {
  const eff = effectiveStates(doc)
  const out = new Map<string, Rect>()
  for (const id of withMembers(doc, topLevelSelection(doc, ids))) {
    const l = layerById(doc, id)
    if (l && !eff.get(id)?.locked) out.set(id, { x: l.x, y: l.y, width: l.width, height: l.height })
  }
  return out
}
