import { useEffect, useRef, useState } from 'react'
import { useActivity } from '../activity/activityContext'
import { useResumeIntent } from '../activity/useResumeIntent'
import { getJob, listJobs } from '../api/jobs'
import type { JobSummary } from '../api/types'
import { findActiveJob } from '../jobs/jobView'
import { exportPath } from '../shared/paths'
import { useLoad } from '../shared/useLoad'
import { whenMissing } from '../shared/whenMissing'
import { requestTitle } from './exportModel'

/** The export that is running, as the studio lists the campaign's jobs, with the header its card gets; undefined when none is. */
export function exportToFollow(jobs: readonly JobSummary[] | undefined): { id: string; title: string } | undefined {
  const active = jobs ? findActiveJob(jobs, 'export') : undefined
  return active ? { id: active.id, title: requestTitle(active.request) } : undefined
}

/** Whether a job the person was taken back to needs showing: it is an export, and it is not the one the card already holds. */
export const exportToShow = (job: { id: string; kind: string }, current: string | undefined): boolean =>
  job.kind === 'export' && job.id !== current

/** The export a delivery job was for, when the job is a delivery: where a notice about the delivery takes the person (the row of that export). */
export const deliveredExportOf = (job: Pick<JobSummary, 'kind' | 'request'>): string | undefined => {
  const id = job.request.exportId
  return job.kind === 'deliver' && typeof id === 'string' && id.length > 0 ? id : undefined
}

export interface AttachedExport {
  /** The job a notice or a row of the activity list took the person back to: its card takes the focus when it appears. */
  resumedJobId: string | undefined
  /** The export a delivery notice took the person to: its row is opened and takes the focus. Undefined otherwise. */
  revealedExportId: string | undefined
  /** An export was started here: the activity layer is told where from, so a notice can bring the person back. */
  started: (jobId: string) => void
}

/**
 * The export card follows an export it did not start: one that was running when the screen opened (a reload, or coming back to the
 * page), and one a notice or a row of the activity list took the person back to, running or ended. A delivery's notice names the
 * export the delivery was for, and that export's row is opened.
 */
export function useAttachedExport(
  campaignId: string,
  current: string | undefined,
  attach: (jobId: string, title: string) => void
): AttachedExport {
  const activity = useActivity()
  const intent = useResumeIntent(['exportPage'])
  const jobs = useLoad((signal) => whenMissing(listJobs(campaignId, { signal }), []), [campaignId])
  const attached = useRef(false)
  const latest = useRef({ current, attach })
  latest.current = { current, attach }
  const [resumedJobId, setResumedJobId] = useState<string>()
  const [revealedExportId, setRevealedExportId] = useState<string>()

  useEffect(() => {
    if (attached.current || !jobs.data) return
    attached.current = true
    const active = exportToFollow(jobs.data)
    if (active) latest.current.attach(active.id, active.title)
  }, [jobs.data])

  useEffect(() => {
    if (!intent) return
    // What the person asked for wins over whatever the list of jobs says is running.
    attached.current = true
    getJob(intent.jobId).then(
      (job) => {
        setRevealedExportId(deliveredExportOf(job))
        if (!exportToShow(job, latest.current.current)) return
        setResumedJobId(job.id)
        latest.current.attach(job.id, requestTitle(job.request))
      },
      () => undefined
    )
  }, [intent])

  return {
    resumedJobId,
    revealedExportId,
    started: (jobId) => activity?.started(jobId, { surface: 'exportPage', path: exportPath(campaignId) })
  }
}
