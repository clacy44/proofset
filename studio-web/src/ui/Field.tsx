import { useId, type InputHTMLAttributes, type ReactNode, type TextareaHTMLAttributes } from 'react'
import { cx } from './cx'
import { Icon, type IconName } from './icons'
import { InfoTip } from './InfoTip'
import './field.css'

export type FieldSize = 'normal' | 'small' | 'big'

interface FieldChrome {
  /** The caption above the control, in sentence case. */
  label: string
  /** One sentence under the control: what it is for, or what to do about it. Say only what the label and the value do not (a limit, a consequence); the default is none. */
  help?: ReactNode
  /** What a person may want once: shown in a popover behind a quiet "i" button after the label. */
  info?: ReactNode
  /** "(optional)", said quietly after the label. */
  optional?: boolean
  /** Something said about the field beside its label ("set when created"). Ignored when a count shows. */
  meta?: ReactNode
  /** An error message; replaces the help line and turns the box's border red. */
  error?: string
  /** Shows "length/max" beside the label, turning amber near the limit. */
  maxLength?: number
  /** "big" is the serif title size; "small" is a compact row. */
  size?: FieldSize
  /** The mono face, for identifiers and sizes. */
  mono?: boolean
  /** An icon before the value, as on a locked identifier. */
  icon?: IconName
  /** A rounded search field with a magnifier inside it. */
  search?: boolean
  className?: string
}

/** The count turns hot at this share of the limit. */
const HOT_SHARE = 0.85

function Count({ length, max }: { length: number; max: number }) {
  return (
    <span className={cx('cnt', length >= max * HOT_SHARE && 'hot')} aria-live="off">
      {length}/{max}
    </span>
  )
}

function Chrome({
  id,
  chrome,
  length,
  children
}: {
  id: string
  chrome: FieldChrome
  length: number
  children: ReactNode
}) {
  const { label, help, info, optional, meta, error, maxLength, size = 'normal', className } = chrome
  const note = error ?? help
  const count =
    maxLength !== undefined ? (
      <Count length={length} max={maxLength} />
    ) : meta ? (
      <span className="cnt">{meta}</span>
    ) : null
  const name = (
    <span>
      {label}
      {optional ? <span className="lbl-opt"> (optional)</span> : null}
    </span>
  )
  return (
    <div className={cx('field', size !== 'normal' && 'field-' + size, error && 'field-error', className)}>
      {info ? (
        <div className="lbl-row">
          <label className="lbl" htmlFor={id}>
            {name}
          </label>
          <InfoTip label={label}>{info}</InfoTip>
          {count}
        </div>
      ) : (
        <label className="lbl" htmlFor={id}>
          {name}
          {count}
        </label>
      )}
      {children}
      {note ? (
        <p className={cx('hint', error && 'hint-error')} id={id + '-note'} role={error ? 'alert' : undefined}>
          {note}
        </p>
      ) : null}
    </div>
  )
}

export interface FieldProps extends FieldChrome, Omit<InputHTMLAttributes<HTMLInputElement>, 'size' | 'className'> {}

/** A single-line text field in a box: a visible ring shows the focus. */
export function Field({
  label,
  help,
  info,
  optional,
  meta,
  error,
  maxLength,
  size,
  mono,
  icon,
  search,
  className,
  id,
  ...input
}: FieldProps) {
  const auto = useId()
  const fid = id ?? auto
  const value = input.value ?? input.defaultValue ?? ''
  const chrome: FieldChrome = { label, help, info, optional, meta, error, maxLength, size, className }
  return (
    <Chrome id={fid} chrome={chrome} length={String(value).length}>
      <div className={cx('in-wrap', search && 'in-wrap-search')}>
        {search ? (
          <Icon name="search" className="in-icon in-icon-in" />
        ) : icon ? (
          <Icon name={icon} className="in-icon" />
        ) : null}
        <input
          id={fid}
          type={search ? 'search' : undefined}
          className={cx('in', size === 'big' && 'big', size === 'small' && 'sm', mono && 'mono', search && 'in-search')}
          aria-invalid={error ? true : undefined}
          aria-describedby={help || error ? fid + '-note' : undefined}
          {...input}
        />
      </div>
    </Chrome>
  )
}

export interface TextAreaProps extends FieldChrome, Omit<TextareaHTMLAttributes<HTMLTextAreaElement>, 'className'> {}

/** A multi-line field with the same label, help line and count. */
export function TextArea({
  label,
  help,
  info,
  optional,
  meta,
  error,
  maxLength,
  size,
  mono,
  icon: _icon,
  search: _search,
  className,
  id,
  rows = 3,
  ...input
}: TextAreaProps) {
  const auto = useId()
  const fid = id ?? auto
  const value = input.value ?? input.defaultValue ?? ''
  const chrome: FieldChrome = { label, help, info, optional, meta, error, maxLength, size, className }
  return (
    <Chrome id={fid} chrome={chrome} length={String(value).length}>
      <textarea
        id={fid}
        rows={rows}
        className={cx('in', size === 'big' && 'big', size === 'small' && 'sm', mono && 'mono')}
        aria-invalid={error ? true : undefined}
        aria-describedby={help || error ? fid + '-note' : undefined}
        {...input}
      />
    </Chrome>
  )
}
