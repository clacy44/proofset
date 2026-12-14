import { useState } from 'react'
import type { ModelSettingView } from '../api/models'
import { providerName } from '../pictures/generateModel'
import { Button, cx, MenuButton, Spinner } from '../ui'
import {
  fieldFailure,
  fieldNote,
  helpOf,
  labelOf,
  listLine,
  MODELS_WORDS,
  modelItems,
  pickLabel,
  shownModel,
  type Drafts,
  type ModelListState,
  type ModelsPhase
} from './modelsModel'

export interface ModelPickProps {
  view: ModelSettingView
  drafts: Drafts
  /** Where the provider's list of models is for this setting. */
  list: ModelListState
  phase: ModelsPhase
  /** A request is running: the list waits. */
  busy: boolean
  /** A name was chosen, or null for the default. */
  onChoose: (view: ModelSettingView, name: string | null) => void
  /** The list is asked for: when the menu opens (refresh false), or when Refresh is pressed (refresh true). */
  onAsk: (view: ModelSettingView, refresh: boolean) => void
}

/**
 * A model setting: its name and a button that opens the provider's list of models, in full names, with the default marked and the name in
 * use always in it. What the provider said about its list is under the help, with Refresh to ask again.
 */
export function ModelPick({ view, drafts, list, phase, busy, onChoose, onAsk }: ModelPickProps) {
  const label = labelOf(view)
  const provider = providerName(view.provider)
  const shown = shownModel(view, drafts)
  const note = fieldNote(view)
  const failure = fieldFailure(phase, view.setting)
  const line = listLine(view, list, provider)
  // Whether the menu shows every name the provider lists: chosen with "All N models", left with "Only the N that fit", kept while the dialog is open.
  const [all, setAll] = useState(false)
  return (
    <div className="model-row" data-setting={view.setting}>
      <span className="model-label">{label}</span>
      <MenuButton
        className="model-pick"
        trigger="button"
        align="end"
        label={pickLabel(label, shown)}
        disabled={busy || !view.editable}
        items={modelItems(
          view,
          drafts,
          list,
          provider,
          (name) => onChoose(view, name),
          all,
          () => setAll(true),
          () => setAll(false)
        )}
        onOpen={() => onAsk(view, false)}
      >
        <span className="model-pick-name">{shown.name}</span>
        {shown.isDefault ? <span className="model-pick-mark">{MODELS_WORDS.defaultMark}</span> : null}
      </MenuButton>
      <p className="key-use">{helpOf(view)}</p>
      {note ? <p className={cx('key-note', note.warn && 'key-note-warn')}>{note.text}</p> : null}
      {failure ? <p className="key-note key-note-warn">{failure}</p> : null}
      {line ? (
        <p className="model-list" role="status" aria-live="polite">
          <span className={cx('model-list-text', line.warn && 'key-note-warn')}>
            {line.asking ? <Spinner size={14} label="" /> : null}
            {line.text}
          </span>
          {line.refresh ? (
            <Button variant="quiet" size="sm" disabled={busy} onClick={() => onAsk(view, true)}>
              {MODELS_WORDS.refresh}
            </Button>
          ) : null}
        </p>
      ) : null}
    </div>
  )
}
