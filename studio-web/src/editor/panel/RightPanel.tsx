import { useCallback, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { SegmentedControl, type Choice } from '../../ui'
import type { ReviewFlag } from '../../review/EditorReview'
import { useEditorEnv } from '../context'
import { EditorIcon } from '../icons'
import { InspectorPanel } from './InspectorPanel'
import { revealLayouts, SHOW_DESIGN, SHOW_LAYOUTS } from './revealDesign'
import { ReviewSlot } from './fromOtherScreens'

export type PanelTab = 'design' | 'review'

/** The small sign on the Review tab: how many things are blocked or warn, or a check when approved. */
export function ReviewSign({ flag }: { flag: ReviewFlag | undefined }) {
  if (!flag?.state) return null
  if (flag.state === 'approved') {
    return (
      <span className="ed-tab-sign" data-tone="approved" title="Approved">
        <EditorIcon name="done" size={12} />
      </span>
    )
  }
  if ((flag.state === 'blocked' || flag.state === 'warning') && flag.count > 0) {
    return (
      <span
        className="ed-tab-sign"
        data-tone={flag.state}
        title={flag.state === 'blocked' ? flag.count + ' to fix' : flag.count + ' to look at'}
      >
        {flag.count}
      </span>
    )
  }
  return null
}

/**
 * The right panel: a switch at the top between Design (the inspectors) and Review (the creative's review and
 * approval). Both stay mounted so the review is read once when the creative opens and again when a save has
 * settled, and the Review tab can show its state at all times without asking for anything more.
 */
export function RightPanel({ reveal }: { reveal: (layerId: string) => void }) {
  const { session } = useEditorEnv()
  const [tab, setTab] = useState<PanelTab>('design')
  const [flag, setFlag] = useState<ReviewFlag>()
  const [params] = useSearchParams()

  // Arriving with ?layer=<id> opens on Design with that layer chosen (the workspace selects it).
  const wanted = params.get('layer')
  useEffect(() => {
    if (wanted) setTab('design')
  }, [wanted])

  // "Try layouts" in the layers panel: nothing selected (the artboard panel), on Design, with the layout cards in view.
  const [wantLayouts, setWantLayouts] = useState(0)
  useEffect(() => {
    const show = () => {
      session.select([])
      setTab('design')
      setWantLayouts((n) => n + 1)
    }
    window.addEventListener(SHOW_LAYOUTS, show)
    return () => window.removeEventListener(SHOW_LAYOUTS, show)
  }, [session])
  useEffect(() => {
    if (wantLayouts === 0) return
    // The artboard panel is drawn after the selection and the tab have changed: wait a frame for the cards.
    const id = requestAnimationFrame(() => requestAnimationFrame(() => revealLayouts()))
    return () => cancelAnimationFrame(id)
  }, [wantLayouts])

  // A double click on a text, button or badge of the canvas wants its content field, which is on the Design tab.
  useEffect(() => {
    const show = () => setTab('design')
    window.addEventListener(SHOW_DESIGN, show)
    return () => window.removeEventListener(SHOW_DESIGN, show)
  }, [])

  const selectLayer = useCallback(
    (layerId: string) => {
      session.select([layerId])
      setTab('design')
      reveal(layerId)
    },
    [session, reveal]
  )

  const options: readonly Choice<PanelTab>[] = [
    { value: 'design', label: 'Design' },
    {
      value: 'review',
      label: (
        <span className="ed-tab-label">
          Review
          <ReviewSign flag={flag} />
        </span>
      )
    }
  ]
  return (
    <aside className="ed-panel ed-inspector" aria-label="Inspector">
      <div className="ed-panel-tabs">
        <SegmentedControl label="Panel" size="sm" fill options={options} value={tab} onChange={setTab} />
      </div>
      <div className="ed-insp-scroll scroll-thin" hidden={tab !== 'design'}>
        <InspectorPanel />
      </div>
      <div className="ed-review-pane" hidden={tab !== 'review'}>
        <ReviewSlot selectLayer={selectLayer} onFlag={setFlag} />
      </div>
    </aside>
  )
}
