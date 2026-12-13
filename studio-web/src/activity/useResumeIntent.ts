import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import type { JobSurface } from '../api/activityTypes'
import { resumeOf, type ResumeIntent } from './resume'

/**
 * The intent to show a job again that a navigation brought to this surface, or undefined. It is taken once, the moment the surface sees
 * it: the state is cleared at once with a replace navigation that keeps the address, so a reload, Back or Forward never repeats it.
 * An intent for another surface is left alone. Keyed on the navigation, so a doubled effect (StrictMode) takes it once.
 */
export function useResumeIntent(surfaces: readonly JobSurface[]): ResumeIntent | undefined {
  const location = useLocation()
  const navigate = useNavigate()
  const [intent, setIntent] = useState<ResumeIntent>()
  const takenAt = useRef<string | undefined>(undefined)
  const mine = surfaces.join(',')
  useEffect(() => {
    const found = resumeOf(location.state)
    if (!found || !mine.split(',').includes(found.surface) || takenAt.current === location.key) return
    takenAt.current = location.key
    setIntent(found)
    navigate(
      { pathname: location.pathname, search: location.search, hash: location.hash },
      { replace: true, state: null }
    )
  }, [location, mine, navigate])
  return intent
}
