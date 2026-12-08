import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { ArtboardView } from './ArtboardView'
import { useEditorEnv } from '../context'
import {
  EMPTY_OVERLAY,
  GestureEngine,
  PLACE_TOOLS,
  type OverlayState,
  type PlaceRequest,
  type PointerInfo,
  type Tool
} from './gestures'
import { Overlay } from './Overlay'
import type { ViewportController } from './useViewport'
import type { RenderScale } from '../../api/types'
import { screenToDoc, wheelFactor, zoomAround } from './viewport'

export interface StageProps {
  vpc: ViewportController
  tool: Tool
  spaceHeld: boolean
  safeArea: boolean
  focusContent: () => void
  /** A placing tool was used: the workspace makes the layer. */
  onPlace: (tool: Tool, where: PlaceRequest) => void
  /** The scale sprites are drawn at, from the zoom the view has settled on. */
  scale: RenderScale
}

/** The viewport: the artboard under one transform, the overlay over it, and the pointer. */
export function Stage({ vpc, tool, spaceHeld, safeArea, focusContent, onPlace, scale }: StageProps) {
  const { session, pointer } = useEditorEnv()
  const el = useRef<HTMLDivElement>(null)
  const [overlay, setOverlayState] = useState<OverlayState>(EMPTY_OVERLAY)
  const live = useRef({ tool, spaceHeld, safeArea, vpc, focusContent, onPlace })
  live.current = { tool, spaceHeld, safeArea, vpc, focusContent, onPlace }

  const engine = useMemo(
    () =>
      new GestureEngine({
        session,
        getViewport: () => live.current.vpc.current(),
        setViewport: (v) => live.current.vpc.set(v),
        tool: () => live.current.tool,
        spaceHeld: () => live.current.spaceHeld,
        safeAreaOn: () => live.current.safeArea,
        setOverlay: (p) => setOverlayState((o) => ({ ...o, ...p })),
        focusContent: () => live.current.focusContent(),
        place: (t, where) => live.current.onPlace(t, where)
      }),
    [session]
  )

  // Follow the size of the stage.
  const { setSize } = vpc
  useEffect(() => {
    const node = el.current
    if (!node) return
    const measure = () => setSize({ width: node.clientWidth, height: node.clientHeight })
    measure()
    const ro = new ResizeObserver(measure)
    ro.observe(node)
    return () => ro.disconnect()
  }, [setSize])

  // The wheel zooms about the pointer (Shift, or a sideways swipe, pans); it needs a non-passive listener.
  useEffect(() => {
    const node = el.current
    if (!node) return
    const onWheel = (e: WheelEvent) => {
      e.preventDefault()
      const rect = node.getBoundingClientRect()
      const at = { x: e.clientX - rect.left, y: e.clientY - rect.top }
      const cur = live.current.vpc.current()
      if (e.shiftKey || (Math.abs(e.deltaX) > Math.abs(e.deltaY) && !e.ctrlKey)) {
        const d = e.shiftKey && e.deltaX === 0 ? e.deltaY : e.deltaX
        live.current.vpc.set({ ...cur, panX: cur.panX - d })
        return
      }
      live.current.vpc.set(zoomAround(cur, cur.zoom * wheelFactor(e.deltaY, e.deltaMode), at))
    }
    node.addEventListener('wheel', onWheel, { passive: false })
    return () => node.removeEventListener('wheel', onWheel)
  }, [])

  useEffect(() => {
    const stop = () => engine.cancel()
    window.addEventListener('blur', stop)
    return () => window.removeEventListener('blur', stop)
  }, [engine])

  const info = useCallback((e: React.PointerEvent | React.MouseEvent): PointerInfo => {
    const rect = (el.current as HTMLDivElement).getBoundingClientRect()
    return {
      x: e.clientX - rect.left,
      y: e.clientY - rect.top,
      button: e.button,
      shift: e.shiftKey,
      alt: e.altKey,
      mod: e.ctrlKey || e.metaKey,
      target: e.target as Element
    }
  }, [])

  const cursor = tool === 'hand' || spaceHeld ? 'grab' : PLACE_TOOLS.includes(tool) ? 'crosshair' : undefined
  return (
    <div
      ref={el}
      className="ed-stage"
      tabIndex={-1}
      data-panning={tool === 'hand' || spaceHeld || undefined}
      style={{ cursor }}
      onPointerDown={(e) => {
        const active = document.activeElement as HTMLElement | null
        if (active && active !== document.body && active !== el.current) active.blur()
        if (engine.pointerDown(info(e))) {
          el.current?.setPointerCapture(e.pointerId)
          e.preventDefault()
          el.current?.focus({ preventScroll: true })
        }
      }}
      onPointerMove={(e) => {
        const i = info(e)
        engine.pointerMove(i)
        const vp = live.current.vpc.current()
        pointer.set(screenToDoc(vp, { x: i.x, y: i.y }))
      }}
      onPointerUp={(e) => {
        engine.pointerUp(info(e))
        if (el.current?.hasPointerCapture(e.pointerId)) el.current.releasePointerCapture(e.pointerId)
      }}
      onPointerCancel={() => engine.cancel()}
      onPointerLeave={() => {
        pointer.set(null)
        if (!engine.active) setOverlayState((o) => (o.hover ? { ...o, hover: null } : o))
      }}
      onDoubleClick={(e) => engine.doubleClick({ ...info(e), stack: document.elementsFromPoint(e.clientX, e.clientY) })}
      onContextMenu={(e) => e.preventDefault()}
    >
      <ArtboardView vp={vpc.vp} backdropScale={scale} />
      <Overlay vp={vpc.vp} overlay={overlay} safeArea={safeArea} />
    </div>
  )
}
