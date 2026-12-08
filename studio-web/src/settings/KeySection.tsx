import { useId, useRef, useState, type FormEvent } from 'react'
import type { KeyProvider, ProviderKeyView } from '../api/keys'
import { keysChanged } from '../shared/keysVersion'
import { Button, ConfirmSheet, cx, Field, Icon, Notice, StatusBadge } from '../ui'
import { checkSavedKey, removeSavedKey, saveAndCheck, studioKeyApi, type KeyApi } from './settingsFlow'
import {
  canSave,
  changeOffered,
  checkOffered,
  checkTone,
  environmentLine,
  environmentUnusable,
  environmentUnusableLine,
  failureNotice,
  fieldError,
  fieldLabel,
  fieldShown,
  fileAlsoLine,
  IDLE,
  isBusy,
  liveLine,
  removeSheet,
  sectionKind,
  SETTINGS_WORDS,
  shownCheck,
  statusBadge,
  statusWord,
  usageLine,
  type Phase
} from './settingsModel'

export interface KeySectionViewProps {
  view: ProviderKeyView
  phase: Phase
  /** A saved key is being replaced: its field is open. */
  replacing: boolean
  /** The field's text and its change. The text is the key a person types: it goes up to the section and nowhere else. */
  value: string
  onValue: (value: string) => void
  onSave: () => void
  onCheck: () => void
  onReplace: () => void
  onCancelReplace: () => void
  onRemove: () => void
}

/** The tone of the line under the buttons: what the studio said about the key, in the status colours. */
function liveTone(view: ProviderKeyView, phase: Phase): 'ok' | 'block' | 'warn' | undefined {
  const checked = shownCheck(view, phase)
  return checked ? checkTone(checked.outcome) : phase.kind === 'notChecked' ? 'warn' : undefined
}

/**
 * One provider's part of the dialog, drawn from what the studio reports and where the last request stands. It holds no state of its
 * own, so every state can be drawn from props (the style guide and the tests do).
 */
export function KeySectionView({
  view,
  phase,
  replacing,
  value,
  onValue,
  onSave,
  onCheck,
  onReplace,
  onCancelReplace,
  onRemove
}: KeySectionViewProps) {
  const heading = useId()
  const kind = sectionKind(view)
  const busy = isBusy(phase)
  const showField = fieldShown(kind, replacing)
  const live = liveLine(view, phase)
  const tone = liveTone(view, phase)
  const notice = failureNotice(phase)
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (canSave(value.length > 0, phase)) onSave()
  }
  const buttons = (
    <div className="key-actions">
      {showField ? (
        <Button
          variant="primary"
          type="submit"
          loading={phase.kind === 'saving'}
          disabled={!canSave(value.length > 0, phase)}
        >
          {SETTINGS_WORDS.save}
        </Button>
      ) : null}
      {checkOffered(view) && !showField ? (
        <Button variant="secondary" loading={phase.kind === 'checking'} disabled={busy} onClick={onCheck} data-check="">
          {SETTINGS_WORDS.check}
        </Button>
      ) : null}
      {kind === 'saved' && !replacing ? (
        <Button variant="secondary" disabled={busy} onClick={onReplace} data-replace="">
          {SETTINGS_WORDS.replace}
        </Button>
      ) : null}
      {kind === 'saved' && replacing ? (
        <Button variant="secondary" disabled={busy} onClick={onCancelReplace}>
          {SETTINGS_WORDS.cancel}
        </Button>
      ) : null}
      {changeOffered(kind) && !replacing ? (
        <Button variant="quiet" danger disabled={busy} onClick={onRemove} data-remove="">
          {SETTINGS_WORDS.remove}
        </Button>
      ) : null}
    </div>
  )
  return (
    <section className={cx('key-sec', 'key-' + kind)} aria-labelledby={heading}>
      <div className="key-head">
        <h5 id={heading} className="key-name">
          {view.name}
        </h5>
        <StatusBadge status={statusBadge(view)} label={statusWord(view)} />
      </div>
      <p className="key-use">{usageLine(view.provider)}</p>
      {kind === 'environment' ? <p className="key-note">{environmentLine(view)}</p> : null}
      {kind === 'environment' && environmentUnusable(view) ? (
        <p className="key-note key-note-warn">{environmentUnusableLine(view)}</p>
      ) : null}
      {kind === 'environment' && view.fileAlsoHolds ? <p className="key-note">{fileAlsoLine(view)}</p> : null}
      {kind === 'locked' && view.lockedReason ? <p className="key-note">{view.lockedReason}</p> : null}
      {kind === 'unusable' ? <p className="key-note key-note-warn">{SETTINGS_WORDS.unusable}</p> : null}
      {showField ? (
        <form className="key-form" onSubmit={submit} autoComplete="off">
          <Field
            label={fieldLabel(view)}
            help={SETTINGS_WORDS.fieldHelp}
            error={fieldError(phase)}
            type="password"
            autoComplete="off"
            spellCheck={false}
            autoCapitalize="off"
            autoCorrect="off"
            data-1p-ignore=""
            data-lpignore="true"
            data-bwignore=""
            data-form-type="other"
            mono
            readOnly={busy}
            value={value}
            onChange={(e) => onValue(e.target.value)}
          />
          {buttons}
        </form>
      ) : (
        buttons
      )}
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
    </section>
  )
}

