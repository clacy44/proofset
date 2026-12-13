import { useId, useState, type ReactNode } from 'react'
import type { LayoutChoicesAnswer } from '../api/types'
import { LAYOUT_WORDS } from './layoutModel'
import {
  DENSITIES,
  DENSITY_LABELS,
  DENSITY_MEANING,
  STYLE_ANY_MEANING,
  STYLE_LABELS,
  STYLE_MEANING,
  STYLES,
  chooseStyle,
  unavailableFor,
  type DesignChoices as Choices,
  type DesignDensity,
  type DesignStyle
} from './choicesModel'
import './design-choices.css'

const DENSITY_MOVED = 'Density went back to Any.'

interface GroupProps<T extends string> {
  legend: string
  values: readonly T[]
  labels: Record<T, string>
  value: T | undefined
  /** The sentence under the chosen one. */
  meaning: string | undefined
  /** The words the studio does not allow here, each with its reason: their chips are disabled and the reasons are said under the group. */
  unavailable?: Readonly<Record<string, string>>
  /** Said first in the reasons' line: what the page just changed on its own. */
  moved?: string
  disabled: boolean
  onChange: (next: T | undefined) => void
}

/** One group of native radio buttons drawn as chips: the arrow keys move through it, and the chosen one is announced with the legend. */
function Group<T extends string>({
  legend,
  values,
  labels,
  value,
  meaning,
  unavailable = {},
  moved,
  disabled,
  onChange
}: GroupProps<T>) {
  const name = useId()
  const said = useId()
  const chip = (id: string, label: string, chosen: boolean, pick: () => void, why?: string): ReactNode => (
    <label key={id} className="dc-chip" title={why}>
      <input type="radio" name={name} checked={chosen} disabled={disabled || why !== undefined} onChange={pick} />
      <span>{label}</span>
    </label>
  )
  return (
    <fieldset className="dc-group" disabled={disabled} aria-describedby={meaning ? said : undefined}>
      <legend className="dc-legend">{legend}</legend>
      <div className="dc-chips">
        {chip('any', LAYOUT_WORDS.any, value === undefined, () => onChange(undefined))}
        {values.map((v) => chip(v, labels[v], value === v, () => onChange(v), unavailable[v]))}
      </div>
      {meaning ? (
        <p id={said} className="dc-meaning" aria-live="polite">
          {meaning}
        </p>
      ) : null}
      <WhyLine moved={moved} reasons={values.flatMap((v) => unavailable[v] ?? [])} />
    </fieldset>
  )
}

/** What the studio says cannot be chosen, in words under the group (a tooltip alone would not be read), after what the page moved on its own. */
export function WhyLine({ moved, reasons }: { moved?: string; reasons: string[] }) {
  const words = [...(moved ? [moved] : []), ...reasons].join(' ')
  return words ? (
    <p className="dc-meaning dc-why" aria-live="polite">
      {words}
    </p>
  ) : null
}

/**
 * The two choices of design direction above the free-text line: a style (or "Any", where the three designs come from three
 * styles) and a density (or none). Each is a radio group; the studio decides what they mean, and this says so in a sentence.
 */
export function DesignChoices({
  value,
  disabled,
  table,
  onChange
}: {
  value: Choices
  disabled: boolean
  /** The studio's table of what goes with what; absent while it loads and when the route failed, and then every chip is enabled. */
  table?: LayoutChoicesAnswer
  onChange: (next: Choices) => void
}) {
  const { style, density } = value
  const [moved, setMoved] = useState<string>()
  return (
    <div className="dc">
      <Group<DesignStyle>
        legend={LAYOUT_WORDS.style}
        values={STYLES}
        labels={STYLE_LABELS}
        value={style}
        meaning={style ? STYLE_MEANING[style] : STYLE_ANY_MEANING}
        disabled={disabled}
        onChange={(next) => {
          const change = chooseStyle(value, next, table)
          setMoved(change.moved ? DENSITY_MOVED : undefined)
          onChange(change.choices)
        }}
      />
      <Group<DesignDensity>
        legend={LAYOUT_WORDS.density}
        values={DENSITIES}
        labels={DENSITY_LABELS}
        value={density}
        meaning={density ? DENSITY_MEANING[density] : undefined}
        unavailable={unavailableFor(table, style)}
        moved={moved}
        disabled={disabled}
        onChange={(next) => {
          setMoved(undefined)
          onChange({ ...value, density: next })
        }}
      />
    </div>
  )
}
