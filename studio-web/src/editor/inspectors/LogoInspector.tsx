import { useMemo, useRef } from 'react'
import type { LogoLayer, LogoVariant } from '../../api/types'
import { useEditorEnv } from '../context'
import { changer } from './helpers'
import { ReachLine } from './ReachLine'
import { Row, SelectInput, Section, Segmented, type SelectOption } from './controls'
import type { InspectorProps } from './types'

const WORDS: Record<LogoVariant, string> = {
  primary: 'Primary logo',
  secondary: 'Secondary logo',
  mark: 'Logo mark only',
  light: 'For dark backgrounds',
  dark: 'For light backgrounds'
}
const ORDER: LogoVariant[] = ['primary', 'secondary', 'mark', 'light', 'dark']

/** The logo: which of the brand kit's versions, and where it sits in its box. */
export function LogoInspector({ layer, commit }: InspectorProps<LogoLayer>) {
  const { brand } = useEditorEnv()
  const set = changer(commit)
  const version = useRef<HTMLSelectElement>(null)
  const options = useMemo(() => {
    const have = brand?.meta.logoAssets
    const list = ORDER.filter((v) => (have ? Boolean(have[v]) : v === layer.variant) || v === layer.variant)
    return list.map<SelectOption<LogoVariant>>((v) => ({ value: v, label: WORDS[v] }))
  }, [brand, layer.variant])
  return (
    <Section title="Logo">
      <Row label="Version">
        <SelectInput
          label="Logo version"
          value={layer.variant}
          options={options}
          onChange={(variant) => set({ variant })}
          selectRef={version}
        />
      </Row>
      <ReachLine layer={layer} focusTo={version} />
      <Row label="Alignment">
        <Segmented
          label="Logo alignment"
          value={layer.align}
          onChange={(align) => set({ align })}
          options={[
            { value: 'left', label: 'Left' },
            { value: 'center', label: 'Centre' },
            { value: 'right', label: 'Right' }
          ]}
        />
      </Row>
    </Section>
  )
}
