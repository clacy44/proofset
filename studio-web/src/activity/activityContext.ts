import { createContext, useContext, useEffect, useRef, useSyncExternalStore } from 'react'
import type { ActivityItem } from '../api/activityTypes'
import type { ActivityState, ActivityStore } from './activityStore'

export const ActivityContext = createContext<ActivityStore | undefined>(undefined)

/** The store, or undefined where there is no provider (a screen or a test rendered without one keeps working). */
export const useActivity = (): ActivityStore | undefined => useContext(ActivityContext)

const NOTHING: ActivityState = { loaded: false, entries: [], noticeIds: [], cancelling: [] }
const NO_SUBSCRIPTION = () => () => undefined

/** A piece of the state. The selector must return the same value for the same state (a field, not a new array). */
export function useActivityState<T>(selector: (state: ActivityState) => T): T {
  const store = useActivity()
  return useSyncExternalStore(
    store ? store.subscribe : NO_SUBSCRIPTION,
    () => selector(store ? store.getState() : NOTHING),
    () => selector(NOTHING)
  )
}

/** While `visible`, tells the activity layer that this surface is showing the job: one that ends in front of the person raises no notice. */
export function useActivityWatch(jobId: string | undefined, visible: boolean): void {
  const store = useActivity()
  useEffect(() => {
    if (!store || !jobId || !visible) return
    return store.watch(jobId)
  }, [store, jobId, visible])
}

/** Calls `fn` with every job that goes from active to ended. */
export function useActivityEnded(fn: (item: ActivityItem) => void): void {
  const store = useActivity()
  const latest = useRef(fn)
  latest.current = fn
  useEffect(() => store?.onEnded((item) => latest.current(item)), [store])
}
