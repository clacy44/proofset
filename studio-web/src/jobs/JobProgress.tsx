import { useMemo, useRef, useEffect, useState, type ReactNode } from 'react'
import { useActivityWatch } from '../activity/activityContext'
import type { Job, JobEvent } from '../api/types'
import { Button, cx, Disclosure, Icon, ProgressLine, Spinner } from '../ui'
import { heroLine, foldFacts, workLines } from './jobFacts'
import {
  counterText,
  elapsedMs,
  foldJob,
  formatElapsed,
  fractionOf,
  isFinishedStatus,
  type JobView,
  notesLabel,
  notesTone,
  type Note,
  type StageView
} from './jobView'
import { useJobFollower } from './useJobFollower'
import './job-progress.css'

/** Lines shown before the rest fold into "Show all". */
const SHOWN = 4

export interface JobProgressProps {
  jobId: string
  /** What the job does, as the card says it: "Exporting 60 creatives". */
  title: string
  /**
   * What the card is called once the job has succeeded ("Creatives created"), or a function of the job as the studio holds it; without
   * it the title stays. A function is also asked when the job failed or was cancelled, so the card does not keep the title of work
   * under way above "Cancelled"; a plain string is for the success only.
   */
  endedTitle?: string | ((job: Job) => string)
  /** Called once when the job has ended, with the job as the server holds it. */
  onFinished?: (job: Job) => void
  /** Called with every event received so far each time one arrives, for a screen that shows what the events produced. */
  onEvents?: (events: readonly JobEvent[]) => void
  /** Shows the Cancel button while the job runs. Default true. */
  cancellable?: boolean
  /**
   * What the card says when the job ended in one of its own ways, and the next action: a sentence, or a list of outcomes
   * with their buttons. Called once the job ended and succeeded; without it the card says how long it took. A job that was
   * cancelled or that failed always says so itself.
   */
  outcome?: (job: Job, view: JobView) => ReactNode
  /** Shows a quiet Dismiss button in the header once the job has ended: the card steps aside. The caller gives it only when the card has no way on of its own. */
  onDismiss?: () => void
  /**
   * How many creatives the job was started for, as the page knew it then: the bar's total ("15 of 30") while the job's own events carry none.
   * A production's events say what is done and never what is to do.
   */
  totalHint?: number
  /** A warning the card has said already in its outcome: it is left out of the list of warnings, so it is read once. */
  hideWarning?: (note: Note) => boolean
  /** One short line under "Cancelled", for what a cancel left behind (the caller knows; the job does not say). */
  cancelNote?: ReactNode
  /** Makes the heading a place focus can be sent to (and sends it there once, when the card appears): a person who pressed "Create creatives" elsewhere lands on the card. */
  focusOnStart?: boolean
  /** card (default) is the card of a job; details is the inside of a history row: no title, no box, the steps always shown. */
  variant?: 'card' | 'details'
  className?: string
}

function Notes({ notes, tone, label }: { notes: readonly Note[]; tone: 'warn' | 'neutral' | 'fail'; label: string }) {
  if (notes.length === 0) return null
  const head = notes.slice(0, SHOWN)
  const rest = notes.slice(SHOWN)
  const line = (n: Note) => (
    <li key={n.seq} data-kind={n.kind}>
      {n.message} {n.detail ? <small className="jp-detail">{n.detail}</small> : null}
    </li>
  )
  return (
    <div className={cx('jp-notes', 'jp-' + tone)} role={tone === 'fail' ? 'alert' : undefined}>
      <h4>
        <Icon name={tone === 'neutral' ? 'wand' : 'warn'} size={14} />
        {label}
      </h4>
      <ul>{head.map(line)}</ul>
      {rest.length > 0 ? (
        <details>
          <summary>Show all {notes.length}</summary>
          <ul>{rest.map(line)}</ul>
        </details>
      ) : null}
    </div>
  )
}

/** One step of the log: its name, where it got to, and its counter. The studio's own sentences, which carry timings, are not repeated here. */
function Step({ stage }: { stage: StageView }) {
  return (
    <li className={cx('jp-stage', 'jp-' + stage.state)} data-stage={stage.id} data-state={stage.state}>
      <span className="jp-mark" aria-hidden="true">
        {stage.state === 'running' ? (
          <Spinner size={12} label="" />
        ) : stage.state === 'done' ? (
          <Icon name="check" size={12} strokeWidth={2.4} />
        ) : (
          <span className="jp-dash" />
        )}
      </span>
      <span className="jp-text">
        <b>{stage.label}</b>
        {stage.state === 'stopped' ? <small>Stopped before it finished</small> : null}
      </span>
      {stage.counter ? <span className="jp-steps mono">{counterText(stage.counter)}</span> : null}
    </li>
  )
}

/**
 * One card for a job: while it runs, the title, a bar, "12 of 60", the name of the stage it is in, and Cancel. When it ends
 * the card says how it ended in one sentence (or the caller's outcome with its next action), keeps any problems in a
 * list, and holds the log of steps behind "Show steps". It follows what the server reports and nothing else; opening it on
 * a job that is already running (after a reload) or already over (its details in the history) shows the same thing.
 */
