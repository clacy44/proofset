import { writerLine } from '../design/layoutModel'
import { MenuButton } from '../ui'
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
}

/**
 * The picker of a provider: a small button that reads "Gemini \u00b7 gemini-4-hydrogen" (the words a person already knows from the line
 * beside the action), over the product's one menu. Each item is a choice with the provider's name and, quietly under it, its model.
 */
export function ProviderPicker({ purpose, options, value, onChange, disabled, align = 'start' }: ProviderPickerProps) {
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
      <span className="pp-line">{line}</span>
    </MenuButton>
  )
}
