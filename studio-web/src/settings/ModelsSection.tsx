import { useId, useRef, useState, type FormEvent } from 'react'
import type { ModelSettingView, ModelSettingsView } from '../api/models'
import { keysChanged, useKeysVersion } from '../shared/keysVersion'
import { errorText } from '../shared/errors'
import { useLoad } from '../shared/useLoad'
import { Button, cx, Notice, SegmentedControl, Spinner } from '../ui'
import {
  changesOf,
  choiceLabel,
  failureNotice,
  fieldNote,
  helpOf,
  isModelName,
  labelOf,
  LIST_IDLE,
  liveLine,
  MODELS_IDLE,
  MODELS_WORDS,
  modelsBusy,
  resetPending,
  settingsOf,
  shouldAsk,
  shownChoice,
  useDefaultOffered,
  WELLS,
  withDraft,
  withoutDrafts,
  type Drafts,
  type ModelListState,
  type ModelsPhase,
  type Well,
  type WellId
} from './modelsModel'
import { askModelChoices, saveModels, studioModelsApi, type ModelsApi } from './modelsFlow'
import { ModelPick } from './ModelPick'
import { keysStateOf, listsNow, NO_LISTS, withAnswer, type AskedLists } from './askedLists'
import { SETTINGS_WORDS } from './settingsModel'

/** The handlers of the Models part, as the section gives them to its wells. */
interface Handlers {
  onDraft: (view: ModelSettingView, value: string | null) => void
  onSave: (well: Well) => void
  onAsk: (view: ModelSettingView, refresh: boolean) => void
}

/** The list of models of each model setting, by the setting's name; a setting that is not there has not been asked for. */
export type ModelLists = Readonly<Record<string, ModelListState>>

interface WellViewProps extends Handlers {
  well: Well
  settings: readonly ModelSettingView[]
  drafts: Drafts
  phase: ModelsPhase
  lists: ModelLists
}

/** A choice among words: its name and the segmented control on one line, what it is for under them. */
function ModelChoice({
  view,
  drafts,
  phase,
  onDraft
}: Pick<WellViewProps, 'drafts' | 'phase' | 'onDraft'> & { view: ModelSettingView }) {
  const busy = modelsBusy(phase)
  const note = fieldNote(view)
  const label = labelOf(view)
  const chosen = shownChoice(view, drafts)
  const locked = busy || !view.editable
  return (
    <div className="model-row">
      <span className="model-label">{label}</span>
      <SegmentedControl
        size="sm"
        label={label}
        value={chosen ?? ''}
        options={(view.choices ?? []).map((word) => ({ value: word, label: choiceLabel(word), disabled: locked }))}
        onChange={(word) => onDraft(view, word)}
      />
      <p className="key-use">{helpOf(view)}</p>
      {note ? <p className={cx('key-note', note.warn && 'key-note-warn')}>{note.text}</p> : null}
      {resetPending(view, drafts) ? <p className="key-note">{MODELS_WORDS.resetPending}</p> : null}
      {useDefaultOffered(view, drafts) ? (
        <div className="key-actions">
          <Button variant="quiet" size="sm" disabled={busy} onClick={() => onDraft(view, null)}>
            {MODELS_WORDS.useDefault}
          </Button>
        </div>
      ) : null}
    </div>
  )
}

/** One well: a card with its name, its settings, Save and the line that says what the save did. */
function ModelWell({ well, settings, drafts, phase, lists, onDraft, onSave, onAsk }: WellViewProps) {
  const heading = useId()
  const changes = changesOf(settings, drafts)
  const busy = modelsBusy(phase)
  const live = liveLine(phase)
  const notice = failureNotice(phase)
  const editable = settings.some((s) => s.editable)
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (!busy && Object.keys(changes).length > 0) onSave(well)
  }
  return (
    <section className="key-sec" aria-labelledby={heading} data-well={well.id}>
      <div className="key-head">
        <h5 id={heading} className="key-name">
          {well.name}
        </h5>
      </div>
      <form className="model-rows" onSubmit={submit} autoComplete="off">
        {settings.map((view) =>
          isModelName(view) ? (
            <ModelPick
              key={view.setting}
              view={view}
              drafts={drafts}
              list={lists[view.setting] ?? LIST_IDLE}
              phase={phase}
              busy={busy}
              onChoose={onDraft}
              onAsk={onAsk}
            />
          ) : (
            <ModelChoice key={view.setting} view={view} drafts={drafts} phase={phase} onDraft={onDraft} />
          )
        )}
        {editable ? (
          <div className="key-actions">
            <Button
              variant="primary"
              type="submit"
              loading={phase.kind === 'saving'}
              disabled={busy || Object.keys(changes).length === 0}
            >
              {MODELS_WORDS.save}
            </Button>
          </div>
        ) : null}
      </form>
      <p className="key-live" role="status" aria-live="polite" tabIndex={-1}>
        {live ? <span>{live}</span> : null}
      </p>
      {notice ? <Notice tone="hold">{notice}</Notice> : null}
    </section>
  )
}

