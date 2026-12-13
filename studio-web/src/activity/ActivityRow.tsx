import { Button, Icon, ProgressLine, Spinner } from '../ui'
import { counterText, fractionOf, elapsedMs } from '../jobs/jobView'
import {
  actionOf,
  agoText,
  clock,
  contextOf,
  fullSentenceOf,
  isActive,
  placeOf,
  sentenceOf,
  titleOf,
  type ActivityEntry
} from './activityModel'
import './activity.css'

function RowMark({ entry }: { entry: ActivityEntry }) {
  switch (entry.item.job.status) {
    case 'queued':
    case 'running':
      return <Spinner size={14} label="" />
    case 'succeeded':
      return <Icon name="check" size={14} className="act-ok" aria-hidden="true" />
    case 'failed':
      return <Icon name="warn" size={14} className="act-bad" aria-hidden="true" />
    case 'cancelled':
      return <i className="act-dash" aria-hidden="true" />
  }
}

export interface ActivityRowProps {
  entry: ActivityEntry
  now: number
  cancelling: boolean
  onOpen: (entry: ActivityEntry) => void
  onCancel: (jobId: string) => void
}

/** One job in the list: its title and where it is for, how far it has got or how it ended, and the way back to it. */
export function ActivityRow({ entry, now, cancelling, onOpen, onCancel }: ActivityRowProps) {
  const { item, view } = entry
  const job = item.job
  const active = isActive(job)
  const title = titleOf(item)
  const context = contextOf(item)
  const place = placeOf(item)
  const counter = view.counter
  const elapsed = elapsedMs(job, now)
  return (
    <li className="act-row" data-status={job.status}>
      <span className="act-row-mark">
        <RowMark entry={entry} />
      </span>
      <div className="act-row-main">
        <button
          type="button"
          className="act-open"
          disabled={!place}
          aria-label={place ? title + ', ' + context + '. ' + actionOf(item) : undefined}
          onClick={() => onOpen(entry)}
        >
          <span className="act-row-title">
            {!active && !item.seen ? <i className="act-dot" aria-hidden="true" /> : null}
            {title}
          </span>
          <span className="act-row-ctx">{context}</span>
          <span className="act-row-line" title={active ? undefined : fullSentenceOf(item, now)}>
            {active ? (
              <>
                {view.headline}
                {counter ? (
                  <>
                    {' '}
                    <span className="mono">{counterText(counter)}</span>
                  </>
                ) : null}
              </>
            ) : (
              sentenceOf(item, now)
            )}
          </span>
          <span className="act-row-meta mono">
            {active ? (elapsed === undefined ? '' : clock(elapsed)) : agoText(job.finishedAt, now)}
          </span>
        </button>
        {active ? <ProgressLine value={fractionOf(counter)} label={title} /> : null}
      </div>
      {active ? (
        <Button size="sm" variant="quiet" loading={cancelling} onClick={() => onCancel(job.id)}>
          Cancel
        </Button>
      ) : null}
    </li>
  )
}
