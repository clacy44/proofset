/*
 * What the activity indicator, its list and its notices say, as pure functions of the feed: no fetching, no rendering. The words are the
 * studio's own; the progress is read from the job's real events through foldJob (jobs/jobView.ts), never invented.
 */
import type { ActivityItem, JobOrigin, JobWell } from '../api/activityTypes'
import type { GeneratePurpose, Job, JobEvent } from '../api/types'
import { jobLabel } from '../campaign-page/file/jobLabels'
import { PURPOSE_NOUNS, resultAssetIds } from '../pictures/generateModel'
import { elapsedMs, type JobView } from '../jobs/jobView'
import { campaignPath, exportPath, picturesPath } from '../shared/paths'
import { dayAndTime } from '../shared/text'
import { intentOf, resumeState, type ResumeState } from './resume'

/** One job of the feed with the events held for it and what they say. */
export interface ActivityEntry {
  item: ActivityItem
  events: readonly JobEvent[]
  view: JobView
}

export const isActive = (job: Pick<Job, 'status'>): boolean => job.status === 'queued' || job.status === 'running'

const MIDDLE_DOT = ' \u00b7 '

const purposeOf = (job: Job): GeneratePurpose => {
  const p = job.request.purpose
  return p === 'product' || p === 'background' ? p : 'hero'
}

const isCutOutAgain = (job: Job): boolean => job.kind === 'separate' && job.request.again === true

const isRevision = (job: Job): boolean =>
  job.kind === 'designLayout' && typeof job.request.fromLayoutId === 'string' && job.request.fromLayoutId.length > 0

/** How many designs or pictures a job made: from its result. Zero for the other kinds. */
function madeCount(job: Job): number {
  if (job.kind === 'designLayout') {
    const ids = job.result?.layoutIds
    return Array.isArray(ids) ? ids.length : 0
  }
  return job.kind === 'generateHero' ? resultAssetIds(job.result).length : 0
}

/** The id of the first picture a picture job made, for the notice's mark. */
export const firstPictureOf = (job: Job): string | undefined =>
  job.kind === 'generateHero' && job.status === 'succeeded' ? resultAssetIds(job.result)[0] : undefined

// ---------------------------------------------------------------- words

/** What a job that is queued or running is doing, in two or three words. */
export function runningWord(item: ActivityItem): string {
  const job = item.job
  switch (job.kind) {
    case 'produce':
      return 'Creating creatives'
    case 'designLayout':
      return isRevision(job) ? 'Revising' : 'Designing'
    case 'export':
      return 'Exporting'
    case 'deliver':
      return 'Delivering'
    case 'separate':
      return isCutOutAgain(job) ? 'Cutting the product out again' : 'Separating the product'
    case 'generateHero': {
      const purpose = purposeOf(job)
      return purpose === 'product'
        ? 'Making the product picture'
        : purpose === 'background'
          ? 'Making backdrops'
          : 'Making pictures'
    }
  }
}

const capitalized = (s: string): string => s.charAt(0).toUpperCase() + s.slice(1)

/** The kind of work as a noun, for "stopped" and "cancelled": "Creating creatives", "New designs", "Revision", "Backdrops", "Export". */
function kindNoun(job: Job): string {
  switch (job.kind) {
    case 'produce':
      return 'Creating creatives'
    case 'designLayout':
      return isRevision(job) ? 'Revision' : 'New designs'
    case 'export':
      return 'Export'
    case 'deliver':
      return 'Delivery'
    case 'separate':
      return isCutOutAgain(job) ? 'Cut-out' : 'Separation'
    case 'generateHero':
      return capitalized(PURPOSE_NOUNS[purposeOf(job)].many)
  }
}

/** The title of a job's row or notice. */
export function titleOf(item: ActivityItem): string {
  const job = item.job
  if (isActive(job)) return runningWord(item)
  if (job.status === 'failed') return kindNoun(job) + ' stopped'
  if (job.status === 'cancelled') return kindNoun(job) + ' cancelled'
  const n = madeCount(job)
  switch (job.kind) {
    case 'produce':
      return jobLabel(job)
    case 'designLayout':
      if (n === 0) return 'No designs made'
      return isRevision(job) ? 'Revision ready' : n === 1 ? '1 design ready' : n + ' designs ready'
    case 'generateHero': {
      const noun = PURPOSE_NOUNS[purposeOf(job)]
      return n === 0 ? 'No ' + noun.many + ' made' : n + ' ' + (n === 1 ? noun.one : noun.many) + ' ready'
    }
    case 'export':
      return 'Export ready'
    case 'deliver':
      return 'Delivered'
    case 'separate':
      return isCutOutAgain(job) ? 'Product cut out again' : 'Product separated'
  }
}

