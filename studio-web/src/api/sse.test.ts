import { describe, expect, it, vi } from 'vitest'
import { createSseParser, subscribeJob, type SseMessage, type SubscribeOptions } from './sse'
import type { JobEvent } from './types'

const enc = new TextEncoder()

function frame(seq: number, type = 'stageStarted'): string {
  const event: JobEvent = { seq, at: '2026-12-05T10:00:00Z', type, message: 'Event ' + seq }
  return 'id: ' + seq + '\nevent: ' + type + '\ndata: ' + JSON.stringify(event) + '\n\n'
}

/** A 200 event stream that delivers the chunks and then closes (or stays open until aborted). */
function stream(chunks: string[], opts: { hold?: boolean; signal?: AbortSignal } = {}): Response {
  return new Response(
    new ReadableStream<Uint8Array>({
      start(controller) {
        for (const c of chunks) controller.enqueue(enc.encode(c))
        if (!opts.hold) controller.close()
        else opts.signal?.addEventListener('abort', () => controller.error(new DOMException('aborted', 'AbortError')))
      }
    }),
    { status: 200, headers: { 'Content-Type': 'text/event-stream' } }
  )
}

function failure(status: number, code = 'internal'): Response {
  return new Response(JSON.stringify({ error: { code, message: 'No.' } }), {
    status,
    headers: { 'Content-Type': 'application/json' }
  })
}

type Harness = {
  events: JobEvent[]
  states: string[]
  delays: number[]
  requests: { url: string; lastEventId: string | undefined }[]
  ended: number
  errors: { status: number; code: string }[]
  done: Promise<void>
  options: SubscribeOptions
}

/** Runs subscribeJob against a scripted sequence of answers; resolves when it ends or gives up. */
function harness(
  script: (call: number, signal: AbortSignal | undefined) => Response | Promise<Response>,
  extra: SubscribeOptions = {}
): Harness {
  const h: Harness = {
    events: [],
    states: [],
    delays: [],
    requests: [],
    ended: 0,
    errors: [],
    done: Promise.resolve(),
    options: {}
  }
  let call = 0
  let resolve!: () => void
  h.done = new Promise<void>((r) => (resolve = r))
  h.options = {
    fetch: async (input, init) => {
      const headers = init?.headers as Record<string, string>
      h.requests.push({ url: String(input), lastEventId: headers['Last-Event-ID'] })
      return script(call++, init?.signal ?? undefined)
    },
    sleep: async (ms) => {
      h.delays.push(ms)
    },
    onState: (s) => h.states.push(s),
    onEnd: () => {
      h.ended++
      resolve()
    },
    onError: (e) => {
      h.errors.push({ status: e.status, code: e.code })
      resolve()
    },
    ...extra
  }
  return h
}

describe('the stream parser', () => {
  function parse(chunks: string[]): { messages: SseMessage[]; id: string | undefined; retry: number | undefined } {
    const messages: SseMessage[] = []
    const p = createSseParser((m) => messages.push(m))
    for (const c of chunks) p.push(c)
    return { messages, id: p.lastEventId, retry: p.retryMs }
  }

  it('reads id, event and data', () => {
    const { messages, id } = parse(['id: 4\nevent: creativeDone\ndata: {"a":1}\n\n'])
    expect(messages).toEqual([{ id: '4', event: 'creativeDone', data: '{"a":1}' }])
    expect(id).toBe('4')
  })

  it('joins several data lines with a newline', () => {
    expect(parse(['data: a\ndata: b\n\n']).messages[0]!.data).toBe('a\nb')
  })

  it('ignores comments, which the server sends every 15 s', () => {
    expect(parse([': keep-alive\n\n', 'data: x\n\n']).messages).toHaveLength(1)
  })

  it('handles a chunk that splits a line anywhere', () => {
    const whole = 'id: 9\nevent: warning\ndata: {"seq":9}\n\n'
    for (let cut = 1; cut < whole.length; cut++) {
      const { messages } = parse([whole.slice(0, cut), whole.slice(cut)])
      expect(messages).toEqual([{ id: '9', event: 'warning', data: '{"seq":9}' }])
    }
  })

  it('accepts CRLF and lone CR line endings, even split between chunks', () => {
    expect(parse(['data: a\r\n\r\n']).messages).toHaveLength(1)
    expect(parse(['data: a\r\r']).messages).toHaveLength(1)
    expect(parse(['data: a\r', '\n\r', '\ndata: b\n\n']).messages.map((m) => m.data)).toEqual(['a', 'b'])
  })

  it('names a message without an event field "message", and drops one without data', () => {
    expect(parse(['data: x\n\n']).messages[0]!.event).toBe('message')
    expect(parse(['event: end\n\n']).messages).toHaveLength(0)
  })

  it('reads retry only when it is a number', () => {
    expect(parse(['retry: 1500\n\n']).retry).toBe(1500)
    expect(parse(['retry: soon\n\n']).retry).toBeUndefined()
  })
})

