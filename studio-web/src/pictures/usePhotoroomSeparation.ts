import { useEffect, useMemo, useRef, useState } from 'react'
import { getAssetUsage } from '../api/assets'
import { isApiError } from '../api/http'
import { separateWithPhotoroom } from '../api/photoroom'
import type { Job, JobSummary } from '../api/types'
import { errorText } from '../shared/errors'
import { documentCount } from './generateModel'
import { runningSeparations, separationLine, separationResultOf } from './photoroomModel'
import type { SplitResult } from './useSplit'

/** The job card of a product's separation: the job, and whether it has ended. */
export interface SeparationCard {
  jobId: string
  ended: boolean
}

/** What a start tells the screen as it goes. */
export interface SeparationSink {
  /** The product whose start request is on its way; undefined when none is. */
  starting: (productId: string | undefined) => void
  started: (productId: string, jobId: string) => void
  failed: (productId: string, message: string) => void
  /** The studio holds a job the screen may not know: read the list of jobs again. */
  jobsChanged: () => void
}

/**
 * Starts the separation of one product's flat picture with Photoroom. One start runs at a time: a second call while one is on its way
 * sends nothing. A refusal comes back as the studio's sentence; "already separating" also asks for the jobs again, so the job that runs shows.
 */
export function separationStarter(campaignId: string, sink: SeparationSink): (productId: string) => Promise<void> {
  let pending = false
  return async (productId) => {
    if (pending) return
    pending = true
    sink.starting(productId)
    try {
      const { jobId } = await separateWithPhotoroom(campaignId, productId)
      sink.started(productId, jobId)
    } catch (e) {
      sink.failed(productId, errorText(e))
      if (isApiError(e) && e.code === 'already_separating') sink.jobsChanged()
    } finally {
      pending = false
      sink.starting(undefined)
    }
  }
}

/** The notice of a separation that succeeded: who cut the product out, where the backdrop came from, and how many creatives need review again. */
export async function separatedNotice(job: Job): Promise<Extract<SplitResult, { kind: 'done' }> | undefined> {
  const result = job.status === 'succeeded' ? separationResultOf(job.result) : undefined
  const productId = job.request.productId
  if (!result || typeof productId !== 'string') return undefined
  const creatives = await getAssetUsage(result.productAssetId).then(
    (usage) => documentCount(usage),
    () => undefined
  )
  return { kind: 'done', productId, creatives, line: separationLine(result) }
}

/** A start that the studio refused, or that could not be made. */
export interface SeparationError {
  productId: string
  message: string
}

export interface PhotoroomSeparation {
  /** The product whose start request is on its way. */
  starting: string | undefined
  /** The card of each product whose separation runs or has ended and not been dismissed. */
  cards: Readonly<Record<string, SeparationCard>>
  error: SeparationError | undefined
  start: (productId: string) => void
  /** The job of this product has ended. */
  finish: (productId: string) => void
  /** The card of this product steps aside. */
  dismiss: (productId: string) => void
}

/**
 * The separations of one campaign's products with Photoroom: the start, the card of each running job, and what a refusal said. A job that
 * runs when the screen is read (after a reload, say) gets its card again.
 */
export function usePhotoroomSeparation(
  campaignId: string,
  jobs: readonly JobSummary[] | undefined,
  reloadJobs: () => void
): PhotoroomSeparation {
  const [starting, setStarting] = useState<string>()
  const [cards, setCards] = useState<Readonly<Record<string, SeparationCard>>>({})
  const [error, setError] = useState<SeparationError>()
  const dismissed = useRef(new Set<string>())
  const reload = useRef(reloadJobs)
  reload.current = reloadJobs

  const starter = useMemo(
    () =>
      separationStarter(campaignId, {
        starting: (productId) => {
          setStarting(productId)
          if (productId) setError(undefined)
        },
        started: (productId, jobId) => {
          setCards((held) => ({ ...held, [productId]: { jobId, ended: false } }))
          reload.current()
        },
        failed: (productId, message) => setError({ productId, message }),
        jobsChanged: () => reload.current()
      }),
    [campaignId]
  )

  useEffect(() => {
    const running = runningSeparations(jobs).filter((r) => !dismissed.current.has(r.jobId))
    setCards((held) => {
      const fresh = running.filter((r) => held[r.productId] === undefined)
      return fresh.length === 0
        ? held
        : { ...held, ...Object.fromEntries(fresh.map((r) => [r.productId, { jobId: r.jobId, ended: false }])) }
    })
  }, [jobs])

  const finish = (productId: string) =>
    setCards((held) => (held[productId] ? { ...held, [productId]: { ...held[productId], ended: true } } : held))
  const dismiss = (productId: string) =>
    setCards((held) => {
      const card = held[productId]
      if (!card) return held
      dismissed.current.add(card.jobId)
      return Object.fromEntries(Object.entries(held).filter(([id]) => id !== productId))
    })

  return { starting, cards, error, start: (productId) => void starter(productId), finish, dismiss }
}

/** The card of a product is waiting on a job that has not ended. */
export const separating = (card: SeparationCard | undefined): boolean => card !== undefined && !card.ended
