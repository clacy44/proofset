import { cx } from './cx'
import './progress.css'

export interface SpinnerProps {
  size?: number
  /** Read by assistive technology; an empty string marks the spinner as decoration. */
  label?: string
  className?: string
}

/** A small ring that turns, in the colour of the text beside it: for a wait of unknown length beside a control. */
export function Spinner({ size = 12, label = 'Working', className }: SpinnerProps) {
  return (
    <span
      className={cx('spin', className)}
      style={{ width: size, height: size }}
      role={label ? 'status' : undefined}
      aria-label={label || undefined}
      aria-hidden={label ? undefined : true}
    />
  )
}

export interface ProgressLineProps {
  /** 0 to 1. Leave out for a wait of unknown length. */
  value?: number
  label?: string
  className?: string
}

/** The three-pixel line that fills along the bottom of a card while work runs. */
export function ProgressLine({ value, label = 'Progress', className }: ProgressLineProps) {
  const known = value !== undefined
  const pct = known ? Math.max(0, Math.min(1, value)) * 100 : undefined
  return (
    <span
      className={cx('prog', !known && 'prog-indeterminate', className)}
      role="progressbar"
      aria-label={label}
      aria-valuemin={known ? 0 : undefined}
      aria-valuemax={known ? 100 : undefined}
      aria-valuenow={pct === undefined ? undefined : Math.round(pct)}
    >
      <i style={pct === undefined ? undefined : { width: pct + '%' }} />
    </span>
  )
}
