import type { ActivityItem } from '../api/activityTypes'
import type { Job, JobEvent } from '../api/types'
import { ActivityList } from '../activity/ActivityList'
import { ActivityNotice } from '../activity/ActivityNotice'
import { ActivityPill } from '../activity/ActivityPill'
import { pillOf, type ActivityEntry } from '../activity/activityModel'
import { foldJob } from '../jobs/jobView'
import { Part, Row } from './parts'
import '../activity/activity.css'

/* Fixed items, no network: the activity indicator, its list and its notices in every state. */
const NOW = Date.parse('2026-06-12T10:00:00Z')
const at = (secondsAgo: number): string => new Date(NOW - secondsAgo * 1000).toISOString()

function event(seq: number, type: string, message: string, stage?: string, data?: Job['request']): JobEvent {
  return { seq, at: at(60 - seq), type, message, stage, data }
}

function entry(
  id: string,
  kind: Job['kind'],
  status: Job['status'],
  extra: Partial<Job> & Pick<ActivityItem, 'seen'> & { campaignName?: string; subject?: string },
  events: JobEvent[] = []
): ActivityEntry {
  const { seen, campaignName = 'Summer Refresh', subject, ...job } = extra
  const item: ActivityItem = {
    job: {
      id,
      kind,
      status,
      campaignId: 'summer',
      request: {},
      createdAt: at(120),
      startedAt: at(100),
      events: [],
      ...job
    },
    campaignName,
    subject,
    seen
  }
  return { item, events, view: foldJob(events, status, item.job.error) }
}

const creating = entry('j1', 'produce', 'running', { seen: false }, [
  event(1, 'started', 'Started'),
  event(2, 'stageStarted', 'Creating and checking the creatives', 'composeAndCheck'),
  event(3, 'creativeDone', 'Done', 'composeAndCheck', { index: 12, total: 40 })
])
const designing = entry('j2', 'designLayout', 'running', { seen: false, startedAt: at(40) }, [
  event(1, 'started', 'Started'),
  event(2, 'stageStarted', 'Asking for designs', 'ask')
])
const pictures = entry('j3', 'generateHero', 'succeeded', {
  seen: false,
  request: { purpose: 'background', productId: 'tonic' },
  result: { assetIds: ['a', 'b', 'c', 'd'] },
  finishedAt: at(80),
  subject: 'Larkwell Tonic'
})
const designs = entry('j4', 'designLayout', 'succeeded', {
  seen: true,
  result: { layoutIds: ['l1', 'l2', 'l3'] },
  startedAt: at(1925),
  finishedAt: at(1800)
})
const stopped = entry('j5', 'export', 'failed', {
  seen: false,
  error: 'The export folder could not be written. Free some space on the disk, then export again.',
  finishedAt: at(300)
})
const cancelled = entry('j6', 'produce', 'cancelled', { seen: true, finishedAt: at(7200) })
const created = entry('j7', 'produce', 'succeeded', {
  seen: false,
  result: { built: 12 },
  startedAt: at(228),
  finishedAt: at(120)
})

const none: ActivityEntry[] = []
const states: [string, ActivityEntry[]][] = [
  ['Idle', none],
  ['One running', [creating]],
  ['Several running', [creating, designing]],
  ['Ready', [pictures]],
  ['Stopped', [stopped]],
  ['Running and ready', [designing, pictures]]
]

/** The activity indicator, its list and its notices, from fixed items. */
export function DevActivity() {
  return (
    <Part
      id="activity"
      title="Activity"
      note="The indicator, its list and its notices: one compact row each, stacked at the bottom left above the status bar, the newest nearest the corner"
    >
      <Row label="Indicator">
        {states.map(([label, entries]) => (
          <span key={label} title={label}>
            <ActivityPill pill={pillOf(entries)} open={false} onClick={() => undefined} />
          </span>
        ))}
      </Row>
      <div className="dev-act">
        <div className="dev-act-list">
          <ActivityList
            entries={[creating, designing, pictures, stopped, designs, cancelled]}
            now={NOW}
            cancelling={[]}
            onOpen={() => undefined}
            onCancel={() => undefined}
            onClear={() => undefined}
          />
        </div>
        <div className="dev-act-notices">
          <ActivityNotice entry={created} now={NOW} onShow={() => undefined} onDismiss={() => undefined} />
          <ActivityNotice entry={stopped} now={NOW} onShow={() => undefined} onDismiss={() => undefined} />
        </div>
      </div>
    </Part>
  )
}
