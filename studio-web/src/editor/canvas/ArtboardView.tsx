import { useEffect, useMemo, useState } from 'react'
import { urls } from '../../api/http'
import type { RenderScale } from '../../api/types'
import { useEditorEnv, useSessionState, useSpritesSettled } from '../context'
import { LayerView } from './LayerView'
import { effectiveStates } from '../layers/ops/basics'
import type { Viewport } from './viewport'

const READY_TIMEOUT_MS = 10000

/**
 * The artboard under the viewport transform. First paint (contract D.4): the saved picture from render.png sits
 * behind while every sprite is fetched, top layer first; the layers swap in when all have arrived (or failed), and
 * the picture is taken away.
 */
export function ArtboardView({ vp, backdropScale }: { vp: Viewport; backdropScale: RenderScale }) {
  const { ref } = useEditorEnv()
  const doc = useSessionState((s) => s.doc)
  const eff = useMemo(() => effectiveStates(doc), [doc])
  const drawn = useMemo(
    () => doc.layers.filter((l) => l.type !== 'group' && eff.get(l.id)?.visible).map((l) => l.id),
    [doc.layers, eff]
  )
  const settled = useSpritesSettled(drawn)
  const [latched, setLatched] = useState(false)
  useEffect(() => {
    if (settled) setLatched(true)
  }, [settled])
  useEffect(() => {
    const t = setTimeout(() => setLatched(true), READY_TIMEOUT_MS)
    return () => clearTimeout(t)
  }, [])
  const ready = latched
  const art = doc.artboard
  return (
    <div
      className="ed-artboard"
      data-ready={ready || undefined}
      style={{
        width: art.width,
        height: art.height,
        transform: 'translate(' + vp.panX + 'px, ' + vp.panY + 'px) scale(' + vp.zoom + ')'
      }}
    >
      {ready ? null : <img className="ed-backdrop" src={urls.renderPng(ref, backdropScale)} alt="" draggable={false} />}
      {doc.layers.map((l) =>
        l.type === 'group' ? null : (
          <LayerView
            key={l.id}
            layer={l}
            visible={eff.get(l.id)?.visible ?? true}
            locked={eff.get(l.id)?.locked ?? false}
            opacity={eff.get(l.id)?.opacity ?? 1}
            ready={ready}
          />
        )
      )}
    </div>
  )
}
