import { useRef, useEffect, useState } from 'react'
import { useActivity } from '../activity/activityContext'
import { listJobs, produce } from '../api/jobs'
import type { Job, JobSummary } from '../api/types'
import { forgetCandidates, forgetTemplates } from '../design/templateCatalog'
import { refusalOf, type Refusal } from '../pictures/generateModel'
import { campaignPath } from '../shared/paths'
import { whenMissing } from '../shared/whenMissing'
import { findActiveJob, findLastEnded } from './jobView'

/** What a production is started with, as the page knows it at that moment. */
export interface StartPlan {
  /** How many creatives it is started for (the number the step band shows): the card's "15 of 30". */
  total?: number
  /** The products whose chosen hero is a stand-in. When the studio refuses only for those, the person has already decided: it is started with stand-ins at once. */
  standIns?: readonly string[]
}

/**
 * Whether the studio's refusal ("no hero image exists for ...") is only about products whose chosen picture is a stand-in. A person who chose
 * "Use anyway" on a stand-in has decided, so nothing more is asked of them. False when a product with no picture at all is among them,
 * and false when the refusal names no product.
 */
export function refusedOnlyForStandIns(
  productIds: readonly string[] | undefined,
  standIns: readonly string[]
): boolean {
  return productIds !== undefined && productIds.length > 0 && productIds.every((id) => standIns.includes(id))
}

export interface Production {
  jobId: string | undefined
  /** The job as the studio holds it once it ended; the card stays until it is dismissed. */
  finished: Job | undefined
  /** The newest production that has ended (the one that ended here, else the newest the studio listed when the page opened; undefined when there is none): what it did about the design. */
  lastEnded: JobSummary | undefined
  starting: boolean
  refusal: Refusal | undefined
  /** A production is going now (this page started it, or found it running). */
  running: boolean
  /** The studio has been asked whether one is already running (and the answer is in): until then "running" may still turn true. */
  checked: boolean
  /** How many creatives this production was started for; undefined for one found running after a reload. */
  total: number | undefined
  /** Asks the studio to create every creative of the campaign. A provider is named only for stand-in pictures. */
  start: (provider?: string, plan?: StartPlan) => Promise<void>
  /** Shows a production that was started earlier (a notice or the activity list took the person back to it), whether it still runs or has ended. */
  attach: (jobId: string) => void
  dismiss: () => void
  /** Puts away the studio's refusal (the sheet or the notice that showed it). */
  clearRefusal: () => void
  onFinished: (job: Job) => void
}

/**
 * Creating the creatives of a campaign: the studio's production (hero pictures it needs, the creatives, their review),
 * followed as one job. A production that is already running when the page opens is followed again.
 */
export function useProduction(campaignId: string, onEnded: () => void): Production {
  const [jobId, setJobId] = useState<string>()
  const [finished, setFinished] = useState<Job>()
  const [starting, setStarting] = useState(false)
  const [refusal, setRefusal] = useState<Refusal>()
  const [checked, setChecked] = useState(false)
  const [total, setTotal] = useState<number>()
  const [lastEnded, setLastEnded] = useState<JobSummary>()
  const ended = useRef(onEnded)
  ended.current = onEnded
  const activity = useActivity()
  const shown = useRef(jobId)
  shown.current = jobId

  useEffect(() => {
    let alive = true
    whenMissing(listJobs(campaignId), []).then(
      (jobs) => {
        if (!alive) return
        const active = findActiveJob(jobs, 'produce')
        if (active) setJobId((now) => now ?? active.id)
        setLastEnded(findLastEnded(jobs, 'produce'))
        setChecked(true)
      },
      () => {
        if (alive) setChecked(true)
      }
    )
    return () => {
      alive = false
    }
  }, [campaignId])

  return {
    jobId,
    finished,
    lastEnded,
    starting,
    refusal,
    running: jobId !== undefined && finished === undefined,
    checked,
    total,
    start: async (provider, plan) => {
      setStarting(true)
      setRefusal(undefined)
      setFinished(undefined)
      setTotal(plan?.total)
      try {
        let asked = provider
        for (;;) {
          try {
            const out = await produce(campaignId, asked ? { provider: asked } : {})
            activity?.started(out.jobId, { surface: 'campaignCreatives', path: campaignPath(campaignId) })
            setJobId(out.jobId)
            return
          } catch (e) {
            const refused = refusalOf(e)
            // The studio will not use a stand-in unless it is told to, and a stand-in the person chose is not a question: ask again, once, with it.
            if (!asked && refusedOnlyForStandIns(refused.productIds, plan?.standIns ?? [])) {
              asked = 'placeholder'
              continue
            }
            setJobId(undefined)
            setRefusal(refused)
            return
          }
        }
      } finally {
        setStarting(false)
      }
    },
    attach: (id) => {
      // The card is already showing this job: it has said, or will say, how it ended; showing it again would start it over.
      if (shown.current === id) return
      setFinished(undefined)
      setJobId(id)
    },
    dismiss: () => {
      setJobId(undefined)
      setFinished(undefined)
      setRefusal(undefined)
    },
    clearRefusal: () => setRefusal(undefined),
    onFinished: (job) => {
      setFinished(job)
      setLastEnded(job)
      // The designs the production made or chose are the campaign's now: the lists of designs are read again, wherever they are shown.
      forgetTemplates(campaignId)
      forgetCandidates(campaignId)
      ended.current()
    }
  }
}
