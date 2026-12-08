/*
 * The viewport of the stage: one transform, translate(panX, panY) scale(zoom), on the artboard element (contract
 * D.4). Screen coordinates are measured from the stage's top left corner.
 */
import type { RenderScale } from '../../api/types'
import type { Vec } from './geometry'

export interface Viewport {
  zoom: number
  panX: number
  panY: number
}

export const MIN_ZOOM = 0.05
export const MAX_ZOOM = 8
export const FIT_PADDING = 32

export function clampZoom(zoom: number): number {
  return Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, zoom))
}

/** The viewport that shows the whole artboard, centered, with some air round it. */
export function fitViewport(
  stage: { width: number; height: number },
  art: { width: number; height: number },
  pad = FIT_PADDING
): Viewport {
  const availW = Math.max(1, stage.width - pad * 2)
  const availH = Math.max(1, stage.height - pad * 2)
  const zoom = clampZoom(Math.min(availW / art.width, availH / art.height))
  return { zoom, panX: (stage.width - art.width * zoom) / 2, panY: (stage.height - art.height * zoom) / 2 }
}

/** A given zoom with the artboard centered. */
export function centeredViewport(
  stage: { width: number; height: number },
  art: { width: number; height: number },
  zoom: number
): Viewport {
  const z = clampZoom(zoom)
  return { zoom: z, panX: (stage.width - art.width * z) / 2, panY: (stage.height - art.height * z) / 2 }
}

/** A new zoom that keeps the document point under a stage point where it is. */
export function zoomAround(vp: Viewport, nextZoom: number, anchor: Vec): Viewport {
  const zoom = clampZoom(nextZoom)
  const docX = (anchor.x - vp.panX) / vp.zoom
  const docY = (anchor.y - vp.panY) / vp.zoom
  return { zoom, panX: anchor.x - docX * zoom, panY: anchor.y - docY * zoom }
}

export function screenToDoc(vp: Viewport, p: Vec): Vec {
  return { x: (p.x - vp.panX) / vp.zoom, y: (p.y - vp.panY) / vp.zoom }
}

/**
 * A viewport that shows a box of the document: the one given when the box already lies inside the stage with some air
 * round it, else the same zoom panned to put the box in the middle.
 */
export function revealViewport(
  vp: Viewport,
  stage: { width: number; height: number },
  box: { x: number; y: number; width: number; height: number },
  margin = FIT_PADDING
): Viewport {
  const left = vp.panX + box.x * vp.zoom
  const top = vp.panY + box.y * vp.zoom
  const right = left + box.width * vp.zoom
  const bottom = top + box.height * vp.zoom
  if (left >= margin && top >= margin && right <= stage.width - margin && bottom <= stage.height - margin) return vp
  return {
    zoom: vp.zoom,
    panX: stage.width / 2 - (box.x + box.width / 2) * vp.zoom,
    panY: stage.height / 2 - (box.y + box.height / 2) * vp.zoom
  }
}

/** The zoom factor of one wheel notch: a smooth exponential, whatever the device reports. */
export function wheelFactor(deltaY: number, deltaMode = 0): number {
  const px = deltaMode === 1 ? deltaY * 16 : deltaMode === 2 ? deltaY * 400 : deltaY
  return Math.exp(-Math.max(-300, Math.min(300, px)) * 0.0015)
}

export const ZOOM_STEPS: readonly number[] = [0.1, 0.125, 0.167, 0.25, 0.333, 0.5, 0.667, 0.75, 1, 1.5, 2, 3, 4, 6, 8]

/** The next preset zoom above or below the current one. */
export function stepZoom(zoom: number, direction: 1 | -1): number {
  if (direction > 0) return ZOOM_STEPS.find((z) => z > zoom * 1.001) ?? MAX_ZOOM
  for (let i = ZOOM_STEPS.length - 1; i >= 0; i--) {
    const z = ZOOM_STEPS[i]
    if (z !== undefined && z < zoom / 1.001) return z
  }
  return MIN_ZOOM
}

const SCALES: readonly RenderScale[] = [0.25, 0.5, 1, 2]

/** The sprite scale for a zoom and a device pixel ratio: the product rounded up to one of 0.25, 0.5, 1, 2 (D.4). */
export function spriteScale(zoom: number, dpr: number): RenderScale {
  const want = zoom * dpr
  return SCALES.find((s) => s >= want - 1e-9) ?? 2
}

/** The sprite scale to ask for, lowered until the sprite stays within the server's 16 megapixel limit. */
export function affordableScale(
  scale: RenderScale,
  width: number,
  height: number,
  maxPixels = 16_000_000
): RenderScale {
  let s = scale
  while (s > 0.25 && width * height * s * s > maxPixels) s = (SCALES[SCALES.indexOf(s) - 1] ?? 0.25) as RenderScale
  return s
}
