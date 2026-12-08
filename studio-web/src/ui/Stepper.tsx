import { cx } from './cx'
import { Icon } from './icons'
import './stepper.css'

/** The value after pressing a stepper's minus or plus: moved by `delta` steps and held between min and max. */
export function stepValue(
  value: number,
  delta: number,
  { min = 0, max = Number.POSITIVE_INFINITY, step = 1 }: { min?: number; max?: number; step?: number } = {}
): number {
  const next = value + delta * step
  return Math.min(max, Math.max(min, next))
}

export interface StepperProps {
  value: number
  onChange: (value: number) => void
  /** Names the count: "Candidates". */
  label: string
  min?: number
  max?: number
  step?: number
  disabled?: boolean
  className?: string
}

/** A count with a minus and a plus: for how many of something. */
export function Stepper({
  value,
  onChange,
  label,
  min = 0,
  max = Number.POSITIVE_INFINITY,
  step = 1,
  disabled,
  className
}: StepperProps) {
  const bounds = { min, max, step }
  return (
    <div className={cx('stepper', className)} role="group" aria-label={label}>
      <button
        type="button"
        aria-label={'Fewer ' + label.toLowerCase()}
        disabled={disabled || value <= min}
        onClick={() => onChange(stepValue(value, -1, bounds))}
      >
        <Icon name="minus" />
      </button>
      <output aria-live="polite">{value}</output>
      <button
        type="button"
        aria-label={'More ' + label.toLowerCase()}
        disabled={disabled || value >= max}
        onClick={() => onChange(stepValue(value, 1, bounds))}
      >
        <Icon name="plus" />
      </button>
    </div>
  )
}
