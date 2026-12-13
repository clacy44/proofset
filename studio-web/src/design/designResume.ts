import { useEffect, useRef, useState } from 'react'
import { useGivenOnce } from '../activity/useGivenOnce'

/*
 * A notice or a row of the activity list takes the person back to the designs of the creative that is open in the editor. The editor shows
 * the artboard's Design section, where the design maker lives, and the maker opens on the job: the request waits here, and the maker's
 * owner takes it when it mounts or, when it is already there, hears the window event. The pattern of editor/panel/revealDesign.ts.
 */

/** The window event that says a request is waiting. */
export const DESIGN_RESUME = 'ed:design-resume'

/** How long a request waits for its maker: after that the section is not coming, and a request must not open a dialog much later. */
export const DESIGN_RESUME_WAIT_MS = 10_000

let waiting: { jobId: string; at: number } | undefined

/** Leaves a request for the maker of the editor, and tells one that is already there. */
export function offerDesignResume(jobId: string, now: number = Date.now()): void {
  waiting = { jobId, at: now }
  if (typeof window !== 'undefined') window.dispatchEvent(new Event(DESIGN_RESUME))
}

/** The job the request names, once: a second call, or a request that waited too long, gets nothing. */
export function takeDesignResume(now: number = Date.now()): string | undefined {
  const found = waiting
  waiting = undefined
  return found && now - found.at <= DESIGN_RESUME_WAIT_MS ? found.jobId : undefined
}

/**
 * For the owner of the editor's maker: when a request for it arrives (now, or when the editor asks) the maker is opened (`show`) and the
 * job is returned for one render, for the maker to show again, running or ended.
 */
export function useDesignResume(show: () => void): string | undefined {
  const [arrived, setArrived] = useState<{ jobId: string }>()
  const showRef = useRef(show)
  showRef.current = show
  useEffect(() => {
    const take = () => {
      const jobId = takeDesignResume()
      if (!jobId) return
      showRef.current()
      setArrived({ jobId })
    }
    take()
    window.addEventListener(DESIGN_RESUME, take)
    return () => window.removeEventListener(DESIGN_RESUME, take)
  }, [])
  return useGivenOnce(arrived)?.jobId
}
