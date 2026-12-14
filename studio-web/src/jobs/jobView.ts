/*
 * What a job's events say, as a view: pure functions, no fetching and no rendering.
 *
 * Everything here is read from what the server reported (the events of a job, its status and
 * its timestamps). Nothing is invented: a stage appears only when an event named it, a counter only when
 * the events carried an index or a total, and the wording of a warning or a failure is the server's own.
 */
import type { Job, JobEvent, JobKind, JobStatus, JobSummary, JsonValue } from '../api/types'
import { castPending, CHOOSING_HEADLINE } from '../design/castModel'

export type Phase = 'waiting' | 'running' | 'succeeded' | 'failed' | 'cancelled'

/** How far a stage has got. A stage still open when the job ended was stopped, not finished. */
export type StageState = 'running' | 'done' | 'stopped'

export interface Counter {
  done: number
  /** Unknown until an event carries it. */
  total?: number
}

/** A line the server reported: a warning, a failure, or a detail of a stage. */
export interface Note {
  seq: number
  message: string
  stage?: string
  /** The creative it is about, when the event said. */
  key?: string
  /** The reason the server gave for the refusal this line follows ("asking again with the reasons"), when the events held one. */
  detail?: string
  /** 'mended' for what the studio corrected in a model's answer: told in the list of warnings, but it is not a warning. Absent for a warning. */
  kind?: 'mended'
}

/** The tone a note is shown in: a correction is neutral, everything else in the list is a warning. */
export function noteTone(n: Note): 'warn' | 'neutral' {
  return n.kind === 'mended' ? 'neutral' : 'warn'
}

/** The list's tone: the warning's amber when it holds a warning, neutral when it holds corrections only. */
export function notesTone(notes: readonly Note[]): 'warn' | 'neutral' {
  return notes.some((n) => noteTone(n) === 'warn') ? 'warn' : 'neutral'
}

/** What the list is called, from what is in it: "2 warnings", "1 correction", "1 warning, 2 corrections". */
export function notesLabel(notes: readonly Note[]): string {
  const corrections = notes.filter((n) => n.kind === 'mended').length
  const warnings = notes.length - corrections
  const count = (n: number, one: string) => (n === 1 ? '1 ' + one : n + ' ' + one + 's')
  return [warnings > 0 ? count(warnings, 'warning') : '', corrections > 0 ? count(corrections, 'correction') : '']
    .filter(Boolean)
    .join(', ')
}

export interface StageView {
  id: string
  label: string
  state: StageState
  counter?: Counter
  /** The server's sentence when the stage finished: "Exported 2 creatives." */
  summary?: string
  startedAt?: string
  finishedAt?: string
  notes: Note[]
}

export interface JobView {
  phase: Phase
  /** Only stages that emitted something, in the order they first did. */
  stages: StageView[]
  warnings: Note[]
  failures: Note[]
  /** The counter of the stage that has one (the last, when several do). */
  counter?: Counter
  /** What is going on, in a few words, for the header. */
  headline: string
}

export const isFinishedStatus = (status: JobStatus): boolean =>
  status === 'succeeded' || status === 'failed' || status === 'cancelled'

/** The plain words of each stage the studio's jobs report (the stages and the export stages). */
const STAGE_LABELS: Record<string, string> = {
  localize: 'Preparing the languages',
  legalCheck: 'Checking the legal wording',
  resolveHeroes: 'Getting the product pictures',
  composeAndCheck: 'Creating and checking the creatives',
  report: 'Writing the report',
  export: 'Exporting the creatives',
  package: 'Packing the ZIP',
  // The studio's own stages of a production and of a generation.
  generate: 'Making the pictures',
  // The stages of a separation with Photoroom.
  cutout: 'Cutting out the product',
  photoroom: 'Asking Photoroom',
  backdrop: 'Making the backdrop',
  layers: 'Setting the two layers',
  import: 'Saving the creatives',
  review: 'Reviewing the creatives',
  seed: 'Preparing the demo content',
  // A production whose design the model makes: the stage that holds it, and the two stages a design is made in.
  design: 'Designing the creatives',
  ask: 'Asking for designs',
  prove: 'Checking the designs'
}

/** A stage's plain name; a stage this build does not know is its id in sentence case. */
export function stageLabel(stage: string): string {
  const known = STAGE_LABELS[stage]
  if (known) return known
  const words = stage
    .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
    .replace(/[-_]+/g, ' ')
    .trim()
    .toLowerCase()
  return words.length === 0 ? 'Working' : words.charAt(0).toUpperCase() + words.slice(1)
}

