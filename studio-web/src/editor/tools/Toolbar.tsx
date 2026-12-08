import { Icon, type IconName } from '../../ui'
import type { Purpose } from '../../pictures/generateModel'
import { AddMenu } from './AddMenu'
import type { Tool } from '../canvas/gestures'
import { EditorIcon, type EditorIconName } from '../icons'

interface ToolDef {
  tool: Tool
  label: string
  key: string
  icon: { editor?: EditorIconName; ui?: IconName }
}

const TOOLS: readonly ToolDef[] = [
  { tool: 'select', label: 'Select', key: 'V', icon: { editor: 'cursor' } },
  { tool: 'text', label: 'Text: click or drag on the canvas', key: 'T', icon: { ui: 'text' } },
  { tool: 'rect', label: 'Rectangle: click or drag on the canvas', key: 'R', icon: { editor: 'rect' } },
  { tool: 'ellipse', label: 'Ellipse: click or drag on the canvas', key: 'O', icon: { editor: 'ellipse' } }
]

const HAND: ToolDef = { tool: 'hand', label: 'Pan', key: 'H', icon: { ui: 'hand' } }

function ToolButton({ t, on, onTool }: { t: ToolDef; on: boolean; onTool: (t: Tool) => void }) {
  return (
    <button
      type="button"
      className="ed-tool"
      aria-pressed={on}
      title={t.label + ' (' + t.key + ')'}
      aria-label={t.label.split(':')[0]}
      onClick={() => onTool(t.tool)}
    >
      {t.icon.editor ? (
        <EditorIcon name={t.icon.editor} size={20} />
      ) : t.icon.ui ? (
        <Icon name={t.icon.ui} size={20} />
      ) : null}
    </button>
  )
}

export interface ToolbarProps {
  tool: Tool
  onTool: (t: Tool) => void
  /** Opens the picture library to add a picture. */
  onImage: () => void
  /** Opens the picture generator (on Picture or on Backdrop); the keyboard focus comes back to `opener` when it closes. */
  onGenerate: (purpose: Purpose, opener: HTMLElement | null) => void
  /** Opens the sheet of keyboard shortcuts. */
  onShortcuts: () => void
  /** Extra buttons from other parts of the editor, placed before Pan. */
  extra?: React.ReactNode
}

/** The tool rail at the left of the editor. */
export function Toolbar({ tool, onTool, onImage, onGenerate, onShortcuts, extra }: ToolbarProps) {
  return (
    <div className="ed-rail" role="toolbar" aria-label="Tools" aria-orientation="vertical">
      <ToolButton t={TOOLS[0] as ToolDef} on={tool === 'select'} onTool={onTool} />
      <AddMenu onImage={onImage} onGenerate={onGenerate} />
      <span className="ed-rail-sep" role="separator" />
      {TOOLS.slice(1).map((t) => (
        <ToolButton key={t.tool} t={t} on={tool === t.tool} onTool={onTool} />
      ))}
      <button
        type="button"
        className="ed-tool"
        title="Picture from the library (I)"
        aria-label="Picture"
        onClick={onImage}
      >
        <Icon name="image" size={20} />
      </button>
      <button
        type="button"
        className="ed-tool"
        title="Generate a picture"
        aria-label="Generate a picture"
        onClick={(e) => onGenerate('hero', e.currentTarget)}
      >
        <Icon name="spark" size={20} />
      </button>
      {extra}
      <span className="ed-rail-sep" role="separator" />
      <ToolButton t={HAND} on={tool === 'hand'} onTool={onTool} />
      <span className="ed-rail-sep" role="separator" />
      <button
        type="button"
        className="ed-tool"
        title="Keyboard shortcuts (?)"
        aria-label="Keyboard shortcuts"
        onClick={onShortcuts}
      >
        <EditorIcon name="keyboard" size={20} />
      </button>
    </div>
  )
}
