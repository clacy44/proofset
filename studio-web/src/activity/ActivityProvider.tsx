import { useEffect, useState, type ReactNode } from 'react'
import { realDeps } from './activityDeps'
import { ActivityChrome } from './ActivityChrome'
import { ActivityContext } from './activityContext'
import { ActivityStore } from './activityStore'

export { useActivity, useActivityEnded, useActivityState, useActivityWatch } from './activityContext'

export interface ActivityProviderProps {
  children: ReactNode
  /** A store of the caller's own (a test's, with fake calls); the real one is made when none is given. */
  store?: ActivityStore
}

/**
 * The one place that knows about all the studio's background work. It starts one store with the real API, stops it with the page, asks again
 * when the page becomes visible, and draws the notices and the live region beside the screen.
 */
export function ActivityProvider({ children, store: given }: ActivityProviderProps) {
  const [store] = useState(() => given ?? new ActivityStore(realDeps()))
  useEffect(() => {
    store.start()
    const onVisible = () => store.visibilityChanged()
    document.addEventListener('visibilitychange', onVisible)
    return () => {
      document.removeEventListener('visibilitychange', onVisible)
      store.stop()
    }
  }, [store])
  return (
    <ActivityContext.Provider value={store}>
      {children}
      <ActivityChrome />
    </ActivityContext.Provider>
  )
}
