import type { CSSProperties } from 'react'
import { useMemo } from 'react'
import type { CreativeDocument, Layer } from '../../api/types'
import { useEditorEnv, useSessionState } from '../context'
import { CropOverlay } from './crop/CropOverlay'
import { useCrop } from './crop/crop'
import { cursorFor, type BoxLike, type HandleId } from './geometry'
import { handlesFor, type OverlayState } from './gestures'
import { boxOf, effectiveStates, layerBounds, layerById, topLevelSelection } from '../layers/ops/basics'
import type { Viewport } from './viewport'

function frame(box: BoxLike, vp: Viewport): CSSProperties {
  return {
    left: vp.panX + box.x * vp.zoom,
    top: vp.panY + box.y * vp.zoom,
    width: box.width * vp.zoom,
    height: box.height * vp.zoom,
    transform: box.rotation ? 'rotate(' + box.rotation + 'deg)' : undefined
  }
}

const HANDLE_POS: Record<HandleId, CSSProperties> = {
  nw: { left: 0, top: 0 },
  n: { left: '50%', top: 0 },
  ne: { left: '100%', top: 0 },
  e: { left: '100%', top: '50%' },
  se: { left: '100%', top: '100%' },
  s: { left: '50%', top: '100%' },
  sw: { left: 0, top: '100%' },
  w: { left: 0, top: '50%' }
}

function SelectionFrame({ layer, vp, editable }: { layer: Layer; vp: Viewport; editable: boolean }) {
  const { session } = useEditorEnv()
  const metrics = useSessionState((s) => s.metrics[layer.id])
  const box = boxOf(layer)
  const small = Math.min(box.width, box.height) * vp.zoom < 30
  const handles = editable
    ? handlesFor(layer).filter((h) => !(small && h.length === 1 && handlesFor(layer).length > 2))
    : []
  const overflow = metrics?.text?.overflow === true
  void session
  return (
    <div className="ed-frame" data-locked={!editable || undefined} style={frame(box, vp)}>
      {handles.map((h) => (
        <span
          key={h}
          className="ed-handle"
          data-handle={h}
          style={{ ...HANDLE_POS[h], cursor: cursorFor(h, box.rotation) }}
        />
      ))}
      {editable ? <span className="ed-rotate" data-handle="rotate" style={{ cursor: 'grab' }} title="Rotate" /> : null}
      {overflow ? <span className="ed-frame-note">Text does not fit its box</span> : null}
    </div>
  )
}

function selectionRects(doc: CreativeDocument, ids: readonly string[]) {
  const top = topLevelSelection(doc, ids)
  const layers = top.map((id) => layerById(doc, id)).filter((l): l is Layer => !!l)
  return layers
}

/** Everything drawn over the artboard in screen pixels: selection frames and handles, guides, marquee, safe area. */
export function Overlay({ vp, overlay, safeArea }: { vp: Viewport; overlay: OverlayState; safeArea: boolean }) {
  const doc = useSessionState((s) => s.doc)
  const selection = useSessionState((s) => s.selection)
  const eff = useMemo(() => effectiveStates(doc), [doc])
  const layers = useMemo(() => selectionRects(doc, selection), [doc, selection])
  const art = doc.artboard
  const cropping = useCrop().active
  const sa = art.safeArea

  let content: React.ReactNode = null
  if (layers.length === 1) {
    const l = layers[0] as Layer
    const editable = l.type !== 'group' && !(eff.get(l.id)?.locked ?? l.locked)
    content =
      l.type === 'group' ? (
        <div className="ed-frame ed-frame-group" style={frame(boxOf(l), vp)} />
      ) : (
        <SelectionFrame layer={l} vp={vp} editable={editable} />
      )
  } else if (layers.length > 1) {
    const rects = layers.map((l) => layerBounds(l))
    const x1 = Math.min(...rects.map((r) => r.x))
    const y1 = Math.min(...rects.map((r) => r.y))
    const x2 = Math.max(...rects.map((r) => r.x + r.width))
    const y2 = Math.max(...rects.map((r) => r.y + r.height))
    content = (
      <>
        {layers.map((l) => (
          <div key={l.id} className="ed-frame ed-frame-member" style={frame(boxOf(l), vp)} />
        ))}
        <div
          className="ed-frame ed-frame-multi"
          style={frame({ x: x1, y: y1, width: x2 - x1, height: y2 - y1, rotation: 0 }, vp)}
        />
      </>
    )
  }

  const hover = overlay.hover && !selection.includes(overlay.hover) ? layerById(doc, overlay.hover) : undefined

  return (
    <div className="ed-overlay" aria-hidden={false}>
      {safeArea ? (
        <div
          className="ed-safe"
          style={{
            left: vp.panX + sa.left * vp.zoom,
            top: vp.panY + sa.top * vp.zoom,
            width: (art.width - sa.left - sa.right) * vp.zoom,
            height: (art.height - sa.top - sa.bottom) * vp.zoom
          }}
        />
      ) : null}
      {hover && !cropping ? <div className="ed-frame ed-frame-hover" style={frame(boxOf(hover), vp)} /> : null}
      {cropping ? <CropOverlay vp={vp} /> : content}
      {overlay.guides.map((g, i) =>
        g.axis === 'x' ? (
          <span
            key={i}
            className="ed-guide"
            data-kind={g.kind}
            style={{
              left: vp.panX + g.value * vp.zoom,
              top: vp.panY + g.from * vp.zoom,
              width: 1,
              height: (g.to - g.from) * vp.zoom
            }}
          />
        ) : (
          <span
            key={i}
            className="ed-guide"
            data-kind={g.kind}
            style={{
              top: vp.panY + g.value * vp.zoom,
              left: vp.panX + g.from * vp.zoom,
              height: 1,
              width: (g.to - g.from) * vp.zoom
            }}
          />
        )
      )}
      {overlay.marquee ? (
        <span
          className="ed-marquee"
          style={{
            left: overlay.marquee.x,
            top: overlay.marquee.y,
            width: overlay.marquee.width,
            height: overlay.marquee.height
          }}
        />
      ) : null}
      {overlay.readout ? (
        <span className="ed-readout" style={{ left: overlay.readout.x, top: overlay.readout.y }}>
          {overlay.readout.text}
        </span>
      ) : null}
    </div>
  )
}
