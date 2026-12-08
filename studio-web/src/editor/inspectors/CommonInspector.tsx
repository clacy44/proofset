import { useEffect, useState } from 'react'
import type { Layer } from '../../api/types'
import { useEditorEnv } from '../context'
import { EditorIcon } from '../icons'
import { keepsAspect } from '../canvas/gestures'
import { normalizeAngle } from '../canvas/geometry'
import { Section, NumberInput, Slider } from './controls'
import type { InspectorProps } from './types'

/** Position, size, rotation, opacity and the link state: what every layer has. */
export function CommonInspector({ layer, commit }: InspectorProps) {
  const { session } = useEditorEnv()
  const [lock, setLock] = useState(keepsAspect(layer))
  useEffect(() => setLock(keepsAspect(layer)), [layer.id]) // eslint-disable-line react-hooks/exhaustive-deps
  const isGroup = layer.type === 'group'
  const hugs = layer.type === 'cta' && layer.hug
  const apply = (patch: Partial<Layer>, coalesce: boolean, key: string) =>
    commit(patch, coalesce ? { coalesce: key } : undefined)

  const setW = (v: number, co: boolean) => {
    if (lock && layer.height > 0 && layer.width > 0)
      apply({ width: v, height: (v * layer.height) / layer.width }, co, 'size')
    else apply({ width: v }, co, 'width')
  }
  const setH = (v: number, co: boolean) => {
    if (lock && layer.height > 0 && layer.width > 0)
      apply({ height: v, width: (v * layer.width) / layer.height }, co, 'size')
    else apply({ height: v }, co, 'height')
  }

  return (
    <>
      <Section title="Position and size">
        <div className="ed-grid2">
          <NumberInput
            caption="From left"
            label="From left"
            unit="px"
            digits={0}
            value={layer.x}
            step={1}
            onChange={(v, co) => apply({ x: v }, co, 'x')}
          />
          <NumberInput
            caption="From top"
            label="From top"
            unit="px"
            digits={0}
            value={layer.y}
            step={1}
            onChange={(v, co) => apply({ y: v }, co, 'y')}
          />
          <NumberInput
            caption="Width"
            label="Width"
            unit="px"
            digits={0}
            value={layer.width}
            min={1}
            disabled={isGroup || hugs}
            title={hugs ? 'The width follows the text while "Fit to text" is on' : 'Width'}
            onChange={setW}
          />
          <NumberInput
            caption="Height"
            label="Height"
            unit="px"
            digits={0}
            value={layer.height}
            min={1}
            disabled={isGroup}
            onChange={setH}
          />
          <NumberInput
            caption="Rotation"
            label="Rotation in degrees"
            value={layer.rotation}
            min={-180}
            max={180}
            digits={1}
            unit={'\u00b0'}
            disabled={isGroup}
            onChange={(v, co) => apply({ rotation: normalizeAngle(v) }, co, 'rotation')}
          />
          <button
            type="button"
            className="ed-icon-btn ed-grid-end"
            aria-pressed={lock}
            aria-label={lock ? 'Keep proportions: on' : 'Keep proportions: off'}
            title={lock ? 'Proportions are kept' : 'Keep proportions'}
            disabled={isGroup || hugs}
            onClick={() => setLock((l) => !l)}
          >
            <EditorIcon name={lock ? 'link' : 'unlink'} />
          </button>
        </div>
      </Section>
      <Section title="Opacity" meta={Math.round(layer.opacity * 100) + '%'}>
        <Slider
          label="Opacity"
          value={Math.round(layer.opacity * 100)}
          min={0}
          max={100}
          step={1}
          onChange={(v) => commit({ opacity: v / 100 }, { coalesce: 'opacity' })}
          onDone={() => session.endCoalesce()}
        />
      </Section>
    </>
  )
}
