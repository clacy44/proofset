import type { JobStatus, JobSummary } from '../../api/types'
import type { BadgeStatus } from '../../ui'
import { jobTitle } from '../../pictures/generateModel'

/**
 * One name for a job, for every kind (ruling G3): "N creatives created" with the studio's own count of them ("No creatives
 * created" when it counted none, "Creatives created" for an old job that carries no count; by status first: "Creating
 * creatives" while it runs, "Create creatives" when it failed or was cancelled with no count), "Hero pictures" with the
 * product's name when the caller can give one (never its identifier, and none when the name is unknown), and "Export".
 */
export function jobLabel(
  j: Pick<JobSummary, 'kind' | 'request' | 'result'> & { status?: JobStatus },
  productName?: (id: string) => string
): string {
  // A revision starts from a design a person named; a fresh ask does not.
  if (j.kind === 'designLayout')
    return typeof j.request.fromLayoutId === 'string' && j.request.fromLayoutId.length > 0 ? 'Revise' : 'Redesign'
  if (j.kind === 'produce') {
    const built = typeof j.result?.built === 'number' ? j.result.built : undefined
    return built !== undefined && built > 0
      ? built + (built === 1 ? ' creative' : ' creatives') + ' created'
      : jobTitle(j, productName)
  }
  return jobTitle(j, productName)
}

/** The pill a job's status wears in a history: the same shape and colour on the campaign file and on Hero pictures (the word is jobStatusLabel's). */
const JOB_BADGES: Record<JobStatus, BadgeStatus> = {
  queued: 'processing',
  running: 'processing',
  succeeded: 'approved',
  failed: 'blocked',
  cancelled: 'archived'
}
export const jobBadge = (status: JobStatus): BadgeStatus => JOB_BADGES[status]
