/* Addresses and sizes for the server-rendered creatives shown on the screens. */
import { urls, type CreativeRef } from '../../api/http'
import type { RenderScale } from '../../api/types'

const SCALES: readonly RenderScale[] = [0.25, 0.5, 1]

/** The smallest server scale that still fills `displayWidth` CSS pixels on a screen of density `dpr`; never above 1. */
export function pickScale(formatWidth: number, displayWidth: number, dpr = 1): RenderScale {
  const need = displayWidth * dpr
  for (const s of SCALES) if (formatWidth * s >= need * 0.9) return s
  return 1
}

/**
 * The picture of one creative. `revision` is the document revision the matrix reported: it goes into the address so a
 * saved change shows at once instead of waiting for the browser's cache to revalidate.
 */
export function renderSrc(ref: CreativeRef, scale: RenderScale, revision?: number): string {
  const url = urls.renderPng(ref, scale)
  return revision === undefined ? url : url + '&v=' + revision
}

/** The widest picture of an aspect ratio that fits a box, both in CSS pixels. */
export function fitWithin(aspect: number, maxWidth: number, maxHeight: number): { width: number; height: number } {
  const width = Math.min(maxWidth, maxHeight * aspect)
  return { width: Math.round(width), height: Math.round(width / aspect) }
}
