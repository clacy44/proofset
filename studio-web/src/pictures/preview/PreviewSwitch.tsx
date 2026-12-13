import { SegmentedControl } from '../../ui'
import { usePreview } from './PreviewContext'
import { layoutCaption, PLAIN_BACKDROP, type PreviewView } from './previewModel'
import './preview.css'

const OPTIONS = [
  { value: 'alone', label: 'Picture' },
  { value: 'layout', label: 'In the layout' }
] as const

/**
 * The choice of how every picture of the grid is shown, and the line that says where it is drawn. It sits in the header of the grid
 * (the two elements are its direct children) and shows nothing where the sheet offers no preview.
 */
export function PreviewSwitch() {
  const pv = usePreview()
  if (!pv) return null
  const layout = pv.view === 'layout' && pv.format !== undefined
  const lines = [
    pv.noLayout,
    layout && pv.format
      ? layoutCaption({ target: pv.target, where: pv.where, creatives: pv.creatives, format: pv.format })
      : undefined,
    layout && pv.target.kind === 'every' && pv.plainBackdrop ? PLAIN_BACKDROP : undefined
  ].filter((l): l is string => l !== undefined)
  return (
    <>
      <div className="pv-switch">
        <span className="pv-switch-lbl" aria-hidden="true">
          Show
        </span>
        <SegmentedControl<PreviewView>
          label="How to show the pictures"
          size="sm"
          value={pv.view}
          options={OPTIONS.map((o) => ({ ...o, disabled: o.value === 'layout' && pv.noLayout !== undefined }))}
          onChange={pv.setView}
        />
      </div>
      {lines.length > 0 ? (
        <div className="pv-notes">
          {lines.map((l) => (
            <p key={l}>{l}</p>
          ))}
        </div>
      ) : null}
    </>
  )
}
