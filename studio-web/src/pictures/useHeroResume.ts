import { useResumeIntent } from '../activity/useResumeIntent'
import { useGivenOnce } from '../activity/useGivenOnce'
import type { ResumeIntent } from '../activity/resume'
import type { Well } from './heroModel'

/** The job a notice took the person back to, when it was meant for the sheet of this well; undefined for anything else. */
export const heroJobOf = (intent: ResumeIntent | undefined, well: Well): string | undefined =>
  intent && intent.surface === 'picturesSheet' && intent.well === well ? intent.jobId : undefined

/**
 * A notice or a row of the activity list took the person back to the pictures of this well: the sheet is already open on it (the address
 * says so), and the job is handed to its panel for one render, so asking for the same job again reaches the panel again.
 */
export function useHeroResume(well: Well): string | undefined {
  const intent = useResumeIntent(['picturesSheet'])
  const given = useGivenOnce(heroJobOf(intent, well) ? intent : undefined)
  return heroJobOf(given, well)
}
