import { useId, useRef, useState, type FormEvent } from 'react'
import type { DeliverySettingsView } from '../api/delivery'
import { errorText } from '../shared/errors'
import { keysChanged } from '../shared/keysVersion'
import { useLoad } from '../shared/useLoad'
import { Button, ConfirmSheet, cx, Field, Icon, Notice, Spinner } from '../ui'
import {
  canSaveDelivery,
  DELIVERY_IDLE,
  DELIVERY_WORDS,
  deliveryBusy,
  deliveryFieldsShown,
  deliveryKind,
  deliveryLiveLine,
  deliveryLiveTone,
  deliveryNotice,
  onLine,
  testNoteShown,
  type DeliveryPhase
} from './deliveryModel'
import { removeWebhook, saveWebhook, studioDeliveryApi, testWebhook, type DeliveryApi } from './deliveryFlow'
import { SETTINGS_WORDS } from './settingsModel'

export interface DeliverySectionViewProps {
  view: DeliverySettingsView
  phase: DeliveryPhase
  /** A saved webhook is being replaced: its two fields are open. */
  replacing: boolean
  /** The fields' text and its change. What a person types goes up to the section and nowhere else. */
  address: string
  onAddress: (value: string) => void
  secret: string
  onSecret: (value: string) => void
  onSave: () => void
  onTest: () => void
  onReplace: () => void
  onCancelReplace: () => void
  onRemove: () => void
}

/** The attributes that keep a browser, a password manager and a spell checker from keeping what is typed in a field. */
const WRITE_ONLY = {
  type: 'password',
  autoComplete: 'off',
  spellCheck: false,
  autoCapitalize: 'off',
  autoCorrect: 'off',
  'data-1p-ignore': '',
  'data-lpignore': 'true',
  'data-bwignore': '',
  'data-form-type': 'other',
  mono: true
} as const

/**
 * The delivery webhook's well in the dialog, drawn from what the studio reports and where the last request stands. It holds no state of
 * its own, so every state can be drawn from props (the style guide and the tests do).
 */
export function DeliverySectionView({
  view,
  phase,
  replacing,
  address,
  onAddress,
  secret,
  onSecret,
  onSave,
  onTest,
  onReplace,
  onCancelReplace,
  onRemove
}: DeliverySectionViewProps) {
  const heading = useId()
  const kind = deliveryKind(view)
  const busy = deliveryBusy(phase)
  const showFields = deliveryFieldsShown(kind, replacing)
  const ready = canSaveDelivery(address.length > 0, secret.length > 0, phase)
  const live = deliveryLiveLine(phase)
  const tone = deliveryLiveTone(phase)
  const notice = deliveryNotice(phase, SETTINGS_WORDS.unreached)
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (ready) onSave()
  }
  if (kind === 'locked') {
    return (
      <div className="key-sec key-locked">
        {view.lockedReason ? <p className="key-note">{view.lockedReason}</p> : null}
      </div>
    )
  }
  const buttons = (
    <div className="key-actions">
      {showFields ? (
        <Button variant="primary" type="submit" loading={phase.kind === 'saving'} disabled={!ready}>
          {DELIVERY_WORDS.save}
        </Button>
      ) : null}
      {kind === 'on' && !showFields ? (
        <Button variant="secondary" loading={phase.kind === 'testing'} disabled={busy} onClick={onTest} data-test="">
          {DELIVERY_WORDS.test}
        </Button>
      ) : null}
      {kind === 'on' && !replacing ? (
        <Button variant="secondary" disabled={busy} onClick={onReplace} data-replace="">
          {DELIVERY_WORDS.replace}
        </Button>
      ) : null}
      {kind === 'on' && replacing ? (
        <Button variant="secondary" disabled={busy} onClick={onCancelReplace}>
          {DELIVERY_WORDS.cancel}
        </Button>
      ) : null}
      {kind === 'on' && !replacing ? (
        <Button variant="quiet" danger disabled={busy} onClick={onRemove} data-remove="">
          {DELIVERY_WORDS.remove}
        </Button>
      ) : null}
    </div>
  )
  return (
    <div className={cx('key-sec', 'key-' + kind)} role="group" aria-labelledby={kind === 'on' ? heading : undefined}>
      {kind === 'on' ? (
        <div className="key-head">
          <h5 id={heading} className="key-name">
            {onLine(view)}
          </h5>
        </div>
      ) : null}
      {showFields ? (
        <form className="key-form" onSubmit={submit} autoComplete="off">
          <Field
            label={DELIVERY_WORDS.addressLabel}
            {...WRITE_ONLY}
            readOnly={busy}
            value={address}
            onChange={(e) => onAddress(e.target.value)}
          />
          <Field
            label={DELIVERY_WORDS.keyLabel}
            help={DELIVERY_WORDS.keyHint}
            {...WRITE_ONLY}
            readOnly={busy}
            value={secret}
            onChange={(e) => onSecret(e.target.value)}
          />
          {buttons}
        </form>
      ) : (
        buttons
      )}
      {kind === 'on' && !showFields && testNoteShown(phase) ? (
        <p className="key-note">{DELIVERY_WORDS.testNote}</p>
      ) : null}
      <p className={cx('key-live', tone && 'key-live-' + tone)} role="status" aria-live="polite" tabIndex={-1}>
        {live ? (
          <>
            {tone === 'ok' ? <Icon name="check" size={14} strokeWidth={2.2} /> : null}
            {tone === 'block' || tone === 'warn' ? <Icon name="warn" size={14} strokeWidth={2.2} /> : null}
            <span>{live}</span>
          </>
        ) : null}
      </p>
      {notice ? <Notice tone="hold">{notice}</Notice> : null}
    </div>
  )
}