export function JobProgress({
  jobId,
  title,
  endedTitle,
  onFinished,
  onEvents,
  cancellable = true,
  outcome,
  variant = 'card',
  onDismiss,
  focusOnStart,
  totalHint,
  cancelNote,
  hideWarning,
  className
}: JobProgressProps) {
  const follower = useJobFollower(jobId, onFinished)
  const { job, events, error } = follower
  // A card in front of the person is how they see this job end: the activity layer raises no notice for it.
  useActivityWatch(jobId, variant === 'card')
  const eventsRef = useRef(onEvents)
  eventsRef.current = onEvents
  useEffect(() => {
    eventsRef.current?.(events)
  }, [events])
  const headingRef = useRef<HTMLHeadingElement>(null)
  useEffect(() => {
    if (focusOnStart) headingRef.current?.focus({ preventScroll: false })
    // Once, when the card appears: the key of the card is its job.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  const [cancelMessage, setCancelMessage] = useState<string>()
  const [steps, setSteps] = useState(false)
  const ended = job ? isFinishedStatus(job.status) : false
  const view = useMemo(
    () => foldJob(events, ended ? job?.status : undefined, job?.error, totalHint),
    [events, ended, job?.status, job?.error, totalHint]
  )
  const active = !ended && !error
  const facts = useMemo(() => foldFacts(events), [events])
  const factLines = useMemo(() => {
    const hero = heroLine(facts.heroes)
    return hero ? [...workLines(facts), hero] : workLines(facts)
  }, [facts])
  const loading = !job && !error

  if (error && !job) {
    return (
      <section className={cx('jp', 'jp-gone', className)} data-phase="unknown" role="alert">
        <h3>{title}</h3>
        <p>{error}</p>
      </section>
    )
  }

  const total = job && ended ? elapsedMs(job, 0) : undefined
  const fraction = fractionOf(view.counter)
  const line = loading
    ? 'Reading the job'
    : view.phase === 'succeeded'
      ? 'Finished' + (total !== undefined ? ' in ' + formatElapsed(total) : '')
      : view.phase === 'cancelled'
        ? 'Cancelled' + (view.counter?.total !== undefined ? ' at ' + counterText(view.counter) : '')
        : view.phase === 'failed'
          ? 'It stopped'
          : view.headline
  const details = variant === 'details'
  const next = ended && view.phase === 'succeeded' && job && !details ? outcome?.(job, view) : undefined
  const heading =
    view.phase === 'succeeded' && endedTitle
      ? typeof endedTitle === 'function'
        ? job
          ? endedTitle(job)
          : title
        : endedTitle
      : (view.phase === 'failed' || view.phase === 'cancelled') && typeof endedTitle === 'function' && job
        ? endedTitle(job)
        : title

  const stageList = (
    <ol className="jp-stages">
      {view.stages.map((s) => (
        <Step key={s.id} stage={s} />
      ))}
    </ol>
  )

  // A card that already says what to do next keeps its warnings with the steps; the outcome has said the same thing.
  const warned = hideWarning ? view.warnings.filter((n) => !hideWarning(n)) : view.warnings
  // A correction is told in this list but is not a warning: it is not counted as one, and a list of corrections only is neutral, not amber.
  const warnings = <Notes notes={warned} tone={notesTone(warned)} label={notesLabel(warned)} />

  const cancel = async () => {
    setCancelMessage(await follower.cancel())
  }

  return (
    <section
      className={cx('jp', details && 'jp-details', className)}
      data-phase={loading ? 'loading' : view.phase}
      data-job={jobId}
      aria-label={heading}
      aria-busy={active || undefined}
    >
      <header className="jp-head">
        <div className="jp-title">
          {details ? null : (
            <h3 ref={headingRef} tabIndex={focusOnStart ? -1 : undefined}>
              {heading}
            </h3>
          )}
          {next ? null : (
            <p className="jp-line" aria-live="polite">
              {loading ? <Spinner size={12} label="" /> : null}
              {line}
            </p>
          )}
          {view.phase === 'cancelled' && cancelNote ? (
            <p className="jp-line jp-kept" aria-live="polite">
              {cancelNote}
            </p>
          ) : null}
        </div>
        {cancellable && active && !loading ? (
          <Button size="sm" variant="secondary" loading={follower.cancelling} onClick={() => void cancel()}>
            Cancel
          </Button>
        ) : null}
        {onDismiss && ended ? (
          <Button size="sm" variant="quiet" onClick={onDismiss}>
            Dismiss
          </Button>
        ) : null}
      </header>
      {cancelMessage ? (
        <p className="jp-cancel-error" role="alert">
          {cancelMessage}
        </p>
      ) : null}
      {!loading && active ? (
        <div className="jp-bar">
          <ProgressLine value={fraction} label={title} />
          {view.counter ? <span className="jp-count mono">{counterText(view.counter)}</span> : null}
        </div>
      ) : null}
      {next ? (
        <div className="jp-next" role="status">
          {next}
        </div>
      ) : null}
      {view.phase === 'failed' && job?.error && view.failures.every((f) => f.message !== job.error) ? (
        <div className="jp-notes jp-fail" role="alert">
          <ul>
            <li>{job.error}</li>
          </ul>
        </div>
      ) : null}
      <Notes
        notes={view.failures}
        tone="fail"
        label={view.failures.length === 1 ? '1 problem' : view.failures.length + ' problems'}
      />
      {next ? null : warnings}
      {view.stages.length > 0 ? (
        details ? (
          stageList
        ) : (
          <Disclosure
            variant="plain"
            className="jp-steps-box"
            title={steps ? 'Hide steps' : 'Show steps'}
            open={steps}
            onOpenChange={setSteps}
          >
            {next ? warnings : null}
            {stageList}
          </Disclosure>
        )
      ) : null}
      {factLines.length > 0 ? (
        <ul className="jp-facts" aria-label="What the job used">
          {factLines.map((l) => (
            <li key={l}>{l}</li>
          ))}
        </ul>
      ) : null}
    </section>
  )
}
