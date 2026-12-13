import { Button } from '../ui'
import { isActive, type ActivityEntry } from './activityModel'
import { ActivityRow } from './ActivityRow'
import './activity.css'

export const EMPTY_WORDS =
  'Nothing running. Work you start keeps going while you move around the studio, and shows here.'

export interface ActivityListProps {
  entries: readonly ActivityEntry[]
  now: number
  cancelling: readonly string[]
  onOpen: (entry: ActivityEntry) => void
  onCancel: (jobId: string) => void
  onClear: () => void
}

function Section({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <section className="act-section">
      <h3 className="act-section-h">{label}</h3>
      <ul className="act-rows">{children}</ul>
    </section>
  )
}

/** The panel that hangs from the indicator: what runs, then what finished lately. */
export function ActivityList({ entries, now, cancelling, onOpen, onCancel, onClear }: ActivityListProps) {
  const running = entries.filter((e) => isActive(e.item.job))
  const finished = entries.filter((e) => !isActive(e.item.job))
  const row = (e: ActivityEntry) => (
    <ActivityRow
      key={e.item.job.id}
      entry={e}
      now={now}
      cancelling={cancelling.includes(e.item.job.id)}
      onOpen={onOpen}
      onCancel={onCancel}
    />
  )
  return (
    <>
      <header className="act-head">
        <h2 className="act-head-title">Activity</h2>
        {finished.length > 0 ? (
          <Button size="sm" variant="quiet" onClick={onClear}>
            Clear finished
          </Button>
        ) : null}
      </header>
      {entries.length === 0 ? <p className="act-empty">{EMPTY_WORDS}</p> : null}
      {running.length > 0 ? <Section label="Running">{running.map(row)}</Section> : null}
      {finished.length > 0 ? <Section label="Finished">{finished.map(row)}</Section> : null}
    </>
  )
}
