import { useSyncExternalStore } from 'react'

/*
 * A counter that goes up whenever a provider key or the delivery webhook is saved or removed. A screen that read the providers (is there
 * a Gemini key?) or the webhook (where are exports delivered?) puts it among the dependencies of that read, so it reads again at once and
 * "Needs a Gemini key" goes without a reload.
 */
let version = 0
const listeners = new Set<() => void>()

/** Tells every screen that the providers or the webhook may have changed. Every subscriber is told once. */
export function keysChanged(): void {
  version += 1
  for (const listener of [...listeners]) listener()
}

/** The number of changes so far; a pure read, for a test and for the hook. */
export const keysVersion = (): number => version

/** Registers a listener; returns the way to take it away again. */
export function subscribeKeys(listener: () => void): () => void {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

/** The change count: a screen that has it among its read's dependencies reads again after a save or a removal. */
export function useKeysVersion(): number {
  return useSyncExternalStore(subscribeKeys, keysVersion, keysVersion)
}
