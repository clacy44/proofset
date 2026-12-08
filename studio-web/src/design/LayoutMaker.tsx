import { useCallback, useEffect, useId, useMemo, useRef, useState, type KeyboardEvent } from 'react'
import { acceptLayout, designLayouts, listLayouts, rejectLayout } from '../api/layouts'
import { listJobs } from '../api/jobs'
import type { Format, Job, MadeLayoutView } from '../api/types'
import { errorText } from '../shared/errors'
import { whenMissing } from '../shared/whenMissing'
import { Button, ConfirmSheet, cx, Disclosure, Field, Icon, InfoTip, Notice, Spinner, useToast } from '../ui'
import { useLoad } from '../shared/useLoad'
import { findActiveJob, isFinishedStatus } from '../jobs/jobView'
import { useJobFollower } from '../jobs/useJobFollower'
import {
  actionWords,
  countOf,
  creativeFirst,
  generateBody,
  LAYOUT_WORDS,
  layoutPreviewUrl,
  outcomeOf,
  previewFormats,
  previewLayout,
  refusalOf,
  requestedOf,
  slotsFromEvents,
  slotWords,
  sourceWords,
  writerFromEvents,
  writerLine,
  type CampaignSheet,
  type Outcome,
  type PreviewSubject,
  type Refusal,
  type Revision,
  type Slot
} from './layoutModel'
import { layoutProblem } from './layoutProblem'
import { forgetCandidates, forgetTemplates } from './templateCatalog'
import { plural } from '../shared/text'
import './layout-maker.css'

/** One way to use a candidate: the brief has one ("Use"), the editor has two ("Use here", "Use for campaign"). */
export interface UseAction {
  id: string
  label: string
  /** Asks first: the studio's own numbers in a sheet, and the layout is used only when it is confirmed. */
  prepare?: (layout: MadeLayoutView) => Promise<CampaignSheet>
  /** What happens once the layout is accepted. A refusal it throws is shown as the studio worded it; the layout stays accepted. */
  run: (layout: MadeLayoutView) => void | Promise<void>
}

/** The creative open in the editor, which every candidate is drawn on first and which stands first as "Current". */
export interface MakerCreative {
  /** Its size. */
  format: Format | undefined
  /** The layout it has now. */
  layoutName: string
  /** The studio's drawing of it as it is now. */
  currentUrl: string
}

export interface LayoutMakerProps {
  campaignId: string
  /** The id of the maker's element (the tile that opens it names it in aria-controls). */
  id: string
  /** The maker's name: the tile's word ("Design now" or "Redesign"); "Redesign" where there is none. */
  title?: string
  open: boolean
  /** The campaign's chosen sizes: three of them are drawn for each candidate. */
  formats: readonly Format[]
  /** A product of the campaign, whose content the previews show. */
  productId: string | undefined
  locale: string
  /** Who writes the layouts, as the studio's provider list says (the job's own events say it once it starts). */
  model: string | undefined
  /** Whether a layout can be asked for now; when not, the reason replaces the writer's name beside the button. */
  canAsk: boolean
  reason?: string
  /** The studio's own sentence about why not, for the tooltip of what is disabled. */
  note?: string
  /** What a candidate can be used for. */
  actions: readonly UseAction[]
  /** Runs before a layout is accepted (the editor sends what is pending first); a refusal it throws stops the use. */
  beforeAccept?: () => Promise<void>
  /** A layout was accepted: the lists that show layouts read again. */
  onAccepted?: (layout: MadeLayoutView) => void
  /** The saved campaign's revision: when it changes the brief was saved, so a refusal that named the brief (the legal line) is out of date. */
  campaignRevision?: number
  /** A layout was used and what the action does with it is done (its sheet, if it had one, is gone): the editor closes its dialog here. */
  onUsed?: (layout: MadeLayoutView) => void
  /** The editor's creative: candidates are drawn on it first, and a "Current" card stands first. */
  creative?: MakerCreative
  /** Asked from outside (a made layout's menu): the maker takes this layout to revise, and the cursor goes to its one line. */
  revise?: { layoutId: string; name: string; n: number }
  /** Inside a dialog that has its own title and Close: no heading, frame or margin of its own. */
  bare?: boolean
  onClose: () => void
  /** A job is running or has just stopped: the tile can say so while the maker is closed. */
  onWorking: (working: boolean) => void
}

