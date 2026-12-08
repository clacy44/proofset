/*
 * The server-sent events reader for job progress (contract G.2: GET /api/jobs/{jid}/events).
 *
 * The browser's EventSource cannot send Last-Event-ID on a connection the page opens itself, and does
 * not retry after an HTTP error, so this reader streams the response with fetch. That gives it the
 * header, the status code, and an abort signal. Reconnecting resumes from the last event id seen, and
 * events are also dropped by sequence number, so a replay that overlaps cannot show an event twice.
 *
 * What it does with the stream:
 *   - "event: end" is the server saying the job is over: the reader stops and reports it, no reconnect.
 *   - a stream that stops without "end", or a failed connection, is retried after a delay (the server's
 *     "retry:" value when it sent one, else exponential backoff) up to maxAttempts times in a row.
 *   - an answer of 4xx (other than 408 and 429) is final: it is reported once as an ApiError.
 */
import { ApiError, errorFromResponse, isAbortError, urls } from './http'
import type { JobEvent } from './types'

// ---------------------------------------------------------------- the stream parser

export interface SseMessage {
  /** The id: field, when the message carried one (else the last one seen is in the parser). */
  id: string | undefined
  /** The event: field; "message" when absent. */
  event: string
  data: string
}

export interface SseParser {
  /** Feeds text as it arrives; chunks may split anywhere, even inside a line ending. */
  push(chunk: string): void
  /** The last id: seen on this stream (the value to send as Last-Event-ID). */
  readonly lastEventId: string | undefined
  /** The last retry: seen, in milliseconds. */
  readonly retryMs: number | undefined
}

export function createSseParser(onMessage: (m: SseMessage) => void): SseParser {
  let buffer = ''
  let skipLf = false // the previous chunk ended with CR: a leading LF belongs to it
  let event = ''
  let data: string[] = []
  let id: string | undefined
  let lastEventId: string | undefined
  let retryMs: number | undefined

  const dispatch = () => {
    if (data.length > 0) {
      onMessage({ id, event: event === '' ? 'message' : event, data: data.join('\n') })
    }
    event = ''
    data = []
    id = undefined
  }

  const line = (text: string) => {
    if (text === '') return dispatch()
    if (text.startsWith(':')) return // a comment: the server's keep-alive
    const colon = text.indexOf(':')
    const field = colon === -1 ? text : text.slice(0, colon)
    let value = colon === -1 ? '' : text.slice(colon + 1)
    if (value.startsWith(' ')) value = value.slice(1)
    switch (field) {
      case 'event':
        event = value
        break
      case 'data':
        data.push(value)
        break
      case 'id':
        if (!value.includes('\u0000')) {
          id = value
          lastEventId = value
        }
        break
      case 'retry':
        if (/^\d+$/.test(value)) retryMs = Number(value)
        break
      default:
        break
    }
  }

  return {
    push(chunk: string) {
      let text = buffer + chunk
      buffer = ''
      if (skipLf && text.startsWith('\n')) text = text.slice(1)
      skipLf = false
      let start = 0
      for (let i = 0; i < text.length; i++) {
        const c = text[i]
        if (c !== '\n' && c !== '\r') continue
        line(text.slice(start, i))
        if (c === '\r') {
          if (text[i + 1] === '\n') i++
          else if (i + 1 === text.length) skipLf = true
        }
        start = i + 1
      }
      buffer = text.slice(start)
    },
    get lastEventId() {
      return lastEventId
    },
    get retryMs() {
      return retryMs
    },
  }
}

// ---------------------------------------------------------------- the subscription

export type SubscriptionState = 'connecting' | 'open' | 'reconnecting' | 'ended' | 'closed' | 'failed'

export interface SubscribeOptions {
  /** Resume after this sequence number (a page that already holds the job's earlier events). */
  afterSeq?: number
  /** Called for the state changes of the connection. */
  onState?: (state: SubscriptionState) => void
  /** Called once when the server sends "end" (the job is over). */
  onEnd?: () => void
  /** Called once when the reader gives up: a final HTTP answer, or too many failed attempts. */
  onError?: (error: ApiError) => void
  /** Called with the data of a message that was not a JobEvent; the message is dropped. */
  onMalformed?: (data: string) => void
  /** First retry delay; doubles each time. Default 500 ms. */
  baseDelayMs?: number
  /** Longest retry delay. Default 8000 ms. */
  maxDelayMs?: number
  /** Failed attempts in a row before giving up. Default 8. */
  maxAttempts?: number
  /** Test seams. */
  fetch?: typeof fetch
  sleep?: (ms: number, signal: AbortSignal) => Promise<void>
}

