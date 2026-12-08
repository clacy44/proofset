/** Grouping and ungrouping layers, and the block view of a layer list that stacking works on. */
import type { CreativeDocument, GroupLayer, Layer } from '../../../api/types'
import { unionRects, type Rect } from '../../canvas/geometry'
import { isGroup, layerById, effectiveStates, topLevelSelection, replaceLayers } from './basics'
import { uniqueId } from './copies'

/** A block of the stack: a layer on its own, or a group with its members (bottom first). */
export interface Block {
  layer: Layer
  members: Layer[] | null
}

export function toBlocks(layers: readonly Layer[]): Block[] {
  const blocks: Block[] = []
  const byGroup = new Map<string, Block>()
  for (const l of layers) {
    if (isGroup(l)) {
      const b: Block = { layer: l, members: [] }
      byGroup.set(l.id, b)
      blocks.push(b)
    } else if (l.groupId && byGroup.has(l.groupId)) {
      ;(byGroup.get(l.groupId) as Block).members?.push(l)
    } else {
      blocks.push({ layer: l, members: null })
    }
  }
  return blocks
}

export function flatten(blocks: readonly Block[]): Layer[] {
  const out: Layer[] = []
  for (const b of blocks) {
    out.push(b.layer)
    if (b.members) out.push(...b.members)
  }
  return out
}

/** Groups the selected top-level layers: the group sits where the highest of them was. Needs two or more. */
export function groupLayers(
  doc: CreativeDocument,
  ids: readonly string[],
  groupId?: string
): { doc: CreativeDocument; groupId: string } | null {
  const eff = effectiveStates(doc)
  const chosen = topLevelSelection(doc, ids).filter((id) => {
    const l = layerById(doc, id) as Layer
    return !isGroup(l) && !l.groupId && !eff.get(id)?.locked
  })
  if (chosen.length < 2) return null
  const set = new Set(chosen)
  const gid = groupId ?? uniqueId(doc, 'group')
  const blocks = toBlocks(doc.layers)
  const members = blocks.filter((b) => set.has(b.layer.id)).map((b) => ({ ...b.layer, groupId: gid }) as Layer)
  const top = Math.max(...blocks.map((b, i) => (set.has(b.layer.id) ? i : -1)))
  const rest: Block[] = []
  let inserted = false
  blocks.forEach((b, i) => {
    if (!set.has(b.layer.id)) rest.push(b)
    if (i === top && !inserted) {
      inserted = true
      const box = unionRects(members.map((m) => ({ x: m.x, y: m.y, width: m.width, height: m.height }))) as Rect
      const group: GroupLayer = {
        type: 'group',
        id: gid,
        name: 'Group',
        x: box.x,
        y: box.y,
        width: box.width,
        height: box.height,
        rotation: 0,
        opacity: 1,
        visible: true,
        locked: false,
        overrides: []
      }
      rest.push({ layer: group, members })
    }
  })
  return { doc: replaceLayers(doc, flatten(rest)), groupId: gid }
}

/** Dissolves the selected groups; the members stay where they are in the stack. */
export function ungroupLayers(doc: CreativeDocument, ids: readonly string[]): { doc: CreativeDocument; ids: string[] } {
  const groups = new Set(ids.filter((id) => layerById(doc, id) && isGroup(layerById(doc, id) as Layer)))
  if (groups.size === 0) return { doc, ids: [] }
  const freed: string[] = []
  const layers: Layer[] = []
  for (const l of doc.layers) {
    if (groups.has(l.id)) continue
    if (l.groupId && groups.has(l.groupId)) {
      const { groupId: _g, ...rest } = l
      layers.push(rest as Layer)
      freed.push(l.id)
    } else layers.push(l)
  }
  return { doc: replaceLayers(doc, layers), ids: freed }
}
