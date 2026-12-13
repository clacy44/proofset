import type { ActivityEntry } from '../activity/activityModel'
import { isActive } from '../activity/activityModel'

/** What an export says while a production of the same campaign is running: the creatives it reads may change under it. */
export const PRODUCTION_RUNNING_NOTE =
  'A production of this campaign is running. This export uses the creatives as they are now; export again when it has finished.'

/** Whether a production of this campaign is queued or running. Pictures and designs change no creative, so they are not counted. */
export const producingFor = (entries: readonly ActivityEntry[], campaignId: string): boolean =>
  entries.some((e) => e.item.job.kind === 'produce' && e.item.job.campaignId === campaignId && isActive(e.item.job))
