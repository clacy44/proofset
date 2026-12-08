import { useMemo } from 'react'
import type { BrandView, FontFamilyInfo, FontRef } from '../../api/types'
import { useEditorEnv } from '../context'
import { WEIGHT_WORDS } from '../../shared/fonts'
import { SegmentedControl } from '../../ui'
import { Row, SelectInput, type SelectOption } from './controls'

/** A family with this many weights or fewer shows them side by side; more go in a menu. */
const MAX_SEGMENTS = 4

const isBrandToken = (family: string) => family.startsWith('brand:')

/** The family a font names: a brand token is the brand kit's own headline or body family. */
export function resolveFamily(family: string, brand: BrandView | undefined): string | undefined {
  if (family === 'brand:display') return brand?.display.family
  if (family === 'brand:text') return brand?.text.family
  return family
}

/**
 * The weight to show for a layer: its own when the family has it, else the nearest the family has (a tie goes to the
 * heavier). The layer is not changed by showing it.
 */
export function shownWeight(wanted: number, weights: readonly number[]): number {
  let best = weights[0] ?? wanted
  for (const w of weights) {
    const d = Math.abs(w - wanted)
    const bd = Math.abs(best - wanted)
    if (d < bd || (d === bd && w > best)) best = w
  }
  return best
}

/** The families to offer: the brand's own two first (named by what they are), then every other family the studio has. */
export function familyOptions(
  fonts: readonly FontFamilyInfo[],
  brand: BrandView | undefined,
  current: string
): SelectOption<string>[] {
  const head = brand?.display.family ? ' (' + brand.display.family + ')' : ''
  const body = brand?.text.family ? ' (' + brand.text.family + ')' : ''
  const list: SelectOption<string>[] = [
    { value: 'brand:display', label: 'Brand headline font' + head },
    { value: 'brand:text', label: 'Brand body font' + body },
    ...fonts.filter((f) => f.source !== 'brand').map((f) => ({ value: f.family, label: f.family }))
  ]
  if (!list.some((o) => o.value === current)) list.push({ value: current, label: current })
  return list
}

/**
 * The family and weight of a piece of text. The brand's own fonts come first; only the weights the chosen family has
 * are offered, and for a brand font that is the weights of the brand kit's family. A family with one weight says so
 * instead. A layer that names a weight its family lacks shows the nearest one and keeps its own until a choice is made.
 */
export function FontControls({
  font,
  onChange,
  label = 'Font'
}: {
  font: FontRef
  onChange: (font: FontRef) => void
  label?: string
}) {
  const { fonts, brand } = useEditorEnv()
  const families = useMemo(() => familyOptions(fonts, brand, font.family), [fonts, brand, font.family])
  const resolved = resolveFamily(font.family, brand)
  const weights = fonts.find((f) => f.family === resolved)?.weights ?? []
  const shown = shownWeight(font.weight, weights)
  const weightOptions: SelectOption<string>[] = weights.map((n) => ({ value: String(n), label: weightName(n) }))

  const setFamily = (family: string) => {
    if (isBrandToken(family)) {
      const kit = family === 'brand:display' ? brand?.display : brand?.text
      const options = fonts.find((f) => f.family === kit?.family)?.weights ?? []
      onChange({ ...font, family, weight: kit ? shownWeight(kit.weight, options) : font.weight })
      return
    }
    const next = fonts.find((f) => f.family === family)
    onChange({
      ...font,
      family,
      weight: next && next.weights.length > 0 ? shownWeight(font.weight, next.weights) : font.weight
    })
  }
  return (
    <>
      <Row label={label}>
        <SelectInput label={label + ' family'} value={font.family} options={families} onChange={setFamily} />
      </Row>
      {weights.length > 1 ? (
        <Row label="Weight">
          {weights.length <= MAX_SEGMENTS ? (
            <SegmentedControl
              label={label + ' weight'}
              size="sm"
              fill
              options={weights.map((n) => ({ value: String(n), label: weightLabel(n) }))}
              value={String(shown)}
              onChange={(v) => onChange({ ...font, weight: Number(v) })}
            />
          ) : (
            <SelectInput
              label={label + ' weight'}
              value={String(shown)}
              options={weightOptions}
              onChange={(v) => onChange({ ...font, weight: Number(v) })}
            />
          )}
        </Row>
      ) : null}
    </>
  )
}

/** The short name of a weight, for a button: "Bold". */
export function weightLabel(n: number): string {
  return WEIGHT_WORDS[n] ?? String(n)
}

export function weightName(n: number): string {
  return (WEIGHT_WORDS[n] ?? String(n)) + (WEIGHT_WORDS[n] ? ' (' + n + ')' : '')
}