// ---------------------------------------------------------------- one preview, one candidate

function Preview({
  url,
  label,
  format,
  stretch
}: {
  url: string
  label: string
  format: Pick<Format, 'name' | 'width' | 'height'>
  stretch: boolean
}) {
  const [state, setState] = useState<'loading' | 'ok' | 'failed'>('loading')
  // In a row each preview is as wide as its own shape asks; in the collage the tall one takes the height of the other two.
  const style = stretch
    ? undefined
    : { flex: format.width / format.height + ' 1 0', aspectRatio: format.width + ' / ' + format.height }
  return (
    <span
      className="lm-pv"
      data-state={state}
      data-stretch={stretch || undefined}
      title={format.name + ' ' + format.width + ' \u00d7 ' + format.height}
      style={style}
    >
      <img
        src={url}
        alt={label + ', ' + format.name}
        draggable={false}
        onLoad={() => setState('ok')}
        onError={() => setState('failed')}
      />
      {state === 'failed' ? <small>No preview</small> : null}
    </span>
  )
}

interface CardProps {
  layout: MadeLayoutView
  subject: PreviewSubject | undefined
  formats: readonly Format[]
  actions: readonly UseAction[]
  /** What is being done (to this card or another): every button waits. */
  busy: { id: string; what: string } | undefined
  problem: string | undefined
  /** Why a layout cannot be asked for now, as the tooltip of Revise; undefined when it can. */
  reviseOff: string | undefined
  onUse: (a: UseAction) => void
  onRevise: () => void
  onReject: () => void
}

function CandidateCard({
  layout,
  subject,
  formats,
  actions,
  busy,
  problem,
  reviseOff,
  onUse,
  onRevise,
  onReject
}: CardProps) {
  const arrangement = previewLayout(formats)
  const mine = busy?.id === layout.id ? busy.what : undefined
  const locked = busy !== undefined
  return (
    <li className="lm-card" data-layout-card={layout.id} aria-busy={mine !== undefined || undefined}>
      <div
        className="lm-pvs"
        data-layout={arrangement.kind}
        style={arrangement.kind === 'collage' ? { gridTemplateColumns: arrangement.columns } : undefined}
      >
        {subject
          ? formats.map((f, i) => (
              <Preview
                key={f.id}
                url={layoutPreviewUrl(subject, f, layout.id)}
                label={layout.name}
                format={f}
                stretch={arrangement.kind === 'collage' && i === 0}
              />
            ))
          : null}
      </div>
      <div className="lm-meta">
        <h5 className="lm-name">{layout.name}</h5>
        {layout.idea ? <InfoTip label={layout.name}>{layout.idea}</InfoTip> : null}
      </div>
      <p className="lm-from">
        {sourceWords(layout)}
        {layout.proof.sizes > 0 ? ' \u00b7 ' + plural(layout.proof.sizes, 'size') + ' checked' : null}
      </p>
      {problem ? (
        <p className="hint hint-error" role="alert">
          {problem}
        </p>
      ) : null}
      <div className="lm-actions">
        <div className="lm-use">
          {actions.map((a, i) => (
            <Button
              key={a.id}
              size="sm"
              variant={i === 0 ? 'primary' : 'secondary'}
              loading={mine === a.id}
              disabled={locked}
              aria-label={a.label + ' ' + layout.name}
              onClick={() => onUse(a)}
            >
              {a.label}
            </Button>
          ))}
        </div>
        <div className="lm-aside">
          <Button
            size="sm"
            variant="quiet"
            disabled={locked || reviseOff !== undefined}
            title={reviseOff}
            aria-label={LAYOUT_WORDS.revise + ' ' + layout.name}
            onClick={onRevise}
          >
            {LAYOUT_WORDS.revise}
          </Button>
          <Button
            size="sm"
            variant="quiet"
            loading={mine === 'reject'}
            disabled={locked}
            aria-label={LAYOUT_WORDS.reject + ' ' + layout.name}
            onClick={onReject}
          >
            {LAYOUT_WORDS.reject}
          </Button>
        </div>
      </div>
    </li>
  )
}

