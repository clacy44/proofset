import { useEffect, useRef } from 'react'
import { Button } from '../../ui'

interface Row {
  keys: string
  what: string
}

const MAC = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform)

export type ShortcutGroup = { title: string; rows: readonly Row[] }

/**
 * The sheet for one kind of computer. To front and to back are Ctrl+Shift+] and Ctrl+Shift+[ on Windows and Linux (the
 * convention of Adobe's tools) and Option+Command+] and Option+Command+[ on a Mac, where the browsers keep
 * Command+Shift+] and Command+Shift+[ for their tabs. Both combinations work everywhere (shortcuts.ts); the sheet
 * names the one that reaches the page.
 */
export function shortcutGroups(mac: boolean): readonly ShortcutGroup[] {
  const MOD = mac ? 'Cmd' : 'Ctrl'
  return [
    {
      title: 'Tools',
      rows: [
        { keys: 'V', what: 'Select' },
        { keys: 'T', what: 'Text (click or drag on the canvas)' },
        { keys: 'R', what: 'Rectangle' },
        { keys: 'O', what: 'Ellipse' },
        { keys: 'I', what: 'Picture from the library' },
        { keys: 'C', what: 'Crop the selected picture' },
        { keys: 'H, or Space and drag', what: 'Pan' },
      ],
    },
    {
      title: 'Edit',
      rows: [
        { keys: MOD + '+Z', what: 'Undo' },
        { keys: MOD + '+Shift+Z, or Ctrl+Y', what: 'Redo' },
        { keys: MOD + '+D', what: 'Duplicate' },
        { keys: MOD + '+A', what: 'Select all' },
        { keys: 'Delete, or Backspace', what: 'Delete' },
        { keys: 'Arrows', what: 'Nudge 1 px (Shift: 10 px)' },
        { keys: 'Enter', what: 'Keep the crop' },
        { keys: 'Esc', what: 'Deselect, leave a group, or cancel a crop' },
      ],
    },
    {
      title: 'Arrange',
      rows: [
        { keys: MOD + '+G', what: 'Group' },
        { keys: MOD + '+Shift+G', what: 'Ungroup' },
        { keys: MOD + '+]', what: 'Bring forward' },
        { keys: MOD + '+[', what: 'Send backward' },
        { keys: mac ? 'Option+Command+]' : 'Ctrl+Shift+]', what: 'Bring to front' },
        { keys: mac ? 'Option+Command+[' : 'Ctrl+Shift+[', what: 'Send to back' },
        { keys: MOD + '+Shift+L', what: 'Lock or unlock' },
        { keys: MOD + '+Shift+H', what: 'Hide or show' },
      ],
    },
    {
      title: 'View',
      rows: [
        { keys: MOD + '+0', what: 'Fit the creative to the stage' },
        { keys: MOD + '+1', what: 'Show at 100 percent' },
        { keys: MOD + '+Plus, ' + MOD + '+Minus', what: 'Zoom in and out' },
        { keys: 'Mouse wheel', what: 'Zoom about the pointer' },
        { keys: '?', what: 'This sheet' },
      ],
    },
  ]
}

export const SHORTCUT_GROUPS: readonly ShortcutGroup[] = shortcutGroups(MAC)

/** A list of the keyboard shortcuts, in a dialog. */
export function ShortcutsSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (open && !el.open) el.showModal()
    if (!open && el.open) el.close()
  }, [open])
  return (
    <dialog
      ref={ref}
      className="dlg ed-keys"
      aria-label="Keyboard shortcuts"
      onCancel={(e) => {
        e.preventDefault()
        onClose()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      {open ? (
        <div className="dlg-box ed-keys-box">
          <h3>Keyboard shortcuts</h3>
          <div className="ed-keys-grid">
            {SHORTCUT_GROUPS.map((g) => (
              <section key={g.title}>
                <h4>{g.title}</h4>
                <dl>
                  {g.rows.map((r) => (
                    <div key={r.keys + r.what}>
                      <dt>
                        <kbd>{r.keys}</kbd>
                      </dt>
                      <dd>{r.what}</dd>
                    </div>
                  ))}
                </dl>
              </section>
            ))}
          </div>
          <div className="dlg-a">
            <Button variant="primary" onClick={onClose}>
              Close
            </Button>
          </div>
        </div>
      ) : null}
    </dialog>
  )
}
