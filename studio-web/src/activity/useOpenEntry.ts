import { useCallback } from 'react'
import { useNavigate } from 'react-router'
import { isActive, placeOf, type ActivityEntry } from './activityModel'
import { useActivity } from './ActivityProvider'

/**
 * What the action of a notice or a row does: the job is marked seen (when it ended), then the person goes to the place it was started
 * from, with the intent that makes the surface there show the job again. Nothing is shown in the address.
 */
export function useOpenEntry(): (entry: ActivityEntry) => void {
  const store = useActivity()
  const navigate = useNavigate()
  return useCallback(
    (entry: ActivityEntry) => {
      const place = placeOf(entry.item)
      if (!place) return
      if (!isActive(entry.item.job)) store?.markSeen(entry.item.job.id)
      navigate(place.path, { state: place.state })
    },
    [store, navigate]
  )
}