/** The line under the title: what it was for and where. */
export function contextOf(item: ActivityItem): string {
  const name = item.campaignName
  if (name === undefined) return 'This campaign was deleted'
  const job = item.job
  if (job.kind === 'designLayout') return jobLabel(job) + MIDDLE_DOT + name
  if ((job.kind === 'generateHero' || job.kind === 'separate') && item.subject) return item.subject + MIDDLE_DOT + name
  return name
}

/** "1:48", or "1:02:07" past an hour. */
export function clock(ms: number): string {
  const total = Math.max(0, Math.round(ms / 1000))
  const h = Math.floor(total / 3600)
  const m = Math.floor((total % 3600) / 60)
  const s = String(total % 60).padStart(2, '0')
  return h > 0 ? h + ':' + String(m).padStart(2, '0') + ':' + s : m + ':' + s
}

const MAX_SENTENCE = 160

/** The first line of a sentence, at most 160 characters: cut at a word, then "...". */
export function firstLine(text: string | undefined): string {
  const line = (text ?? '').split(/\r?\n/)[0]?.trim() ?? ''
  if (line.length === 0) return 'Stopped with an error'
  if (line.length <= MAX_SENTENCE) return line
  const cut = line.slice(0, MAX_SENTENCE + 1)
  const at = cut.lastIndexOf(' ')
  return (at > 0 ? cut.slice(0, at) : cut.slice(0, MAX_SENTENCE)).trimEnd() + '...'
}

/** The whole of why a job stopped, as the server wrote it, for the title of a line that shows it cut (see firstLine); the same as sentenceOf for any other job. */
export function fullSentenceOf(item: ActivityItem, now: number): string {
  const job = item.job
  return job.status === 'failed' ? (job.error?.trim() ?? '') || sentenceOf(item, now) : sentenceOf(item, now)
}

/** What an ended job says under its title: how long it took, or why it stopped (the server's own sentence). */
export function sentenceOf(item: ActivityItem, now: number): string {
  const job = item.job
  if (job.status === 'failed') return firstLine(job.error)
  if (job.status === 'cancelled') return 'Cancelled'
  const ms = elapsedMs(job, now)
  if (ms === undefined) return 'Finished'
  return ms < 1000 ? 'Finished in under a second' : 'Finished in ' + clock(ms)
}

/** The one action of a notice and of a row's main button. */
export function actionOf(item: ActivityItem): string {
  const job = item.job
  // A delivery that stopped is read on the export it was for, where Retry is: the notice takes the person there, not to "Open".
  if (job.kind === 'deliver') return 'Show export'
  if (job.status !== 'succeeded') return 'Open'
  switch (job.kind) {
    case 'produce':
      return 'Show creatives'
    case 'designLayout':
      return madeCount(job) > 0 ? 'Show designs' : 'Open'
    case 'generateHero':
    case 'separate':
      return 'Show pictures'
    case 'export':
      return 'Show export'
  }
}

/** "Just now", "12 min ago", then the day and time. */
export function agoText(finishedAt: string | undefined, now: number): string {
  const t = finishedAt ? Date.parse(finishedAt) : NaN
  if (Number.isNaN(t)) return ''
  const minutes = Math.floor(Math.max(0, now - t) / 60_000)
  if (minutes < 1) return 'Just now'
  if (minutes < 60) return minutes + ' min ago'
  return dayAndTime(finishedAt as string, new Date(now))
}

/** The sentence the live region says when a notice is raised. */
export const announceOf = (item: ActivityItem): string =>
  titleOf(item) + (item.campaignName ? ' for ' + item.campaignName : '') + '.'

export const awayAnnouncement = (n: number): string => n + ' finished while you were away.'

/** "(2) " while two notices are up, nothing while none are. */
export const titlePrefix = (n: number): string => (n > 0 ? '(' + n + ') ' : '')

// ---------------------------------------------------------------- the place

/** Where a notice or a row takes the person: an address inside the app, and the intent the surface there takes. */
export interface Place {
  path: string
  state?: ResumeState
}

const isOrigin = (o: JobOrigin | { path: string }): o is JobOrigin => 'surface' in o

