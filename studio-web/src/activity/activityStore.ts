/*
 * What the studio is doing in the background, as the page knows it: one store, fed by polling GET /api/activity. It does not open an event
 * stream per job (the browser allows six connections to one host, and the cards already hold some). Its progress is the fold of each job's
 * own events, the same headline and counter the cards show.
 *
 * It raises a notice for work that ended while nothing on screen was showing it, and for nothing else: a job a surface is watching (and the
 * page is visible) is marked seen quietly; a cancelled job is the person's own doing. Seen and cleared are applied here first and sent
 * after; a send that fails is not retried in this page's life.
 *
 * No React in this file: the provider wires the real API and timers in, the tests wire fakes.
 */
import type { ActivityItem, ActivityPage, JobOrigin } from '../api/activityTypes'
import { onJobAccepted } from '../api/jobAccepted'
import type { JobEvent } from '../api/types'
import { foldJob, lastSeq, mergeEvents } from '../jobs/jobView'
import { announceOf, awayAnnouncement, isActive, type ActivityEntry } from './activityModel'

export const POLL_ACTIVE_MS = 2000
export const POLL_IDLE_MS = 15000
/** The most ids the studio takes in one call. */
const MAX_IDS = 20

type TimerHandle = unknown

export interface ActivityDeps {
  load: (since: ReadonlyMap<string, number>) => Promise<ActivityPage>
  seen: (jobIds: string[]) => Promise<unknown>
  dismiss: (jobIds: string[]) => Promise<unknown>
  origin: (jobId: string, origin: JobOrigin) => Promise<unknown>
  cancel: (jobId: string) => Promise<unknown>
  setTimer: (fn: () => void, ms: number) => TimerHandle
  clearTimer: (handle: TimerHandle) => void
  hidden: () => boolean
}

export interface ActivityState {
  /** True once the first answer has come. */
  loaded: boolean
  /** Every job listed: the active ones first, then the ones that ended, as the studio ordered them. */
  entries: readonly ActivityEntry[]
  /** The jobs a notice is up for. */
  noticeIds: readonly string[]
  /** What the live region should say next; the id tells a new sentence from the same one. */
  announce?: { id: number; text: string }
  /** The jobs a cancel was asked for and has not answered. */
  cancelling: readonly string[]
}

const EMPTY: ActivityState = { loaded: false, entries: [], noticeIds: [], cancelling: [] }
const ignore = () => undefined

export class ActivityStore {
  private state: ActivityState = EMPTY
  private readonly listeners = new Set<() => void>()
  private readonly endedListeners = new Set<(item: ActivityItem) => void>()
  private readonly held = new Map<string, ActivityEntry>()
  /** Where each job was started from, as this page saw it start: used before the studio has the answer. */
  private readonly origins = new Map<string, JobOrigin>()
  private readonly watchers = new Map<string, number>()
  /** Seen and cleared here, whatever the studio still says (a send may be on its way, or may have failed). */
  private readonly seenHere = new Set<string>()
  private readonly clearedHere = new Set<string>()
  private running = false
  private timer: TimerHandle | undefined
  private stopAccepted: (() => void) | undefined
  private inFlight: Promise<void> | undefined
  private again = false
  private announced = 0

  constructor(private readonly deps: ActivityDeps) {}

  // ---------------------------------------------------------------- the store's own surface

  readonly subscribe = (fn: () => void): (() => void) => {
    this.listeners.add(fn)
    return () => this.listeners.delete(fn)
  }

  readonly getState = (): ActivityState => this.state

  /** Calls `fn` with every job that goes from active to ended, whoever was looking. */
  readonly onEnded = (fn: (item: ActivityItem) => void): (() => void) => {
    this.endedListeners.add(fn)
    return () => this.endedListeners.delete(fn)
  }

  private set(patch: Partial<ActivityState>): void {
    this.state = { ...this.state, ...patch }
    this.listeners.forEach((fn) => fn())
  }

  // ---------------------------------------------------------------- polling