// ---------------------------------------------------------------- the design step of a production

/** How far the design step has got: how many of the designs asked for are settled (made, refused for good, or not made). */
export interface DesignProgress {
  done: number
  count: number
}

/**
 * The design step of a production, from its events: how many designs it asks for (stageStarted of the stage "design") and how many of those
 * are settled. A design is settled once it was saved, or refused for good (final), or its call failed (ok false), or the studio stopped asking for it, told apart by data.index,
 * so a later design that finishes first is counted once and no earlier one is counted for it. Only the events between the start and the finish
 * of the stage count, whatever stage each of them names (its inner events keep the stages of the maker). Undefined when the stage did not
 * start or did not say how many.
 */
export function designProgress(events: readonly JobEvent[]): DesignProgress | undefined {
  const ordered = mergeEvents([], events)
  const start = ordered.find((e) => e.type === 'stageStarted' && e.stage === DESIGN_STAGE)
  const count = num(start?.data?.count)
  if (!start || count === undefined || count < 1) return undefined
  const end = ordered.find((e) => e.type === 'stageFinished' && e.stage === DESIGN_STAGE && e.seq > start.seq)
  const settled = new Set<number>()
  for (const e of ordered) {
    if (e.seq <= start.seq || (end && e.seq >= end.seq)) continue
    const index = num(e.data?.index)
    if (index === undefined || index < 1 || index > count) continue
    if (
      e.type === 'layoutSaved' ||
      (e.type === 'layoutRefused' && e.data?.final === true) ||
      (e.type === 'providerCall' && e.data?.ok === false) ||
      e.type === 'candidateStopped'
    )
      settled.add(index)
  }
  return { done: settled.size, count: Math.floor(count) }
}

// ---------------------------------------------------------------- events

/** Adds events to a list kept in order of sequence number; an event already held is dropped. Returns the same list when nothing is new. */
export function mergeEvents(held: readonly JobEvent[], incoming: readonly JobEvent[]): readonly JobEvent[] {
  const seen = new Set(held.map((e) => e.seq))
  const fresh = incoming.filter((e) => {
    if (seen.has(e.seq)) return false
    seen.add(e.seq)
    return true
  })
  if (fresh.length === 0) return held
  return [...held, ...fresh].sort((a, b) => a.seq - b.seq)
}

/** The highest sequence number held, or -1 for none. */
export function lastSeq(events: readonly JobEvent[]): number {
  let last = -1
  for (const e of events) last = Math.max(last, e.seq)
  return last
}

const num = (v: JsonValue | undefined): number | undefined =>
  typeof v === 'number' && Number.isFinite(v) ? v : undefined
const str = (v: JsonValue | undefined): string | undefined => (typeof v === 'string' && v.length > 0 ? v : undefined)

/** The event types that belong to a stage (their stage field names it; without one they belong to the stage that is open). */
const STAGED = new Set([
  'stageStarted',
  'stageFinished',
  'creativeDone',
  'creativeFailed',
  'heroStarted',
  'heroResolved',
  'heroFailed',
  'providerCall',
  'layoutLooked',
  'candidateSaved'
])
/** The stage a production's design step runs in. Its own events (the model's calls, the checks, the designs saved) sit between its start and its finish. */
const DESIGN_STAGE = 'design'

/** The ones that are details of a stage, shown under it. */
const DETAIL = new Set(['heroStarted', 'heroResolved', 'providerCall', 'layoutLooked', 'candidateSaved'])

function phaseOfStatus(status: JobStatus): Phase {
  return status === 'queued' ? 'waiting' : status
}

function phaseOfEvents(events: readonly JobEvent[]): Phase {
  let phase: Phase = 'waiting'
  for (const e of events) {
    if (e.type === 'started') phase = 'running'
    else if (e.type === 'finished') phase = 'succeeded'
    else if (e.type === 'failed') phase = 'failed'
    else if (e.type === 'cancelled') phase = 'cancelled'
  }
  return phase
}

interface Building extends StageView {
  seen: number
  maxIndex: number
  total?: number
}

/**
 * Reads the events (in any order, repeats allowed) into what to show. `status` is the job's own status when it is known; it wins over what the events imply.
 * `totalHint` is how many creatives the caller started the job for: used as a stage's total only when the studio's own events carry none
 * (a production's events count what is done and never what is to do), and never when it is smaller than what is already done.
 */
