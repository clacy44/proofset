import { vi } from 'vitest'

/** A request the stubbed fetch saw. */
export type FetchCall = { url: string; init: RequestInit }

/** Replaces fetch with a stub that records every call and answers with `answer`. Undo with `vi.unstubAllGlobals()`. */
export function stubFetch(answer: (url: string, init: RequestInit) => Response | Promise<Response>): FetchCall[] {
  const calls: FetchCall[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init: RequestInit) => {
      calls.push({ url, init })
      return answer(url, init)
    }),
  )
  return calls
}

/** A JSON answer with the given status. */
export function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}
