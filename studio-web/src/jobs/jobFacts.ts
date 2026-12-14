/*
 * What a job cost, read from its own events: pure functions, no fetching and no rendering.
 *
 * Only what the events carried is counted. A providerCall of a model has "ms" (measured), and "kind" when the call was a layout call;
 * token fields are summed only when a call reported them. A call that the placeholder generator answered (placeholder: true) called no model:
 * it is named as a stand-in and is never counted as a request, nor its time. A call to Photoroom is a service and not a model: it is told
 * apart as pictures sent, and is not counted as a request, nor its time or tokens. No price is shown, because the events hold none.
 */
import type { JobEvent, JsonValue } from '../api/types'
import { formatElapsed } from './jobView'

/** The kinds of model request, in the order they are told. "locate" is the call that finds a product in a scene picture. */
const KIND_ORDER = ['cast', 'plan', 'repair', 'look', 'locate', 'picture', 'other'] as const
export type RequestKind = (typeof KIND_ORDER)[number]

/** How many model requests of each kind: the server's "compose" is a plan; a call with no kind that is not a layout call is a picture; any other kind is "other". */
export type RequestCounts = Partial<Record<RequestKind, number>>

export interface Tokens {
  input?: number
  output?: number
  thought?: number
  total?: number
}

export interface HeroFacts {
  /** Pictures that were already there: supplied by the person or generated on an earlier run. */
  reused: number
  /** Pictures a model generated for this job. */
  generated: number
  /** Pictures the placeholder drew because no model was set up. */
  standIns: number
}

export interface JobFacts {
  /** Model requests by kind (stand-ins left out). */
  requests: RequestCounts
  /** Model requests that were answered with a failure (counted in requests too). */
  failed: number
  /** Calls the placeholder answered: no model was called. */
  standIns: number
  /** Pictures sent to Photoroom, which is a service and not a model, and how many of those calls failed. */
  photoroom: number
  photoroomFailed: number
  /** The measured time of all model requests together, and of the longest one. Undefined when there was none. */
  totalMs?: number
  longestMs?: number
  tokens: Tokens
  /** How many model requests reported any token count. */
  tokenCalls: number
  heroes: HeroFacts
}

const num = (v: JsonValue | undefined): number | undefined =>
  typeof v === 'number' && Number.isFinite(v) && v >= 0 ? v : undefined
const add = (sum: number | undefined, v: number | undefined): number | undefined =>
  v === undefined ? sum : (sum ?? 0) + v

function kindOf(data: Record<string, JsonValue | undefined>): RequestKind {
  switch (data.kind) {
    case 'cast':
      return 'cast'
    case 'compose':
      return 'plan'
    case 'repair':
      return 'repair'
    case 'look':
      return 'look'
    case 'locate':
      return 'locate'
    case undefined:
      return data.purpose === 'layout' ? 'other' : 'picture'
    default:
      return 'other'
  }
}

/** The facts of a job from its events (any order, repeats allowed: an event is read once by its sequence number). */
export function foldFacts(events: readonly JobEvent[]): JobFacts {
  const facts: JobFacts = {
    requests: {},
    failed: 0,
    standIns: 0,
    photoroom: 0,
    photoroomFailed: 0,
    tokens: {},
    tokenCalls: 0,
    heroes: { reused: 0, generated: 0, standIns: 0 }
  }
  const seen = new Set<number>()
  const pictures = new Set<string>()
  for (const e of events) {
    if (seen.has(e.seq)) continue
    seen.add(e.seq)
    const data = e.data ?? {}
    if (e.type === 'providerCall') {
      if (data.placeholder === true) {
        facts.standIns += 1
        continue
      }
      if (data.provider === 'photoroom') {
        facts.photoroom += 1
        if (data.ok === false) facts.photoroomFailed += 1
        continue
      }
      const kind = kindOf(data)
      facts.requests[kind] = (facts.requests[kind] ?? 0) + 1
      if (data.ok === false) facts.failed += 1
      const ms = num(data.ms)
      if (ms !== undefined) {
        facts.totalMs = (facts.totalMs ?? 0) + ms
        facts.longestMs = Math.max(facts.longestMs ?? 0, ms)
      }
      const reported = [data.inputTokens, data.outputTokens, data.thoughtTokens, data.totalTokens]
      if (reported.some((v) => typeof v === 'number')) facts.tokenCalls += 1
      facts.tokens.input = add(facts.tokens.input, num(data.inputTokens))
      facts.tokens.output = add(facts.tokens.output, num(data.outputTokens))
      facts.tokens.thought = add(facts.tokens.thought, num(data.thoughtTokens))
      facts.tokens.total = add(facts.tokens.total, num(data.totalTokens))
    } else if (e.type === 'heroResolved') {
      // One picture is one product in one shape, however often its event came.
      const id = String(data.productId) + '/' + String(data.shape)
      if (pictures.has(id)) continue
      pictures.add(id)
      if (data.source === 'supplied' || data.source === 'generatedEarlier') facts.heroes.reused += 1
      else if (data.source === 'generatedNow') facts.heroes.generated += 1
      else if (data.source === 'placeholder') facts.heroes.standIns += 1
    }
  }
  return facts
}

