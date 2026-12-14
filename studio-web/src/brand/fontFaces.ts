/*
 * The studio's fonts, drawn in the browser. The server serves each font file (GET /api/fonts/{family}/{weight}); a face is
 * registered under the studio's own name for it, so a family such as "Inter" never replaces what the page itself is set in.
 * A font added to a brand kit belongs to that kit alone: two kits may each own a family of the same name, so its face is
 * registered under the kit's id as well, and asked for with it. Until a face has arrived, or when it cannot be had, a sample
 * is set in the page's own face.
 */
import { useCallback, useEffect, useSyncExternalStore, type CSSProperties } from 'react'
import { fontFileUrl } from '../api/catalogs'
import { isBrandFont } from './model/fonts'

export interface FontWant {
  family: string
  weight: number
  /** The brand kit whose own font this is; absent for a font of the studio. */
  brandId?: string
}

/** What one face is known by here. A family name never holds a slash, so a kit's face cannot be taken for a studio family's. */
const key = (family: string, weight: number, brandId?: string) => (brandId ? brandId + '/' : '') + family + '@' + weight
const settled = new Map<string, Promise<boolean>>()
const faces = new Map<string, FontFace>()
const ready = new Set<string>()
const listeners = new Set<() => void>()
let version = 0

const announce = () => {
  version += 1
  listeners.forEach((l) => l())
}

/** A name made of letters only: every other character becomes its code in hex between underscores, so two names never come out the same. */
const letters = (name: string): string => name.replace(/[^A-Za-z]/g, (c) => '_' + c.charCodeAt(0).toString(16) + '_')

/**
 * The CSS family the studio registers a family under: a kit's own font is registered under the kit's id too. The name holds
 * letters, hyphens and underscores only, so any browser reads it as one family whatever the family it stands for is called
 * (a space, a digit and an apostrophe are all allowed in an added font's name).
 */
export const faceFamily = (family: string, brandId?: string): string =>
  'studio-' + (brandId ? letters(brandId) + '_2f_' : '') + letters(family)

/** Whether this browser can load a font from a file at all. */
const canLoad = () => typeof FontFace !== 'undefined' && typeof document !== 'undefined' && !!document.fonts

/** Starts loading a face once; resolves true when it is registered, false when the studio has no such file. */
export function loadFace(family: string, weight: number, brandId?: string): Promise<boolean> {
  if (isBrandFont(family) || !canLoad()) return Promise.resolve(false)
  const k = key(family, weight, brandId)
  const known = settled.get(k)
  if (known) return known
  const face = new FontFace(faceFamily(family, brandId), 'url("' + fontFileUrl(family, weight, brandId) + '")', {
    weight: String(weight),
    style: 'normal'
  })
  const p: Promise<boolean> = face
    .load()
    .then((f) => {
      if (settled.get(k) !== p) return false // forgotten while it was loading
      document.fonts.add(f)
      faces.set(k, f)
      ready.add(k)
      announce()
      return true
    })
    .catch(() => false)
  settled.set(k, p)
  return p
}

/** Takes a face out of the browser and forgets that it was asked for, once the font is removed: a font added again later is loaded afresh. */
export function forgetFace(family: string, weight: number, brandId?: string): void {
  const k = key(family, weight, brandId)
  const face = faces.get(k)
  if (face && canLoad()) document.fonts.delete(face)
  faces.delete(k)
  settled.delete(k)
  ready.delete(k)
  announce()
}

const subscribe = (l: () => void) => {
  listeners.add(l)
  return () => {
    listeners.delete(l)
  }
}

/** How to set text in a face: its family and weight. */
const style = (family: string, weight: number, brandId?: string): CSSProperties => ({
  fontFamily: '"' + faceFamily(family, brandId) + '", var(--f-ui)',
  fontWeight: weight,
  fontStyle: 'normal'
})

/**
 * Loads the faces wanted and gives back a function that says how to set text in one of them: its family and weight once it
 * has arrived, nothing (the page's own face) until then. The component draws again when a face arrives or is forgotten.
 */
export function useFontFaces(
  wants: readonly FontWant[]
): (family: string, weight: number, brandId?: string) => CSSProperties {
  const seen = useSyncExternalStore(
    subscribe,
    () => version,
    () => version
  )
  const signature = wants.map((w) => key(w.family, w.weight, w.brandId)).join('|')
  useEffect(() => {
    for (const w of wants) void loadFace(w.family, w.weight, w.brandId)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [signature])
  return useCallback(
    (family: string, weight: number, brandId?: string) =>
      ready.has(key(family, weight, brandId)) ? style(family, weight, brandId) : {},
    [seen]
  )
}
