import type { ButtonHTMLAttributes, ReactNode } from 'react'
import { cx } from './cx'
import './chip.css'

export interface ChipProps {
  /** default: ink outline; muted: a quieter outline; accent: vermilion fill. */
  tone?: 'default' | 'muted' | 'accent'
  children: ReactNode
  className?: string
}

/** A small mono label in a box: a type, a locale, a "Generated" tag. It is not clickable. */
export function Chip({ tone = 'default', children, className }: ChipProps) {
  return <span className={cx('tag', tone !== 'default' && 'tag-' + tone, className)}>{children}</span>
}

export interface FilterPillProps extends Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'className' | 'onChange'> {
  pressed: boolean
  /** A mono count after the label. */
  count?: number | string
  onChange?: (pressed: boolean) => void
  className?: string
}

/** A rounded filter toggle with an optional count: "Hero  12". */
export function FilterPill({ pressed, count, onChange, onClick, className, children, ...rest }: FilterPillProps) {
  return (
    <button
      type="button"
      className={cx('chip', className)}
      aria-pressed={pressed}
      onClick={(e) => {
        onClick?.(e)
        onChange?.(!pressed)
      }}
      {...rest}
    >
      {children}
      {count !== undefined ? <i>{count}</i> : null}
    </button>
  )
}
