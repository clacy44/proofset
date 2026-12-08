import { useId, type ReactNode } from 'react'
import { cx } from './cx'
import './switch.css'

export interface SwitchProps {
  checked: boolean
  onChange: (checked: boolean) => void
  /** What the switch turns on or off. It is the accessible name, and it shows beside the switch unless `hideLabel` is set. */
  label: string
  /** One line under the label saying what happens. */
  description?: ReactNode
  hideLabel?: boolean
  disabled?: boolean
  className?: string
}

/** An on/off setting: a switch that takes effect at once. Use a checkbox only to pick several things from a list. */
export function Switch({ checked, onChange, label, description, hideLabel, disabled, className }: SwitchProps) {
  const id = useId()
  return (
    <div className={cx('switch-row', disabled && 'is-disabled', className)}>
      {hideLabel ? null : (
        <label htmlFor={id} className="switch-text">
          <span className="switch-label">{label}</span>
          {description ? <span className="switch-desc">{description}</span> : null}
        </label>
      )}
      <button
        id={id}
        type="button"
        role="switch"
        className="switch"
        aria-checked={checked}
        aria-label={hideLabel ? label : undefined}
        disabled={disabled}
        onClick={() => onChange(!checked)}
      >
        <span className="switch-knob" aria-hidden="true" />
      </button>
    </div>
  )
}
