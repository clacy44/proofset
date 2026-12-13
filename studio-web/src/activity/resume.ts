/*
 * "Take me back to it": the router state a notice or a list row navigates with. It names the job and the surface that started it, and
 * the surface there takes it exactly once (useResumeIntent) and shows that job again, running or ended. It travels in the router's
 * state, never in the address, so a reload, Back or Forward never re-runs anything: the pattern of jobs/createFlow.ts.
 *
 * Pure functions: nothing here navigates or renders.
 */
import { JOB_SURFACES, type JobOrigin, type JobSurface, type JobWell } from '../api/activityTypes'
import type { GeneratePurpose } from '../api/types'

/** The router-state key that carries the intent. */
export const RESUME_KEY = 'resumeJob'

export interface ResumeIntent {
  jobId: string
  surface: JobSurface
  layerId?: string
  purpose?: GeneratePurpose
  well?: JobWell
}

export interface ResumeState {
  [RESUME_KEY]: ResumeIntent
}

export const resumeState = (intent: ResumeIntent): ResumeState => ({ [RESUME_KEY]: intent })

/** The intent a job's origin stands for. */
export const intentOf = (
  jobId: string,
  origin: Pick<JobOrigin, 'surface' | 'layerId' | 'purpose' | 'well'>
): ResumeIntent => {
  const intent: ResumeIntent = { jobId, surface: origin.surface }
  if (origin.layerId !== undefined) intent.layerId = origin.layerId
  if (origin.purpose !== undefined) intent.purpose = origin.purpose
  if (origin.well !== undefined) intent.well = origin.well
  return intent
}

const PURPOSES: readonly string[] = ['hero', 'product', 'background']
const WELLS: readonly string[] = ['product', 'backdrop']

/** The intent a navigation carried, or undefined: only an object whose resumeJob has a job id and a known surface counts. */
export function resumeOf(state: unknown): ResumeIntent | undefined {
  if (typeof state !== 'object' || state === null) return undefined
  const raw = (state as Record<string, unknown>)[RESUME_KEY]
  if (typeof raw !== 'object' || raw === null) return undefined
  const r = raw as Record<string, unknown>
  if (typeof r.jobId !== 'string' || r.jobId.length === 0) return undefined
  if (typeof r.surface !== 'string' || !(JOB_SURFACES as readonly string[]).includes(r.surface)) return undefined
  const intent: ResumeIntent = { jobId: r.jobId, surface: r.surface as JobSurface }
  if (typeof r.layerId === 'string' && r.layerId.length > 0) intent.layerId = r.layerId
  if (typeof r.purpose === 'string' && PURPOSES.includes(r.purpose)) intent.purpose = r.purpose as GeneratePurpose
  if (typeof r.well === 'string' && WELLS.includes(r.well)) intent.well = r.well as JobWell
  return intent
}
