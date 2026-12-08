import type { ReactNode } from 'react'
import type { Fill, Point, ShapeLayer, Stroke } from '../../api/types'
import { FillField } from './FillField'
import { NumberInput, Row, Section, Slider } from './controls'
import { useEditorEnv } from '../context'
import { SHAPE_CHOICES, maxRadius, shapeChoice, shapePatch, type ShapeChoice } from './shapeModel'
import { StrokeField } from './StrokeField'
import type { InspectorProps } from './types'

/** A 24 px picture of a kind of shape, drawn from the same numbers the document gets. */
export function ShapeGlyph({ kind, points }: { kind: ShapeChoice | 'custom'; points?: readonly Point[] }) {
  let body: ReactNode
  if (kind === 'rect') body = <rect x="4" y="6" width="16" height="12" rx="1.5" />
  else if (kind === 'ellipse') body = <ellipse cx="12" cy="12" rx="8" ry="6.5" />
  else if (kind === 'arch') body = <path d="M5.5 19V11a6.5 6.5 0 0 1 13 0v8z" />
  else {
    const pts = (kind === 'custom' ? (points ?? []) : shapePatch(kind).points)
      .map((p) => 4 + p.x * 16 + ',' + (5 + p.y * 14))
      .join(' ')
    body = <polygon points={pts} />
  }
  return (
    <svg viewBox="0 0 24 24" className="i" aria-hidden="true" focusable="false">
      {body}
    </svg>
  )
}

/** The kind, the corners, the fill and the outline of a shape. Opacity and the box are the common inspector's. */
export function ShapeInspector({ layer, commit }: InspectorProps<ShapeLayer>) {
  const { session } = useEditorEnv()
  const choice = shapeChoice(layer)
  const radiusMax = Math.max(maxRadius(layer.width, layer.height), Math.ceil(layer.cornerRadius))
  return (
    <>
      <Section title="Shape">
        <div className="ed-kinds" role="group" aria-label="Kind of shape">
          {SHAPE_CHOICES.map((c) => (
            <button
              key={c.id}
              type="button"
              className="ed-kind"
              data-kind={c.id}
              aria-pressed={choice === c.id}
              title={c.label}
              onClick={() => {
                if (choice !== c.id) commit(shapePatch(c.id, layer.cornerRadius))
              }}
            >
              <ShapeGlyph kind={c.id} />
              <span>{c.label}</span>
            </button>
          ))}
          {choice === 'custom' ? (
            <button
              type="button"
              className="ed-kind"
              data-kind="custom"
              aria-pressed
              disabled
              title="An outline from the design"
            >
              <ShapeGlyph kind="custom" points={layer.points} />
              <span>Custom</span>
            </button>
          ) : null}
        </div>
        {choice === 'custom' ? <p className="ed-hint">A new shape replaces this outline</p> : null}
        {layer.shape === 'rect' ? (
          <Row label="Corner radius">
            <div className="ed-radius">
              <Slider
                label="Corner radius"
                value={Math.min(layer.cornerRadius, radiusMax)}
                min={0}
                max={radiusMax}
                step={1}
                onChange={(v) => commit({ cornerRadius: v }, { coalesce: 'radius' })}
                onDone={() => session.endCoalesce()}
              />
              <NumberInput
                label="Corner radius in pixels"
                value={layer.cornerRadius}
                min={0}
                max={radiusMax}
                unit="px"
                digits={0}
                onChange={(v, co) => commit({ cornerRadius: v }, co ? { coalesce: 'radius' } : undefined)}
              />
            </div>
          </Row>
        ) : null}
      </Section>
      <Section title="Fill">
        <FillField
          label="Fill"
          value={layer.fill}
          onChange={(fill: Fill | undefined, co) => commit({ fill }, co ? { coalesce: 'fill' } : undefined)}
        />
      </Section>
      <Section title="Outline">
        <StrokeField
          label="Outline"
          value={layer.stroke}
          onChange={(stroke: Stroke | undefined, co) => commit({ stroke }, co ? { coalesce: 'stroke' } : undefined)}
        />
      </Section>
    </>
  )
}
