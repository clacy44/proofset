import { useEffect, useRef } from 'react'
import { useNavigate } from 'react-router'
import { useResumeIntent } from '../../activity/useResumeIntent'
import { offerDesignResume } from '../../design/designResume'
import { offerReplaceResume } from '../../pictures/replaceResume'
import type { Purpose } from '../../pictures/generateModel'
import { useToast } from '../../ui'
import { useEditorEnv } from '../context'
import { requestDesign, requestLayouts } from '../panel/revealDesign'
import { carryOut } from './carryOut'
import { resumeAction } from './resumeAction'

export interface EditorResumeInput {
  /** Opens the Add sheet on a purpose, and on the job when one is given. */
  generate: (purpose: Purpose, opener: HTMLElement | null, jobId?: string) => void
}

/**
 * A notice or a row of the activity list took the person back to a job started in the editor: an Add sheet, the sheet of one picture
 * layer, or the design maker. The intent is taken once; the sheet or the maker then opens on the job, running or ended, and what it made
 * waits for a click.
 */
export function useEditorResume({ generate }: EditorResumeInput): void {
  const { ref, session } = useEditorEnv()
  const intent = useResumeIntent(['editorAdd', 'editorReplace', 'editorDesign'])
  const toast = useToast()
  const navigate = useNavigate()
  const latest = useRef({ generate, toast: toast.show, navigate })
  latest.current = { generate, toast: toast.show, navigate }
  const handled = useRef<unknown>(undefined)
  useEffect(() => {
    if (!intent || handled.current === intent) return
    handled.current = intent
    const action = resumeAction(intent, ref, (id) => session.doc.layers.some((l) => l.id === id && l.type === 'image'))
    if (!action) return
    carryOut(action, {
      generate: latest.current.generate,
      offerReplace: offerReplaceResume,
      offerDesign: offerDesignResume,
      select: (ids) => session.select(ids),
      showDesign: requestDesign,
      showLayouts: requestLayouts,
      toast: latest.current.toast,
      navigate: (path) => latest.current.navigate(path)
    })
  }, [intent, ref, session])
}
