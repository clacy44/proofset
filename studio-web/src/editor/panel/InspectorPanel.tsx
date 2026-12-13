import { useCallback, useMemo } from 'react'
import type { Layer } from '../../api/types'
import { Button } from '../../ui'
import {
  alignSelection,
  deleteSelection,
  distributeSelection,
  duplicateSelection,
  groupSelection,
  reorderSelection,
  ungroupSelection
} from '../session/commands'
import { useEditorEnv, useSessionState } from '../context'
import { EditorIcon, type EditorIconName } from '../icons'
import { iconFor } from '../layers/LayersPanel'
import { layerLabel } from '../layers/layerName'
import { layerById, moveLayers, patchLayers, recomputeGroupBoxes, topLevelSelection } from '../layers/ops/basics'
import { ArtboardInspector } from '../inspectors/ArtboardInspector'
import { CommonInspector } from '../inspectors/CommonInspector'
import { Section } from '../inspectors/controls'
import { inspectorFor } from '../inspectors/registry'
import type { Commit, CommitOptions } from '../inspectors/types'

const TYPE_WORDS: Record<Layer['type'], string> = {
  text: 'Text',
  shape: 'Shape',
  image: 'Picture',
  logo: 'Logo',
  cta: 'Button',
  badge: 'Badge',
  group: 'Group'
}

function IconButton({
  icon,
  label,
  onClick,
  disabled
}: {
  icon: EditorIconName
  label: string
  onClick: () => void
  disabled?: boolean
}) {
  return (
    <button
      type="button"
      className="ed-icon-btn"
      aria-label={label}
      title={label}
      disabled={disabled}
      onClick={onClick}
    >
      <EditorIcon name={icon} />
    </button>
  )
}

function ArrangeBar({ canGroup, canUngroup }: { canGroup: boolean; canUngroup: boolean }) {
  const { session } = useEditorEnv()
  return (
    <div className="ed-arrange" role="toolbar" aria-label="Arrange">
      <IconButton icon="front" label="Bring forward" onClick={() => reorderSelection(session, 'forward')} />
      <IconButton icon="back" label="Send backward" onClick={() => reorderSelection(session, 'backward')} />
      <IconButton icon="duplicate" label="Duplicate" onClick={() => duplicateSelection(session)} />
      {canGroup ? <IconButton icon="group" label="Group" onClick={() => groupSelection(session)} /> : null}
      {canUngroup ? <IconButton icon="unlink" label="Ungroup" onClick={() => ungroupSelection(session)} /> : null}
      <IconButton icon="trash" label="Delete" onClick={() => deleteSelection(session)} />
    </div>
  )
}

function MultiInspector({ count }: { count: number }) {
  const { session } = useEditorEnv()
  return (
    <>
      <header className="ed-insp-head">
        <span className="ed-insp-type">Selection</span>
        <h2>{count} layers</h2>
      </header>
      <Section title="Align">
        <div className="ed-alignbar" role="toolbar" aria-label="Align">
          <IconButton icon="alignLeft" label="Align left edges" onClick={() => alignSelection(session, 'left')} />
          <IconButton
            icon="alignCenterH"
            label="Align centers horizontally"
            onClick={() => alignSelection(session, 'hcenter')}
          />
          <IconButton icon="alignRight" label="Align right edges" onClick={() => alignSelection(session, 'right')} />
          <IconButton icon="alignTop" label="Align top edges" onClick={() => alignSelection(session, 'top')} />
          <IconButton
            icon="alignMiddleV"
            label="Align centers vertically"
            onClick={() => alignSelection(session, 'vmiddle')}
          />
          <IconButton icon="alignBottom" label="Align bottom edges" onClick={() => alignSelection(session, 'bottom')} />
          <IconButton
            icon="distributeH"
            label="Distribute horizontally"
            disabled={count < 3}
            onClick={() => distributeSelection(session, 'x')}
          />
          <IconButton
            icon="distributeV"
            label="Distribute vertically"
            disabled={count < 3}
            onClick={() => distributeSelection(session, 'y')}
          />
        </div>
        {count < 3 ? <p className="ed-hint">Distribute needs three layers</p> : null}
      </Section>
      <Section title="Arrange">
        <ArrangeBar canGroup canUngroup={false} />
      </Section>
    </>
  )
}

/** What the Design tab shows: the selected layer's inspectors, a selection's align tools, or the artboard. */
export function InspectorPanel() {
  const { session } = useEditorEnv()
  const doc = useSessionState((s) => s.doc)
  const selection = useSessionState((s) => s.selection)
  const top = useMemo(() => topLevelSelection(doc, selection), [doc, selection])
  const layer = top.length === 1 ? layerById(doc, top[0] as string) : undefined
  const id = layer?.id

  const commit: Commit = useCallback(
    (patch, options?: CommitOptions) => {
      if (!id) return
      const run = (d: typeof doc) => {
        const l = layerById(d, id)
        if (!l) return d
        if (l.type === 'group' && ('x' in patch || 'y' in patch)) {
          return moveLayers(d, [id], (patch.x ?? l.x) - l.x, (patch.y ?? l.y) - l.y)
        }
        return recomputeGroupBoxes(patchLayers(d, [id], () => patch))
      }
      if (options?.coalesce) session.applyCoalesced(id + ':' + options.coalesce, run, 'type')
      else session.apply(run)
    },
    [id, session]
  )

  if (top.length > 1) {
    return (
      <div className="ed-insp-body">
        <MultiInspector count={top.length} />
      </div>
    )
  }

  if (!layer) {
    return (
      <div className="ed-insp-body">
        <ArtboardInspector />
      </div>
    )
  }

  const Specific = inspectorFor(layer)
  return (
    <div className="ed-insp-body" key={layer.id}>
      <header className="ed-insp-head">
        <span className="ed-insp-type">
          <EditorIcon name={iconFor(layer)} size={14} /> {TYPE_WORDS[layer.type]}
        </span>
        <h2 title={layerLabel(layer, doc.layers)}>{layerLabel(layer, doc.layers)}</h2>
      </header>
      <div className="ed-insp-actions">
        <ArrangeBar canGroup={false} canUngroup={layer.type === 'group'} />
        {layer.locked ? (
          <Button
            size="sm"
            variant="secondary"
            icon="lock"
            onClick={() => session.apply((d) => patchLayers(d, [layer.id], () => ({ locked: false })))}
          >
            Unlock
          </Button>
        ) : null}
      </div>
      {Specific ? <Specific layer={layer as never} commit={commit as never} /> : null}
      <CommonInspector layer={layer} commit={commit} />
    </div>
  )
}