export function foldJob(events: readonly JobEvent[], status?: JobStatus, error?: string, totalHint?: number): JobView {
  const ordered = mergeEvents([], events)
  const phase = status ? phaseOfStatus(status) : phaseOfEvents(ordered)
  const stages = new Map<string, Building>()
  const warnings: Note[] = []
  const failures: Note[] = []
  let open: string | undefined
  // The stages that began while the design step was open (its asking and its checking): they end with it, whether or not they finished themselves.
  let designOpen = false
  const inner = new Set<string>()
  // The latest refusal of each design that is not final, waiting for the warning that follows it ("asking again"): one refusal pairs with one warning.
  const refusals = new Map<number, string>()

  const stageOf = (id: string, at?: string): Building => {
    let s = stages.get(id)
    if (!s) {
      s = { id, label: stageLabel(id), state: 'running', notes: [], seen: 0, maxIndex: 0, startedAt: at }
      stages.set(id, s)
    }
    return s
  }

  for (const e of ordered) {
    const data = e.data
    const key =
      str(data?.key) ??
      (str(data?.productId) && str(data?.formatId) && str(data?.locale)
        ? str(data?.productId) + '/' + str(data?.formatId) + '/' + str(data?.locale)
        : undefined)
    const note: Note = { seq: e.seq, message: e.message, stage: e.stage, key }

    const index = num(data?.index)
    if (e.type === 'layoutRefused' && data?.final !== true && index !== undefined) refusals.set(index, e.message)
    if (e.type === 'warning' && e.stage === 'ask' && index !== undefined && refusals.has(index)) {
      note.detail = refusalReason(refusals.get(index) ?? '')
      refusals.delete(index)
    }

    // What the studio corrected in a model's answer before it judged it: told with the warnings, where a refusal's "asking again" is told. The server's own sentence,
    // split at its corrections (the lead, then the sentences) when the message ends with them; whole when it does not.
    if (e.type === 'layoutMended') {
      warnings.push(mendedNote(note, data?.sentences))
      continue
    }

    // A candidate the studio stopped asking (another design passed, or the time was up) is told as the server's own sentence, like a design that was not made.
    if (e.type === 'warning' || e.type === 'legalFlag' || e.type === 'candidateStopped') {
      warnings.push(note)
      continue
    }
    if (e.type === 'failed') {
      failures.push(note)
      continue
    }
    if (!STAGED.has(e.type)) continue

    const id = e.stage ?? open
    if (e.type === 'heroFailed') failures.push({ ...note, message: str(data?.message) ?? e.message })
    if (!id) {
      if (e.type === 'creativeFailed') failures.push(failureNote(note, data))
      continue
    }
    const stage = stageOf(id, e.at)
    if (designOpen && id !== DESIGN_STAGE) inner.add(id)
    if (e.type === 'stageStarted') {
      stage.state = 'running'
      stage.startedAt = e.at
      open = id
      if (id === DESIGN_STAGE) designOpen = true
    } else if (e.type === 'stageFinished') {
      stage.state = 'done'
      stage.finishedAt = e.at
      stage.summary = e.message
      if (open === id) open = undefined
      if (id === DESIGN_STAGE) {
        designOpen = false
        for (const name of inner) {
          const nested = stages.get(name)
          if (nested && nested.state === 'running') {
            nested.state = 'done'
            nested.finishedAt = e.at
          }
        }
        inner.clear()
        if (open !== undefined && stages.get(open)?.state === 'done') open = undefined
      }
    } else if (e.type === 'creativeDone' || e.type === 'creativeFailed') {
      stage.seen += 1
      stage.maxIndex = Math.max(stage.maxIndex, num(data?.index) ?? 0)
      stage.total = num(data?.total) ?? stage.total
      if (e.type === 'creativeFailed') failures.push(failureNote(note, data))
    } else if (DETAIL.has(e.type)) {
      stage.notes.push(note)
    }
  }

  const ended = phase === 'succeeded' || phase === 'failed' || phase === 'cancelled'
  const list: StageView[] = [...stages.values()].map(({ seen, maxIndex, total, ...view }) => {
    const done = Math.max(seen, maxIndex)
    const known = total ?? (seen > 0 && totalHint !== undefined && totalHint >= done ? totalHint : undefined)
    const counter: Counter | undefined = seen > 0 || known !== undefined ? { done, total: known } : undefined
    const state: StageState =
      view.state === 'running' && ended ? (phase === 'succeeded' ? 'done' : 'stopped') : view.state
    return { ...view, state, counter }
  })

  const counter = [...list].reverse().find((s) => s.counter)?.counter
  return {
    phase,
    stages: list,
    warnings,
    failures,
    counter,
    headline: headline(phase, list, error, designProgress(ordered), castPending(ordered))
  }
}

