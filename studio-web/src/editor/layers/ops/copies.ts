/** Duplicating and deleting layers. */
import type { CreativeDocument, Layer } from '../../../api/types'
import { layerLabel } from '../layerName'
import {
  isGroup,
  layerById,
  membersOf,
  effectiveStates,
  withMembers,
  topLevelSelection,
  replaceLayers,
  recomputeGroupBoxes
} from './basics'

export function uniqueId(doc: CreativeDocument, base: string, taken: ReadonlySet<string> = new Set()): string {
  const clean =
    base
      .replace(/[^A-Za-z0-9_-]/g, '-')
      .replace(/-+/g, '-')
      .replace(/^-|-$/g, '')
      .slice(0, 56) || 'layer'
  const used = new Set([...doc.layers.map((l) => l.id), ...taken])
  if (!used.has(clean)) return clean
  for (let n = 2; n < 10000; n++) {
    const id = clean + '-' + n
    if (!used.has(id)) return id
  }
  return clean + '-' + Math.random().toString(36).slice(2, 8)
}

export const DUPLICATE_OFFSET = 16

/** A free copy: a new id, no slot, no link, no recorded edits, so the server keeps it as the user's own layer. */
function freeCopy(l: Layer, id: string, groupId: string | undefined): Layer {
  const { slot: _slot, link: _link, groupId: _groupId, ...rest } = l
  const copy = {
    ...rest,
    id,
    name: layerLabel(l) + ' copy',
    overrides: [],
    x: l.x + DUPLICATE_OFFSET,
    y: l.y + DUPLICATE_OFFSET
  } as Layer
  if (groupId) copy.groupId = groupId
  return copy
}

/** Copies the selected layers (a group with its members) just above the originals. */
export function duplicateLayers(
  doc: CreativeDocument,
  ids: readonly string[]
): { doc: CreativeDocument; ids: string[] } {
  const top = topLevelSelection(doc, ids)
  if (top.length === 0) return { doc, ids: [] }
  const taken = new Set<string>()
  const made: string[] = []
  const after = new Map<string, Layer[]>() // original block's last layer id -> the copies to insert after it
  for (const id of top) {
    const l = layerById(doc, id) as Layer
    if (isGroup(l)) {
      const gid = uniqueId(doc, l.id + '-copy', taken)
      taken.add(gid)
      const block: Layer[] = [freeCopy(l, gid, undefined)]
      const members = membersOf(doc, l.id)
      for (const m of members) {
        const mid = uniqueId(doc, m.id + '-copy', taken)
        taken.add(mid)
        block.push(freeCopy(m, mid, gid))
      }
      made.push(gid)
      after.set(members.length ? (members[members.length - 1] as Layer).id : l.id, block)
    } else {
      const nid = uniqueId(doc, l.id + '-copy', taken)
      taken.add(nid)
      const copy = freeCopy(l, nid, l.groupId)
      made.push(nid)
      after.set(l.id, [...(after.get(l.id) ?? []), copy])
    }
  }
  const layers: Layer[] = []
  for (const l of doc.layers) {
    layers.push(l)
    const extra = after.get(l.id)
    if (extra) layers.push(...extra)
  }
  return { doc: recomputeGroupBoxes(replaceLayers(doc, layers)), ids: made }
}

/** Deletes layers (a group with its members); locked layers stay. */
export function deleteLayers(doc: CreativeDocument, ids: readonly string[]): CreativeDocument {
  const eff = effectiveStates(doc)
  const gone = new Set([...withMembers(doc, ids)].filter((id) => !eff.get(id)?.locked))
  if (gone.size === 0) return doc
  let layers = doc.layers.filter((l) => !gone.has(l.id))
  // A group with no members left goes too.
  const used = new Set(layers.map((l) => l.groupId).filter((g): g is string => !!g))
  layers = layers.filter((l) => !isGroup(l) || used.has(l.id))
  return recomputeGroupBoxes(replaceLayers(doc, layers))
}
