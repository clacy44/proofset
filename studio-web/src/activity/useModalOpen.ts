import { useSyncExternalStore } from 'react'

/** True while a modal dialog is open: a notice would sit under its backdrop and could not be reached. A selector that throws counts as no. */
export function modalIsOpen(): boolean {
  try {
    return typeof document !== 'undefined' && document.querySelector('dialog:modal') !== null
  } catch {
    return false
  }
}

function subscribe(onChange: () => void): () => void {
  if (typeof document === 'undefined') return () => undefined
  // A dialog is opened by setting its attribute, and closed by the browser's own events: look again on each.
  document.addEventListener('close', onChange, true)
  document.addEventListener('cancel', onChange, true)
  const watcher = new MutationObserver(onChange)
  watcher.observe(document.body, { subtree: true, attributes: true, attributeFilter: ['open'] })
  return () => {
    document.removeEventListener('close', onChange, true)
    document.removeEventListener('cancel', onChange, true)
    watcher.disconnect()
  }
}

/** Whether a modal dialog is open now, looked at again whenever one opens or closes and on every render. */
export const useModalOpen = (): boolean => useSyncExternalStore(subscribe, modalIsOpen, () => false)
