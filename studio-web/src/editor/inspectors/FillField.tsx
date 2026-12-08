import { useRef, useState } from 'react'
import type { ColorRef, Fill, GradientStop, LinearFill } from '../../api/types'
import { Button, SegmentedControl, type Choice } from '../../ui'
import { useEditorEnv } from '../context'
import { ColorField } from './ColorField'
import {
  MAX_STOPS,
  MIN_STOPS,
  addStop,
  changeMode,
  fillMode,
  gradientCss,
  moveStop,
  patchStop,
  removeStop,
  resolveColor,
  rgbaOf,
  type FillMode
} from './colorModel'
import { NumberInput, Row } from './controls'

export interface FillFieldProps {
  label?: string
  /** The fill; undefined is no fill. */
  value: Fill | undefined
  /** coalesce is true for the many small changes of a drag or a slider; the caller makes them one undo entry. */
  onChange: (value: Fill | undefined, coalesce: boolean) => void
  /** False for a layer that must have a fill (a badge): "None" is left out. */
  allowNone?: boolean
  /** The colour a new fill starts from when there is none to carry over. */
  fallbackColor?: ColorRef
  disabled?: boolean
}

const MODES: readonly Choice<FillMode>[] = [
  { value: 'none', label: 'None' },
  { value: 'solid', label: 'Solid' },
  { value: 'linear', label: 'Gradient' }
]

/** A fill: none, a solid colour, or a linear gradient with an angle and two to four stops. */
export function FillField({
  label = 'Fill',
  value,
  onChange,
  allowNone = true,
  fallbackColor = 'brand:accent',
  disabled
}: FillFieldProps) {
  const mode = fillMode(value)
  const options = allowNone ? MODES : MODES.filter((m) => m.value !== 'none')
  return (
    <div className="ed-fill" data-mode={mode}>
      <SegmentedControl
        label={label + ' type'}
        size="sm"
        fill
        options={disabled ? options.map((o) => ({ ...o, disabled: true })) : options}
        value={mode}
        onChange={(m) => onChange(changeMode(value, m, fallbackColor), false)}
      />
      {value?.type === 'solid' ? (
        <ColorField
          label={label + ' colour'}
          hideLabel
          value={value.color}
          disabled={disabled}
          onChange={(color, co) => onChange({ type: 'solid', color }, co)}
        />
      ) : null}
      {value?.type === 'linear' ? (
        <GradientEditor fill={value} label={label} disabled={disabled} onChange={(f, co) => onChange(f, co)} />
      ) : null}
    </div>
  )
}

function GradientEditor({
  fill,
  label,
  disabled,
  onChange
}: {
  fill: LinearFill
  label: string
  disabled?: boolean
  onChange: (f: LinearFill, coalesce: boolean) => void
}) {
  const { brand, session } = useEditorEnv()
  const tokens = brand?.tokens
  const [picked, setPicked] = useState(0)
  const at = Math.min(picked, fill.stops.length - 1)
  const stop = fill.stops[at] as GradientStop
  const bar = useRef<HTMLDivElement>(null)
  const set = (stops: GradientStop[], co: boolean) => onChange({ ...fill, stops }, co)

  const dragStop = (index: number, clientX: number) => {
    const r = bar.current?.getBoundingClientRect()
    if (!r || r.width === 0) return
    set(moveStop(fill.stops, index, (clientX - r.left) / r.width), true)
  }

  return (
    <div className="ed-gradient">
      <div
        className="ed-gradient-bar"
        ref={bar}
        style={{ '--gradient': gradientCss(fill, tokens) } as React.CSSProperties}
        aria-label={label + ' gradient preview'}
      >
        {fill.stops.map((s, i) => {
          const hex = resolveColor(s.color, tokens)
          return (
            <button
              key={i}
              type="button"
              className="ed-stop"
              data-picked={i === at || undefined}
              aria-label={'Stop ' + (i + 1) + ' at ' + Math.round(s.offset * 100) + ' percent'}
              aria-pressed={i === at}
              disabled={disabled}
              style={{ left: s.offset * 100 + '%', background: hex ? rgbaOf(hex, 1) : undefined }}
              onPointerDown={(e) => {
                setPicked(i)
                e.currentTarget.setPointerCapture(e.pointerId)
              }}
              onPointerMove={(e) => {
                if (e.currentTarget.hasPointerCapture(e.pointerId)) dragStop(i, e.clientX)
              }}
              onPointerUp={(e) => {
                if (e.currentTarget.hasPointerCapture(e.pointerId)) e.currentTarget.releasePointerCapture(e.pointerId)
                session.endCoalesce()
              }}
              onKeyDown={(e) => {
                if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
                  e.preventDefault()
                  e.stopPropagation()
                  set(
                    moveStop(fill.stops, i, s.offset + (e.key === 'ArrowRight' ? 1 : -1) * (e.shiftKey ? 0.1 : 0.01)),
                    true
                  )
                }
              }}
            />
          )
        })}
      </div>
      <div className="ed-grid2">
        <NumberInput
          caption="Angle"
          label={label + ' gradient angle'}
          title="Angle: 0 runs left to right, 90 top to bottom"
          value={fill.angle}
          min={-360}
          max={360}
          digits={1}
          unit={'\u00b0'}
          disabled={disabled}
          onChange={(v, co) => onChange({ ...fill, angle: v }, co)}
        />
        <div className="ed-gradient-add">
          <Button
            size="sm"
            variant="secondary"
            disabled={disabled || fill.stops.length >= MAX_STOPS}
            onClick={() => {
              const next = addStop(fill.stops)
              set(next, false)
              const added = next.findIndex((s, i) => s !== fill.stops[i])
              setPicked(added < 0 ? next.length - 1 : added)
            }}
          >
            Add stop
          </Button>
        </div>
      </div>
      <Row label={'Stop ' + (at + 1) + ' of ' + fill.stops.length}>
        <div className="ed-stop-edit">
          <ColorField
            label={'Stop ' + (at + 1) + ' colour'}
            hideLabel
            value={stop.color}
            disabled={disabled}
            onChange={(color, co) => set(patchStop(fill.stops, at, { color }), co)}
          />
          <div className="ed-grid2">
            <NumberInput
              caption="Position"
              unit="%"
              label={'Stop ' + (at + 1) + ' position'}
              title="Where the stop sits along the gradient, in percent"
              value={Math.round(stop.offset * 1000) / 10}
              min={0}
              max={100}
              digits={1}
              disabled={disabled}
              onChange={(v, co) => set(moveStop(fill.stops, at, v / 100), co)}
            />
            <NumberInput
              caption="Opacity"
              label={'Stop ' + (at + 1) + ' opacity'}
              title="Opacity of the stop, in percent"
              value={Math.round(stop.opacity * 100)}
              min={0}
              max={100}
              unit="%"
              disabled={disabled}
              onChange={(v, co) => set(patchStop(fill.stops, at, { opacity: v / 100 }), co)}
            />
          </div>
          <Button
            size="sm"
            variant="quiet"
            disabled={disabled || fill.stops.length <= MIN_STOPS}
            onClick={() => {
              set(removeStop(fill.stops, at), false)
              setPicked(Math.max(0, at - 1))
            }}
          >
            Remove this stop
          </Button>
        </div>
      </Row>
    </div>
  )
}
