/** Stacking order: moving layers forward and back, and dropping them in a new place. */
import type { CreativeDocument, Layer } from '../../../api/types'
import { isGroup, layerById, withMembers, topLevelSelection, replaceLayers, recomputeGroupBoxes } from './basics'
import { toBlocks, flatten, type Block } from './groups'

export type StackOp = 'forward' | 'backward' | 'front' | 'back'

function moveSelected<T>(list: T[], isSel: (t: T) => boolean, op: StackOp): T[] {
  const out = [...list]
  if (op === 'front') return [...out.filter((t) => !isSel(t)), ...out.filter(isSel)]
  if (op === 'back') return [...out.filter(isSel), ...out.filter((t) => !isSel(t))]
  if (op === 'forward') {
    for (let i = out.length - 2; i >= 0; i--) {
      if (isSel(out[i] as T) && !isSel(out[i + 1] as T)) [out[i], out[i + 1]] = [out[i + 1] as T, out[i] as T]
    }
  } else {
    for (let i = 1; i < out.length; i++) {
      if (isSel(out[i] as T) && !isSel(out[i - 1] as T)) [out[i], out[i - 1]] = [out[i - 1] as T, out[i] as T]
    }
  }
  return out
}

/** Moves the selection one step, or to the front or back, within its own level (top level, or inside its group). */
export function reorderLayers(doc: CreativeDocument, ids: readonly string[], op: StackOp): CreativeDocument {
  const sel = new Set(ids)
  const blocks = toBlocks(doc.layers)
  let next = moveSelected(blocks, (b) => sel.has(b.layer.id), op)
  next = next.map((b) => {
    if (!b.members || !b.members.some((m) => sel.has(m.id))) return b
    const members = moveSelected(b.members, (m) => sel.has(m.id), op)
    return members.every((m, i) => m === b.members?.[i]) ? b : { ...b, members }
  })
  const layers = flatten(next)
  return layers.every((l, i) => l === doc.layers[i]) ? doc : replaceLayers(doc, layers)
}

/** Where a dragged layer lands: inside a group (or at the top level) at a position counted from the top of that list. */
export interface DropSlot {
  parent: string | null
  index: number
}

/** Moves layers (or groups) to a slot of the stack, as dragged in the layers panel. Groups do not nest. */
export function dropLayers(doc: CreativeDocument, ids: readonly string[], slot: DropSlot): CreativeDocument {
  const moving = topLevelSelection(doc, ids)
  if (moving.length === 0) return doc
  const movingSet = new Set(moving)
  const anyGroup = moving.some((id) => isGroup(layerById(doc, id) as Layer))
  if (slot.parent && (anyGroup || movingSet.has(slot.parent))) return doc

  const blocks = toBlocks(doc.layers)
  const taken: Block[] = []
  // Pull the moving items out of their places.
  const remaining: Block[] = []
  for (const b of blocks) {
    if (movingSet.has(b.layer.id)) {
      taken.push(b)
      continue
    }
    if (b.members && b.members.some((m) => movingSet.has(m.id))) {
      for (const m of b.members) if (movingSet.has(m.id)) taken.push({ layer: m, members: null })
      const left = b.members.filter((m) => !movingSet.has(m.id))
      if (left.length === 0) continue // an emptied group goes
      remaining.push({ ...b, members: left })
      continue
    }
    remaining.push(b)
  }
  // The order they had in the stack is kept.
  const order = new Map(doc.layers.map((l, i) => [l.id, i]))
  taken.sort((a, b) => (order.get(a.layer.id) ?? 0) - (order.get(b.layer.id) ?? 0))

  if (slot.parent === null) {
    const items = taken.map((b) => ({ layer: stripGroup(b.layer), members: b.members }))
    // Counting from the top: the list in stack order has index (length - slot.index) as its insertion point.
    const at = Math.max(0, Math.min(remaining.length, remaining.length - slot.index))
    const next = [...remaining.slice(0, at), ...items, ...remaining.slice(at)]
    return recomputeGroupBoxes(replaceLayers(doc, flatten(next)))
  }
  const target = remaining.find((b) => b.layer.id === slot.parent && b.members)
  if (!target || !target.members) return doc
  const at = Math.max(0, Math.min(target.members.length, target.members.length - slot.index))
  const inserted = taken.map((b) => ({ ...b.layer, groupId: slot.parent as string }) as Layer)
  const members = [...target.members.slice(0, at), ...inserted, ...target.members.slice(at)]
  const next = remaining.map((b) => (b === target ? { ...b, members } : b))
  return recomputeGroupBoxes(replaceLayers(doc, flatten(next)))
}

/**
 * The slot a drop lands in when the pointer is over a row of the panel: before it (above it on screen) or after it.
 * The list counted is the one without the layers being moved, which is what dropLayers expects.
 */
export function slotFor(
  doc: CreativeDocument,
  movingIds: readonly string[],
  targetId: string,
  side: 'before' | 'after',
  expanded = true
): DropSlot | null {
  const moving = new Set(withMembers(doc, topLevelSelection(doc, movingIds)))
  const target = layerById(doc, targetId)
  if (!target || moving.has(targetId)) return null
  const blocks = toBlocks(doc.layers)
    .filter((b) => !moving.has(b.layer.id))
    .map((b) => (b.members ? { ...b, members: b.members.filter((m) => !moving.has(m.id)) } : b))
    .reverse() // top of the stack first
  if (target.groupId) {
    const g = blocks.find((b) => b.layer.id === target.groupId)
    if (!g || !g.members) return null
    const list = [...g.members].reverse()
    const at = list.findIndex((m) => m.id === targetId)
    return { parent: target.groupId, index: at + (side === 'after' ? 1 : 0) }
  }
  const at = blocks.findIndex((b) => b.layer.id === targetId)
  if (at < 0) return null
  if (side === 'after' && isGroup(target) && expanded && (blocks[at]?.members?.length ?? 0) > 0)
    return { parent: targetId, index: 0 }
  return { parent: null, index: at + (side === 'after' ? 1 : 0) }
}

function stripGroup(l: Layer): Layer {
  if (!l.groupId) return l
  const { groupId: _g, ...rest } = l
  return rest as Layer
}
