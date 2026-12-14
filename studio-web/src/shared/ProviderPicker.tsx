import { Fragment } from 'react'
import { writerLine } from '../design/layoutModel'
import { providerName } from '../pictures/generateModel'
import { cx, MenuButton } from '../ui'
import type { ProviderOption } from './pickerModel'
import './pickerButton.css'

export interface ProviderPickerProps {
  /** What the choice is for, said after the name of the button: "writes these designs", "makes this picture". */
  purpose: string
  options: readonly ProviderOption[]
  /** The id of the chosen provider. */
  value: string
  onChange: (id: string) => void
  disabled?: boolean
  align?: 'start' | 'end'
  /** For a narrow place: the provider's name is the first line and the whole model name the second, with no dot between them. */
  stacked?: boolean
}

/** A model name with a chance to break after each dot, which a browser does not take on its own; it breaks at hyphens already. */
const breakable = (model: string) =>
  model.split(/(?<=\.)/).map((part, i) => (
    <Fragment key={i}>
      {i > 0 ? <wbr /> : null}
      {part}
    </Fragment>
  ))

/**
 * The picker of a provider: a small button that reads "Gemini \u00b7 gemini-4-hydrogen" (the words a person already knows from the line
 * beside the action), over the product's one menu. Each item is a choice with the provider's name and, quietly under it, its model.
 * When the two do not fit on one line, the provider stands on the first line and the whole model name on the second; a name longer than
 * the button itself breaks only at a hyphen or a dot.
 */
export function ProviderPicker({
  purpose,
  options,
  value,
  onChange,
  disabled,
  align = 'start',
  stacked = false
}: ProviderPickerProps) {
  const current = options.find((o) => o.id === value)
  const line = current ? writerLine(current.id, current.model) : ''
  return (
    <MenuButton
      label={line + ', ' + purpose}
      trigger="button"
      align={align}
      className="pp"
      disabled={disabled}
      items={options.map((o) => ({
        label: o.name,
        checked: o.id === value,
        disabled: o.disabled,
        reason: o.reason,
        detail: o.model,
        onSelect: () => onChange(o.id)
      }))}
    >
      <span className={cx('pp-line', stacked && 'pp-stacked')}>
        {current?.model ? (
          <>
            <span className="pp-provider">
              {providerName(current.id)}
              {stacked ? null : (
                <span className="pp-dot" aria-hidden="true">
                  {'\u00b7'}
                </span>
              )}
            </span>
            <span className="pp-model">{breakable(current.model)}</span>
          </>
        ) : (
          line
        )}
      </span>
    </MenuButton>
  )
}
