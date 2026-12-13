import type { ToastSpec } from '../../ui'
import type { Purpose } from '../../pictures/generateModel'
import type { ReplaceResume } from '../../pictures/replaceResume'
import type { EditorResumeAction } from './resumeAction'

/** How long the toast that says a layer is gone stays: it carries an action, and the person has to be able to read it first. */
export const MISSING_TOAST_MS = 12000

/** What the editor offers to the action: each is one thing the editor already does for its own controls. */
export interface EditorResumeDeps {
  /** Opens the Add sheet on a purpose; the third argument is the job it follows. */
  generate: (purpose: Purpose, opener: HTMLElement | null, jobId?: string) => void
  /** Leaves the request for the control of an image layer. */
  offerReplace: (resume: ReplaceResume) => void
  /** Leaves the request for the design maker. */
  offerDesign: (jobId: string) => void
  /** Selects layers. */
  select: (ids: readonly string[]) => void
  /** Shows the Design tab of the right panel (where a picture layer's controls are). */
  showDesign: () => void
  /** Shows the artboard's Design section, where the maker is. */
  showLayouts: () => void
  toast: (spec: ToastSpec) => void
  navigate: (path: string) => void
}

/** Does what the action says. Nothing is offered for a layer that is gone: the person is told, with a way to the Product pictures screen. */
export function carryOut(action: EditorResumeAction, deps: EditorResumeDeps): void {
  switch (action.kind) {
    case 'add':
      deps.generate(action.purpose, null, action.jobId)
      return
    case 'replace':
      deps.offerReplace({ layerId: action.layerId, purpose: action.purpose, jobId: action.jobId })
      deps.select([action.layerId])
      deps.showDesign()
      return
    case 'design':
      deps.offerDesign(action.jobId)
      deps.showLayouts()
      return
    case 'missing':
      deps.toast({
        tone: 'info',
        message: action.message,
        actionLabel: action.actionLabel,
        onAction: () => deps.navigate(action.path),
        durationMs: MISSING_TOAST_MS
      })
  }
}
