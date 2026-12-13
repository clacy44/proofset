import { useState } from 'react'
import { getDelivery, isRecordUnreadable, type DeliveryView } from '../api/delivery'
import { JobProgress } from '../jobs/JobProgress'
import { errorText } from '../shared/errors'
import { useLoad } from '../shared/useLoad'
import { Button, ConfirmSheet, cx, Disclosure, Icon, Notice, Spinner, useToast } from '../ui'
import { startOutcome, studioStartDelivery } from './deliveryFlow'
import { DELIVERY_LINE_WORDS, lineOf, runningTitle, type DeliveryLineFacts } from './deliveryModel'

export interface DeliveryLineViewProps {
  view: DeliveryView
  /** What a creative is called on this screen. */
  name: (key: string) => string
  /** The delivery is started; `confirmed` is true after a person has answered the sheet, so the studio may send what may already be filed. */
  onStart: (confirmed: boolean) => void
  /** The sentence the sheet asks with, or undefined while it is closed. The view asks it itself from what it reports; the studio's own sentence (its view was newer) is given here. */
  asking?: string
  /** Deliver or Retry opens the sheet with this sentence. */
  onAsk: (sentence: string) => void
  /** The sheet is answered with "no". */
  onDismiss: () => void
  /** Deliver or Retry is running its request. */
  starting?: boolean
  /** The delivery that was running has ended: the view is read again. */
  onFinished: () => void
}

/** The sentence of a headline and the mark before it. */
function Headline({ line }: { line: DeliveryLineFacts }) {
  const { headline } = line
  if (!headline) return null
  return (
    <p className={cx('ex-delivery-line', 'ex-delivery-' + headline.tone)}>
      {headline.tone === 'ok' ? <Icon name="check" size={14} strokeWidth={2.2} /> : null}
      {headline.tone === 'warn' ? <Icon name="warn" size={14} strokeWidth={2.2} /> : null}
      <span>{headline.text}</span>
    </p>
  )
}

/**
 * What one export's delivery came to, drawn from what the studio reports: the card of a delivery that runs, or one sentence, the
 * creatives that need a look with the studio's reasons, and the one button. It holds no request of its own, so every state can be drawn
 * from props (the style guide and the tests do), the sheet included.
 */
export function DeliveryLineView({
  view,
  name,
  onStart,
  asking,
  onAsk,
  onDismiss,
  starting,
  onFinished
}: DeliveryLineViewProps) {
  const line = lineOf(view)
  if (line.runningJobId) {
    return (
      <JobProgress
        key={line.runningJobId}
        jobId={line.runningJobId}
        title={runningTitle(view.host)}
        onFinished={onFinished}
        className="ex-delivery-job"
      />
    )
  }
  if (!line.headline && !line.held && !line.off) return null
  const press = () => (line.question ? onAsk(line.question) : onStart(false))
  return (
    <div className="ex-delivery">
      <Headline line={line} />
      {line.receipts.length > 0 ? (
        <Disclosure variant="plain" title={DELIVERY_LINE_WORDS.receipts} className="ex-delivery-receipts">
          <ul>
            {line.receipts.map((r) => (
              <li key={r.key}>
                {name(r.key) + ': '}
                <span className="mono">{r.receipt}</span>
              </li>
            ))}
          </ul>
        </Disclosure>
      ) : null}
      {line.problems.length > 0 ? (
        <div className="ex-skipped ex-delivery-problems">
          <ul>
            {line.problems.map((p) => (
              <li key={p.key} data-state={p.state}>
                <b>{name(p.key)}</b>
                {p.reason}
              </li>
            ))}
          </ul>
        </div>
      ) : null}
      {line.summaryProblem ? <p className="ex-delivery-note">{line.summaryProblem}</p> : null}
      {line.held ? <p className="ex-delivery-note">{line.held}</p> : null}
      {line.off ? <p className="ex-delivery-note">{DELIVERY_LINE_WORDS.off}</p> : null}
      {line.action ? (
        <div className="ex-delivery-actions">
          <Button variant="secondary" size="sm" loading={starting} onClick={press} data-delivery={line.action}>
            {line.action === 'retry' ? DELIVERY_LINE_WORDS.retry : DELIVERY_LINE_WORDS.deliver}
          </Button>
        </div>
      ) : null}
      <ConfirmSheet
        open={asking !== undefined}
        title={DELIVERY_LINE_WORDS.retryTitle}
        safe={{ label: DELIVERY_LINE_WORDS.retryKeep, onClick: onDismiss }}
        danger={{
          label: DELIVERY_LINE_WORDS.retry,
          busy: starting,
          onClick: () => onStart(true)
        }}
        busy={starting}
      >
        <p>{asking}</p>
      </ConfirmSheet>
    </div>
  )
}

