/*
 * The shapes of the activity feed (GET /api/activity and the three calls that mark its jobs). They live apart from types.ts,
 * which is already very long. A job's events in an item are the ones newer than the position the page asked for.
 */
import type { GeneratePurpose, Job } from './types'

/** The places a job can be started from: the page records one per job so a notice can take the person back to it. */
export const JOB_SURFACES = [
  'campaignCreatives',
  'briefDesign',
  'matrixDesign',
  'editorDesign',
  'picturesSheet',
  'editorReplace',
  'editorAdd',
  'exportPage'
] as const
export type JobSurface = (typeof JOB_SURFACES)[number]

/** Which picture of a product a sheet makes: the product alone, or its backdrop. */
export type JobWell = 'product' | 'backdrop'

/** Where a job was started from. `path` is an address inside the app, under the job's own campaign. */
export interface JobOrigin {
  surface: JobSurface
  path: string
  /** The image layer a replacement is for: only on 'editorReplace'. */
  layerId?: string
  /** What the pictures are for: on 'picturesSheet', 'editorReplace' and 'editorAdd'. */
  purpose?: GeneratePurpose
  /** On 'picturesSheet' only. */
  well?: JobWell
}

/** One job of the feed with what the studio knows around it. */
export interface ActivityItem {
  job: Job
  /** Absent when the campaign no longer exists. */
  campaignName?: string
  /** Picture jobs: the name of the product they are for. */
  subject?: string
  origin?: JobOrigin
  /** False for a job that is still active; true once the person has seen how it ended, and for a job they cancelled. */
  seen: boolean
}

export interface ActivityPage {
  items: ActivityItem[]
}
