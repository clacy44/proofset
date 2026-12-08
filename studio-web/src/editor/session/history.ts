/*
 * Undo and redo (contract I.4): one entry per committed gesture, at most 100 entries, a new commit clears redo,
 * memory only. A gesture (a drag, a run of typing) previews changes into the present state and becomes one entry
 * when it ends. States are immutable values compared by reference, so an operation that changes nothing must
 * return the state it was given.
 */

export const MAX_HISTORY = 100

export interface History<T> {
  past: readonly T[]
  present: T
  future: readonly T[]
  /** The state when the open gesture began; null when no gesture is open. */
  gesture: T | null
}

export function createHistory<T>(present: T): History<T> {
  return { past: [], present, future: [], gesture: null }
}

function pushPast<T>(past: readonly T[], state: T): readonly T[] {
  const next = [...past, state]
  return next.length > MAX_HISTORY ? next.slice(next.length - MAX_HISTORY) : next
}

/** A discrete command: the new state becomes one entry. */
export function commit<T>(h: History<T>, next: T): History<T> {
  if (h.gesture !== null) return commit(endGesture(h), next)
  if (next === h.present) return h
  return { past: pushPast(h.past, h.present), present: next, future: [], gesture: null }
}

/** Opens a gesture; the state now is what undo will return to. A gesture already open stays. */
export function beginGesture<T>(h: History<T>): History<T> {
  if (h.gesture !== null) return h
  return { ...h, gesture: h.present }
}

/** Changes the present state without making an entry. */
export function preview<T>(h: History<T>, next: T): History<T> {
  if (next === h.present) return h
  return { ...h, present: next }
}

/** Closes the open gesture: one entry when the state changed, none when it did not. */
export function endGesture<T>(h: History<T>): History<T> {
  if (h.gesture === null) return h
  if (h.gesture === h.present) return { ...h, gesture: null }
  return { past: pushPast(h.past, h.gesture), present: h.present, future: [], gesture: null }
}

export function canUndo<T>(h: History<T>): boolean {
  return h.past.length > 0 || (h.gesture !== null && h.gesture !== h.present)
}

export function canRedo<T>(h: History<T>): boolean {
  return h.future.length > 0 && h.gesture === null
}

export function undo<T>(history: History<T>): History<T> {
  const h = endGesture(history)
  const prev = h.past[h.past.length - 1]
  if (prev === undefined) return h
  return { past: h.past.slice(0, -1), present: prev, future: [h.present, ...h.future], gesture: null }
}

export function redo<T>(history: History<T>): History<T> {
  const h = endGesture(history)
  const next = h.future[0]
  if (next === undefined) return h
  return { past: pushPast(h.past, h.present), present: next, future: h.future.slice(1), gesture: null }
}

/** Replaces the present state without touching the entries (the server's normalized copy after a save). */
export function adopt<T>(h: History<T>, next: T): History<T> {
  return next === h.present ? h : { ...h, present: next }
}

/** Forgets every entry and starts from this state. */
export function reset<T>(present: T): History<T> {
  return createHistory(present)
}