export interface ModelsSectionViewProps extends Handlers {
  /** What the studio reports; undefined while it is being read or when the read failed. */
  view: ModelSettingsView | undefined
  /** The read failed: the sentence to show, and the way to try again. */
  error?: string
  onRetry: () => void
  drafts: Drafts
  phases: Readonly<Record<WellId, ModelsPhase>>
  lists: ModelLists
}

/**
 * The Models part of the dialog, drawn from what the studio reports and where each request stands. It holds no state of its own, so
 * every state can be drawn from props (the tests do).
 */
export function ModelsSectionView({
  view,
  error,
  onRetry,
  drafts,
  phases,
  lists,
  onDraft,
  onSave,
  onAsk
}: ModelsSectionViewProps) {
  return (
    <section className="settings-part" aria-labelledby="settings-models">
      <h4 id="settings-models" className="sechead">
        {MODELS_WORDS.heading}
      </h4>
      <p className="settings-intro">{MODELS_WORDS.intro}</p>
      {view?.lockedReason ? <p className="key-note">{view.lockedReason}</p> : null}
      {view ? (
        <div className="settings-keys">
          {WELLS.map((well) => (
            <ModelWell
              key={well.id}
              well={well}
              settings={settingsOf(well, view.settings)}
              drafts={drafts}
              phase={phases[well.id]}
              lists={lists}
              onDraft={onDraft}
              onSave={onSave}
              onAsk={onAsk}
            />
          ))}
        </div>
      ) : error ? (
        <Notice
          tone="hold"
          action={
            <Button variant="secondary" size="sm" onClick={onRetry}>
              {SETTINGS_WORDS.tryAgain}
            </Button>
          }
        >
          {MODELS_WORDS.readFailed + ' ' + error}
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

export interface ModelsSectionProps {
  /** Aborted when the dialog closes. */
  signal: () => AbortSignal | undefined
  api?: ModelsApi
}

const IDLE_PHASES: Record<WellId, ModelsPhase> = { designs: MODELS_IDLE, gemini: MODELS_IDLE, openai: MODELS_IDLE }

/** The Models part with its requests: the studio's list is read when the dialog opens and again after a provider key changes. */
export function ModelsSection({ signal, api = studioModelsApi }: ModelsSectionProps) {
  const keys = useKeysVersion()
  const models = useLoad((s) => api.get({ signal: s }), [keys])
  const [drafts, setDrafts] = useState<Drafts>({})
  const [phases, setPhases] = useState(IDLE_PHASES)
  // What the provider listed belongs to the state of the provider keys it was asked under: after a key is saved, replaced or removed, no list
  // is shown until it is asked for again. Saving the models or the webhook does not touch a key and keeps the lists.
  const keySettings = useLoad((s) => api.keys({ signal: s }), [keys])
  const keysState = keysStateOf(keySettings.data)
  const keysNow = useRef(keysState)
  keysNow.current = keysState
  const [asked, setAsked] = useState<AskedLists>(NO_LISTS)
  const root = useRef<HTMLDivElement>(null)
  const list = models.data
  const lists: ModelLists = listsNow(asked, keysState)
  const phaseOf = (id: WellId, phase: ModelsPhase) => setPhases((all) => ({ ...all, [id]: phase }))
  const wellOf = (view: ModelSettingView): Well | undefined => WELLS.find((w) => w.settings.includes(view.setting))
  const focusIn = (id: WellId, selector: string) =>
    requestAnimationFrame(() =>
      root.current?.querySelector<HTMLElement>('[data-well="' + id + '"] ' + selector)?.focus()
    )
  const hooks = (well: Well) => ({
    ...(signal() ? { signal: signal() } : {}),
    phase: (phase: ModelsPhase) => phaseOf(well.id, phase),
    view: (answer: ModelSettingsView) => {
      models.set(answer)
      setDrafts((d) => withoutDrafts(d, well.settings))
    },
    changed: keysChanged,
    answered: (ok: boolean) => focusIn(well.id, ok ? '.key-live' : 'button[type="submit"]'),
    refresh: models.reload
  })
  const onDraft = (view: ModelSettingView, value: string | null) => {
    const well = wellOf(view)
    setDrafts((d) => withDraft(d, view, value))
    if (well && !modelsBusy(phases[well.id])) phaseOf(well.id, MODELS_IDLE)
  }
  const onSave = (well: Well) => {
    if (!list) return
    void saveModels(api, changesOf(settingsOf(well, list.settings), drafts), hooks(well))
  }
  const onAsk = (view: ModelSettingView, refresh: boolean) => {
    if (!shouldAsk(view, lists[view.setting] ?? LIST_IDLE, refresh)) return
    const askedUnder = keysState
    void askModelChoices(api, view.setting, refresh, {
      ...(signal() ? { signal: signal() } : {}),
      list: (state) => setAsked((all) => withAnswer(all, askedUnder, keysNow.current, view.setting, state)),
      refresh: models.reload
    })
  }
  return (
    <div ref={root}>
      <ModelsSectionView
        view={list}
        {...(models.error ? { error: errorText(models.error) } : {})}
        onRetry={models.reload}
        drafts={drafts}
        phases={phases}
        lists={lists}
        onDraft={onDraft}
        onSave={onSave}
        onAsk={onAsk}
      />
    </div>
  )
}
