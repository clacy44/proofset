import { useEffect, useState } from 'react'
import type { RenderScale } from '../../api/types'
import { spriteScale } from './viewport'

export const SETTLE_MS = 250

/**
 * The sprite scale for the zoom the view has settled on: clamp(zoom x devicePixelRatio) rounded up to 0.25, 0.5, 1
 * or 2 (contract D.4). The zoom has to hold still for a moment first, so a wheel zoom does not refetch every sprite
 * at each step. Until `ready` (the stage has been measured, so the zoom is the real one) there is no scale: nothing
 * is fetched at a zoom nobody sees.
 */
export function useSettledScale(zoom: number, ready = true): RenderScale | undefined {
  const [settled, setSettled] = useState<number | null>(ready ? zoom : null)
  useEffect(() => {
    if (!ready) return
    // The first real zoom is taken at once; later changes wait for the zoom to hold still.
    const t = setTimeout(() => setSettled(zoom), settled === null ? 0 : SETTLE_MS)
    return () => clearTimeout(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [zoom, ready])
  const dpr = typeof window === 'undefined' ? 1 : window.devicePixelRatio || 1
  return settled === null ? undefined : spriteScale(settled, dpr)
}