/** This creative as it is now, drawn by the studio: it stands first so a candidate can be held against it. Not a button. */
function CurrentCard({ creative, subject }: { creative: MakerCreative; subject: PreviewSubject | undefined }) {
  const f = creative.format
  return (
    <li className="lm-card lm-current" data-current-card="">
      <div className="lm-pvs" data-layout="row">
        {f && subject ? (
          <Preview
            url={creative.currentUrl}
            label={LAYOUT_WORDS.current + ' ' + creative.layoutName}
            format={f}
            stretch={false}
          />
        ) : null}
      </div>
      <div className="lm-meta">
        <h5 className="lm-name">{creative.layoutName}</h5>
      </div>
      <p className="lm-from">{LAYOUT_WORDS.current}</p>
    </li>
  )
}

// ---------------------------------------------------------------- the job while it runs, and after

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
      <span className="lm-slot-word">{slotWords(slot.state)}</span>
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
  requested: number
  /** The model the provider list names, until the job's own first stage says it. */
  model: string | undefined
  /** Layout ids that already have a card of their own. */
  carded: ReadonlySet<string>
  /** The sentence the failed job's notice already says: a row that failed with the same sentence does not say it again. */
  failedMessage: string | undefined
  onSaved: () => void
  onFinished: (job: Job) => void
  onLost: (message: string) => void
  /** The studio has answered for this job: its Cancel can be pressed (and so can be given the focus). */
  onKnown: () => void
}