export interface JobSubscription {
  /** Stops reading; no further callback fires except onState('closed'). */
  close(): void
  /** The highest event sequence number delivered so far (-1 before the first). */
  readonly lastSeq: number
}

function defaultSleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    if (signal.aborted) return resolve()
    const timer = setTimeout(done, ms)
    function done() {
      clearTimeout(timer)
      signal.removeEventListener('abort', done)
      resolve()
    }
    signal.addEventListener('abort', done)
  })
}

function isFinal(error: ApiError): boolean {
  return error.status >= 400 && error.status < 500 && error.status !== 408 && error.status !== 429
}

/**
 * Reads the events of a job: the recorded ones after afterSeq, then live ones, each handed to onEvent
 * once and in order. Returns at once; the reading happens in the background until the job ends, the
 * reader gives up, or close() is called.
 */
export function subscribeJob(
  jobId: string,
  onEvent: (event: JobEvent) => void,
  options: SubscribeOptions = {},
): JobSubscription {
  const controller = new AbortController()
  const fetchFn = options.fetch ?? ((input, init) => fetch(input, init))
  const sleep = options.sleep ?? defaultSleep
  const base = options.baseDelayMs ?? 500
  const cap = options.maxDelayMs ?? 8000
  const maxAttempts = options.maxAttempts ?? 8
  let lastSeq = options.afterSeq ?? -1
  let lastEventId: string | undefined = options.afterSeq === undefined ? undefined : String(options.afterSeq)
  let finished = false

  const state = (s: SubscriptionState) => {
    if (!finished || s === 'closed') options.onState?.(s)
  }

  const run = async () => {
    let failures = 0
    let serverRetry: number | undefined
    let first = true
    while (!controller.signal.aborted) {
      state(first ? 'connecting' : 'reconnecting')
      first = false
      let ended = false
      try {
        const headers: Record<string, string> = { Accept: 'text/event-stream' }
        if (lastEventId !== undefined) headers['Last-Event-ID'] = lastEventId
        const res = await fetchFn(urls.jobEvents(jobId), { headers, signal: controller.signal })
        if (!res.ok) throw await errorFromResponse(res)
        if (res.body === null) throw new ApiError({ status: res.status, code: 'network', message: 'The event stream had no body.' })
        state('open')
        const parser = createSseParser((m) => {
          if (m.id !== undefined) lastEventId = m.id
          if (m.event === 'end') {
            ended = true
            return
          }
          let event: JobEvent
          try {
            event = JSON.parse(m.data) as JobEvent
            if (typeof event.seq !== 'number') throw new Error('no seq')
          } catch {
            options.onMalformed?.(m.data)
            return
          }
          if (event.seq <= lastSeq) return // already delivered: a replay overlapped
          lastSeq = event.seq
          if (m.id === undefined) lastEventId = String(event.seq)
          onEvent(event)
        })
        const reader = res.body.getReader()
        const decoder = new TextDecoder()
        failures = 0 // a connection that opened and delivered is not a failure
        for (;;) {
          const { done, value } = await reader.read()
          if (done) break
          parser.push(decoder.decode(value, { stream: true }))
          if (parser.retryMs !== undefined) serverRetry = parser.retryMs
          if (ended) {
            await reader.cancel().catch(() => undefined)
            break
          }
        }
        parser.push(decoder.decode())
      } catch (e) {
        if (controller.signal.aborted || isAbortError(e)) return
        const error =
          e instanceof ApiError
            ? e
            : new ApiError({ status: 0, code: 'network', message: 'The event stream was interrupted.' })
        failures++
        if (isFinal(error) || failures >= maxAttempts) {
          finished = true
          options.onState?.('failed')
          options.onError?.(error)
          return
        }
      }
      if (ended) {
        finished = true
        options.onState?.('ended')
        options.onEnd?.()
        return
      }
      if (controller.signal.aborted) return
      const backoff = Math.min(cap, base * 2 ** Math.max(0, failures - 1))
      await sleep(serverRetry ?? backoff, controller.signal)
    }
  }

  void run().catch((e: unknown) => {
    if (controller.signal.aborted) return
    finished = true
    options.onState?.('failed')
    options.onError?.(
      e instanceof ApiError ? e : new ApiError({ status: 0, code: 'unknown', message: String(e) }),
    )
  })

  return {
    close() {
      if (controller.signal.aborted) return
      controller.abort()
      options.onState?.('closed')
    },
    get lastSeq() {
      return lastSeq
    },
  }
}
