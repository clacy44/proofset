import type { ResumeIntent } from '../../activity/resume'
import type { CreativeRef } from '../../api/http'
import type { Purpose } from '../../pictures/generateModel'
import { picturesPath } from '../../shared/paths'

/** What the editor does when a notice or a row of the activity list takes the person back to a job started in it. */
export type EditorResumeAction =
  | { kind: 'add'; purpose: Purpose; jobId: string }
  | { kind: 'replace'; layerId: string; purpose: Purpose; jobId: string }
  | { kind: 'design'; jobId: string }
  | { kind: 'missing'; message: string; actionLabel: string; path: string }

/** Said when the picture layer a sheet was opened for is not in the creative any more. */
export const LAYER_GONE = 'That picture layer is no longer in this creative.'

/** The Product pictures screen at the sheet the job belongs to: the product alone or the backdrop; the screen itself for a hero picture. */
const picturesPlace = (ref: CreativeRef, purpose: Purpose): string =>
  purpose === 'hero'
    ? picturesPath(ref.campaignId)
    : picturesPath(ref.campaignId, ref.productId, 'generate', purpose === 'product' ? 'product' : 'backdrop')

/**
 * The editor's answer to an intent. A picture added to the creative opens the Add sheet on the job; a replacement opens the sheet of
 * its layer, and when that layer is gone nothing opens and the person is offered the Product pictures screen instead; the designs open
 * the maker. The editor never changes the creative here: what the job made waits for a click, as everywhere.
 */
export function resumeAction(
  intent: ResumeIntent,
  ref: CreativeRef,
  hasImageLayer: (layerId: string) => boolean
): EditorResumeAction | undefined {
  switch (intent.surface) {
    case 'editorAdd':
      return { kind: 'add', purpose: intent.purpose === 'background' ? 'background' : 'hero', jobId: intent.jobId }
    case 'editorDesign':
      return { kind: 'design', jobId: intent.jobId }
    case 'editorReplace': {
      const purpose: Purpose = intent.purpose ?? 'hero'
      if (intent.layerId && hasImageLayer(intent.layerId))
        return { kind: 'replace', layerId: intent.layerId, purpose, jobId: intent.jobId }
      return {
        kind: 'missing',
        message: LAYER_GONE,
        actionLabel: 'Open Product pictures',
        path: picturesPlace(ref, purpose)
      }
    }
    default:
      return undefined
  }
}
