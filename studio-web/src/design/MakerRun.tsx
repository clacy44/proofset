import { useEffect, useMemo, useRef, useState } from 'react'
import { useActivityWatch } from '../activity/activityContext'
import type { Job } from '../api/types'
import { Button, cx, Disclosure, Icon, Spinner } from '../ui'
import { isFinishedStatus } from '../jobs/jobView'
import { useJobFollower } from '../jobs/useJobFollower'
import { askedWords, choicesOf } from './choicesModel'
import { CastLine } from './CastLine'
import { CAST_WORDS, type CastInfo } from './castModel'
import { LAYOUT_WORDS, slotsFromEvents, slotWords, writerFromEvents, writerLine, type Slot } from './layoutModel'

export function SlotRow({ slot, failedMessage }: { slot: Slot; failedMessage: string | undefined }) {
  const stopped = slot.state === 'refused' || slot.state === 'notMade' || slot.state === 'stopped'
  const working =
    slot.state === 'waiting' || slot.state === 'asking' || slot.state === 'checking' || slot.state === 'retrying'
  // A call's own failure is said once: when the notice above already says it (the job failed with that sentence), the row keeps only its word.
  const said = slot.state === 'notMade' && failedMessage !== undefined && slot.error === failedMessage
  // A design that is ready says what the look at it came to, in its own sentence, in the row's one line (a failed call's line comes first).
  const [first, ...rest] =
    slot.state === 'refused'
      ? slot.reasons
      : slot.error && !said
        ? [slot.error]
        : slot.state === 'ready' && slot.look
          ? [slot.look]
          : []
  return (
    <li className={cx('lm-slot', stopped && 'stopped')} data-slot={slot.index} data-state={slot.state}>
      <span className="lm-slot-mark" aria-hidden="true">
        {working ? (
          <Spinner size={14} label="" />
        ) : slot.state === 'ready' ? (
          <Icon name="check" size={14} strokeWidth={2.2} />
        ) : (
          <span className="lm-dash" />
        )}
      </span>
      <span className="lm-slot-name">{slot.state === 'ready' && slot.name ? slot.name : 'Design ' + slot.index}</span>
      <span className="lm-slot-word">{slot.casting ? CAST_WORDS.choosing : slotWords(slot.state)}</span>
      {slot.cast ? <CastLine cast={slot.cast} className="lm-slot-cast" /> : null}
      {slot.mendedLead || (slot.mended && slot.mended.length > 0) ? (
        <div className="lm-slot-mended" data-mended="">
          {slot.mendedLead ? <p>{slot.mendedLead}</p> : null}
          {slot.mended && slot.mended.length > 0 ? (
            <ul>
              {slot.mended.map((m, i) => (
                <li key={i}>{m}</li>
              ))}
            </ul>
          ) : null}
        </div>
      ) : null}
      {first ? <p className="lm-slot-why">{first}</p> : null}
      {rest.length > 0 ? (
        <Disclosure variant="plain" className="lm-slot-more" title={LAYOUT_WORDS.why}>
          <ul>
            {rest.map((r, i) => (
              <li key={i}>{r}</li>
            ))}
          </ul>
        </Disclosure>
      ) : null}
    </li>
  )
}

interface RunProps {
  jobId: string
  /** The maker is open in front of the person: a job that ends now raises no notice. */
  visible: boolean
  requested: number
  /** The model the provider list names, until the job's own first stage says it. */
  model: string | undefined
  /** The provider the provider list names, until the job's own first stage says it. */
  provider: string
  /** Layout ids that already have a card of their own. */
  carded: ReadonlySet<string>
  /** The sentence the failed job's notice already says: a row that failed with the same sentence does not say it again. */
  failedMessage: string | undefined
  onSaved: () => void
  /** Who chose the system of each saved design (by its id), so its card can say so once the slot gives way to the card. */
  onCasts?: (casts: Readonly<Record<string, CastInfo>>) => void
  onFinished: (job: Job) => void
  onLost: (message: string) => void
  /** The studio has answered for this job: its Cancel can be pressed (and so can be given the focus). */
  onKnown: () => void
}

/** The slots of the job, with Cancel while it runs. It follows what the studio reports and nothing else. */
export function Run({
  jobId,
  visible,
  requested,
  model,
  provider,
  carded,
  failedMessage,
  onSaved,
  onCasts,
  onFinished,
  onLost,
  onKnown
}: RunProps) {
  const follower = useJobFollower(jobId, onFinished)
  const { job, events, error } = follower
  useActivityWatch(jobId, visible)
  const ended = job ? isFinishedStatus(job.status) : false
  const slots = useMemo(() => slotsFromEvents(events, requested), [events, requested])
  const writer = writerFromEvents(events)
  const [cancelProblem, setCancelProblem] = useState<string>()
  const asked = job ? askedWords(choicesOf(job.request)) : undefined
  const saved = slots.filter((s) => s.state === 'ready').length
  const seen = useRef(0)
  useEffect(() => {
    if (saved > seen.current) onSaved()
    seen.current = saved
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [saved])
  const casts = useRef(onCasts)
  casts.current = onCasts
  useEffect(() => {
    const made = slots.flatMap((s) => (s.layoutId && s.cast ? [[s.layoutId, s.cast] as const] : []))
    if (made.length > 0) casts.current?.(Object.fromEntries(made))
  }, [slots])
  const known = useRef(onKnown)
  known.current = onKnown
  useEffect(() => {
    if (job) known.current()
  }, [job])
  const lost = useRef(onLost)
  lost.current = onLost
  useEffect(() => {
    if (error && !job) lost.current(error)
  }, [error, job])
  // The studio's own words for the step it is at, read out politely.
  const step = [...events].reverse().find((e) => e.type === 'stageStarted' || e.type === 'stageFinished')?.message
  const shown = slots.filter((s) => !(s.state === 'ready' && s.layoutId && carded.has(s.layoutId)))

  return (
    <div className="lm-run" data-phase={ended ? 'ended' : 'running'}>
      {!ended ? (
        <div className="lm-act">
          <Button
            variant="secondary"
            loading={follower.cancelling}
            disabled={!job}
            onClick={async () => setCancelProblem(await follower.cancel())}
          >
            {LAYOUT_WORDS.cancel}
          </Button>
          <span className="lm-writer">
            {writer ? writerLine(writer.provider, writer.model) : writerLine(provider, model)}
          </span>
        </div>
      ) : null}
      {asked ? (
        <p className="lm-asked" data-asked="">
          Asked for: <b>{asked}</b>
        </p>
      ) : null}
      {cancelProblem ? (
        <p className="hint hint-error" role="alert">
          {cancelProblem}
        </p>
      ) : null}
      {shown.length > 0 ? (
        <ul className="lm-slots" aria-label="Designs being made">
          {shown.map((s) => (
            <SlotRow key={s.index} slot={s} failedMessage={failedMessage} />
          ))}
        </ul>
      ) : null}
      <p className="sr-only" role="status">
        {step}
      </p>
    </div>
  )
}
