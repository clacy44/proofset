import { useEffect, useRef } from 'react'
import { listJobs } from '../api/jobs'
import type { JobSummary } from '../api/types'
import { findActiveJob } from '../jobs/jobView'
import { whenMissing } from '../shared/whenMissing'
import { jobHasPurpose, type Purpose } from './generateModel'

/** The picture job of this product and purpose that is running, as the studio lists the campaign's jobs; undefined when none is. */
export function runningPictureJob(
  jobs: readonly JobSummary[],
  productId: string,
  purpose: Purpose
): string | undefined {
  const active = findActiveJob(jobs, 'generateHero')
  return active && active.request?.productId === productId && jobHasPurpose(active.request, purpose)
    ? active.id
    : undefined
}

/**
 * The job the panel follows when it opens without having started one. A job the person was taken back to (a notice or a row of the
 * activity list) wins, whatever its status; without one the rule is the old one: a picture job of this product and purpose that is
 * running.
 */
export function jobToAttach(
  resumeJobId: string | undefined,
  jobs: readonly JobSummary[],
  productId: string,
  purpose: Purpose
): string | undefined {
  return resumeJobId ?? runningPictureJob(jobs, productId, purpose)
}

export interface AttachedJobInput {
  campaignId: string
  productId: string
  purpose: Purpose
  /** A job a notice or a row of the activity list took the person back to: followed running or ended. Given for one render, then cleared. */
  resumeJobId?: string
  /** Follow this job. */
  onJob: (jobId: string) => void
}

/**
 * Makes the panel follow a job it did not start: the pictures being made when the sheet opens (a reload, or coming back to the
 * screen), and the job a notice or a row of the activity list took the person back to, still running or ended.
 */
export function useAttachedJob({ campaignId, productId, purpose, resumeJobId, onJob }: AttachedJobInput): void {
  const latest = useRef(onJob)
  latest.current = onJob
  const attached = useRef(false)
  useEffect(() => {
    if (attached.current) return
    let alive = true
    whenMissing(listJobs(campaignId), []).then(
      (jobs) => {
        const id = alive && !attached.current ? runningPictureJob(jobs, productId, purpose) : undefined
        if (!id) return
        attached.current = true
        latest.current(id)
      },
      () => undefined
    )
    return () => {
      alive = false
    }
  }, [campaignId, productId, purpose])
  // What the person asked for wins over whatever the list of jobs says is running.
  useEffect(() => {
    if (!resumeJobId) return
    attached.current = true
    latest.current(resumeJobId)
  }, [resumeJobId])
}
