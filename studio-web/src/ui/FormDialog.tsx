import { useEffect, useId, useRef, type FormEvent, type ReactNode } from 'react'
import { Button } from './Button'
import { cx } from './cx'
import './dialog.css'
import './formdialog.css'

export interface FormDialogProps {
  open: boolean
  title: string
  /** The fields and any message: block content is fine here. */
  children: ReactNode
  confirmLabel: string
  cancelLabel?: string
  /** The confirm button is not available yet (a field is empty). */
  confirmDisabled?: boolean
  danger?: boolean
  busy?: boolean
  /** Hides the confirm button: a dialog that only informs. */
  hideConfirm?: boolean
  onConfirm: () => void
  onCancel: () => void
  className?: string
}

/**
 * A modal with a form inside: the same box as Dialog, with a free body in place of one paragraph. Enter in a field
 * confirms; Escape and a click outside cancel; focus stays inside while it is open.
 */
export function FormDialog({
  open,
  title,
  children,
  confirmLabel,
  cancelLabel = 'Cancel',
  confirmDisabled,
  danger,
  busy,
  hideConfirm,
  onConfirm,
  onCancel,
  className
}: FormDialogProps) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (open && !el.open) el.showModal()
    if (!open && el.open) el.close()
  }, [open])
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (!confirmDisabled && !busy) onConfirm()
  }
  return (
    <dialog
      ref={ref}
      className={cx('dlg', danger && 'dlg-danger')}
      aria-labelledby={titleId}
      onCancel={(e) => {
        e.preventDefault()
        if (!busy) onCancel()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget && !busy) onCancel()
      }}
    >
      {open ? (
        <form className={cx('dlg-box', 'dlg-form', danger && 'danger', className)} onSubmit={submit}>
          <h3 id={titleId}>{title}</h3>
          <div className="dlg-b dlg-body">{children}</div>
          <div className="dlg-a">
            <Button variant="secondary" onClick={onCancel} disabled={busy}>
              {cancelLabel}
            </Button>
            {hideConfirm ? null : (
              <Button variant="primary" type="submit" danger={danger} loading={busy} disabled={confirmDisabled}>
                {confirmLabel}
              </Button>
            )}
          </div>
        </form>
      ) : null}
    </dialog>
  )
}