/** The reason in a refusal sentence: "Layout 1 was refused: tall picture ..." without its lead; a sentence without that lead is kept whole. */
function refusalReason(sentence: string): string {
  const bare = sentence.replace(/^Layout \d+ was refused: /, '')
  return bare.length > 0 ? bare : sentence
}

/** The line of a layoutMended event: the server's message as the lead and its corrections as the detail (the detail line of a refusal), or the whole message when it does not end with the sentences it carries. */
function mendedNote(note: Note, sentences: JsonValue | undefined): Note {
  const said = Array.isArray(sentences)
    ? sentences.filter((s): s is string => typeof s === 'string' && s.length > 0).join(' ')
    : ''
  const corrected: Note = { ...note, kind: 'mended' }
  if (said.length === 0 || !note.message.endsWith(said)) return corrected
  const lead = note.message.slice(0, note.message.length - said.length).trim()
  return lead.length === 0 ? corrected : { ...corrected, message: lead, detail: said }
}

/** A creative that failed: the server's sentence, with its reason added when the sentence does not already hold it. */
function failureNote(note: Note, data: JobEvent['data']): Note {
  const reason = str(data?.reason)
  if (!reason || note.message.includes(reason)) return note
  return { ...note, message: note.message.length > 0 ? note.message + ' ' + reason : reason }
}

function headline(
  phase: Phase,
  stages: readonly StageView[],
  error?: string,
  design?: DesignProgress,
  choosing = false
): string {
  switch (phase) {
    case 'waiting':
      return 'Waiting for its turn'
    case 'running': {
      // While the production designs, the line says how far: the stage's own name, and how many of the designs asked for are settled.
      const designing = stages.find((s) => s.id === DESIGN_STAGE && s.state === 'running')
      if (choosing)
        return designing ? designing.label + ' \u00b7 ' + CHOOSING_HEADLINE.toLowerCase() : CHOOSING_HEADLINE
      if (designing)
        return design ? designing.label + ' \u00b7 ' + design.done + ' of ' + design.count + ' done' : designing.label
      const open = [...stages].reverse().find((s) => s.state === 'running')
      return open ? open.label : 'Starting'
    }
    case 'succeeded':
      return 'Finished'
    case 'cancelled':
      return 'Cancelled'
    case 'failed':
      return error && error.length > 0 ? error : 'Stopped with an error'
  }
}

/** 0 to 1 for a counter with a total; undefined while the total is not known. */
export function fractionOf(counter: Counter | undefined): number | undefined {
  if (!counter || counter.total === undefined || counter.total <= 0) return undefined
  return Math.max(0, Math.min(1, counter.done / counter.total))
}

/** "12 of 60", or "12 done" while the total is not known. */
export function counterText(counter: Counter): string {
  return counter.total === undefined ? counter.done + ' done' : counter.done + ' of ' + counter.total
}

// ---------------------------------------------------------------- time

type Timed = Pick<Job, 'createdAt' | 'startedAt' | 'finishedAt'>

/** How long the job has run, from its own timestamps: started (else created) to finished (else `now`). Undefined when a timestamp is unreadable. */
export function elapsedMs(job: Timed, now: number): number | undefined {
  const from = Date.parse(job.startedAt ?? job.createdAt)
  const to = job.finishedAt ? Date.parse(job.finishedAt) : now
  if (Number.isNaN(from) || Number.isNaN(to)) return undefined
  return Math.max(0, to - from)
}

/** "0.4 s", "8 s", "1 min 05 s", "12 min 03 s". */
export function formatElapsed(ms: number): string {
  if (ms < 1000) return (ms / 1000).toFixed(1) + ' s'
  const total = Math.round(ms / 1000)
  if (total < 60) return total + ' s'
  const m = Math.floor(total / 60)
  const s = total % 60
  return m + ' min ' + String(s).padStart(2, '0') + ' s'
}

// ---------------------------------------------------------------- finding a job to follow

/** The newest job of a kind that has ended, however it ended (the list is newest first): what the last production did, once nothing is running. */
export function findLastEnded(jobs: readonly JobSummary[], kind: JobKind): JobSummary | undefined {
  return jobs.find((j) => j.kind === kind && isFinishedStatus(j.status))
}

/** The newest job of a kind that is still queued or running (the list is newest first), so a reload can pick it up again. */
export function findActiveJob(jobs: readonly JobSummary[], kind: JobKind): JobSummary | undefined {
  return jobs.find((j) => j.kind === kind && !isFinishedStatus(j.status))
}
