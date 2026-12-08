import { useSyncExternalStore } from 'react'
import { Switch } from '../../ui'
import { useEditorEnv, useSessionState } from '../context'
import { EditorIcon } from '../icons'
import type { ViewportController } from '../canvas/useViewport'

function PointerReadout() {
  const { pointer } = useEditorEnv()
  const p = useSyncExternalStore(pointer.subscribe, () => pointer.value)
  return <span className="ed-pointer mono">{p ? 'x ' + Math.round(p.x) + '  y ' + Math.round(p.y) : '\u00a0'}</span>
}

/** Under the stage: zoom, the safe-area guides, and the size of the artboard (the format and the language are in the bars above it). */
export function StageFooter({
  vpc,
  safeArea,
  onSafeArea
}: {
  vpc: ViewportController
  safeArea: boolean
  onSafeArea: (on: boolean) => void
}) {
  const art = useSessionState((s) => s.doc.artboard)
  return (
    <div className="ed-stagefoot">
      <div className="ed-zoom" role="group" aria-label="Zoom">
        <button
          type="button"
          className="ed-icon-btn"
          aria-label="Zoom out"
          title="Zoom out (Ctrl+minus)"
          onClick={() => vpc.zoomStep(-1)}
        >
          <EditorIcon name="zoomOut" />
        </button>
        <button
          type="button"
          className="ed-zoom-pct mono"
          aria-label="Zoom to 100 percent"
          title="100 percent (Ctrl+1)"
          onClick={vpc.actual}
        >
          {Math.round(vpc.vp.zoom * 100)}%
        </button>
        <button
          type="button"
          className="ed-icon-btn"
          aria-label="Zoom in"
          title="Zoom in (Ctrl+plus)"
          onClick={() => vpc.zoomStep(1)}
        >
          <EditorIcon name="zoomIn" />
        </button>
        <button
          type="button"
          className="ed-fit"
          aria-pressed={vpc.isFit}
          title="Fit the creative in the window (Ctrl+0)"
          onClick={vpc.fit}
        >
          Fit
        </button>
      </div>
      <Switch label="Safe area" checked={safeArea} onChange={onSafeArea} />
      <span className="ed-status mono" data-testid="status-line">
        {art.width + ' \u00d7 ' + art.height}
      </span>
      <PointerReadout />
    </div>
  )
}
