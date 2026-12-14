import { useCallback, useEffect, useRef, useState, type DependencyList } from 'react'
import { isAbortError } from '../api/http'

export interface Loaded<T> {
  data: T | undefined
  error: Error | undefined
  /** True until the first answer arrives, and again while a reload runs without data. */
  loading: boolean
  /**
   * How many requests have ended with an answer or a failure (one that was overtaken or aborted is not counted): a caller that asked for
   * a reload knows it is over, whichever way it ended, when this is larger than it was.
   */
  settled: number
  /** Fetches again; the data stays on screen until the answer replaces it. */
  reload: () => void
  /** Replaces the data without a request, for an answer the caller already holds. */
  set: (data: T) => void
}

/** Runs a request when the dependencies change, drops the answer of a request that was overtaken, and aborts it. */
export function useLoad<T>(load: (signal: AbortSignal) => Promise<T>, deps: DependencyList): Loaded<T> {
  const [data, setData] = useState<T | undefined>(undefined)
  const [error, setError] = useState<Error | undefined>(undefined)
  const [loading, setLoading] = useState(true)
  const [tick, setTick] = useState(0)
  const [settled, setSettled] = useState(0)
  const loadRef = useRef(load)
  loadRef.current = load

  useEffect(() => {
    const ctl = new AbortController()
    setLoading(true)
    loadRef
      .current(ctl.signal)
      .then((d) => {
        if (ctl.signal.aborted) return
        setData(d)
        setError(undefined)
        setLoading(false)
        setSettled((n) => n + 1)
      })
      .catch((e: unknown) => {
        if (ctl.signal.aborted || isAbortError(e)) return
        setError(e instanceof Error ? e : new Error(String(e)))
        setLoading(false)
        setSettled((n) => n + 1)
      })
    return () => ctl.abort()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, tick])

  const reload = useCallback(() => setTick((n) => n + 1), [])
  const set = useCallback((d: T) => setData(d), [])
  return { data, error, loading, settled, reload, set }
}