/** The slots of the job, with Cancel while it runs. It follows what the studio reports and nothing else. */
function Run({ jobId, requested, model, carded, failedMessage, onSaved, onFinished, onLost, onKnown }: RunProps) {
  const follower = useJobFollower(jobId, onFinished)
  const { job, events, error } = follower
  const ended = job ? isFinishedStatus(job.status) : false
  const slots = useMemo(() => slotsFromEvents(events, requested), [events, requested])
  const writer = writerFromEvents(events)
  const [cancelProblem, setCancelProblem] = useState<string>()
  const saved = slots.filter((s) => s.state === 'ready').length
  const seen = useRef(0)
  useEffect(() => {
    if (saved > seen.current) onSaved()
    seen.current = saved
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [saved])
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
            {writer ? writerLine(writer.provider, writer.model) : writerLine('gemini', model)}
          </span>
        </div>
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

// ---------------------------------------------------------------- the maker

type Last = Outcome | Refusal

const withoutLegalRefusal = (l: Last | undefined) => (l && 'kind' in l && l.kind === 'legalRequired' ? undefined : l)

/** The words of a sheet that asks before a layout is used, and the studio's refusal if the use failed. */
interface Asking {
  layout: MadeLayoutView
  action: UseAction
  sheet: CampaignSheet
  error?: string
}

/**
 * Where a person asks for layouts and chooses among them: one optional line for a direction and one button; while the job
 * runs the slots and their words with Cancel; then the candidates (three server-drawn previews each, its name, where it came
 * from, Use and Reject), and a refused or failed layout says why. A candidate can be revised: the line then asks "What should
 * change?", its button says "Revise", and one new layout is made from that one. Every preview and every sentence is the studio's.
 */
export function LayoutMaker({
  campaignId,
  id,
  title = LAYOUT_WORDS.tile,
  open,
  formats,
  productId,
  locale,
  model,
  canAsk,
  reason,
  note,
  actions,
  beforeAccept,
  onAccepted,
  onUsed,
  campaignRevision,
  creative,
  revise,
  bare,
  onClose,
  onWorking
}: LayoutMakerProps) {
  const toast = useToast()
  const field = useId()
  const [direction, setDirection] = useState('')
  const [revising, setRevising] = useState<Revision>()
  const [run, setRun] = useState<{ jobId: string; ended: boolean; requested: number }>()
  const [starting, setStarting] = useState(false)
  const [last, setLast] = useState<Last>()
  const [said, setSaid] = useState('')
  const [gone, setGone] = useState<ReadonlySet<string>>(new Set())
  const [busy, setBusy] = useState<{ id: string; what: string }>()
  const [problems, setProblems] = useState<Record<string, string>>({})
  /** The studio refused the step after a layout was accepted: the layout is in the lists, and this says why it was not used. */
  const [after, setAfter] = useState<string>()
  const [asking, setAsking] = useState<Asking>()
  const [focusNext, setFocusNext] = useState<string>()
  /** The running job has been answered for: its Cancel is enabled. */
  const [known, setKnown] = useState(false)
  const root = useRef<HTMLElement>(null)
  /** A press is being handled: a second press of the same moment does nothing. */
  const working = useRef(false)
  const running = run !== undefined && !run.ended

  const listed = useLoad((signal) => listLayouts({ campaignId, status: 'candidate' }, { signal }), [campaignId])
  const items = useMemo(() => (listed.data?.items ?? []).filter((l) => !gone.has(l.id)), [listed.data, gone])
  const carded = useMemo(() => new Set([...items.map((l) => l.id), ...gone]), [items, gone])
  const shown = useMemo(
    () => (creative ? creativeFirst(formats, creative.format) : previewFormats(formats)),
    [formats, creative]
  )
  const subject: PreviewSubject | undefined = productId ? { campaignId, productId, locale } : undefined
  /** Why a layout cannot be asked for now, for what is disabled (the studio's own sentence when it gave one). */
  const off = canAsk ? undefined : (note ?? reason ?? '')
  /** The studio said a layout cannot be made while the legal line is marked required: asking again cannot succeed until the brief changes. */
  const blocked = last !== undefined && 'kind' in last && last.kind === 'legalRequired'

  useEffect(() => onWorking(running || starting), [running, starting, onWorking])

  // The legal-line refusal names the brief: once the campaign is saved again (or the maker is opened again) it may no longer be true, so it
  // goes, and the next press asks the studio again.
  useEffect(() => setLast(withoutLegalRefusal), [campaignRevision])

  // A reload while layouts are being made: follow the job again.
  const attached = useRef(false)
  useEffect(() => {
    if (attached.current) return
    attached.current = true
    let alive = true
    whenMissing(listJobs(campaignId), []).then(
      (jobs) => {
        const active = findActiveJob(jobs, 'designLayout')
        if (alive && active) setRun({ jobId: active.id, ended: false, requested: requestedOf(active) })
      },
      () => undefined
    )
    return () => {
      alive = false
    }
  }, [campaignId])

  // Opening puts the cursor in the one field. Opened again, the candidates are read again: a job may have ended, or another window made one, while it was closed.
  const wasOpen = useRef(false)
  const firstRun = useRef(true)
  useEffect(() => {
    if (open && !wasOpen.current) {
      setLast(withoutLegalRefusal)
      document.getElementById(field)?.focus()
      if (!firstRun.current) reloadRef.current()
    }
    wasOpen.current = open
    firstRun.current = false
  }, [open, field])

  // A layout to revise, asked for from outside: the line asks what should change, and the cursor goes there.
  const asked = useRef<number | undefined>(undefined)
  useEffect(() => {
    if (!revise || asked.current === revise.n) return
    asked.current = revise.n
    setRevising({ layoutId: revise.layoutId, name: revise.name })
    setDirection('')
    setLast(undefined)
    setAfter(undefined)
    if (open) document.getElementById(field)?.focus()
  }, [revise, open, field])

  // After a card leaves, the focus goes to the next card's first button, or back to the one action; when layouts are asked for it
  // goes to Cancel (once the studio has answered for the job and Cancel can be pressed), and when the job ends back to the action.
  // A person who has moved on to another part of the page keeps the cursor where it is.
  useEffect(() => {
    if (!focusNext) return
    const at = document.activeElement
    if (at && at !== document.body && !root.current?.contains(at)) {
      setFocusNext(undefined)
      return
    }
    let next: HTMLElement | null | undefined
    if (focusNext === 'cancel') {
      next = root.current?.querySelector<HTMLElement>('.lm-run .lm-act button')
      if (!next || (next as HTMLButtonElement).disabled) return
    } else if (focusNext === 'action') {
      next = Array.from(root.current?.querySelectorAll<HTMLElement>('.lm-act button') ?? []).find(
        (b) => !b.closest('.lm-run')
      )
    } else next = root.current?.querySelector<HTMLElement>('[data-layout-card="' + focusNext + '"] .lm-actions button')
    next?.focus()
    setFocusNext(undefined)
  }, [focusNext, items, known])

  const start = async () => {
    if (working.current) return
    working.current = true
    const source = revising
    setStarting(true)
    setLast(undefined)
    setProblems({})
    setSaid('')
    setAfter(undefined)
    try {
      const out = await designLayouts(campaignId, generateBody(direction, source))
      setKnown(false)
      setRun({ jobId: out.jobId, ended: false, requested: countOf(source) })
      setFocusNext('cancel')
    } catch (e) {
      const refusal = refusalOf(e)
      // Layouts are already being made for this campaign (this page was left and came back, or another window asked): follow that job.
      const active =
        refusal.kind === 'running'
          ? await whenMissing(listJobs(campaignId), []).then(
              (jobs) => findActiveJob(jobs, 'designLayout'),
              () => undefined
            )
          : undefined
      if (active) {
        setKnown(false)
        setRun({ jobId: active.id, ended: false, requested: requestedOf(active) })
        setFocusNext('cancel')
      } else {
        setRun(undefined)
        setLast(refusal)
      }
    } finally {
      working.current = false
      setStarting(false)
    }
  }

  const finished = (job: Job) => {
    const outcome = outcomeOf(job, job.events)
    setRun((r) => (r && r.jobId === job.id ? { ...r, ended: true } : r))
    setLast(outcome)
    setFocusNext('action')
    listed.reload()
    // A made revision is the answer to the line: the maker is plain again. A failed one keeps its source, so it can be tried again.
    if (outcome.kind === 'made' && outcome.saved > 0) {
      setRevising(undefined)
      setDirection('')
    }
    // A refusal and a failure are read out by their own alert; the rest is said here.
    setSaid(
      outcome.kind === 'made' && outcome.saved > 0
        ? plural(outcome.saved, 'design') + ' ready.'
        : outcome.kind === 'cancelled'
          ? LAYOUT_WORDS.cancelled
          : ''
    )
  }
  const finishedRef = useRef(finished)
  finishedRef.current = finished
  const onFinished = useCallback((job: Job) => finishedRef.current(job), [])
  const reloadRef = useRef(listed.reload)
  reloadRef.current = listed.reload
  const onSaved = useCallback(() => {
    forgetCandidates(campaignId)
    reloadRef.current()
  }, [campaignId])
  const lost = useCallback((message: string) => {
    setRun((r) => (r ? { ...r, ended: true } : r))
    setLast({ kind: 'failed', message })
    setFocusNext('action')
  }, [])
  const onKnown = useCallback(() => setKnown(true), [])

  /**
   * Sends what is pending, accepts the layout, and does what the action does with it. Nothing is accepted when the first step fails; when a
   * step after the accept is refused the layout stays accepted (it is in every list of layouts now) and the studio's sentence is shown.
   */
  const use = async (l: MadeLayoutView, a: UseAction, fromSheet: boolean) => {
    if (working.current) return
    working.current = true
    setBusy({ id: l.id, what: a.id })
    setProblems((p) => ({ ...p, [l.id]: '' }))
    setAfter(undefined)
    let accepted: MadeLayoutView
    try {
      await beforeAccept?.()
      accepted = await acceptLayout(l.id)
    } catch (e) {
      working.current = false
      setBusy(undefined)
      if (fromSheet) setAsking((s) => (s ? { ...s, error: errorText(e) } : s))
      else setProblems((p) => ({ ...p, [l.id]: errorText(e) }))
      return
    }
    const at = items.findIndex((x) => x.id === l.id)
    forgetTemplates()
    forgetCandidates(campaignId)
    setGone((g) => new Set(g).add(l.id))
    // A sheet stays, busy, until the action is done: the slow part (the campaign saved, every creative laid out again) comes after the accept.
    if (!a.prepare) setAsking(undefined)
    toast.show({ tone: 'success', message: LAYOUT_WORDS.added })
    onAccepted?.(accepted)
    let used = false
    try {
      await a.run(accepted)
      used = true
    } catch (e) {
      setAfter(layoutProblem(e))
      // The card left with the accept and the action did not take the focus anywhere: it goes to the next card, or to the one action.
      setFocusNext(items[at + 1]?.id ?? items[at - 1]?.id ?? 'action')
    } finally {
      if (a.prepare) setAsking(undefined)
      working.current = false
      setBusy(undefined)
    }
    // After the sheet is gone: a dialog that closes while a modal sheet is still open cannot hand the focus back.
    if (used) onUsed?.(accepted)
  }

  const press = async (l: MadeLayoutView, a: UseAction) => {
    if (!a.prepare) return use(l, a, false)
    if (working.current) return
    working.current = true
    setBusy({ id: l.id, what: a.id })
    setProblems((p) => ({ ...p, [l.id]: '' }))
    try {
      setAsking({ layout: l, action: a, sheet: await a.prepare(l) })
    } catch (e) {
      setProblems((p) => ({ ...p, [l.id]: errorText(e) }))
    } finally {
      working.current = false
      setBusy(undefined)
    }
  }

  const reject = async (l: MadeLayoutView) => {
    if (working.current) return
    working.current = true
    setBusy({ id: l.id, what: 'reject' })
    setProblems((p) => ({ ...p, [l.id]: '' }))
    try {
      await rejectLayout(l.id)
      forgetCandidates(campaignId)
      const at = items.findIndex((x) => x.id === l.id)
      setFocusNext(items[at + 1]?.id ?? items[at - 1]?.id ?? 'action')
      setGone((g) => new Set(g).add(l.id))
      setSaid(LAYOUT_WORDS.rejected)
    } catch (e) {
      setProblems((p) => ({ ...p, [l.id]: errorText(e) }))
    } finally {
      working.current = false
      setBusy(undefined)
    }
  }

  const reviseThis = (l: MadeLayoutView) => {
    setRevising({ layoutId: l.id, name: l.name })
    setDirection('')
    setLast(undefined)
    setAfter(undefined)
    const input = document.getElementById(field)
    input?.focus()
    input?.scrollIntoView({ block: 'nearest' })
  }

  const stopRevising = () => {
    setRevising(undefined)
    setDirection('')
    setLast(undefined)
    document.getElementById(field)?.focus()
  }

  const onKey = (e: KeyboardEvent<HTMLElement>) => {
    if (e.key === 'Escape' && !e.defaultPrevented && !running && !bare) {
      e.preventDefault()
      onClose()
    }
  }

  const noticeFor = (l: Last | undefined) => {
    if (!l || ('kind' in l && (l.kind === 'working' || l.kind === 'made'))) return null
    if (l.kind === 'cancelled') return <p className="lm-line">{LAYOUT_WORDS.cancelled}</p>
    const words = l.kind === 'nonePassed' ? LAYOUT_WORDS.nonePassed : l.message
    return words ? <Notice tone="hold">{words}</Notice> : null
  }
  /** The sentence of a failed job: said by the notice, so a row that failed with the same one does not say it again. */
  const failedMessage = last && 'kind' in last && last.kind === 'failed' ? last.message : undefined

  return (
    <section
      id={id}
      ref={root}
      className={cx('lm', bare && 'lm-bare')}
      hidden={!open}
      aria-label={title}
      data-running={running || undefined}
      data-revising={revising ? '' : undefined}
      onKeyDown={onKey}
    >
      {bare ? null : (
        <header className="lm-head">
          <h4>{title}</h4>
          <Button size="sm" variant="quiet" onClick={onClose}>
            Close
          </Button>
        </header>
      )}
      {revising && !running ? (
        <p className="lm-rev">
          <span>{LAYOUT_WORDS.revising}</span> <b>{revising.name}</b>
          <Button size="sm" variant="quiet" onClick={stopRevising}>
            Cancel
          </Button>
        </p>
      ) : null}
      <Field
        id={field}
        label={revising ? LAYOUT_WORDS.whatShouldChange : LAYOUT_WORDS.direction}
        optional={!revising}
        value={direction}
        placeholder={revising ? LAYOUT_WORDS.reviseHint : LAYOUT_WORDS.directionHint}
        disabled={running || starting}
        autoComplete="off"
        onChange={(e) => setDirection(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === 'Enter' && !e.nativeEvent.isComposing && canAsk && !blocked && !running && !starting) {
            e.preventDefault()
            void start()
          }
        }}
      />
      {!running ? (
        <div className="lm-act">
          <Button
            variant="primary"
            icon="spark"
            loading={starting}
            disabled={!canAsk || blocked}
            onClick={() => void start()}
          >
            {actionWords(last, revising)}
          </Button>
          <span className="lm-writer">{canAsk ? writerLine('gemini', model) : reason}</span>
        </div>
      ) : null}
      {noticeFor(last)}
      {after ? <Notice tone="hold">{after}</Notice> : null}
      {run ? (
        <Run
          key={run.jobId}
          jobId={run.jobId}
          requested={run.requested}
          model={model}
          carded={carded}
          failedMessage={failedMessage}
          onSaved={onSaved}
          onFinished={onFinished}
          onLost={lost}
          onKnown={onKnown}
        />
      ) : null}
      {items.length > 0 ? (
        <section className="lm-cands" aria-label="Designs to review">
          <h4>
            Designs to review <span className="mono">{items.length}</span>
          </h4>
          <ul>
            {creative ? <CurrentCard creative={creative} subject={subject} /> : null}
            {items.map((l) => (
              <CandidateCard
                key={l.id}
                layout={l}
                subject={subject}
                formats={shown}
                actions={actions}
                busy={busy}
                problem={problems[l.id] || undefined}
                reviseOff={off}
                onUse={(a) => void press(l, a)}
                onRevise={() => reviseThis(l)}
                onReject={() => void reject(l)}
              />
            ))}
          </ul>
        </section>
      ) : null}
      <p className="sr-only" role="status">
        {said}
      </p>
      {asking ? (
        <ConfirmSheet
          open
          title={asking.sheet.title}
          consequences={asking.sheet.consequences}
          error={asking.error}
          busy={busy !== undefined}
          safe={{ label: 'Cancel', onClick: () => setAsking(undefined) }}
          primary={{
            label: asking.action.label,
            onClick: () => void use(asking.layout, asking.action, true),
            busy: busy?.id === asking.layout.id
          }}
        >
          {asking.sheet.body}
        </ConfirmSheet>
      ) : null}
    </section>
  )
}
