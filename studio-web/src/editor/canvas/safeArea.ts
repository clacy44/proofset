/*
 * The safe-area guides: on or off, for every creative, kept in the browser. One store, so that the switch in the
 * footer under the stage and the switch in the artboard inspector are the same setting.
 */
import { useSyncExternalStore } from 'react'

export const SAFE_KEY = 'studio.editor.safeArea'

function read(): boolean {
  try {
    return window.localStorage.getItem(SAFE_KEY) !== 'off'
  } catch {
    return true
  }
}

let on = typeof window === 'undefined' ? true : read()
const listeners = new Set<() => void>()

function subscribe(fn: () => void): () => void {
  listeners.add(fn)
  return () => void listeners.delete(fn)
}

export function setSafeArea(next: boolean): void {
  if (next === on) return
  on = next
  try {
    window.localStorage.setItem(SAFE_KEY, next ? 'on' : 'off')
  } catch {
    /* the preference is only a convenience */
  }
  listeners.forEach((f) => f())
}

/** The guides' setting and a way to change it. */
export function useSafeArea(): [boolean, (on: boolean) => void] {
  const value = useSyncExternalStore(subscribe, () => on)
  return [value, setSafeArea]
}
