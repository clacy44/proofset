import type { ReactNode } from 'react'
import { ConfirmSheet, ConfirmSheetPanel, type Consequence } from './ConfirmSheet'

export type { Consequence }

export interface DialogPanelProps {
  title: string
  /** A sentence or two about what will happen. */
  children?: ReactNode
  /** What the action touches or removes, as a short ruled list. */
  consequences?: readonly Consequence[]
  confirmLabel: string
  cancelLabel?: string
  /** The action destroys or cannot be undone: the confirm button is red text. */
  danger?: boolean
  /** The action is running: the confirm button spins and both buttons wait. */
  busy?: boolean
  onConfirm: () => void
  onCancel: () => void
  /** The id of the title, for aria-labelledby. */
  titleId?: string
  /** Fills its parent instead of the dialog width: for showing the panel on a page. */
  inline?: boolean
  className?: string
}

/** The sheet's actions for a confirmation: cancel is the safe one; confirm is the danger action when danger is set, otherwise the primary one. */
function actionsOf({
  confirmLabel,
  cancelLabel = 'Cancel',
  danger,
  busy,
  onConfirm,
  onCancel
}: Pick<DialogPanelProps, 'confirmLabel' | 'cancelLabel' | 'danger' | 'busy' | 'onConfirm' | 'onCancel'>) {
  const confirm = { label: confirmLabel, onClick: onConfirm, busy }
  return {
    safe: { label: cancelLabel, onClick: onCancel },
    danger: danger ? confirm : undefined,
    primary: danger ? undefined : confirm
  }
}

/**
 * The box of a confirmation, without the modal behaviour: used by Dialog and by the style guide.
 *
 * @deprecated Use ConfirmSheetPanel: the same box with a safe action, a danger action and an optional third action.
 * This stays as a thin wrapper over it, with the same props, until the screens that use it move.
 */
export function DialogPanel({ title, children, consequences, titleId, inline, className, ...rest }: DialogPanelProps) {
  return (
    <ConfirmSheetPanel
      title={title}
      consequences={consequences}
      {...actionsOf(rest)}
      busy={rest.busy}
      titleId={titleId}
      inline={inline}
      className={className}
    >
      {children ? <p>{children}</p> : null}
    </ConfirmSheetPanel>
  )
}

export interface DialogProps extends Omit<DialogPanelProps, 'titleId' | 'className'> {
  open: boolean
}

/**
 * A confirmation with its consequences. Built on the browser's modal dialog, so focus stays inside,
 * Escape cancels, and the page behind cannot be clicked.
 *
 * @deprecated Use ConfirmSheet: the same dialog with a safe action, a danger action and an optional third action.
 * This stays as a thin wrapper over it, with the same props, until the screens that use it move.
 */
export function Dialog({ open, title, children, consequences, ...rest }: DialogProps) {
  return (
    <ConfirmSheet open={open} title={title} consequences={consequences} {...actionsOf(rest)} busy={rest.busy}>
      {children ? <p>{children}</p> : null}
    </ConfirmSheet>
  )
}
