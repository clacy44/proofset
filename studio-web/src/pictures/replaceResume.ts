import { useEffect, useRef } from 'react'
import type { Purpose } from './generateModel'

/*
 * A notice or a row of the activity list takes the person back to a picture sheet of one image layer of the editor. The editor selects the
 * layer and the layer's own control, which may not be on screen yet, opens its sheet on the job: the request waits here, and the control
 * takes it when it mounts or, when it is already there, hears the window event. The pattern of editor/panel/revealDesign.ts.
 */

/** The window event that says a request is waiting. */
export const REPLACE_RESUME = 'ed:replace-resume'

/** How long a request waits for its control: after that the layer is not coming, and a request must not open a sheet much later. */
export const REPLACE_RESUME_WAIT_MS = 10_000

export interface ReplaceResume {
  layerId: string
  /** What the sheet makes: the product alone is asked for from the hero photograph. */
  purpose: Purpose
  jobId: string
}

let waiting: { resume: ReplaceResume; at: number } | undefined

/** Leaves a request for the control of this layer, and tells a control that is already there. */
export function offerReplaceResume(resume: ReplaceResume, now: number = Date.now()): void {
  waiting = { resume, at: now }
  if (typeof window !== 'undefined') window.dispatchEvent(new Event(REPLACE_RESUME))
}

/** The request left for this layer, once: a second call, another layer, or a request that waited too long gets nothing. */
export function takeReplaceResume(layerId: string, now: number = Date.now()): ReplaceResume | undefined {
  const found = waiting
  if (!found || found.resume.layerId !== layerId) return undefined
  waiting = undefined
  return now - found.at > REPLACE_RESUME_WAIT_MS ? undefined : found.resume
}

/** For the control of one image layer: calls `onResume` with the request left for this layer, when it mounts and whenever one arrives. */
export function useReplaceResume(layerId: string, onResume: (resume: ReplaceResume) => void): void {
  const latest = useRef(onResume)
  latest.current = onResume
  useEffect(() => {
    const take = () => {
      const resume = takeReplaceResume(layerId)
      if (resume) latest.current(resume)
    }
    take()
    window.addEventListener(REPLACE_RESUME, take)
    return () => window.removeEventListener(REPLACE_RESUME, take)
  }, [layerId])
}
