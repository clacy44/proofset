import { isProductionDone } from '../activity/isProductionDone'
import { useActivityEnded } from '../activity/activityContext'

/** Reads the campaign again when a production of it succeeds: the studio changed its creatives, whoever started the production. */
export function useReloadOnProduction(campaignId: string, reload: () => void): void {
  useActivityEnded((item) => {
    if (isProductionDone(item, campaignId)) reload()
  })
}