describe('subscribeJob', () => {
  it('delivers the events in order and stops at "end" without reconnecting', async () => {
    const h = harness(() => stream([frame(1, 'queued'), frame(2, 'started'), 'event: end\ndata: {}\n\n']))
    const onEvent = vi.fn((e: JobEvent) => h.events.push(e))
    subscribeJob('job_abcdefghijkl', onEvent, h.options)
    await h.done
    expect(h.events.map((e) => e.seq)).toEqual([1, 2])
    expect(h.requests).toHaveLength(1)
    expect(h.requests[0]).toEqual({ url: '/api/jobs/job_abcdefghijkl/events', lastEventId: undefined })
    expect(h.states).toEqual(['connecting', 'open', 'ended'])
    expect(h.ended).toBe(1)
  })

  it('reconnects after the stream drops and resumes from the last event id', async () => {
    const h = harness(
      (call) =>
        call === 0
          ? stream([frame(1), frame(2)]) // closes with no "end"
          : stream([frame(2), frame(3), 'event: end\ndata: {}\n\n']) // a replay that overlaps
    )
    subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await h.done
    expect(h.requests.map((r) => r.lastEventId)).toEqual([undefined, '2'])
    expect(h.events.map((e) => e.seq)).toEqual([1, 2, 3]) // event 2 was not delivered twice
    expect(h.states).toEqual(['connecting', 'open', 'reconnecting', 'open', 'ended'])
    expect(h.delays).toEqual([500])
  })

  it('reassembles an event split across the reconnect boundary only from complete frames', async () => {
    const whole = frame(5)
    const h = harness((call) =>
      call === 0 ? stream([frame(4), whole.slice(0, 20)]) : stream([frame(5), 'event: end\ndata: {}\n\n'])
    )
    subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await h.done
    expect(h.requests.map((r) => r.lastEventId)).toEqual([undefined, '4'])
    expect(h.events.map((e) => e.seq)).toEqual([4, 5])
  })

  it('retries a failed connection with doubling delays, then gives up with the ApiError', async () => {
    const h = harness(() => failure(503), { maxAttempts: 4 })
    subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await h.done
    expect(h.requests).toHaveLength(4)
    expect(h.delays).toEqual([500, 1000, 2000])
    expect(h.errors).toEqual([{ status: 503, code: 'internal' }])
    expect(h.states.at(-1)).toBe('failed')
  })

  it('caps the delay', async () => {
    const h = harness(() => failure(500), { maxAttempts: 6, baseDelayMs: 1000, maxDelayMs: 3000 })
    subscribeJob('job_abcdefghijkl', () => undefined, h.options)
    await h.done
    expect(h.delays).toEqual([1000, 2000, 3000, 3000, 3000])
  })

  it('recovers from a failure and resumes', async () => {
    const h = harness((call) =>
      call === 0 ? stream([frame(1)]) : call === 1 ? failure(502) : stream([frame(2), 'event: end\ndata: {}\n\n'])
    )
    subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await h.done
    expect(h.events.map((e) => e.seq)).toEqual([1, 2])
    expect(h.requests.map((r) => r.lastEventId)).toEqual([undefined, '1', '1'])
    expect(h.errors).toEqual([])
  })

  it('treats a 404 as final: reported once, no retry', async () => {
    const h = harness(() => failure(404, 'not_found'))
    subscribeJob('job_abcdefghijkl', () => undefined, h.options)
    await h.done
    expect(h.requests).toHaveLength(1)
    expect(h.delays).toEqual([])
    expect(h.errors).toEqual([{ status: 404, code: 'not_found' }])
  })

  it('treats a network failure as retryable', async () => {
    const h = harness((call) => {
      if (call === 0) throw new TypeError('Failed to fetch')
      return stream([frame(1), 'event: end\ndata: {}\n\n'])
    })
    subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await h.done
    expect(h.events).toHaveLength(1)
    expect(h.delays).toEqual([500])
  })

  it('honours the retry: value the server sent', async () => {
    const h = harness((call) =>
      call === 0 ? stream(['retry: 2500\n\n', frame(1)]) : stream(['event: end\ndata: {}\n\n'])
    )
    subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await h.done
    expect(h.delays).toEqual([2500])
  })

  it('resumes after a sequence number the page already holds', async () => {
    const h = harness(() => stream([frame(7), frame(8), 'event: end\ndata: {}\n\n']), { afterSeq: 7 })
    subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await h.done
    expect(h.requests[0]!.lastEventId).toBe('7')
    expect(h.events.map((e) => e.seq)).toEqual([8])
  })

  it('drops a message that is not a job event and says so', async () => {
    const bad: string[] = []
    const h = harness(() => stream(['event: stageStarted\ndata: not json\n\n', frame(1), 'event: end\ndata: {}\n\n']), {
      onMalformed: (d) => bad.push(d)
    })
    subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await h.done
    expect(bad).toEqual(['not json'])
    expect(h.events.map((e) => e.seq)).toEqual([1])
  })

  it('close() stops reading and is not followed by a reconnect', async () => {
    let opened!: () => void
    const firstOpen = new Promise<void>((r) => (opened = r))
    const h = harness((_call, signal) => {
      opened()
      return stream([frame(1)], { hold: true, signal })
    })
    const sub = subscribeJob('job_abcdefghijkl', (e) => h.events.push(e), h.options)
    await firstOpen
    await vi.waitFor(() => expect(h.events).toHaveLength(1))
    sub.close()
    await new Promise((r) => setTimeout(r, 20))
    expect(sub.lastSeq).toBe(1)
    expect(h.requests).toHaveLength(1)
    expect(h.states.at(-1)).toBe('closed')
    expect(h.errors).toEqual([])
  })
})
