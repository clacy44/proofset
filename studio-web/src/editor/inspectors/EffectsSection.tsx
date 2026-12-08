import type { Shadow, Stroke } from '../../api/types'
import { Switch } from '../../ui'
import { useSessionState } from '../context'
import { ColorField } from './ColorField'
import { NumberInput, Row, Section, Slider } from './controls'
import { StrokeField } from './StrokeField'
import { useEditorEnv } from '../context'

/** A soft drop shadow sized for this artboard. */
export function defaultShadow(artboardMin: number): Shadow {
  const u = artboardMin / 1080
  return {
    color: 'brand:ink',
    dx: 0,
    dy: Math.round(4 * u * 10) / 10,
    blur: Math.round(10 * u * 10) / 10,
    opacity: 0.35
  }
}

export interface ShadowFieldProps {
  value: Shadow | undefined
  /** coalesce is true for a scrub or a slider; the caller makes the run one undo entry. */
  onChange: (value: Shadow | undefined, coalesce: boolean) => void
}

/** A drop shadow: off, or a colour, an offset, a blur and an opacity. */
export function ShadowField({ value, onChange }: ShadowFieldProps) {
  const { session } = useEditorEnv()
  const art = useSessionState((s) => s.doc.artboard)
  return (
    <div className="ed-shadow">
      <Switch
        label="Shadow"
        checked={!!value}
        onChange={(on) => onChange(on ? defaultShadow(Math.min(art.width, art.height)) : undefined, false)}
      />
      {value ? (
        <div className="ed-stroke-body">
          <ColorField
            label="Shadow colour"
            hideLabel
            value={value.color}
            onChange={(color, co) => onChange({ ...value, color }, co)}
          />
          <div className="ed-grid2">
            <NumberInput
              caption="Across"
              label="Shadow across"
              title="Shadow offset across, in pixels"
              value={value.dx}
              step={1}
              digits={0}
              unit="px"
              onChange={(dx, co) => onChange({ ...value, dx }, co)}
            />
            <NumberInput
              caption="Down"
              label="Shadow down"
              title="Shadow offset down, in pixels"
              value={value.dy}
              step={1}
              digits={0}
              unit="px"
              onChange={(dy, co) => onChange({ ...value, dy }, co)}
            />
          </div>
          <NumberInput
            caption="Blur"
            label="Shadow blur"
            title="Blur in pixels"
            value={value.blur}
            min={0}
            max={200}
            step={1}
            digits={0}
            unit="px"
            onChange={(blur, co) => onChange({ ...value, blur }, co)}
          />
          <Row label={'Strength ' + Math.round(value.opacity * 100) + '%'}>
            <Slider
              label="Shadow strength"
              value={Math.round(value.opacity * 100)}
              min={0}
              max={100}
              step={1}
              onChange={(v) => onChange({ ...value, opacity: v / 100 }, true)}
              onDone={() => session.endCoalesce()}
            />
          </Row>
        </div>
      ) : null}
    </div>
  )
}

export interface EffectsSectionProps {
  shadow: Shadow | undefined
  onShadow: (value: Shadow | undefined, coalesce: boolean) => void
  /** Text has an outline; a button has a border of its own and leaves this out. */
  outline?: { value: Stroke | undefined; onChange: (value: Stroke | undefined, coalesce: boolean) => void }
}

/** Shadow, and for text an outline (contract I.4). */
export function EffectsSection({ shadow, onShadow, outline }: EffectsSectionProps) {
  return (
    <Section title="Effects">
      <ShadowField value={shadow} onChange={onShadow} />
      {outline ? (
        <StrokeField label="Outline" value={outline.value} onChange={outline.onChange} defaultColor="brand:onPrimary" />
      ) : null}
    </Section>
  )
}
