import { useEffect, useMemo, useRef, useState } from 'react'
import { getAssetUsage } from '../api/assets'
import { isApiError } from '../api/http'
import { cutOutAgainWithPhotoroom, separateWithPhotoroom } from '../api/photoroom'
import type { Job, JobSummary } from '../api/types'
import { errorText } from '../shared/errors'
import { documentCount } from './generateModel'
import { PHOTOROOM_WORDS, runningSeparations, separationLine, separationResultOf } from './photoroomModel'
import type { SplitResult } from './useSplit'

/** The job card of a product's separation: the job, whether it was a cut-out again, and whether it has ended. */
export interface SeparationCard {
  jobId: string
  /** The job cuts a separated product out again; its titles follow this, not the product's present state. */
  again?: boolean
  ended: boolean
}

/** What a start tells the screen as it goes. */
export interface SeparationSink {
  /** The product whose start request is on its way; undefined when none is. */
  starting: (productId: string | undefined) => void
  started: (productId: string, jobId: string, again: boolean) => void
  failed: (productId: string, message: string) => void
  /** The studio holds a job the screen may not know: read the list of jobs again. */
  jobsChanged: () => void
}

/**
 * Starts the separation of one product's flat picture with Photoroom, or with `again` the cut-out again of a product the studio already
 * separated. One start runs at a time: a second call while one is on its way sends nothing. A refusal comes back as the studio's sentence;
 * "already separating" also asks for the jobs again, so the job that runs shows.
 */
export function separationStarter(
  campaignId: string,
  sink: SeparationSink
): (productId: string, again?: boolean) => Promise<void> {
  let pending = false
  return async (productId, again = false) => {
    if (pending) return
    pending = true
    sink.starting(productId)
    try {
      const { jobId } = await (again
        ? cutOutAgainWithPhotoroom(campaignId, productId)
        : separateWithPhotoroom(campaignId, productId))
      sink.started(productId, jobId, again)
    } catch (e) {
      sink.failed(productId, errorText(e))
      if (isApiError(e) && e.code === 'already_separating') sink.jobsChanged()
    } finally {
      pending = false
      sink.starting(undefined)
    }
  }
}

/**
 * The notice of a separation that succeeded: who cut the product out, where the backdrop came from, and how many creatives need
 * review again. The notice of a cut-out again has its own title.
 */
export async function separatedNotice(job: Job): Promise<Extract<SplitResult, { kind: 'done' }> | undefined> {
  const result = job.status === 'succeeded' ? separationResultOf(job.result) : undefined
  const productId = job.request.productId
  if (!result || typeof productId !== 'string') return undefined
  const creatives = await getAssetUsage(result.productAssetId).then(
    (usage) => documentCount(usage),
    () => undefined
  )
  const title = job.request.again === true ? { title: PHOTOROOM_WORDS.cutOutAgainDone } : {}
  return { kind: 'done', productId, creatives, line: separationLine(result), ...title }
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
  /** Starts the separation of this product, or with `again` the cut-out again of a product the studio separated. */
  start: (productId: string, again?: boolean) => void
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
        started: (productId, jobId, again) => {
          setCards((held) => ({ ...held, [productId]: { jobId, ...(again ? { again } : {}), ended: false } }))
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
        : {
            ...held,
            ...Object.fromEntries(
              fresh.map((r) => [r.productId, { jobId: r.jobId, ...(r.again ? { again: true } : {}), ended: false }])
            )
          }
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

  return {
    starting,
    cards,
    error,
    start: (productId, again = false) => void starter(productId, again),
    finish,
    dismiss
  }
}

/** The card of a product is waiting on a job that has not ended. */
export const separating = (card: SeparationCard | undefined): boolean => card !== undefined && !card.ended
