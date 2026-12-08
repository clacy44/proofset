import type { BadgeLayer, BadgeShape } from '../../api/types'
import { Button } from '../../ui'
import { EditorIcon } from '../icons'
import { ColorField } from './ColorField'
import { FillField } from './FillField'
import { FontControls } from './FontControls'
import { ReachLine } from './ReachLine'
import { changer } from './helpers'
import { NumberInput, Row, Section, Segmented, TextInput, Toggle } from './controls'
import { StrokeField } from './StrokeField'
import type { InspectorProps } from './types'

const SHAPES: { value: BadgeShape; label: string }[] = [
  { value: 'circle', label: 'Circle' },
  { value: 'burst', label: 'Burst' },
  { value: 'ribbon', label: 'Ribbon' },
  { value: 'pill', label: 'Pill' }
]

const MAX_LINES = 3

/** The promotional badge: its shape, one to three lines of words, colours and type. */
export function BadgeInspector({ layer, commit }: InspectorProps<BadgeLayer>) {
  const set = changer(commit)
  const setLine = (i: number, v: string) => set({ lines: layer.lines.map((l, j) => (j === i ? v : l)) }, 'lines')
  return (
    <>
      <Section title="Badge">
        <Segmented label="Badge shape" value={layer.shape} onChange={(shape) => set({ shape })} options={SHAPES} />
        <Row label={layer.lines.length === 1 ? 'Words' : 'Lines'} hint="Up to 24 characters a line">
          <div className="ed-lines">
            {layer.lines.map((line, i) => (
              <div className="ed-line" key={i}>
                <TextInput
                  label={'Badge line ' + (i + 1)}
                  contentField={i === 0}
                  required
                  maxLength={24}
                  value={line}
                  onChange={(v) => setLine(i, v)}
                />
                {layer.lines.length > 1 ? (
                  <button
                    type="button"
                    className="ed-icon-btn"
                    aria-label={'Remove line ' + (i + 1)}
                    title="Remove this line"
                    onClick={() => set({ lines: layer.lines.filter((_, j) => j !== i) })}
                  >
                    <EditorIcon name="trash" />
                  </button>
                ) : null}
              </div>
            ))}
            {layer.lines.length < MAX_LINES ? (
              <Button
                size="sm"
                variant="secondary"
                icon="plus"
                onClick={() => set({ lines: [...layer.lines, 'More'] })}
              >
                Add a line
              </Button>
            ) : null}
          </div>
        </Row>
        <ReachLine layer={layer} />
      </Section>
      <Section title="Colours">
        <div className="ed-row-field">
          <span className="ed-row-label">Fill</span>
          <FillField
            label="Fill"
            value={layer.fill}
            allowNone={false}
            onChange={(fill, co) => fill && set({ fill }, co && 'fill')}
          />
        </div>
        <ColorField
          label="Text colour"
          value={layer.textColor}
          onChange={(textColor, co) => set({ textColor }, co && 'textColor')}
        />
        <StrokeField
          label="Border"
          value={layer.stroke}
          defaultColor={layer.textColor}
          onChange={(stroke, co) => set({ stroke }, co && 'stroke')}
        />
      </Section>
      <Section title="Typography">
        <FontControls font={layer.font} onChange={(font) => set({ font })} />
        <Row label="Largest size">
          <NumberInput
            label="Font size"
            unit="px"
            min={4}
            max={400}
            digits={0}
            value={layer.fontSize}
            onChange={(v, co) => set({ fontSize: v }, co && 'fontSize')}
          />
        </Row>
        <Toggle
          label="Capital letters"
          checked={layer.transform === 'uppercase'}
          onChange={(on) => set({ transform: on ? 'uppercase' : 'none' })}
        />
      </Section>
    </>
  )
}