  /** Starts asking, and asks again at once whenever the studio accepts a job. Safe to call twice (StrictMode runs effects twice in development). */
  start(): void {
    if (this.running) return
    this.running = true
    // Any job the page starts is listed within the moment it takes to ask, whichever surface started it and whether or not it said so.
    this.stopAccepted = onJobAccepted(() => void this.refresh())
    void this.refresh()
  }

  stop(): void {
    this.running = false
    this.stopAccepted?.()
    this.stopAccepted = undefined
    this.clearTimer()
  }

  /** The page became visible again: ask now, so what happened while it was hidden shows at once. */
  visibilityChanged(): void {
    if (this.running && !this.deps.hidden()) void this.refresh()
  }

  /** Asks now. One request is in flight at a time: asked meanwhile, it runs once more after the one on its way. */
  refresh(): Promise<void> {
    if (this.inFlight) {
      this.again = true
      return this.inFlight
    }
    this.inFlight = this.poll()
    return this.inFlight
  }

  private async poll(): Promise<void> {
    let ok = true
    try {
      this.applyPage(await this.deps.load(this.since()))
    } catch {
      ok = false // the last state stands; the next try waits the idle interval
    }
    this.inFlight = undefined
    const asked = this.again
    this.again = false
    if (asked) void this.refresh()
    else if (this.running)
      this.schedule(ok && this.state.entries.some((e) => isActive(e.item.job)) ? POLL_ACTIVE_MS : POLL_IDLE_MS)
  }

  /** The last event held of each active job, so the studio sends only what is newer. */
  private since(): Map<string, number> {
    const since = new Map<string, number>()
    for (const e of this.held.values()) {
      const last = lastSeq(e.events)
      if (isActive(e.item.job) && last >= 0) since.set(e.item.job.id, last)
    }
    return since
  }

  private schedule(ms: number): void {
    this.clearTimer()
    this.timer = this.deps.setTimer(() => {
      this.timer = undefined
      if (!this.running) return
      if (this.deps.hidden()) this.schedule(POLL_IDLE_MS)
      else void this.refresh()
    }, ms)
  }

  private clearTimer(): void {
    if (this.timer !== undefined) this.deps.clearTimer(this.timer)
    this.timer = undefined
  }

  // ---------------------------------------------------------------- one answer

  /** Takes one answer of the feed in: merges events, decides which ended jobs raise a notice, and tells the listeners. */
  applyPage(page: ActivityPage): void {
    const first = !this.state.loaded
    const entries: ActivityEntry[] = []
    const raised: ActivityEntry[] = []
    const ended: ActivityItem[] = []
    const silent: string[] = []
    const next = new Map<string, ActivityEntry>()
    for (const raw of page.items) {
      const id = raw.job.id
      if (this.clearedHere.has(id)) continue
      const before = this.held.get(id)
      const wasActive = before !== undefined && isActive(before.item.job)
      const events: readonly JobEvent[] = mergeEvents(before?.events ?? [], raw.job.events ?? [])
      const over = !isActive(raw.job)
      const alreadySeen = raw.seen || this.seenHere.has(id) || raw.job.status === 'cancelled'
      const item: ActivityItem = {
        ...raw,
        job: { ...raw.job, events: [] },
        origin: this.origins.get(id) ?? raw.origin,
        seen: alreadySeen
      }
      let entry: ActivityEntry = { item, events, view: foldJob(events, raw.job.status, raw.job.error) }
      if (over && wasActive) ended.push(item)
      // A notice is raised once for work that ended and was not seen: when it ended under our eyes, when it was never held before
      // (it ended in another window, or between two polls), and on the first answer.
      if (over && !alreadySeen && (first || before === undefined || wasActive)) {
        if (this.watchers.has(id) && !this.deps.hidden()) {
          silent.push(id)
          entry = { ...entry, item: { ...item, seen: true } }
        } else raised.push(entry)
      }
      next.set(id, entry)
      entries.push(entry)
    }
    this.held.clear()
    next.forEach((e, id) => this.held.set(id, e))
    silent.forEach((id) => this.seenHere.add(id))
    const stillUp = this.state.noticeIds.filter((id) => {
      const e = next.get(id)
      return e !== undefined && !e.item.seen
    })
    const noticeIds = [...stillUp, ...raised.map((e) => e.item.job.id).filter((id) => !stillUp.includes(id))]
    const patch: Partial<ActivityState> = { loaded: true, entries, noticeIds }
    if (raised.length > 0) {
      const text = first ? awayAnnouncement(raised.length) : raised.map((e) => announceOf(e.item)).join(' ')
      patch.announce = { id: ++this.announced, text }
    }
    this.set(patch)
    if (silent.length > 0) this.send(this.deps.seen, silent)
    ended.forEach((item) => this.endedListeners.forEach((fn) => fn(item)))
  }