/** The origin a job without a recorded one is taken to have: the surface that kind of job usually starts from. */
function derivedOrigin(job: Job): JobOrigin | { path: string } {
  const c = job.campaignId
  switch (job.kind) {
    case 'produce':
      return { surface: 'campaignCreatives', path: campaignPath(c) }
    case 'designLayout':
      return { surface: 'matrixDesign', path: campaignPath(c) }
    case 'export':
    case 'deliver':
      return { surface: 'exportPage', path: exportPath(c) }
    case 'separate':
      return { path: picturesPath(c) }
    case 'generateHero': {
      const purpose = purposeOf(job)
      const productId = job.request.productId
      if (purpose === 'hero' || typeof productId !== 'string' || productId.length === 0)
        return { path: picturesPath(c) }
      const well: JobWell = purpose === 'product' ? 'product' : 'backdrop'
      return { surface: 'picturesSheet', path: picturesPath(c, productId, 'generate', well), purpose, well }
    }
  }
}

/**
 * Where the work is: the origin it was started from (the page's own record first, then the server's), else the place its kind usually
 * starts from. Undefined when the campaign no longer exists.
 */
export function placeOf(item: ActivityItem, localOrigin?: JobOrigin): Place | undefined {
  if (item.campaignName === undefined) return undefined
  const origin = localOrigin ?? item.origin ?? derivedOrigin(item.job)
  return isOrigin(origin)
    ? { path: origin.path, state: resumeState(intentOf(item.job.id, origin)) }
    : { path: origin.path }
}

// ---------------------------------------------------------------- the indicator

export interface PillView {
  state: 'idle' | 'running' | 'ready' | 'both'
  /** The words before the count, and the count (in the mono face) when the job's events carry a total. The text is both together. */
  lead: string
  count?: string
  /** The color of the dot: the failure red when every job that is waiting to be seen stopped with an error. */
  tone: 'ok' | 'block'
  text: string
  ariaLabel: string
  running: number
  ready: number
}

const unseenEnded = (e: ActivityEntry): boolean =>
  !isActive(e.item.job) && !e.item.seen && (e.item.job.status === 'succeeded' || e.item.job.status === 'failed')

/** What the running job is, with how far it has got when its events carry a total: "Designing" and "2 of 3". */
function runningParts(e: ActivityEntry): { lead: string; count?: string } {
  const c = e.view.counter
  return c && c.total !== undefined
    ? { lead: runningWord(e.item), count: c.done + ' of ' + c.total }
    : { lead: runningWord(e.item) }
}

const joined = (p: { lead: string; count?: string }, glue: string): string =>
  p.count === undefined ? p.lead : p.lead + glue + p.count

/** The words of the indicator and the label a screen reader gets, from the jobs held. */
export function pillOf(entries: readonly ActivityEntry[]): PillView {
  const running = entries.filter((e) => isActive(e.item.job))
  const waiting = entries.filter(unseenEnded)
  const failed = waiting.filter((e) => e.item.job.status === 'failed').length
  const readyWord = failed === 0 ? 'ready' : failed === waiting.length ? 'stopped' : 'finished'
  const tone = waiting.length > 0 && failed === waiting.length ? 'block' : 'ok'
  const readyText = waiting.length + ' ' + readyWord
  const counts = { running: running.length, ready: waiting.length, tone } as const
  const one = running.length === 1 ? runningParts(running[0]) : { lead: running.length + ' running' }
  if (running.length === 0 && waiting.length === 0)
    return { state: 'idle', lead: 'Activity', text: 'Activity', ariaLabel: 'Activity', ...counts }
  if (waiting.length === 0)
    return {
      state: 'running',
      ...one,
      text: joined(one, MIDDLE_DOT),
      ariaLabel: 'Activity: ' + joined(one, ', '),
      ...counts
    }
  if (running.length === 0)
    return { state: 'ready', lead: readyText, text: readyText, ariaLabel: 'Activity: ' + readyText, ...counts }
  const lead = running.length + ' running' + MIDDLE_DOT + readyText
  return {
    state: 'both',
    lead,
    text: lead,
    ariaLabel: 'Activity: ' + joined(one, ', ') + '; ' + readyText,
    ...counts
  }
}

/** The notices that are up: the ones named, newest finished first. */
export function noticeEntries(entries: readonly ActivityEntry[], ids: readonly string[]): ActivityEntry[] {
  const wanted = new Set(ids)
  const at = (e: ActivityEntry) => Date.parse(e.item.job.finishedAt ?? '') || 0
  return entries.filter((e) => wanted.has(e.item.job.id)).sort((a, b) => at(b) - at(a))
}