const WORDS: Record<RequestKind, [one: string, many: string]> = {
  cast: ['system choice', 'system choices'],
  plan: ['plan', 'plans'],
  repair: ['repair', 'repairs'],
  look: ['look', 'looks'],
  locate: ['product search', 'product searches'],
  picture: ['picture', 'pictures'],
  other: ['other request', 'other requests']
}

const count = (n: number, [one, many]: [string, string]): string => n + ' ' + (n === 1 ? one : many)
const grouped = (n: number): string => n.toLocaleString('en-US')

/** "3 plans, 1 repair, 2 looks, 4 pictures", or undefined when no model was asked. */
export function requestsText(requests: RequestCounts): string | undefined {
  const parts = KIND_ORDER.flatMap((k) => (requests[k] ? [count(requests[k], WORDS[k])] : []))
  return parts.length === 0 ? undefined : parts.join(', ')
}

/** "18,200 in, 3,100 out, 900 thinking", or only the total when no split was reported; undefined when no call reported tokens. */
export function tokensText(t: Tokens): string | undefined {
  const parts = [
    t.input !== undefined ? grouped(t.input) + ' in' : undefined,
    t.output !== undefined ? grouped(t.output) + ' out' : undefined,
    t.thought !== undefined ? grouped(t.thought) + ' thinking' : undefined
  ].filter((p): p is string => p !== undefined)
  if (parts.length > 0) return parts.join(', ')
  return t.total === undefined ? undefined : grouped(t.total) + ' in all'
}

/** The lines the card shows for the work done by models and stand-ins. Empty when the job made no call. */
export function workLines(facts: JobFacts): string[] {
  const lines: string[] = []
  const asked = requestsText(facts.requests)
  if (asked) {
    const failed = facts.failed > 0 ? '; ' + facts.failed + ' of them failed' : ''
    const time =
      facts.totalMs === undefined || facts.longestMs === undefined
        ? ''
        : '. The calls took ' +
          formatElapsed(facts.totalMs) +
          ' added together, the longest ' +
          formatElapsed(facts.longestMs)
    const tokens = tokensText(facts.tokens)
    const requests = KIND_ORDER.reduce((sum, k) => sum + (facts.requests[k] ?? 0), 0)
    const source =
      facts.tokenCalls === requests ? 'Tokens' : 'Tokens, from ' + facts.tokenCalls + ' of ' + requests + ' requests'
    lines.push('Asked the model for ' + asked + failed + time + (tokens ? '. ' + source + ': ' + tokens : '') + '.')
  }
  if (facts.photoroom > 0) {
    const failed = facts.photoroomFailed > 0 ? '; ' + facts.photoroomFailed + ' of them failed' : ''
    lines.push('Sent ' + count(facts.photoroom, ['picture', 'pictures']) + ' to Photoroom' + failed + '.')
  }
  if (facts.standIns > 0) {
    lines.push(
      count(facts.standIns, ['stand-in picture was', 'stand-in pictures were']) + ' drawn here with no model called.'
    )
  }
  return lines
}

/**
 * One line on the product pictures: how many were reused and how many generated. Undefined while no picture was settled.
 * Pictures drawn as stand-ins are told apart, never counted as generated.
 */
export function heroLine(h: HeroFacts): string | undefined {
  if (h.reused + h.generated + h.standIns === 0) return undefined
  const parts = ['reused ' + h.reused, 'generated ' + h.generated]
  if (h.standIns > 0) parts.push(h.standIns + ' drawn as ' + (h.standIns === 1 ? 'a stand-in' : 'stand-ins'))
  return 'Product pictures: ' + parts.join(', ') + '.'
}
