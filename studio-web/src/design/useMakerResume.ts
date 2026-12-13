import { useCallback, useEffect, useRef, useState } from 'react'
import { useResumeIntent } from '../activity/useResumeIntent'
import type { ResumeIntent } from '../activity/resume'
import type { JobSurface } from '../api/activityTypes'

/** The two places the maker is opened from where it is not in the editor: the creatives pane's Design row and the brief's Design part. */
export type MakerSurface = Extract<JobSurface, 'matrixDesign' | 'briefDesign'>

/** The job a notice took the person back to, when it was meant for this surface; undefined for anything else. */
export const makerJobOf = (intent: ResumeIntent | undefined, surface: MakerSurface): string | undefined =>
  intent && intent.surface === surface ? intent.jobId : undefined

/**
 * A notice or a row of the activity list took the person back to the designs of this surface: the maker is opened (`show`) and
 * handed the job to show again, running or ended. The job id is given for one render and then put away, so asking for the same job
 * a second time reaches the maker again.
 */
export function useMakerResume(surface: MakerSurface, show: () => void): string | undefined {
  const intent = useResumeIntent([surface])
  const [jobId, setJobId] = useState<string>()
  const showRef = useRef(show)
  showRef.current = show
  const open = useCallback((id: string) => {
    showRef.current()
    setJobId(id)
  }, [])
  useEffect(() => {
    const id = makerJobOf(intent, surface)
    if (id) open(id)
  }, [intent, surface, open])
  // The maker's own effect, in the same commit, has taken the id by now.
  useEffect(() => {
    if (jobId) setJobId(undefined)
  }, [jobId])
  return jobId
}
