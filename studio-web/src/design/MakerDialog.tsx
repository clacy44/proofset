import { useEffect, useRef, type ReactNode } from 'react'
import { Button, cx } from '../ui'
import { LAYOUT_WORDS } from './layoutModel'

/** The dialog the maker lives in (the editor's and the matrix's): its own title and Close, the maker inside without a frame of its own. */
export function MakerDialog({
  open,
  titleId,
  returnTo,
  onClose,
  title = LAYOUT_WORDS.tile,
  className,
  children
}: {
  open: boolean
  titleId: string
  /** The id of the button that opens it: the focus goes back there once it is closed. */ returnTo: string
  onClose: () => void
  /** What the dialog is called: the maker's own name ("New designs") unless the caller says otherwise. */
  title?: string
  /** Added to the dialog's box: the matrix says where it is. */ className?: string
  children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  /** What had the focus when the dialog opened (New designs, Revise this design or the review link): the focus goes back to it. */
  const opener = useRef<HTMLElement | null>(null)
  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (open && !el.open) {
      // Nothing focused (the page body) is no opener: the named button takes the focus on close instead.
      const a = document.activeElement
      opener.current = a instanceof HTMLElement && a !== document.body ? a : null
      el.showModal()
      // The dialog puts the focus on its first button; the one line for a direction is where a person starts.
      el.querySelector<HTMLElement>('.lm .field input:not(:disabled)')?.focus()
    }
    if (!open && el.open) {
      el.close()
      // The focus goes back to what opened the dialog, as long as it is still there and can take it; if not, to the named button.
      const o = opener.current
      opener.current = null
      if (o?.isConnected && !(o as HTMLButtonElement).disabled) o.focus()
      if (!o || document.activeElement !== o) {
        const r = document.getElementById(returnTo) as HTMLButtonElement | null
        if (r && !r.disabled) r.focus()
      }
    }
  }, [open, returnTo])
  return (
    <dialog
      ref={ref}
      className="dlg"
      aria-labelledby={titleId}
      onCancel={(e) => {
        // A sheet inside the dialog (its own dialog element) sends its cancel up the tree too: only this dialog's own is meant.
        if (e.target !== e.currentTarget) return
        e.preventDefault()
        onClose()
      }}
    >
      <div className={cx('dlg-box', 'ed-maker-box', className)}>
        <header className="ed-maker-head">
          <h3 id={titleId}>{title}</h3>
          <Button size="sm" variant="secondary" onClick={onClose}>
            Close
          </Button>
        </header>
        {children}
      </div>
    </dialog>
  )
}