export interface KeySectionProps {
  view: ProviderKeyView
  /** The studio's newer answer about this provider (after a save or a removal). */
  onView: (view: ProviderKeyView) => void
  /** The studio's list is read again. */
  onRefresh: () => void
  /** Aborted when the dialog closes. */
  signal: () => AbortSignal | undefined
  api?: KeyApi
}

/** One provider's section with its requests. The typed key lives in this component's state and is emptied when the save has an answer. */
export function KeySection({ view, onView, onRefresh, signal, api = studioKeyApi }: KeySectionProps) {
  const [phase, setPhase] = useState<Phase>(IDLE)
  const [replacing, setReplacing] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [text, setText] = useState('')
  const root = useRef<HTMLDivElement>(null)
  const provider: KeyProvider = view.provider
  const sheet = removeSheet(view)
  const focusIn = (selector: string) =>
    requestAnimationFrame(() => root.current?.querySelector<HTMLElement>(selector)?.focus())
  const hooks = () => ({
    ...(signal() ? { signal: signal() } : {}),
    phase: setPhase,
    view: (v: ProviderKeyView) => {
      onView(v)
      setReplacing(false)
    },
    changed: keysChanged,
    dropText: () => setText(''),
    refresh: onRefresh
  })
  /** The hooks of a save: a saved key puts the focus on the section's status line (always drawn; Check is disabled while the check runs); a failed save puts it on the field. */
  const saveHooks = () => ({ ...hooks(), answered: (ok: boolean) => focusIn(ok ? '.key-live' : 'input') })
  /** The hooks of a removal: its answer puts the focus on the field of the now empty section, or back on Remove when it failed. */
  const removeHooks = () => ({ ...hooks(), answered: (ok: boolean) => focusIn(ok ? 'input' : '[data-remove]') })
  return (
    <div ref={root}>
      <KeySectionView
        view={view}
        phase={phase}
        replacing={replacing}
        value={text}
        onValue={setText}
        onSave={() => void saveAndCheck(api, provider, text, saveHooks())}
        onCheck={() => void checkSavedKey(api, provider, hooks())}
        onReplace={() => {
          setReplacing(true)
          setPhase(IDLE)
          focusIn('input')
        }}
        onCancelReplace={() => {
          setReplacing(false)
          setText('')
          setPhase(IDLE)
          focusIn('[data-replace]')
        }}
        onRemove={() => setConfirming(true)}
      />
      <ConfirmSheet
        open={confirming}
        title={sheet.title}
        safe={{ label: sheet.keep, onClick: () => setConfirming(false) }}
        danger={{
          label: sheet.confirm,
          busy: phase.kind === 'removing',
          onClick: () => void removeSavedKey(api, provider, removeHooks()).then(() => setConfirming(false))
        }}
        busy={phase.kind === 'removing'}
      >
        <p>{sheet.body}</p>
      </ConfirmSheet>
    </div>
  )
}