/** The line when the delivery could not be read: the sentence, and Try again. */
export function DeliveryUnreadableView({ sentence, onTryAgain }: { sentence: string; onTryAgain: () => void }) {
  return (
    <div className="ex-delivery">
      <p className="ex-delivery-line ex-delivery-warn">
        <Icon name="warn" size={14} strokeWidth={2.2} />
        <span>{sentence}</span>
      </p>
      <div className="ex-delivery-actions">
        <Button variant="secondary" size="sm" onClick={onTryAgain}>
          {DELIVERY_LINE_WORDS.tryAgain}
        </Button>
      </div>
    </div>
  )
}

export interface DeliveryLineProps {
  campaignId: string
  exportId: string
  name: (key: string) => string
}

/**
 * The delivery of one export: it reads the studio's report itself (when it is shown, so a history row reads only when it is opened),
 * starts a delivery on Deliver or Retry, and reads again when one ends. Retry asks first from what the view reports; a plain Deliver
 * that the studio answers with confirm_needed (the view was out of date) asks the same sheet with the studio's own sentence. A record
 * that cannot be read is the studio's sentence in a notice; any other refusal (409, 429) is the studio's sentence as a toast.
 */
export function DeliveryLine({ campaignId, exportId, name }: DeliveryLineProps) {
  const toast = useToast()
  const delivery = useLoad((signal) => getDelivery(campaignId, exportId, { signal }), [campaignId, exportId])
  const [starting, setStarting] = useState(false)
  const [asking, setAsking] = useState<string>()
  const [unreadable, setUnreadable] = useState<string>()
  const start = async (confirmed: boolean) => {
    setStarting(true)
    setAsking(undefined)
    setUnreadable(undefined)
    try {
      const out = await startOutcome(studioStartDelivery, campaignId, exportId, confirmed)
      if (out.kind === 'ask') setAsking(out.sentence)
      else if (out.kind === 'unreadable') setUnreadable(out.sentence)
      else if (out.kind === 'refused') toast.show({ tone: 'error', message: out.sentence })
    } finally {
      setStarting(false)
      // After a refusal the page's picture may be out of date (a delivery already runs, or finished); after a start, the job is there to follow.
      delivery.reload()
    }
  }
  if (delivery.data) {
    return (
      <>
        <DeliveryLineView
          view={delivery.data}
          name={name}
          onStart={(confirmed) => void start(confirmed)}
          asking={asking}
          onAsk={setAsking}
          onDismiss={() => setAsking(undefined)}
          starting={starting}
          onFinished={delivery.reload}
        />
        {unreadable ? <Notice tone="hold">{unreadable}</Notice> : null}
      </>
    )
  }
  if (delivery.error) {
    // The studio's own sentence says what could not be read; the page adds nothing to it.
    const sentence = isRecordUnreadable(delivery.error)
      ? errorText(delivery.error)
      : DELIVERY_LINE_WORDS.unreadable + ' ' + errorText(delivery.error)
    return <DeliveryUnreadableView sentence={sentence} onTryAgain={delivery.reload} />
  }
  return (
    <p className="ex-delivery-reading" role="status">
      <Spinner size={14} label="" />
      {DELIVERY_LINE_WORDS.reading}
    </p>
  )
}
