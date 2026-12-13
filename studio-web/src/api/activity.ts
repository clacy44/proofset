/** The studio API: the activity feed, where jobs were started from, and what has been seen. */
import type { ActivityPage, JobOrigin } from './activityTypes'
import { type RequestOptions, request, seg } from './http'

/** The most jobs the feed accepts a position for (the studio runs at most this many at once). */
const MAX_SINCE = 8

/** "id:seq,id:seq": the last event held of each job. Undefined for none, so the query leaves it out. */
export function sinceParam(since: ReadonlyMap<string, number>): string | undefined {
  const pairs = [...since].slice(0, MAX_SINCE).map(([id, seq]) => id + ':' + Math.max(0, Math.floor(seq)))
  return pairs.length === 0 ? undefined : pairs.join(',')
}

/** Every active job and the ones that ended lately and were not cleared; an active job carries the events after `since`. */
export const getActivity = (since: ReadonlyMap<string, number> = new Map(), o: RequestOptions = {}) =>
  request<ActivityPage>('GET', '/api/activity', undefined, { ...o, query: { since: sinceParam(since), ...o.query } })

/** Records where a job was started from. Saying it again replaces it. */
export const putJobOrigin = (jobId: string, origin: JobOrigin, o?: RequestOptions) =>
  request<void>('PUT', '/api/jobs/' + seg(jobId) + '/origin', origin, o)

/** Marks ended jobs as seen (1 to 20 ids). Sent with keepalive, so leaving or reloading the page right after does not drop it. */
export const markJobsSeen = (jobIds: readonly string[], o?: RequestOptions) =>
  request<void>('POST', '/api/activity/seen', { jobIds }, { keepalive: true, ...o })

/** Clears ended jobs from the feed (1 to 20 ids). */
export const dismissJobs = (jobIds: readonly string[], o?: RequestOptions) =>
  request<void>('POST', '/api/activity/dismiss', { jobIds }, { keepalive: true, ...o })
