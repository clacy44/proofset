/*
 * The commands that act on the selection. The keyboard shortcuts, the buttons of the inspector and the menus all
 * call these, so each is defined once.
 */
import type { Asset, Layer, LogoVariant } from '../../api/types'
import {
  buildImageLayer,
  buildLayer,
  buildLogoLayer,
  insertLayer,
  type AddPresetId,
  type BrandTokens,
  type Placement
} from '../tools/newLayers'
import { applyBackdrop } from '../tools/backdrop'
import type { EditorSession } from './session'
import { alignLayers, distributeLayers, type AlignMode } from '../layers/ops/align'
import { reorderLayers, type StackOp } from '../layers/ops/order'
import { groupLayers, ungroupLayers } from '../layers/ops/groups'
import { deleteLayers, duplicateLayers } from '../layers/ops/copies'
import {
  effectiveStates,
  layerById,
  moveLayers,
  patchLayers,
  recomputeGroupBoxes,
  topLevelSelection
} from '../layers/ops/basics'

export function selected(session: EditorSession): string[] {
  return session.selectedTopLevel()
}

export function duplicateSelection(session: EditorSession): void {
  const ids = selected(session)
  if (ids.length === 0) return
  let made: string[] = []
  session.apply((d) => {
    const r = duplicateLayers(d, ids)
    made = r.ids
    return r.doc
  })
  if (made.length > 0) session.select(made)
}

export function deleteSelection(session: EditorSession): void {
  const ids = selected(session)
  if (ids.length === 0) return
  session.apply((d) => deleteLayers(d, ids))
  session.select([])
}

export function groupSelection(session: EditorSession): void {
  const ids = selected(session)
  let made: string | null = null
  session.apply((d) => {
    const r = groupLayers(d, ids)
    if (!r) return d
    made = r.groupId
    return r.doc
  })
  if (made) session.select([made])
}

export function ungroupSelection(session: EditorSession): void {
  const ids = selected(session)
  let freed: string[] = []
  session.apply((d) => {
    const r = ungroupLayers(d, ids)
    freed = r.ids
    return r.doc
  })
  if (freed.length > 0) {
    session.enterGroup(null)
    session.select(freed)
  }
}

export function reorderSelection(session: EditorSession, op: StackOp): void {
  const ids = session.getState().selection
  if (ids.length === 0) return
  session.apply((d) =>
    reorderLayers(d, topLevelSelection(d, ids).concat(ids.filter((id) => layerById(d, id)?.groupId)), op)
  )
}

/** Moves the selection by whole pixels. Arrow keys held down make one undo entry. */
export function nudgeSelection(session: EditorSession, dx: number, dy: number): void {
  const ids = selected(session)
  if (ids.length === 0) return
  session.applyCoalesced('nudge', (d) => recomputeGroupBoxes(moveLayers(d, ids, dx, dy)), 'immediate')
}

export function toggleSelection(session: EditorSession, key: 'visible' | 'locked'): void {
  const ids = session.getState().selection
  if (ids.length === 0) return
  session.apply((d) => {
    const eff = effectiveStates(d)
    void eff
    const first = layerById(d, ids[0] as string) as Layer
    const next = !first[key]
    return patchLayers(d, ids, () => ({ [key]: next }) as Partial<Layer>)
  })
}

export function alignSelection(session: EditorSession, mode: AlignMode): void {
  const ids = selected(session)
  if (ids.length === 0) return
  session.apply((d) => alignLayers(d, ids, mode))
}

export function distributeSelection(session: EditorSession, axis: 'x' | 'y'): void {
  const ids = selected(session)
  if (ids.length < 3) return
  session.apply((d) => distributeLayers(d, ids, axis))
}

export function selectAll(session: EditorSession): void {
  const d = session.doc
  const eff = effectiveStates(d)
  session.select(
    d.layers.filter((l) => !l.groupId && !eff.get(l.id)?.locked && eff.get(l.id)?.visible).map((l) => l.id)
  )
}

/** Puts a new layer in the document as one undo step and selects it. */
export function addLayer(
  session: EditorSession,
  make: (doc: ReturnType<EditorSession['getState']>['doc']) => Layer
): string | null {
  let made: string | null = null
  session.apply((d) => {
    const layer = make(d)
    made = layer.id
    return insertLayer(d, layer)
  })
  if (made) {
    session.enterGroup(null)
    session.select([made])
  }
  return made
}

/**
 * `tokens` are the brand's colours: new type is given the one that reads on what it is placed over. "Background colour" and
 * "Gradient" change the fill of the creative's own background layer (one undo step) and select it; only a creative with no
 * background layer gets a new one.
 */
export function addPreset(
  session: EditorSession,
  preset: AddPresetId,
  where?: Placement,
  tokens?: BrandTokens
): string | null {
  if (preset !== 'background' && preset !== 'gradient')
    return addLayer(session, (d) => buildLayer(d, preset, where, tokens))
  let id: string | null = null
  session.apply((d) => {
    const r = applyBackdrop(d, preset)
    id = r.id
    return r.doc
  })
  if (id) {
    session.enterGroup(null)
    session.select([id])
  }
  return id
}

export function addImage(
  session: EditorSession,
  asset: Pick<Asset, 'id' | 'name' | 'file'>,
  where?: Placement
): string | null {
  return addLayer(session, (d) => buildImageLayer(d, asset, where))
}

export function addLogo(session: EditorSession, variant: LogoVariant, where?: Placement): string | null {
  return addLayer(session, (d) => buildLogoLayer(d, variant, where))
}
