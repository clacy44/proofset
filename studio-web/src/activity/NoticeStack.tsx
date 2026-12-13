import { useMemo } from 'react'
import { noticeEntries, type ActivityEntry } from './activityModel'
import { useActivity, useActivityState } from './activityContext'
import { ActivityNotice } from './ActivityNotice'
import { requestActivityList } from './openList'
import { useModalOpen } from './useModalOpen'
import { useOpenEntry } from './useOpenEntry'
import './activity.css'

/** The most notices shown at once; the rest are told in one line that opens the list. */
export const MAX_NOTICES = 3

export interface NoticeStackViewProps {
  entries: readonly ActivityEntry[]
  now: number
  /** While a modal dialog is open nothing is drawn: the notices wait for it. */
  modalOpen: boolean
  onShow: (entry: ActivityEntry) => void
  onDismiss: (jobId: string) => void
  onShowAll: () => void
}

export function NoticeStackView({ entries, now, modalOpen, onShow, onDismiss, onShowAll }: NoticeStackViewProps) {
  if (modalOpen || entries.length === 0) return null
  const more = entries.length - MAX_NOTICES
  return (
    <div className="act-notices">
      {entries.slice(0, MAX_NOTICES).map((e) => (
        <ActivityNotice key={e.item.job.id} entry={e} now={now} onShow={onShow} onDismiss={onDismiss} />
      ))}
      {more > 0 ? (
        <button type="button" className="act-more" onClick={onShowAll}>
          {more + ' more finished \u00b7 Show all'}
        </button>
      ) : null}
    </div>
  )
}

/** The notices that are up, at the top right under the indicator. */
export function NoticeStack() {
  const store = useActivity()
  const entries = useActivityState((s) => s.entries)
  const ids = useActivityState((s) => s.noticeIds)
  const modalOpen = useModalOpen()
  const open = useOpenEntry()
  const list = useMemo(() => noticeEntries(entries, ids), [entries, ids])
  return (
    <NoticeStackView
      entries={list}
      now={Date.now()}
      modalOpen={modalOpen}
      onShow={open}
      onDismiss={(id) => store?.dismissNotice(id)}
      onShowAll={requestActivityList}
    />
  )
}
