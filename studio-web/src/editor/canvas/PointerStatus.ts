import type { Vec } from './geometry'

/** The pointer in artboard pixels, for the status line; kept outside React state so moving the mouse re-renders only the line. */
export class PointerStatus {
  value: Vec | null = null
  private listeners = new Set<() => void>()

  set(v: Vec | null): void {
    this.value = v
    for (const fn of this.listeners) fn()
  }

  subscribe = (fn: () => void): (() => void) => {
    this.listeners.add(fn)
    return () => this.listeners.delete(fn)
  }
}