  // ---------------------------------------------------------------- what the page tells it

  /** A surface started a job: remember where from, tell the studio, and look now. */
  started(jobId: string, origin: JobOrigin): void {
    this.origins.set(jobId, origin)
    this.deps.origin(jobId, origin).catch(ignore)
    void this.refresh()
  }

  /** A surface is showing this job (its card or its maker is open). Returns the call that says it no longer is. Counted. */
  watch(jobId: string): () => void {
    this.watchers.set(jobId, (this.watchers.get(jobId) ?? 0) + 1)
    // A result that was waiting for a look is being looked at now.
    if (!this.deps.hidden()) this.markSeen(jobId)
    let released = false
    return () => {
      if (released) return
      released = true
      const n = (this.watchers.get(jobId) ?? 1) - 1
      if (n <= 0) this.watchers.delete(jobId)
      else this.watchers.set(jobId, n)
    }
  }

  /** The person has seen how this ended (it is applied here at once, then sent). Ignored for a job that is still active or unknown. */
  markSeen(jobId: string): void {
    const e = this.held.get(jobId)
    if (!e || isActive(e.item.job) || e.item.seen) return
    this.seenHere.add(jobId)
    this.held.set(jobId, { ...e, item: { ...e.item, seen: true } })
    this.set({
      entries: this.state.entries.map((x) => (x.item.job.id === jobId ? (this.held.get(jobId) as ActivityEntry) : x)),
      noticeIds: this.state.noticeIds.filter((id) => id !== jobId)
    })
    this.send(this.deps.seen, [jobId])
  }

  /** A notice closed without using it: the same as seeing it. */
  dismissNotice(jobId: string): void {
    this.markSeen(jobId)
  }

  /** Clears every job that ended from the list. */
  clearFinished(): void {
    const ids = this.state.entries.filter((e) => !isActive(e.item.job)).map((e) => e.item.job.id)
    if (ids.length === 0) return
    ids.forEach((id) => {
      this.clearedHere.add(id)
      this.seenHere.add(id)
      this.held.delete(id)
    })
    this.set({
      entries: this.state.entries.filter((e) => !ids.includes(e.item.job.id)),
      noticeIds: this.state.noticeIds.filter((id) => !ids.includes(id))
    })
    for (let i = 0; i < ids.length; i += MAX_IDS) this.send(this.deps.dismiss, ids.slice(i, i + MAX_IDS))
  }

  /** Asks the studio to stop a job. A job that ended first answers 409; the list is read again either way. */
  cancel(jobId: string): void {
    if (this.state.cancelling.includes(jobId)) return
    this.set({ cancelling: [...this.state.cancelling, jobId] })
    this.deps
      .cancel(jobId)
      .catch(ignore)
      .finally(() => {
        this.set({ cancelling: this.state.cancelling.filter((id) => id !== jobId) })
        void this.refresh()
      })
  }

  private send(call: (ids: string[]) => Promise<unknown>, ids: string[]): void {
    call(ids)
      .catch(ignore)
      .finally(() => void this.refresh())
  }
}
