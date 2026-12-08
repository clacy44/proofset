import type { TextLayer } from '../../api/types'
import { TextArea } from '../../ui'
import { useEditorEnv, useSessionState } from '../context'
import { accentChoice, accentPatch } from './accentModel'
import { ColorField } from './ColorField'
import { EffectsSection } from './EffectsSection'
import { FontControls } from './FontControls'
import { ReachLine } from './ReachLine'
import { changer } from './helpers'
import { NumberInput, Row, Section, Segmented, Toggle } from './controls'
import type { InspectorProps } from './types'

/** A fit range for a text that has none: the current size is the largest, half of it the smallest. */
function startFit(l: TextLayer, lines: number) {
  const max = Math.round(l.fontSize * 100) / 100
  return {
    minSize: Math.max(6, Math.round(l.fontSize * 0.5)),
    maxSize: max,
    maxLines: l.maxLines ?? Math.max(1, lines || 3)
  }
}

/** The text of a text layer and how it is set: font, size and fit, spacing, alignment, case, colour, effects. */
export function TextInspector({ layer, commit }: InspectorProps<TextLayer>) {
  const { session } = useEditorEnv()
  const metrics = useSessionState((s) => s.metrics[layer.id])
  const set = changer(commit)
  const fit = layer.fit
  const drawn = metrics?.text?.fontSize

  return (
    <>
      <Section title="Text">
        <TextArea
          label="Content"
          data-content-field=""
          rows={4}
          maxLength={500}
          value={layer.text}
          onChange={(e) => set({ text: e.target.value }, 'text')}
          onBlur={() => session.endCoalesce()}
          onKeyDown={(e) => e.stopPropagation()}
        />
        <ReachLine layer={layer} />
      </Section>
      <Section title="Typography" meta={drawn ? 'drawn at ' + Math.round(drawn) + ' px' : undefined}>
        <FontControls font={layer.font} onChange={(font) => set({ font })} />
        <Toggle
          label="Fit to box"
          checked={Boolean(fit)}
          onChange={(on) =>
            set(on ? { fit: startFit(layer, metrics?.text?.lines ?? 0) } : { fit: undefined, maxLines: fit?.maxLines })
          }
        />
        {fit ? (
          <div className="ed-grid2">
            <NumberInput
              caption="Smallest"
              label="Smallest size"
              unit="px"
              min={4}
              max={fit.maxSize}
              digits={0}
              value={fit.minSize}
              onChange={(v, co) => set({ fit: { ...fit, minSize: v } }, co && 'fit-min')}
            />
            <NumberInput
              caption="Largest"
              label="Largest size"
              unit="px"
              min={fit.minSize}
              max={600}
              digits={0}
              value={fit.maxSize}
              onChange={(v, co) => set({ fit: { ...fit, maxSize: v }, fontSize: v }, co && 'fit-max')}
            />
          </div>
        ) : (
          <Row label="Size">
            <NumberInput
              label="Font size"
              unit="px"
              min={4}
              max={600}
              digits={0}
              value={layer.fontSize}
              onChange={(v, co) => set({ fontSize: v }, co && 'fontSize')}
            />
          </Row>
        )}
        <div className="ed-grid2">
          <Row label="Line height">
            <NumberInput
              label="Line height"
              min={0.6}
              max={3}
              step={0.05}
              digits={2}
              value={layer.lineHeight}
              onChange={(v, co) => set({ lineHeight: v }, co && 'lineHeight')}
            />
          </Row>
          <Row label="Letter spacing">
            <NumberInput
              label="Letter spacing"
              unit="em"
              min={-0.1}
              max={0.5}
              step={0.01}
              digits={2}
              value={layer.letterSpacing}
              onChange={(v, co) => set({ letterSpacing: v }, co && 'letterSpacing')}
            />
          </Row>
        </div>
        <Row label="Max lines" hint={fit ? undefined : '0 means no limit'}>
          <NumberInput
            label="Max lines"
            min={fit ? 1 : 0}
            max={30}
            digits={0}
            value={fit ? fit.maxLines : (layer.maxLines ?? 0)}
            onChange={(v, co) =>
              set(
                fit ? { fit: { ...fit, maxLines: Math.round(v) } } : { maxLines: v >= 1 ? Math.round(v) : undefined },
                co && 'maxLines'
              )
            }
          />
        </Row>
      </Section>
      <Section title="Alignment">
        <Segmented
          label="Alignment"
          value={layer.align}
          onChange={(align) => set({ align })}
          options={[
            { value: 'left', label: 'Left' },
            { value: 'center', label: 'Centre' },
            { value: 'right', label: 'Right' }
          ]}
        />
        <Segmented
          label="Vertical alignment"
          value={layer.verticalAlign}
          onChange={(verticalAlign) => set({ verticalAlign })}
          options={[
            { value: 'top', label: 'Top' },
            { value: 'middle', label: 'Middle' },
            { value: 'bottom', label: 'Bottom' }
          ]}
        />
        <Toggle
          label="Capital letters"
          checked={layer.transform === 'uppercase'}
          onChange={(on) => set({ transform: on ? 'uppercase' : 'none' })}
        />
      </Section>
      <Section title="Colour">
        <ColorField
          label="Text colour"
          hideLabel
          value={layer.color}
          onChange={(color, co) => set({ color }, co && 'color')}
        />
        <Row label="Accent line" hint="Follows the line breaks of each size; a text on one line shows in one colour.">
          <Segmented
            label="Accent line"
            value={accentChoice(layer)}
            onChange={(choice) => set(accentPatch(layer, choice))}
            options={[
              { value: 'none', label: 'None' },
              { value: 'first', label: 'First line' },
              { value: 'last', label: 'Last line' }
            ]}
          />
        </Row>
        {layer.accent ? (
          <ColorField
            label="Accent colour"
            value={layer.accent.color}
            onChange={(color, co) => set({ accent: { line: layer.accent?.line ?? 'last', color } }, co && 'accent')}
          />
        ) : null}
      </Section>
      <EffectsSection
        shadow={layer.shadow}
        onShadow={(shadow, co) => set({ shadow }, co && 'shadow')}
        outline={{ value: layer.outline, onChange: (outline, co) => set({ outline }, co && 'outline') }}
      />
    </>
  )
}
