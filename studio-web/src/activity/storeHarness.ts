import type { ActivityPage } from '../api/activityTypes'
import { ActivityStore, type ActivityDeps } from './activityStore'

/** Every store a test made, so that the test file can stop them all (a started store listens to the page-wide signal of accepted jobs). */
const made: ActivityStore[] = []

export const stopMade = () => made.splice(0).forEach((s) => s.stop())

/** Fake calls and a timer that fires when the test says so. */
export function setup(first: ActivityPage = { items: [] }) {
  const queue: (ActivityPage | Error)[] = []
  let last = first
  let gate: Promise<void> | undefined
  let open: (() => void) | undefined
  const loads: Map<string, number>[] = []
  const sent = {
    seen: [] as string[][],
    dismiss: [] as string[][],
    origin: [] as [string, unknown][],
    cancel: [] as string[]
  }
  const timers: { fn: () => void; ms: number; live: boolean }[] = []
  const flags = { hidden: false, failSeen: false }
  const deps: ActivityDeps = {
    load: async (since) => {
      loads.push(new Map(since))
      if (gate) await gate
      const served = queue.shift()
      if (served instanceof Error) throw served
      if (served) last = served
      return last
    },
    seen: async (ids) => {
      sent.seen.push(ids)
      if (flags.failSeen) throw new Error('down')
    },
    dismiss: async (ids) => void sent.dismiss.push(ids),
    origin: async (id, o) => void sent.origin.push([id, o]),
    cancel: async (id) => void sent.cancel.push(id),
    setTimer: (fn, ms) => {
      const t = { fn, ms, live: true }
      timers.push(t)
      return t
    },
    clearTimer: (h) => void ((h as { live: boolean }).live = false),
    hidden: () => flags.hidden
  }
  const store = new ActivityStore(deps)
  made.push(store)
  const next = (page: ActivityPage | Error) => queue.push(page)
  /** The next answer waits until release() is called. */
  const hold = () => {
    gate = new Promise<void>((r) => (open = r))
  }
  const release = () => {
    gate = undefined
    open?.()
  }
  const live = () => timers.filter((t) => t.live)
  const fire = () => {
    const t = live().at(-1)
    if (!t) throw new Error('no timer')
    t.live = false
    t.fn()
  }
  return { store, loads, sent, flags, next, live, fire, hold, release }
}

export const flush = async () => {
  for (let i = 0; i < 8; i++) await Promise.resolve()
}
