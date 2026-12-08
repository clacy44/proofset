import type { ReactNode } from 'react'
import { Icon } from '../../ui'
import { useEditorEnv, useSessionState } from '../context'
import { LanguageSwitch, ProductPicker, SizeSwitch, type FormatBarProps } from './CreativeSwitch'
import { SaveIndicator } from '../session/SaveIndicator'

/**
 * The one row above the stage: what comes first at the left (`lead`), the size of the creative in the middle, the product and
 * the language at the right. While the stage is wide the middle sits at the middle of the row whatever the sides hold, so it does
 * not move when the save state changes its words; a narrower stage (editor.css) trades the save words for their icon, and the
 * narrowest puts the size on a line of its own under the rest.
 */
export function TopRow({ lead, bar }: { lead: ReactNode; bar: FormatBarProps }) {
  return (
    <div className="ed-stagehead">
      <div className="ed-stagerow">
        <div className="ed-head-lead">{lead}</div>
        <SizeSwitch {...bar} />
        <div className="ed-head-pick">
          <ProductPicker {...bar} />
          <LanguageSwitch {...bar} />
        </div>
      </div>
    </div>
  )
}

/** Above the stage: undo and redo and the save state, the size of the creative, and the product and language menus, in one row. */
export function StageHeader() {
  const { ref, session, matrix, campaign } = useEditorEnv()
  const canUndo = useSessionState((s) => s.canUndo)
  const canRedo = useSessionState((s) => s.canRedo)
  const lead = (
    <>
      <div className="ed-history" role="group" aria-label="History">
        <button
          type="button"
          className="ed-icon-btn"
          aria-label="Undo"
          title="Undo (Ctrl+Z)"
          disabled={!canUndo}
          onClick={() => session.undo()}
        >
          <Icon name="undo" size={18} />
        </button>
        <button
          type="button"
          className="ed-icon-btn"
          aria-label="Redo"
          title="Redo (Ctrl+Shift+Z)"
          disabled={!canRedo}
          onClick={() => session.redo()}
        >
          <Icon name="redo" size={18} />
        </button>
      </div>
      <SaveIndicator />
    </>
  )
  return <TopRow lead={lead} bar={{ creative: ref, matrix, campaign }} />
}
