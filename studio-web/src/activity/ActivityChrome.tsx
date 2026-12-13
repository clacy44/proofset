import { useEffect, useRef, useState } from 'react'
import { titlePrefix } from './activityModel'
import { useActivityState } from './activityContext'
import { NoticeStack } from './NoticeStack'
import { setTitlePrefix } from './pageTitle'
import { useModalOpen } from './useModalOpen'

/**
 * What the provider draws beside the screen: the live region that says each raised notice once, the notices, and the "(N) " in the window's
 * title. The words wait while a modal dialog is open (they would be read under it) and come when the last one closes.
 */
export function ActivityChrome() {
  const announce = useActivityState((s) => s.announce)
  const count = useActivityState((s) => s.noticeIds.length)
  const modal = useModalOpen()
  const [spoken, setSpoken] = useState('')
  const lastId = useRef(0)
  useEffect(() => {
    if (!announce || modal || announce.id === lastId.current) return
    lastId.current = announce.id
    setSpoken(announce.text)
  }, [announce, modal])
  useEffect(() => {
    setTitlePrefix(titlePrefix(count))
    return () => setTitlePrefix('')
  }, [count])
  return (
    <>
      <p className="sr-only" role="status" aria-live="polite">
        {spoken}
      </p>
      <NoticeStack />
    </>
  )
}
