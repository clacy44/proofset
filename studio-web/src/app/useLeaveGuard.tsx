import { useCallback, useContext, useEffect, useRef, useState, type ReactElement, type ReactNode } from 'react'
import { UNSAFE_DataRouterContext, useBlocker, type Blocker } from 'react-router'
import { ConfirmSheet } from '../ui/ConfirmSheet'
import { NOT_SAVED, NOT_SAVED_ERROR, saveOutcome, shouldStopMove, type SaveResult } from './leaveGuard'

export interface LeaveGuardOptions {
  /** There are unsaved changes. */
  dirty: boolean
  /** Saves. Resolves when saved (or with true); resolve false when it could not save and the screen says why, 'cancelled' when the person said no to a question the save asked (the sheet stays as it was). A rejection is shown as "Not saved". */
  onSave: () => Promise<SaveResult>
  /** Throws the changes away. The move goes on afterwards. */
  onDiscard: () => void
  /**
   * A change of the query string alone (?tab=, ?focus=) is not a move away, and is let through: true, the default.
   * Give false for a screen whose query string decides what it shows (a page of its own, not a view of this one).
   */
  ignoreSearch?: boolean
  /** A line under the title. */
  message?: ReactNode
}

export interface LeaveGuard {
  /** Put this in the screen's output, anywhere: it is the sheet, and it shows only while a move is waiting. */
  sheet: ReactElement
  /** A move is waiting for the person's answer. */
  blocked: boolean
}

const IDLE: Blocker = { state: 'unblocked', reset: undefined, proceed: undefined, location: undefined }

/**
 * Keeps a person from losing unsaved work by leaving. While dirty: a move to another page of the application (a link,
 * the back button, a change of kit) is held and a sheet asks: "Keep editing" (the default), "Discard" or "Save"; and
 * closing the tab or reloading shows the browser's own warning.
 *
 * It needs a data router (createBrowserRouter) above it to hold in-app moves; without one only the browser's warning
 * works, and nothing else breaks.
 *
 * One guard per screen, at the screen root: react-router keeps one blocker per router, and a second guard on the same
 * page would be refused. A change of the query string alone (a sheet opened with ?product=, a ?focus= dropped) is not
 * a move away and is let through, unless ignoreSearch is false.
 */
export function useLeaveGuard({
  dirty,
  onSave,
  onDiscard,
  ignoreSearch = true,
  message
}: LeaveGuardOptions): LeaveGuard {
  const dirtyRef = useRef(dirty)
  dirtyRef.current = dirty
  const hasRouter = useContext(UNSAFE_DataRouterContext) !== null
  const stop = useCallback(
    ({
      currentLocation,
      nextLocation
    }: {
      currentLocation: { pathname: string; search: string }
      nextLocation: { pathname: string; search: string }
    }) => shouldStopMove(dirtyRef.current, currentLocation, nextLocation, ignoreSearch),
    [ignoreSearch]
  )
  // Whether there is a data router above does not change while this screen is mounted, so the hook is called or not for good.
  // eslint-disable-next-line react-hooks/rules-of-hooks
  const blocker = hasRouter ? useBlocker(stop) : IDLE
  const latest = useRef(blocker)
  latest.current = blocker
  // Each wait is answered once: a second proceed on the same held move would go there twice.
  const answered = useRef(false)
  const answer = (how: 'proceed' | 'reset') => {
    if (answered.current) return
    answered.current = true
    latest.current[how]?.()
  }

  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const blocked = blocker.state === 'blocked'

  // the browser's own warning for closing the tab or reloading
  useEffect(() => {
    if (!dirty) return
    const warn = (e: BeforeUnloadEvent) => {
      e.preventDefault()
      e.returnValue = ''
    }
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirty])

  // A move that was waiting, with nothing left unsaved (the work was saved some other way): let it go.
  useEffect(() => {
    if (blocked && !dirty && !saving) answer('proceed')
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [blocked, dirty, saving])

  // A new wait starts without the last one's error.
  useEffect(() => {
    if (!blocked) {
      setError(null)
      answered.current = false
    }
  }, [blocked])

  const keep = () => {
    setError(null)
    answer('reset')
  }
  const discard = () => {
    onDiscard()
    answer('proceed')
  }
  const save = async () => {
    setSaving(true)
    setError(null)
    try {
      const result = await onSave()
      const outcome = saveOutcome(result)
      if (outcome === 'proceed') answer('proceed')
      else if (outcome === 'notSaved') setError(NOT_SAVED)
    } catch {
      setError(NOT_SAVED_ERROR)
    } finally {
      setSaving(false)
    }
  }

  const sheet = (
    <ConfirmSheet
      open={blocked}
      title="Unsaved changes"
      safe={{ label: 'Keep editing', onClick: keep }}
      danger={{ label: 'Discard', onClick: discard }}
      primary={{ label: saving ? 'Saving' : 'Save', onClick: () => void save(), busy: saving }}
      busy={saving}
      error={error}
    >
      {message}
    </ConfirmSheet>
  )
  return { sheet, blocked }
}
