import { useActivityEnded } from '../../activity/activityContext'
import { isProductionDone } from '../../activity/isProductionDone'
import type { ActivityItem } from '../../api/activityTypes'
import type { EditorSession, SessionNotice } from '../session/session'

/** What the person is told when the studio's copy of the open creative replaces theirs. */
export const PRODUCTION_UPDATED: SessionNotice = {
  tone: 'info',
  text: 'The production updated this creative. Its undo history starts again.'
}

/**
 * What the editor does when a job ends: a production of its campaign that succeeded may have rebuilt this creative, so the session
 * adopts the studio's copy when it is newer and nothing of the person's is waiting. Any other job changes no creative.
 */
export async function refreshAfterJob(
  session: Pick<EditorSession, 'adoptServer'>,
  campaignId: string,
  item: ActivityItem
): Promise<boolean> {
  if (!isProductionDone(item, campaignId)) return false
  try {
    return await session.adoptServer(PRODUCTION_UPDATED)
  } catch {
    // The studio could not be read now: the next save finds out, as it did before.
    return false
  }
}

/** Keeps the open creative current while a production of its campaign runs in the background. */
export function useProductionRefresh(session: EditorSession, campaignId: string): void {
  useActivityEnded((item) => void refreshAfterJob(session, campaignId, item))
}
