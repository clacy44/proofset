import { KeySectionView } from '../settings/KeySection'
import { IDLE, removeSheet, type Phase } from '../settings/settingsModel'
import {
  ACCEPTED,
  fromEnvironment,
  fromEnvironmentUnusable,
  GEMINI,
  OPENAI,
  REFUSED,
  saved,
  UNREACHED
} from '../settings/testing'
import type { ProviderKeyView } from '../api/keys'
import { ConfirmSheetPanel } from '../ui'
import { Part } from './parts'

/*
 * The Settings dialog's provider sections in every state, drawn from props with no request and no typed text: the field is always empty.
 * A box marked data-state is what the screenshots take.
 */

const none = () => undefined

function State({
  label,
  view,
  phase = IDLE,
  replacing = false
}: {
  label: string
  view: ProviderKeyView
  phase?: Phase
  replacing?: boolean
}) {
  return (
    <div className="dev-setting" data-state={label}>
      <span className="dev-label">{label}</span>
      <div className="dlg-box settings-box inline">
        <KeySectionView
          view={view}
          phase={phase}
          replacing={replacing}
          value=""
          onValue={none}
          onSave={none}
          onCheck={none}
          onReplace={none}
          onCancelReplace={none}
          onRemove={none}
        />
      </div>
    </div>
  )
}

const ok = saved(GEMINI, 3)
const open = saved(OPENAI, 2)

export function SettingsParts() {
  const sheet = removeSheet(ok)
  return (
    <Part id="settings" title="Settings: provider keys" note="settings/KeySection.tsx">
      <div className="dev-settings">
        <State label="No key" view={GEMINI} />
        <State label="Key saved" view={ok} />
        <State label="Replacing a saved key" view={ok} replacing />
        <State label="Key cannot be used" view={{ ...open, usable: false }} />
        <State label="Key from the environment" view={fromEnvironment(GEMINI, true)} />
        <State label="Key from the environment cannot be used" view={fromEnvironmentUnusable(OPENAI)} />
        <State
          label="Cannot be changed here"
          view={{
            ...OPENAI,
            editable: false,
            lockedReason: 'This studio was started without a settings file, so its keys cannot be changed here.'
          }}
        />
        <State label="Saving" view={GEMINI} phase={{ kind: 'saving' }} />
        <State label="Checking" view={ok} phase={{ kind: 'checking' }} />
        <State label="Accepted" view={ok} phase={{ kind: 'checked', result: ACCEPTED(ok) }} />
        <State label="Refused" view={open} phase={{ kind: 'checked', result: REFUSED(open) }} />
        <State label="Could not reach" view={ok} phase={{ kind: 'checked', result: UNREACHED(ok) }} />
        <State label="Saved, not checked" view={ok} phase={{ kind: 'notChecked' }} />
        <State
          label="Key refused (under the field)"
          view={GEMINI}
          phase={{
            kind: 'failed',
            action: 'save',
            message: 'A key is 20 to 512 characters long, but this one has 3.',
            field: true,
            reached: true
          }}
        />
        <State
          label="Save failed"
          view={GEMINI}
          phase={{
            kind: 'failed',
            action: 'save',
            message: "The key could not be saved: Proofset's settings file could not be written. Nothing was changed.",
            field: false,
            reached: true
          }}
        />
        <State
          label="Save failed, studio not reached"
          view={GEMINI}
          phase={{
            kind: 'failed',
            action: 'save',
            message: 'The studio server could not be reached.',
            field: false,
            reached: false
          }}
        />
        <State label="Removed" view={GEMINI} phase={{ kind: 'removed' }} />
        <div className="dev-setting" data-state="Remove sheet">
          <span className="dev-label">Remove sheet</span>
          <ConfirmSheetPanel
            title={sheet.title}
            safe={{ label: sheet.keep, onClick: none }}
            danger={{ label: sheet.confirm, onClick: none }}
            inline
          >
            <p>{sheet.body}</p>
          </ConfirmSheetPanel>
        </div>
      </div>
    </Part>
  )
}
