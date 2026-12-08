import type { ColorRef, Stroke } from '../../api/types'
import { Switch } from '../../ui'
import { useEditorEnv, useSessionState } from '../context'
import { ColorField } from './ColorField'
import { MAX_STROKE, defaultStroke } from './colorModel'
import { NumberInput } from './controls'

export interface StrokeFieldProps {
  /** "Outline", "Border": what the line is called on this layer. */
  label?: string
  /** The stroke; undefined is no stroke. */
  value: Stroke | undefined
  /** coalesce is true for the many small changes of a drag or the arrow keys; the caller makes them one undo entry. */
  onChange: (value: Stroke | undefined, coalesce: boolean) => void
  /** The colour a new stroke starts with. */
  defaultColor?: ColorRef
  disabled?: boolean
}

/** A line along the edge: off, or a colour and a width in pixels (centred on the edge). */
export function StrokeField({
  label = 'Outline',
  value,
  onChange,
  defaultColor = 'brand:ink',
  disabled
}: StrokeFieldProps) {
  useEditorEnv()
  const art = useSessionState((s) => s.doc.artboard)
  return (
    <div className="ed-stroke">
      <Switch
        label={label}
        checked={!!value}
        disabled={disabled}
        onChange={(on) =>
          onChange(on ? defaultStroke(defaultColor, Math.min(art.width, art.height)) : undefined, false)
        }
      />
      {value ? (
        <div className="ed-stroke-body">
          <ColorField
            label={label + ' colour'}
            hideLabel
            value={value.color}
            disabled={disabled}
            onChange={(color, co) => onChange({ ...value, color }, co)}
          />
          <NumberInput
            caption="Width"
            label={label + ' width'}
            title="Width in pixels"
            value={value.width}
            min={0.5}
            max={MAX_STROKE}
            step={0.5}
            digits={1}
            unit="px"
            disabled={disabled}
            onChange={(width, co) => onChange({ ...value, width }, co)}
          />
        </div>
      ) : null}
    </div>
  )
}
