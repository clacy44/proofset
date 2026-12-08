import { useEffect, useRef, useState, type ReactNode } from 'react'
import { deleteLayout } from '../api/layouts'
import { isApiError } from '../api/http'
import type { TemplateInfo } from '../api/types'
import { errorText } from '../shared/errors'
import { ConfirmSheet, useToast } from '../ui'
import { LAYOUT_WORDS } from './layoutModel'
import { forgetTemplates } from './templateCatalog'

/**
 * Removing a made layout, the same in the brief and in the editor: a sheet that asks first, the studio's refusal shown as it
 * wrote it (a layout a campaign uses stays: pressing again cannot change that, so the button is off and there is no "Try again"),
 * and once it is gone the shared list of layouts is dropped so every reader asks again.
 */
export function useRemoveLayout(onRemoved: (gone: TemplateInfo) => void): {
  ask: (t: TemplateInfo) => void
  sheet: ReactNode
} {
  const toast = useToast()
  const [removing, setRemoving] = useState<TemplateInfo>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<{ text: string; final: boolean }>()
  /** A press is being handled: a second press does nothing. */
  const working = useRef(false)

  // A refusal that cannot change turns the Remove button off, which would leave the focus nowhere: it goes to the way out.
  const final = error?.final === true
  useEffect(() => {
    if (!final) return
    const safe = Array.from(document.querySelectorAll<HTMLElement>('dialog[open] [data-safe]')).find(
      (b) => b.closest('dialog')?.querySelector('h3')?.textContent === LAYOUT_WORDS.removeTitle
    )
    safe?.focus()
  }, [final])

  const ask = (t: TemplateInfo) => {
    setError(undefined)
    setRemoving(t)
  }
  const remove = async () => {
    if (!removing || working.current) return
    working.current = true
    setBusy(true)
    try {
      await deleteLayout(removing.id)
      forgetTemplates()
      const gone = removing
      setRemoving(undefined)
      toast.show({ tone: 'success', message: LAYOUT_WORDS.removed })
      onRemoved(gone)
    } catch (e) {
      setError({ text: errorText(e), final: isApiError(e) && e.code === 'in_use' })
    } finally {
      working.current = false
      setBusy(false)
    }
  }

  const sheet = (
    <ConfirmSheet
      open={removing !== undefined}
      title={LAYOUT_WORDS.removeTitle}
      error={error?.text}
      busy={busy}
      safe={{ label: LAYOUT_WORDS.keepIt, onClick: () => setRemoving(undefined) }}
      danger={{ label: LAYOUT_WORDS.removeConfirm, onClick: () => void remove(), busy, disabled: error?.final }}
    >
      {removing ? removing.name + ' cannot be brought back.' : ''}
    </ConfirmSheet>
  )
  return { ask, sheet }
}
