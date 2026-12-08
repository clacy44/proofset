import { useEffect, useId, useRef, type ReactNode } from 'react'
import { Button } from './Button'
import { cx } from './cx'
import { useKeepFocus } from './useKeepFocus'
import './dialog.css'
import './confirmsheet.css'

/** One consequence of the action, said plainly: what changes, and by how much. */
export interface Consequence {
  label: ReactNode
  /** A detail at the right: "2 documents". */
  detail?: ReactNode
}

export interface SheetAction {
  label: string
  onClick: () => void
  /** This action is running: its button spins. */
  busy?: boolean
  disabled?: boolean
}

export interface ConfirmSheetPanelProps {
  title: string
  /** What will happen, said plainly. Any content: a sentence, several paragraphs. */
  children?: ReactNode
  /** What the action touches, in numbers: "42 approved creatives will need approving again". */
  consequences?: readonly Consequence[]
  /** The safe way out and the default: it has the focus on open, and Escape and a click outside do it. */
  safe: SheetAction
  /** The destructive action, in the danger tone. */
  danger?: SheetAction
  /** A third action that is neither: "Save". It sits last. */
  primary?: SheetAction
  /** Something went wrong with the action just tried; shown under the body. */
  error?: ReactNode
  /** Any action is running: every button waits. The focus is kept: when it ends, it goes back to the button that had it. */
  busy?: boolean
  titleId?: string
  /** Fills its parent instead of the dialog width: for showing the panel on a page. */
  inline?: boolean
  className?: string
}

/** The box of a ConfirmSheet without the modal behaviour: used by ConfirmSheet and by the style guide. */
export function ConfirmSheetPanel({
  title,
  children,
  consequences,
  safe,
  danger,
  primary,
  error,
  busy,
  titleId,
  inline,
  className
}: ConfirmSheetPanelProps) {
  const box = useRef<HTMLDivElement>(null)
  useKeepFocus(box, !!busy)
  return (
    <div ref={box} className={cx('dlg-box', 'cs', danger && 'danger', inline && 'inline', className)}>
      <h3 id={titleId}>{title}</h3>
      {children || consequences?.length ? (
        <div className="dlg-b cs-body">
          {children}
          {consequences?.length ? (
            <ul>
              {consequences.map((c, i) => (
                <li key={i}>
                  <span>{c.label}</span>
                  {c.detail ? <code>{c.detail}</code> : null}
                </li>
              ))}
            </ul>
          ) : null}
        </div>
      ) : null}
      {error ? (
        <p className="cs-error" role="alert">
          {error}
        </p>
      ) : null}
      <div className="dlg-a">
        <Button variant="secondary" onClick={safe.onClick} disabled={busy || safe.disabled} data-safe="">
          {safe.label}
        </Button>
        {danger ? (
          <Button
            variant="danger"
            onClick={danger.onClick}
            loading={danger.busy}
            disabled={(busy && !danger.busy) || danger.disabled}
          >
            {danger.label}
          </Button>
        ) : null}
        {primary ? (
          <Button
            variant="primary"
            onClick={primary.onClick}
            loading={primary.busy}
            disabled={(busy && !primary.busy) || primary.disabled}
          >
            {primary.label}
          </Button>
        ) : null}
      </div>
    </div>
  )
}

export interface ConfirmSheetProps extends Omit<ConfirmSheetPanelProps, 'titleId' | 'className' | 'inline'> {
  open: boolean
}

/**
 * A sheet that asks before something is lost or changed: a title, a body that can hold consequence rows, a safe
 * default and a destructive action in the danger tone. Built on the browser's modal dialog, so focus stays inside, the
 * page behind cannot be clicked, and Escape or a click outside does the safe thing.
 */
export function ConfirmSheet({ open, ...panel }: ConfirmSheetProps) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (open && !el.open) {
      el.showModal()
      // the safe action has the focus, whatever order the buttons are in
      el.querySelector<HTMLElement>('[data-safe]')?.focus()
    }
    if (!open && el.open) el.close()
  }, [open])
  return (
    <dialog
      ref={ref}
      className={cx('dlg', panel.danger && 'dlg-danger')}
      aria-labelledby={titleId}
      onCancel={(e) => {
        e.preventDefault() // the owner of the state closes it
        if (!panel.busy) panel.safe.onClick()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget && !panel.busy) panel.safe.onClick()
      }}
    >
      {open ? <ConfirmSheetPanel {...panel} titleId={titleId} /> : null}
    </dialog>
  )
}
