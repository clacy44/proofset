import type { ActivityItem } from '../api/activityTypes'

/** True for a production of the campaign that succeeded: what a screen reads again, because the studio changed the campaign's creatives. */
export const isProductionDone = (item: ActivityItem, campaignId: string): boolean =>
  item.job.kind === 'produce' && item.job.status === 'succeeded' && item.job.campaignId === campaignId
