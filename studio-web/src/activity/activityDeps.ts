import { cancelJob } from '../api/jobs'
import { dismissJobs, getActivity, markJobsSeen, putJobOrigin } from '../api/activity'
import type { ActivityDeps } from './activityStore'

/** The store wired to the studio's API, the page's timers and the page's visibility. */
export function realDeps(): ActivityDeps {
  return {
    load: (since) => getActivity(since),
    seen: (ids) => markJobsSeen(ids),
    dismiss: (ids) => dismissJobs(ids),
    origin: (jobId, origin) => putJobOrigin(jobId, origin),
    cancel: (jobId) => cancelJob(jobId),
    setTimer: (fn, ms) => window.setTimeout(fn, ms),
    clearTimer: (handle) => window.clearTimeout(handle as number),
    hidden: () => document.visibilityState === 'hidden'
  }
}
