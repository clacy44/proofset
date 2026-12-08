/*
 * The studio's fonts, drawn in the browser. The server serves the bundled font files (GET /api/fonts/{family}/{weight});
 * a face is registered under the studio's own name for it, so a family such as "Inter" never replaces what the page
 * itself is set in. Until a face has arrived, or when it cannot be had, a sample is set in the page's own face.
 */
import { useCallback, useEffect, useSyncExternalStore, type CSSProperties } from 'react'
import { fontFileUrl } from '../api/catalogues'
import { isBrandFont } from './model/fonts'

export interface FontWant {
  family: string
  weight: number
}

const key = (family: string, weight: number) => family + '@' + weight
const settled = new Map<string, Promise<boolean>>()
const ready = new Set<string>()
const listeners = new Set<() => void>()
let version = 0

/** The CSS family the studio registers a family under. */
export const faceFamily = (family: string): string => 'Studio ' + family

/** Whether this browser can load a font from a file at all. */
const canLoad = () => typeof FontFace !== 'undefined' && typeof document !== 'undefined' && !!document.fonts

/** Starts loading a face once; resolves true when it is registered, false when the studio has no such file. */
export function loadFace(family: string, weight: number): Promise<boolean> {
  if (isBrandFont(family) || !canLoad()) return Promise.resolve(false)
  const k = key(family, weight)
  const known = settled.get(k)
  if (known) return known
  const face = new FontFace(faceFamily(family), 'url("' + fontFileUrl(family, weight) + '")', {
    weight: String(weight),
    style: 'normal'
  })
  const p = face
    .load()
    .then((f) => {
      document.fonts.add(f)
      ready.add(k)
      version += 1
      listeners.forEach((l) => l())
      return true
    })
    .catch(() => false)
  settled.set(k, p)
  return p
}

const subscribe = (l: () => void) => {
  listeners.add(l)
  return () => {
    listeners.delete(l)
  }
}

/**
 * Loads the faces wanted and gives back a function that says how to set text in one of them: its family and weight once it
 * has arrived, nothing (the page's own face) until then. The component draws again when a face arrives.
 */
export function useFontFaces(wants: readonly FontWant[]): (family: string, weight: number) => CSSProperties {
  const seen = useSyncExternalStore(subscribe, () => version)
  const signature = wants.map((w) => key(w.family, w.weight)).join('|')
  useEffect(() => {
    for (const w of wants) void loadFace(w.family, w.weight)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [signature])
  return useCallback(
    (family: string, weight: number) =>
      ready.has(key(family, weight))
        ? { fontFamily: "'" + faceFamily(family) + "', var(--f-ui)", fontWeight: weight, fontStyle: 'normal' }
        : {},
    [seen]
  )
}
