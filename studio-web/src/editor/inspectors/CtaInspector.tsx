import type { CtaLayer } from '../../api/types'
import { ctaPreset, CTA_PRESETS, detectCtaPreset, type CtaPresetId } from '../tools/ctaPresets'
import { ColorField } from './ColorField'
import { EffectsSection } from './EffectsSection'
import { FillField } from './FillField'
import { FontControls } from './FontControls'
import { ReachLine } from './ReachLine'
import { changer } from './helpers'
import { NumberInput, Row, Section, Segmented, TextInput, Toggle } from './controls'
import { StrokeField } from './StrokeField'
import type { InspectorProps } from './types'

/** The button builder: the words, a look from the five presets, then every part of the look by hand. */
export function CtaInspector({ layer, commit }: InspectorProps<CtaLayer>) {
  const set = changer(commit)
  const preset = detectCtaPreset(layer)
  const apply = (id: CtaPresetId) => set(ctaPreset(id, { height: layer.height, fontSize: layer.fontSize }))

  return (
    <>
      <Section title="Button">
        <Row label="Button text">
          <TextInput
            label="Button text"
            contentField
            required
            maxLength={40}
            value={layer.text}
            onChange={(text) => set({ text }, 'text')}
          />
        </Row>
        <ReachLine layer={layer} />
        <div className="ed-presets" role="group" aria-label="Look">
          {CTA_PRESETS.map((p) => (
            <button
              key={p.id}
              type="button"
              className="ed-preset"
              aria-pressed={preset === p.id}
              data-preset={p.id}
              onClick={() => apply(p.id)}
            >
              <span className="ed-preset-sample" data-preset={p.id} />
              {p.label}
            </button>
          ))}
        </div>
      </Section>
      <Section title="Colours">
        <div className="ed-row-field">
          <span className="ed-row-label">Fill</span>
          <FillField label="Fill" value={layer.fill} onChange={(fill, co) => set({ fill }, co && 'fill')} />
        </div>
        <ColorField
          label="Text colour"
          value={layer.textColor}
          onChange={(textColor, co) => set({ textColor }, co && 'textColor')}
        />
        <StrokeField
          label="Border"
          value={layer.stroke}
          defaultColor={typeof layer.textColor === 'string' ? layer.textColor : 'brand:ink'}
          onChange={(stroke, co) => set({ stroke }, co && 'stroke')}
        />
      </Section>
      <Section title="Shape">
        <Row label="Corner radius">
          <NumberInput
            label="Corner radius"
            unit="px"
            min={0}
            max={400}
            digits={0}
            value={layer.cornerRadius}
            onChange={(v, co) => set({ cornerRadius: v }, co && 'cornerRadius')}
          />
        </Row>
        <Row label="Icon">
          <Segmented
            label="Icon"
            value={layer.icon}
            onChange={(icon) => set({ icon })}
            options={[
              { value: 'none', label: 'None' },
              { value: 'arrow', label: 'Arrow' },
              { value: 'chevron', label: 'Chevron' }
            ]}
          />
        </Row>
        <div className="ed-grid2">
          <Row label="Padding across">
            <NumberInput
              label="Padding across"
              unit="px"
              min={0}
              max={400}
              digits={0}
              value={layer.paddingX}
              onChange={(v, co) => set({ paddingX: v }, co && 'paddingX')}
            />
          </Row>
          <Row label="Padding down">
            <NumberInput
              label="Padding down"
              unit="px"
              min={0}
              max={400}
              digits={0}
              value={layer.paddingY}
              onChange={(v, co) => set({ paddingY: v }, co && 'paddingY')}
            />
          </Row>
        </div>
        <Toggle label="Fit to text" checked={layer.hug} onChange={(hug) => set({ hug })} />
        {layer.hug ? (
          <Row label="Grow from">
            <Segmented
              label="Edge that stays in place"
              value={layer.anchor}
              onChange={(anchor) => set({ anchor })}
              options={[
                { value: 'left', label: 'Left' },
                { value: 'center', label: 'Centre' },
                { value: 'right', label: 'Right' }
              ]}
            />
          </Row>
        ) : null}
      </Section>
      <Section title="Typography">
        <FontControls font={layer.font} onChange={(font) => set({ font })} />
        <div className="ed-grid2">
          <Row label="Size">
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
        <Toggle
          label="Capital letters"
          checked={layer.transform === 'uppercase'}
          onChange={(on) => set({ transform: on ? 'uppercase' : 'none' })}
        />
      </Section>
      <EffectsSection shadow={layer.shadow} onShadow={(shadow, co) => set({ shadow }, co && 'shadow')} />
    </>
  )
}
