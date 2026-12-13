import type { DeliverySettingsView, DeliveryView, WebhookTestView } from '../api/delivery'
import { DeliveryLineView, DeliveryUnreadableView } from '../export/DeliveryLine'
import '../export/export.css'
import { deliveryNote, retryQuestion, DELIVERY_LINE_WORDS } from '../export/deliveryModel'
import { DeliverySectionView } from '../settings/DeliverySection'
import { DELIVERY_IDLE, DELIVERY_WORDS, type DeliveryPhase } from '../settings/deliveryModel'
import { ConfirmSheetPanel, Notice } from '../ui'
import { Part } from './parts'

/*
 * The delivery webhook's two places in every state, drawn from props with no request and no typed text: the fields are always empty.
 * A box marked data-state is what the screenshots take.
 */

const none = () => undefined

const UNREADABLE = "The record of this export's delivery cannot be read, or is not this export's, so nothing was sent."

const OFF: DeliverySettingsView = { configured: false, editable: true }
const ON: DeliverySettingsView = { configured: true, host: 'hook.eu2.example.com', editable: true }

const tested = (outcome: WebhookTestView['outcome'], sentence: string): DeliveryPhase => ({
  kind: 'tested',
  result: { outcome, sentence }
})

function SettingState({
  label,
  view,
  phase = DELIVERY_IDLE,
  replacing = false
}: {
  label: string
  view: DeliverySettingsView
  phase?: DeliveryPhase
  replacing?: boolean
}) {
  return (
    <div className="dev-setting" data-state={label}>
      <span className="dev-label">{label}</span>
      <div className="dlg-box settings-box inline">
        <section className="settings-part">
          <h4 className="sechead">{DELIVERY_WORDS.heading}</h4>
          <p className="settings-intro">{DELIVERY_WORDS.intro}</p>
          <DeliverySectionView
            view={view}
            phase={phase}
            replacing={replacing}
            address=""
            onAddress={none}
            secret=""
            onSecret={none}
            onSave={none}
            onTest={none}
            onReplace={none}
            onCancelReplace={none}
            onRemove={none}
          />
        </section>
      </div>
    </div>
  )
}

const NAMES: Record<string, string> = {
  'tote/1x1/en': 'Tote bag, Square, English',
  'tote/9x16/en': 'Tote bag, Story, English',
  'mug/1x1/en': 'Mug, Square, English',
  'mug/9x16/en': 'Mug, Story, English'
}
const name = (key: string) => NAMES[key] ?? key

const done = (key: string, host = 'hook.eu2.example.com') => ({
  key,
  state: 'delivered' as const,
  host,
  receipt: '1A2b3C4d5E6f7G8h9I0j',
  at: '2026-12-11T10:00:00Z'
})
const held = (key: string) => ({ key, state: 'held' as const, reason: 'Not approved when it was exported.' })

const delivered: DeliveryView = {
  configured: true,
  host: ON.host,
  creatives: ['tote/1x1/en', 'tote/9x16/en', 'mug/1x1/en', 'mug/9x16/en'].map((k) => done(k)),
  summary: 'delivered'
}
const partial: DeliveryView = {
  configured: true,
  host: ON.host,
  creatives: [
    done('tote/1x1/en'),
    done('tote/9x16/en'),
    {
      key: 'mug/1x1/en',
      state: 'notConfirmed',
      reason:
        'Not confirmed: no answer within 200 seconds. The webhook may have filed it. Delivery stopped; look at the scenario\u2019s history before you choose Retry.'
    },
    { key: 'mug/9x16/en', state: 'waiting' }
  ],
  summary: 'waiting'
}
const failedOne: DeliveryView = {
  ...partial,
  creatives: [
    done('tote/1x1/en'),
    done('tote/9x16/en'),
    done('mug/1x1/en'),
    { key: 'mug/9x16/en', state: 'failed', reason: 'Not delivered: the webhook answered HTTP 404.' }
  ]
}

function LineState({ label, view, inRow = false }: { label: string; view: DeliveryView; inRow?: boolean }) {
  const line = (
    <DeliveryLineView view={view} name={name} onStart={none} onAsk={none} onDismiss={none} onFinished={none} />
  )
  return (
    <div className="dev-setting" data-state={label}>
      <span className="dev-label">{label}</span>
      {inRow ? <div className="ex-hrow">{line}</div> : line}
    </div>
  )
}

