import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react'
import type { Vec } from './geometry'
import { centeredViewport, fitViewport, stepZoom, zoomAround, type Viewport } from './viewport'

export interface ViewportController {
  vp: Viewport
  /** The latest viewport, readable inside event handlers without waiting for a render. */
  current: () => Viewport
  size: { width: number; height: number }
  setSize: (size: { width: number; height: number }) => void
  /** Pan or zoom by the user's hand: the view stops following the window size. */
  set: (vp: Viewport) => void
  fit: () => void
  actual: () => void
  zoomTo: (zoom: number, anchor?: Vec) => void
  zoomStep: (direction: 1 | -1) => void
  isFit: boolean
}

/** The viewport of the stage: fit on open and while the user has not moved it, then wherever the user puts it. */
export function useViewportController(art: { width: number; height: number }, resetKey: string): ViewportController {
  const [size, setSizeState] = useState({ width: 0, height: 0 })
  const [vp, setVpState] = useState<Viewport>({ zoom: 1, panX: 0, panY: 0 })
  const [isFit, setIsFit] = useState(true)
  const ref = useRef(vp)
  const following = useRef(true)

  const apply = useCallback((next: Viewport, manual: boolean) => {
    ref.current = next
    setVpState(next)
    if (manual) {
      following.current = false
      setIsFit(false)
    }
  }, [])

  const artRef = useRef(art)
  artRef.current = art
  const setSize = useCallback(
    (s: { width: number; height: number }) => {
      setSizeState((prev) => (prev.width === s.width && prev.height === s.height ? prev : s))
      // The fit is applied together with the size, so the first view that has a size already has its zoom: the sprites
      // are then asked for once, at the scale of the zoom the person sees, not first at the placeholder zoom of 1.
      if (following.current && s.width > 0 && s.height > 0) apply(fitViewport(s, artRef.current), false)
    },
    [apply]
  )

  useLayoutEffect(() => {
    following.current = true
    setIsFit(true)
  }, [resetKey])

  useLayoutEffect(() => {
    if (size.width === 0 || size.height === 0) return
    if (following.current) apply(fitViewport(size, art), false)
  }, [size, art.width, art.height, resetKey, apply, art])

  const fit = useCallback(() => {
    following.current = true
    setIsFit(true)
    if (size.width > 0) apply(fitViewport(size, art), false)
  }, [size, art, apply])

  const actual = useCallback(() => {
    if (size.width > 0) apply(centeredViewport(size, art, 1), true)
  }, [size, art, apply])

  const zoomTo = useCallback(
    (zoom: number, anchor?: Vec) => {
      const a = anchor ?? { x: size.width / 2, y: size.height / 2 }
      apply(zoomAround(ref.current, zoom, a), true)
    },
    [size, apply]
  )

  const zoomStep = useCallback(
    (direction: 1 | -1) => {
      zoomTo(stepZoom(ref.current.zoom, direction))
    },
    [zoomTo]
  )

  useEffect(() => {
    ref.current = vp
  }, [vp])

  return {
    vp,
    current: () => ref.current,
    size,
    setSize,
    set: (v) => apply(v, true),
    fit,
    actual,
    zoomTo,
    zoomStep,
    isFit
  }
}
