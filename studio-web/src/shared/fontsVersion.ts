import { useSyncExternalStore } from 'react'

/*
 * A counter that goes up whenever a font is added or removed. A screen that read the families (the brand kit's font choices, the
 * editor's font menu) puts it among the dependencies of that read, so it reads again at once and a new font is offered without a reload.
 */
let version = 0
const listeners = new Set<() => void>()

/** Tells every screen that the fonts may have changed. Every subscriber is told once. */
export function fontsChanged(): void {
  version += 1
  for (const listener of [...listeners]) listener()
}

/** The number of changes so far; a pure read, for a test and for the hook. */
export const fontsVersion = (): number => version

/** Registers a listener; returns the way to take it away again. */
export function subscribeFonts(listener: () => void): () => void {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

/** The change count: a screen that has it among its read's dependencies reads again after a font is added or removed. */
export function useFontsVersion(): number {
  return useSyncExternalStore(subscribeFonts, fontsVersion, fontsVersion)
}
