import { useEffect, useId, useRef } from 'react'
import { getKeySettings, KEY_PROVIDERS, type KeySettingsView, type ProviderKeyView } from '../api/keys'
import { errorText } from '../shared/errors'
import { useLoad } from '../shared/useLoad'
import { useStorage } from '../shared/useStorage'
import { Button, Notice, Spinner } from '../ui'
import { DeliverySection } from './DeliverySection'
import { FontsSection } from './FontsSection'
import { KeySection } from './KeySection'
import { ModelsSection } from './ModelsSection'
import { SETTINGS_WORDS, storageWords, withView } from './settingsModel'
import './settings.css'

/** The signal of the dialog's own life: aborted when it closes, so a check that is waiting for a provider stops. */
function useClosingSignal(): () => AbortSignal | undefined {
  const ctl = useRef<AbortController>(undefined)
  useEffect(() => {
    const own = new AbortController()
    ctl.current = own
    return () => own.abort()
  }, [])
  return () => ctl.current?.signal
}

/** What the dialog shows when it is open: the providers' keys, then where the work is saved. Mounted only while open, so what it holds goes when it closes. */
function SettingsBody({ onClose }: { onClose: () => void }) {
  const signal = useClosingSignal()
  const keys = useLoad((s) => getKeySettings({ signal: s }), [])
  const storage = storageWords(useStorage())
  const list: KeySettingsView | undefined = keys.data
  // An answer is merged into the newest list, not the one of the render in which its request started.
  const latest = useRef(list)
  latest.current = list
  const put = (view: ProviderKeyView) => {
    if (latest.current) keys.set(withView(latest.current, view))
  }
  const ordered = list
    ? KEY_PROVIDERS.map((p) => list.keys.find((k) => k.provider === p)).filter(
        (k): k is ProviderKeyView => k !== undefined
      )
    : []
  return (
    <>
      <div className="dlg-b settings-body">
        <section className="settings-part" aria-labelledby="settings-keys">
          <h4 id="settings-keys" className="sechead">
            {SETTINGS_WORDS.keysHeading}
          </h4>
          <p className="settings-intro">{SETTINGS_WORDS.intro}</p>
          {list ? (
            <div className="settings-keys">
              {ordered.map((view) => (
                <KeySection key={view.provider} view={view} onView={put} onRefresh={keys.reload} signal={signal} />
              ))}
            </div>
          ) : keys.error ? (
            <Notice
              tone="hold"
              action={
                <Button variant="secondary" size="sm" onClick={keys.reload}>
                  {SETTINGS_WORDS.tryAgain}
                </Button>
              }
            >
              {'The settings could not be read. ' + errorText(keys.error)}
            </Notice>
          ) : (
            <p className="settings-reading" role="status">
              <Spinner size={14} label="" />
              {SETTINGS_WORDS.reading}
            </p>
          )}
        </section>
        <ModelsSection signal={signal} />
        <DeliverySection signal={signal} />
        <FontsSection />
        {storage ? (
          <section className="settings-part" aria-labelledby="settings-storage">
            <h4 id="settings-storage" className="sechead">
              {SETTINGS_WORDS.storageHeading}
            </h4>
            <p className="settings-storage">{storage}</p>
          </section>
        ) : null}
      </div>
      <div className="dlg-a">
        <Button variant="secondary" onClick={onClose}>
          {SETTINGS_WORDS.close}
        </Button>
      </div>
    </>
  )
}

export interface SettingsDialogProps {
  open: boolean
  onClose: () => void
}

/**
 * The Settings dialog: a modal box in the same dialog pattern as the others (focus stays inside, Escape and a click outside close it).
 * Its content exists only while it is open, so nothing a person typed is kept after it closes.
 */
export function SettingsDialog({ open, onClose }: SettingsDialogProps) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (open && !el.open) el.showModal()
    if (!open && el.open) el.close()
  }, [open])
  return (
    <dialog
      ref={ref}
      className="dlg"
      aria-labelledby={titleId}
      onCancel={(e) => {
        if (e.target !== e.currentTarget) return // a cancel from the sheet inside is the sheet's own
        e.preventDefault() // the owner of the state closes it
        onClose()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      {open ? (
        <div className="dlg-box settings-box">
          <h3 id={titleId}>{SETTINGS_WORDS.title}</h3>
          <SettingsBody onClose={onClose} />
        </div>
      ) : null}
    </dialog>
  )
}