export function DeliveryParts() {
  return (
    <>
      <Part id="settings-delivery" title="Settings: delivery webhook" note="settings/DeliverySection.tsx">
        <div className="dev-settings">
          <SettingState label="Webhook off" view={OFF} />
          <SettingState label="Saving" view={OFF} phase={{ kind: 'saving' }} />
          <SettingState
            label="Save refused"
            view={OFF}
            phase={{
              kind: 'failed',
              action: 'save',
              message: "The address must be written plainly, as the webhook's own page shows it.",
              reached: true
            }}
          />
          <SettingState label="Webhook on" view={ON} />
          <SettingState label="Sending a test" view={ON} phase={{ kind: 'testing' }} />
          <SettingState
            label="Test delivered"
            view={ON}
            phase={tested('delivered', 'The webhook answered with a receipt: the address and the key work.')}
          />
          <SettingState
            label="Test refused"
            view={ON}
            phase={tested(
              'refused',
              'The webhook refused the key (HTTP 401). Replace the key, then send the test again.'
            )}
          />
          <SettingState label="Replacing" view={ON} replacing />
          <SettingState
            label="Cannot be changed here"
            view={{
              ...OFF,
              editable: false,
              lockedReason: 'This studio was started without a settings file, so its keys cannot be changed here.'
            }}
          />
          <div className="dev-setting" data-state="Remove sheet">
            <span className="dev-label">Remove sheet</span>
            <ConfirmSheetPanel
              title={DELIVERY_WORDS.removeTitle}
              safe={{ label: DELIVERY_WORDS.removeKeep, onClick: none }}
              danger={{ label: DELIVERY_WORDS.removeConfirm, onClick: none }}
              inline
            >
              <p>{DELIVERY_WORDS.removeBody}</p>
            </ConfirmSheetPanel>
          </div>
        </div>
      </Part>
      <Part id="export-delivery" title="Export screen: delivery" note="export/DeliveryLine.tsx">
        <div className="dev-settings">
          <div className="dev-setting" data-state="Note above Export">
            <span className="dev-label">Note above Export</span>
            <div className="ex-start">
              <p className="ex-start-note">{deliveryNote(ON, 3)}</p>
            </div>
          </div>
          <LineState label="Delivered" view={delivered} />
          <LineState
            label="Delivered, two held back"
            view={{
              ...delivered,
              creatives: [...delivered.creatives.slice(0, 2), held('mug/1x1/en'), held('mug/9x16/en')]
            }}
          />
          <LineState label="Not confirmed, with Retry" view={partial} />
          <LineState label="One failed, with Retry" view={failedOne} />
          <LineState label="Summary not confirmed, with Retry" view={{ ...delivered, summary: 'notConfirmed' }} />
          <LineState
            label="A state the page does not know"
            view={{
              ...delivered,
              creatives: [
                ...delivered.creatives.slice(0, 3),
                { key: 'mug/9x16/en', state: 'archived' as never, reason: 'The studio words this.' }
              ],
              summary: 'waiting'
            }}
          />
          <LineState
            label="Never delivered, with Deliver"
            view={{
              ...delivered,
              creatives: delivered.creatives.map((c) => ({ key: c.key, state: 'waiting' as const })),
              summary: 'waiting'
            }}
          />
          <LineState
            label="Everything held back"
            view={{ ...delivered, creatives: delivered.creatives.map((c) => held(c.key)), summary: 'waiting' }}
          />
          <LineState label="Delivered, webhook now off" view={{ ...delivered, configured: false, host: undefined }} />
          <LineState label="In an opened history row" view={partial} inRow />
          <div className="dev-setting" data-state="Retry question, the view was out of date">
            <span className="dev-label">Retry question, the view was out of date (the studio&apos;s sentence)</span>
            <ConfirmSheetPanel
              title={DELIVERY_LINE_WORDS.retryTitle}
              safe={{ label: DELIVERY_LINE_WORDS.retryKeep, onClick: none }}
              danger={{ label: DELIVERY_LINE_WORDS.retry, onClick: none }}
              inline
            >
              <p>1 creative may already be in the scenario. Choose Retry to send it again.</p>
            </ConfirmSheetPanel>
          </div>
          <div className="dev-setting" data-state="Record cannot be read">
            <span className="dev-label">Record cannot be read (the view)</span>
            <DeliveryUnreadableView sentence={UNREADABLE} onTryAgain={none} />
          </div>
          <div className="dev-setting" data-state="Record cannot be read, a start">
            <span className="dev-label">Record cannot be read (a start: the notice under the line)</span>
            <div className="ex-side">
              <DeliveryLineView
                view={partial}
                name={name}
                onStart={none}
                onAsk={none}
                onDismiss={none}
                onFinished={none}
              />
              <Notice tone="hold">{UNREADABLE}</Notice>
            </div>
          </div>
          <div className="dev-setting" data-state="Retry question">
            <span className="dev-label">Retry question</span>
            <ConfirmSheetPanel
              title={DELIVERY_LINE_WORDS.retryTitle}
              safe={{ label: DELIVERY_LINE_WORDS.retryKeep, onClick: none }}
              danger={{ label: DELIVERY_LINE_WORDS.retry, onClick: none }}
              inline
            >
              <p>{retryQuestion(2, true)}</p>
            </ConfirmSheetPanel>
          </div>
        </div>
      </Part>
    </>
  )
}
