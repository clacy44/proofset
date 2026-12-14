import { useEffect, useId, useRef, useState } from 'react'
import { isActive, pillOf } from './activityModel'
import { useActivity, useActivityEnded, useActivityState } from './activityContext'
import { ActivityList } from './ActivityList'
import { ActivityPill } from './ActivityPill'
import { onActivityListRequested } from './openList'
import { useOpenEntry } from './useOpenEntry'
import './activity.css'

/** How long the indicator shows its one ring after a job ended. */
const FLASH_MS = 900

/** The time now, read again each second while `on` (the elapsed times of the list), and at every render otherwise. */
function useNow(on: boolean): number {
  const [, tick] = useState(0)
  useEffect(() => {
    if (!on) return
    const timer = window.setInterval(() => tick((n) => n + 1), 1000)
    return () => window.clearInterval(timer)
  }, [on])
  return Date.now()
}

/**
 * The activity indicator of the top bar and the list that hangs from it. The list is not modal: Escape or a press outside closes it (the
 * same way the bar's other menus do), opening it puts the focus on the first row, and closing with Escape gives it back to the indicator.
 * Without a provider above it, it draws nothing.
 */
export function ActivityButton() {
  const store = useActivity()
  const entries = useActivityState((s) => s.entries)
  const cancelling = useActivityState((s) => s.cancelling)
  const [open, setOpen] = useState(false)
  const [flash, setFlash] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const panel = useRef<HTMLDivElement>(null)
  const flashTimer = useRef<number | undefined>(undefined)
  const panelId = useId()
  const openEntry = useOpenEntry()
  const pill = pillOf(entries)
  const now = useNow(open && entries.some((e) => isActive(e.item.job)))

  useActivityEnded(() => {
    setFlash(true)
    window.clearTimeout(flashTimer.current)
    flashTimer.current = window.setTimeout(() => setFlash(false), FLASH_MS)
  })
  useEffect(() => () => window.clearTimeout(flashTimer.current), [])
  useEffect(() => onActivityListRequested(() => setOpen(true)), [])

  useEffect(() => {
    if (!open) return
    void store?.refresh() // what started since the last answer is in the list the person opens
    panel.current?.querySelector<HTMLElement>('.act-open:not(:disabled)')?.focus()
    const onDown = (e: PointerEvent) => {
      if (root.current && !root.current.contains(e.target as Node)) setOpen(false)
    }
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      setOpen(false)
      trigger.current?.focus()
    }
    document.addEventListener('pointerdown', onDown)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('pointerdown', onDown)
      document.removeEventListener('keydown', onKey)
    }
  }, [open, store])

  if (!store) return null
  return (
    <div className="act" ref={root}>
      <ActivityPill
        pill={pill}
        open={open}
        flash={flash}
        controls={open ? panelId : undefined}
        buttonRef={trigger}
        onClick={() => setOpen((o) => !o)}
      />
      {open ? (
        <div className="act-panel" id={panelId} role="dialog" aria-label="Activity" ref={panel}>
          <ActivityList
            entries={entries}
            now={now}
            cancelling={cancelling}
            onOpen={(entry) => {
              setOpen(false)
              openEntry(entry)
            }}
            onCancel={(id) => store.cancel(id)}
            onClear={() => store.clearFinished()}
          />
        </div>
      ) : null}
    </div>
  )
}
