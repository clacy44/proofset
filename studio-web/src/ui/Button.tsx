import type { AnchorHTMLAttributes, ButtonHTMLAttributes, ReactNode } from 'react'
import { cx } from './cx'
import { Icon, type IconName } from './icons'
import { Spinner } from './Progress'
import './button.css'

/**
 * primary: solid ink, the main action of a screen; secondary: outlined; quiet: an underlined link; ghost: a lighter
 * outline; danger: outlined in the blocking red (ask for confirmation first); attention: the one vermilion button of a
 * screen, the next step in the guide band, and nothing else.
 */
export type ButtonVariant = 'primary' | 'secondary' | 'quiet' | 'ghost' | 'danger' | 'attention'
export type ButtonSize = 'sm' | 'md' | 'lg'

interface LookProps {
  variant?: ButtonVariant
  size?: ButtonSize
  /** An icon before the label. */
  icon?: IconName
  /** An icon after the label. */
  iconAfter?: IconName
  /** The action destroys something: it is outlined in the blocking red (the same as variant "danger"). */
  danger?: boolean
}

/** The class names of a button, for an element that is not a Button (a router link, say). */
export function buttonClass({ variant = 'secondary', size = 'md', danger }: LookProps, extra?: string): string {
  return cx(
    variant === 'quiet' ? 'linkbtn' : 'btn',
    variant !== 'quiet' && variant,
    variant !== 'quiet' && size !== 'md' && size,
    danger && 'danger',
    extra
  )
}

export interface ButtonProps extends LookProps, Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'className'> {
  /** Shows a spinner in place of the icon and blocks clicks while true. */
  loading?: boolean
  className?: string
  children?: ReactNode
}

export function Button({
  variant = 'secondary',
  size = 'md',
  icon,
  iconAfter,
  danger,
  loading,
  className,
  children,
  type = 'button',
  disabled,
  ...rest
}: ButtonProps) {
  return (
    <button
      type={type}
      className={buttonClass({ variant, size, danger }, className)}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      {...rest}
    >
      {loading ? <Spinner size={14} label="" /> : icon ? <Icon name={icon} /> : null}
      {children}
      {iconAfter ? <Icon name={iconAfter} /> : null}
    </button>
  )
}

export interface ButtonLinkProps extends LookProps, Omit<AnchorHTMLAttributes<HTMLAnchorElement>, 'className'> {
  className?: string
}

/** The same look on an anchor. */
export function ButtonLink({
  variant = 'secondary',
  size = 'md',
  icon,
  iconAfter,
  danger,
  className,
  children,
  ...rest
}: ButtonLinkProps) {
  return (
    <a className={buttonClass({ variant, size, danger }, className)} {...rest}>
      {icon ? <Icon name={icon} /> : null}
      {children}
      {iconAfter ? <Icon name={iconAfter} /> : null}
    </a>
  )
}
