import { useState } from 'react'
import { urls } from '../api/http'
import { Button, cx, Icon, type IconName } from '../ui'
import {
  actionOf,
  contextOf,
  firstPictureOf,
  fullSentenceOf,
  placeOf,
  sentenceOf,
  titleOf,
  type ActivityEntry
} from './activityModel'
import './activity.css'

/** The mark at the left of a notice: the first picture a picture job made, else a round mark for the kind of work. */
function NoticeMark({ entry }: { entry: ActivityEntry }) {
  const job = entry.item.job
  const picture = firstPictureOf(job)
  if (picture) return <img className="act-pic" src={urls.assetThumbnail(picture)} alt="" decoding="async" />
  const failed = job.status === 'failed'
  const icon: IconName = failed
    ? 'warn'
    : job.kind === 'designLayout'
      ? 'spark'
      : job.kind === 'produce'
        ? 'layers'
        : job.kind === 'generateHero'
          ? 'image'
          : 'check'
  return (
    <span className={cx('act-mark', failed && 'is-failed')} aria-hidden="true">
      <Icon name={icon} size={16} />
    </span>
  )
}

export interface ActivityNoticeProps {
  entry: ActivityEntry
  now: number
  onShow: (entry: ActivityEntry) => void
  onDismiss: (jobId: string) => void
}

/** One notice, two compact rows: the mark, the title and the close; then the place with how long it took, and the action. What finished, for which campaign, and the one action that takes the person back to it. It never takes the focus. */
export function ActivityNotice({ entry, now, onShow, onDismiss }: ActivityNoticeProps) {
  const [pressed, setPressed] = useState(false)
  const { item } = entry
  const id = 'act-notice-' + item.job.id
  const failed = item.job.status === 'failed'
  const place = placeOf(item)
  return (
    <article
      className={cx('act-notice', failed && 'is-failed')}
      aria-labelledby={id}
      onKeyDown={(e) => {
        if (e.key === 'Escape') onDismiss(item.job.id)
      }}
    >
      <NoticeMark entry={entry} />
      <div className="act-body">
        <h3 className="act-title" id={id}>
          {titleOf(item)}
        </h3>
      </div>
      <div className="act-foot">
        {/* One line: the place, or for a job that stopped the server's sentence; the whole text is the title. The time is in the list. */}
        <p
          className={failed ? 'act-sub act-line' : 'act-sub act-ctx'}
          title={failed ? fullSentenceOf(item, now) : contextOf(item)}
        >
          {failed ? sentenceOf(item, now) : contextOf(item)}
        </p>
        {place ? (
          <Button
            size="sm"
            variant={failed ? 'secondary' : 'primary'}
            disabled={pressed}
            onClick={() => {
              setPressed(true)
              onShow(entry)
            }}
          >
            {actionOf(item)}
          </Button>
        ) : null}
      </div>
      <button type="button" className="act-x" aria-label="Dismiss" onClick={() => onDismiss(item.job.id)}>
        <Icon name="x" size={14} />
      </button>
    </article>
  )
}
