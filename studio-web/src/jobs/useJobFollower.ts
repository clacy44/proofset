import { useCallback, useEffect, useRef, useState } from 'react'
import { cancelJob, getJob } from '../api/jobs'
import { isApiError } from '../api/http'
import { subscribeJob, type JobSubscription } from '../api/sse'
import type { Job, JobEvent } from '../api/types'
import { errorText } from '../shared/errors'
import { isFinishedStatus, lastSeq, mergeEvents } from './jobView'

/** How the page hears about the job: the live stream, or (when the stream gives up) asking now and then. */
export type Connection = 'connecting' | 'live' | 'polling' | 'over'

export interface JobFollower {
  /** The job as the server last sent it; undefined until the first answer. */
  job: Job | undefined
  /** Every event received, in order, each once. */
  events: readonly JobEvent[]
  connection: Connection
  /** The job could not be read at all (not found, server gone). */
  error: string | undefined
  /** Asks the server to stop the job; resolves to a sentence when it could not. */
  cancel: () => Promise<string | undefined>
  cancelling: boolean
}

const POLL_MS = 1500

/**
 * Follows one job: reads it, replays its recorded events, then listens for the live ones until the server
 * says it is over. Starting from a job that already ended just shows it. `onFinished` is called once with
 * the finished job (also for a job that had ended before the page looked).
 */
export function useJobFollower(jobId: string, onFinished?: (job: Job) => void): JobFollower {
  const [job, setJob] = useState<Job>()
  const [events, setEvents] = useState<readonly JobEvent[]>([])
  const [connection, setConnection] = useState<Connection>('connecting')
  const [error, setError] = useState<string>()
  const [cancelling, setCancelling] = useState(false)
  const finished = useRef(onFinished)
  finished.current = onFinished
  const settleRef = useRef<(j: Job) => void>(() => undefined)

  useEffect(() => {
    let alive = true
    let reported = false
    let sub: JobSubscription | undefined
    let poll: number | undefined
    setJob(undefined)
    setEvents([])
    setError(undefined)
    setConnection('connecting')

    const settle = (j: Job) => {
      if (!alive) return
      setJob(j)
      setEvents((held) => mergeEvents(held, j.events))
      if (isFinishedStatus(j.status)) {
        window.clearInterval(poll)
        setConnection('over')
        if (!reported) {
          reported = true
          finished.current?.(j)
        }
      }
    }
    settleRef.current = settle
    const refresh = () => getJob(jobId).then(settle)
    const startPolling = () => {
      if (poll !== undefined || !alive) return
      setConnection('polling')
      poll = window.setInterval(() => void refresh().catch(() => undefined), POLL_MS)
    }

    getJob(jobId)
      .then((j) => {
        if (!alive) return
        settle(j)
        if (isFinishedStatus(j.status)) return
        const after = lastSeq(j.events)
        sub = subscribeJob(
          jobId,
          (e) => {
            if (alive) setEvents((held) => mergeEvents(held, [e]))
          },
          {
            afterSeq: after >= 0 ? after : undefined,
            onState: (s) => {
              if (alive && s === 'open') setConnection('live')
            },
            onEnd: () => void refresh().catch((e: unknown) => alive && setError(errorText(e))),
            onError: startPolling
          }
        )
      })
      .catch((e: unknown) => {
        if (alive) setError(errorText(e))
      })

    return () => {
      alive = false
      sub?.close()
      window.clearInterval(poll)
    }
  }, [jobId])

  const cancel = useCallback(async (): Promise<string | undefined> => {
    setCancelling(true)
    try {
      settleRef.current(await cancelJob(jobId))
      return undefined
    } catch (e) {
      // 409 job_finished: it ended while the button was pressed. Read it again so the page shows how it ended.
      if (isApiError(e) && e.code === 'job_finished') {
        await getJob(jobId).then(
          (j) => settleRef.current(j),
          () => undefined
        )
        return undefined
      }
      return errorText(e)
    } finally {
      setCancelling(false)
    }
  }, [jobId])

  return { job, events, connection, error, cancel, cancelling }
}
