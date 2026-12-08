/** The rows the layers panel shows. */
import type { CreativeDocument, GroupLayer, Layer } from '../../../api/types'
import { toBlocks } from './groups'

export interface LayerRow {
  layer: Layer
  /** 0 for a layer or a group, 1 for a member of a group. */
  depth: 0 | 1
  /** The group a member belongs to. */
  parent?: GroupLayer
  /** The slot of the stack this row stands for, counted from the top of its list. */
  index: number
  memberCount?: number
}

/** The rows of the layers panel, top of the stack first; members of a collapsed group are left out. */
export function layerRows(doc: CreativeDocument, collapsed: ReadonlySet<string> = new Set()): LayerRow[] {
  const blocks = toBlocks(doc.layers).reverse()
  const rows: LayerRow[] = []
  blocks.forEach((b, i) => {
    rows.push({ layer: b.layer, depth: 0, index: i, memberCount: b.members?.length })
    if (b.members && !collapsed.has(b.layer.id)) {
      const members = [...b.members].reverse()
      members.forEach((m, j) => rows.push({ layer: m, depth: 1, parent: b.layer as GroupLayer, index: j }))
    }
  })
  return rows
}