export interface DeliverySectionBodyProps {
  view: DeliverySettingsView
  /** The studio's newer answer (after a save or a removal). */
  onView: (view: DeliverySettingsView) => void
  /** The studio's settings are read again. */
  onRefresh: () => void
  /** Aborted when the dialog closes. */
  signal: () => AbortSignal | undefined
  api?: DeliveryApi
}

/** The webhook's well with its requests. The typed address and key live in this component's state and are emptied when the save has an answer. */
export function DeliverySectionBody({
  view,
  onView,
  onRefresh,
  signal,
  api = studioDeliveryApi
}: DeliverySectionBodyProps) {
  const [phase, setPhase] = useState<DeliveryPhase>(DELIVERY_IDLE)
  const [replacing, setReplacing] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [address, setAddress] = useState('')
  const [secret, setSecret] = useState('')
  const root = useRef<HTMLDivElement>(null)
  const focusIn = (selector: string) =>
    requestAnimationFrame(() => root.current?.querySelector<HTMLElement>(selector)?.focus())
  const hooks = () => ({
    ...(signal() ? { signal: signal() } : {}),
    phase: setPhase,
    view: (v: DeliverySettingsView) => {
      onView(v)
      setReplacing(false)
    },
    changed: keysChanged,
    dropText: () => {
      setAddress('')
      setSecret('')
    },
    refresh: onRefresh
  })
  /** A saved webhook puts the focus on Send a test, the next thing to do; a refused save puts it on the first field. */
  const saveHooks = () => ({ ...hooks(), answered: (ok: boolean) => focusIn(ok ? '[data-test]' : 'input') })
  /** A removal's answer puts the focus on the first field of the now empty part, or back on Remove when it failed. */
  const removeHooks = () => ({ ...hooks(), answered: (ok: boolean) => focusIn(ok ? 'input' : '[data-remove]') })
  return (
    <div ref={root}>
      <DeliverySectionView
        view={view}
        phase={phase}
        replacing={replacing}
        address={address}
        onAddress={setAddress}
        secret={secret}
        onSecret={setSecret}
        onSave={() => void saveWebhook(api, address, secret, saveHooks())}
        onTest={() => void testWebhook(api, hooks())}
        onReplace={() => {
          setReplacing(true)
          setPhase(DELIVERY_IDLE)
          focusIn('input')
        }}
        onCancelReplace={() => {
          setReplacing(false)
          setAddress('')
          setSecret('')
          setPhase(DELIVERY_IDLE)
          focusIn('[data-replace]')
        }}
        onRemove={() => setConfirming(true)}
      />
      <ConfirmSheet
        open={confirming}
        title={DELIVERY_WORDS.removeTitle}
        safe={{ label: DELIVERY_WORDS.removeKeep, onClick: () => setConfirming(false) }}
        danger={{
          label: DELIVERY_WORDS.removeConfirm,
          busy: phase.kind === 'removing',
          onClick: () => void removeWebhook(api, removeHooks()).then(() => setConfirming(false))
        }}
        busy={phase.kind === 'removing'}
      >
        <p>{DELIVERY_WORDS.removeBody}</p>
      </ConfirmSheet>
    </div>
  )
}

export interface DeliverySectionProps {
  /** Aborted when the dialog closes. */
  signal: () => AbortSignal | undefined
  api?: DeliveryApi
}

/** The delivery webhook's part of the Settings dialog: its heading and sentence, and what the studio reports about the webhook. */
export function DeliverySection({ signal, api = studioDeliveryApi }: DeliverySectionProps) {
  const settings = useLoad((s) => api.getSettings({ signal: s }), [])
  const list = settings.data
  return (
    <section className="settings-part" aria-labelledby="settings-delivery">
      <h4 id="settings-delivery" className="sechead">
        {DELIVERY_WORDS.heading}
      </h4>
      <p className="settings-intro">{DELIVERY_WORDS.intro}</p>
      {list ? (
        <DeliverySectionBody view={list} onView={settings.set} onRefresh={settings.reload} signal={signal} api={api} />
      ) : settings.error ? (
        <Notice
          tone="hold"
          action={
            <Button variant="secondary" size="sm" onClick={settings.reload}>
              {SETTINGS_WORDS.tryAgain}
            </Button>
          }
        >
          {'The settings could not be read. ' + errorText(settings.error)}
        </Notice>
      ) : (
        <p className="settings-reading" role="status">
          <Spinner size={14} label="" />
          {SETTINGS_WORDS.reading}
        </p>
      )}
    </section>
  )
}
