/** Builders of feed items for the tests of the activity layer. */
import type { ActivityItem, JobOrigin } from '../api/activityTypes'
import type { Job, JobEvent } from '../api/types'
import { foldJob } from '../jobs/jobView'
import type { ActivityEntry } from './activityModel'

export function mkJob(over: Partial<Job> = {}): Job {
  return {
    id: 'job1',
    kind: 'produce',
    campaignId: 'c1',
    status: 'running',
    request: {},
    createdAt: '2026-06-12T10:00:00Z',
    startedAt: '2026-06-12T10:00:02Z',
    events: [],
    ...over
  }
}

export interface ItemOver {
  job?: Partial<Job>
  /** Leave the key out for the default name; pass undefined for a campaign that no longer exists. */
  campaignName?: string | undefined
  subject?: string
  origin?: JobOrigin
  seen?: boolean
}

export function mkItem(over: ItemOver = {}): ActivityItem {
  const job = mkJob(over.job)
  const ended = job.status === 'succeeded' || job.status === 'failed' || job.status === 'cancelled'
  return {
    job,
    campaignName: 'campaignName' in over ? over.campaignName : 'Summer Refresh',
    subject: over.subject,
    origin: over.origin,
    seen: over.seen ?? !ended
  }
}

export const mkEntry = (over: ItemOver = {}, events: JobEvent[] = []): ActivityEntry => {
  const item = mkItem(over)
  return { item, events, view: foldJob(events, item.job.status, item.job.error) }
}

export const mkEvent = (seq: number, type = 'stageStarted', over: Partial<JobEvent> = {}): JobEvent => ({
  seq,
  at: '2026-06-12T10:00:05Z',
  type,
  message: type,
  ...over
})
