import { useEffect, useId, useRef, type ReactNode } from 'react'
import { Button } from '../ui'

/** A modal sheet wide enough for the panel, with its Close button always in view. Closing gives the keyboard focus back to what opened it. */
export function GenerateDialog({
  open,
  title,
  onClose,
  returnFocusTo,
  children
}: {
  open: boolean
  title: string
  onClose: () => void
  returnFocusTo: () => HTMLElement | null | undefined
  children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  const back = useRef(returnFocusTo)
  back.current = returnFocusTo
  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (open && !el.open) el.showModal()
    if (!open && el.open) {
      el.close()
      back.current()?.focus()
    }
  }, [open])
  return (
    <dialog
      ref={ref}
      className="dlg"
      aria-labelledby={titleId}
      onCancel={(e) => {
        e.stopPropagation()
        e.preventDefault()
        onClose()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      {open ? (
        <div className="dlg-box gen-dialog">
          <header className="gen-dialog-head">
            <h3 id={titleId}>{title}</h3>
            <Button variant="secondary" size="sm" onClick={onClose}>
              Close
            </Button>
          </header>
          {children}
        </div>
      ) : null}
    </dialog>
  )
}
