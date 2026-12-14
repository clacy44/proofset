import { separateWithPhotoroom } from '../../api/photoroom'
import type { EditorSession } from '../session/session'
import { separateRefusal } from './pictureModel'

/** Why a separation did not happen: the studio could not cut the product out of the photograph, or something else stopped it. */
export type SeparateWhy = { kind: 'refused'; message: string } | { kind: 'failed'; message: string; stale: boolean }

/** The part of the editor's session a separation reads: what is unsaved is saved first. */
export type SeparateSession = Pick<EditorSession, 'flush' | 'getState' | 'hasUnsaved'>

/** Why a separation is read from the studio's refusal: the photograph that cannot be cut, a creative that is out of date, or any other stop. */
export function separateWhy(e: unknown): SeparateWhy {
  const out = separateRefusal(e)
  return out.kind === 'refused'
    ? { kind: 'refused', message: out.message }
    : { kind: 'failed', message: out.message, stale: out.kind === 'already' }
}

/**
 * Saves what is unsaved in this creative, so that no edit is lost when the sizes are built again. Answers why nothing may be separated when
 * the last change could not be saved, and nothing when all is saved.
 */
export async function unsavedWhy(session: SeparateSession): Promise<SeparateWhy | undefined> {
  await session.flush()
  const save = session.getState().save
  if (save.status === 'failed') {
    return {
      kind: 'failed',
      stale: false,
      message:
        'Nothing was separated, because your last change could not be saved' + (save.reason ? ': ' + save.reason : '.')
    }
  }
  if (session.hasUnsaved) {
    return {
      kind: 'failed',
      stale: false,
      message: 'Nothing was separated, because your last change is not saved yet. Finish it, then try again.'
    }
  }
  return undefined
}

/**
 * Starts the separation of a product with Photoroom once the creative is saved. Answers the job that was queued, or why none was: nothing is
 * sent to the studio when the creative cannot be saved first.
 */
export async function startPhotoroomSeparation(
  session: SeparateSession,
  campaignId: string,
  productId: string
): Promise<{ jobId: string } | { why: SeparateWhy }> {
  const unsaved = await unsavedWhy(session)
  if (unsaved) return { why: unsaved }
  try {
    const { jobId } = await separateWithPhotoroom(campaignId, productId)
    return { jobId }
  } catch (e) {
    return { why: separateWhy(e) }
  }
}
