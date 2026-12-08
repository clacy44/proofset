import { useEffect } from 'react'
import { effectiveStates } from '../../layers/ops/basics'
import { useEditorEnv, useSessionState } from '../../context'
import { affordableScale } from '../viewport'
import type { RenderScale } from '../../../api/types'

/**
 * Keeps the sprite store in step with the document: every visible layer asks for the sprite of its current state,
 * top layer first. A change that leaves a layer's key alone asks for nothing new (the store compares keys), so a
 * drag that only moves layers never fetches.
 */
export function useSpriteSync(scale: RenderScale | undefined): void {
  const { session, sprites } = useEditorEnv()
  const doc = useSessionState((s) => s.doc)
  const brandRevision = useSessionState((s) => s.brandRevision)
  useEffect(() => {
    if (scale === undefined) return // the stage has not been measured yet: there is no zoom to draw for
    const eff = effectiveStates(doc)
    const mode = session.getState().interaction
    const ids = new Set(doc.layers.map((l) => l.id))
    sprites.keepOnly(ids)
    for (let i = doc.layers.length - 1; i >= 0; i--) {
      const l = doc.layers[i]
      if (!l || l.type === 'group') continue
      if (!eff.get(l.id)?.visible) continue
      const metrics = session.getState().metrics[l.id]
      const w = Math.max(l.width, metrics?.sprite.width ?? 0)
      const h = Math.max(l.height, metrics?.sprite.height ?? 0)
      sprites.want(l, { artboard: doc.artboard, scale: affordableScale(scale, w, h), brandRevision }, mode)
    }
  }, [doc, scale, brandRevision, session, sprites])
}
