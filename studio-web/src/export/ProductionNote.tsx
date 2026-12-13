import { useActivityState } from '../activity/activityContext'
import { Notice } from '../ui'
import { producingFor, PRODUCTION_RUNNING_NOTE } from './productionNoteModel'

/** A quiet note under the Export button while a production of the campaign is running. Nothing is drawn without the activity layer. */
export function ProductionNote({ campaignId }: { campaignId: string }) {
  const producing = useActivityState((s) => producingFor(s.entries, campaignId))
  return producing ? (
    <Notice tone="note" icon="layers">
      {PRODUCTION_RUNNING_NOTE}
    </Notice>
  ) : null
}
