/*
 * Tells the page that the studio accepted a job. Every request that starts background work is answered 202 Accepted with the job to watch,
 * so the one place that sends requests (send in http.ts) says so here, and whoever follows the studio's jobs asks for them at once. A
 * surface that starts a job needs to know nothing about who follows.
 */
const listeners = new Set<() => void>()

/** Calls `fn` after every answer of 202. Returns the call that stops it. */
export function onJobAccepted(fn: () => void): () => void {
  listeners.add(fn)
  return () => void listeners.delete(fn)
}

/**
 * The studio answered 202: a job exists now. This runs inside the request that started the job, so a listener that fails must not make
 * that request fail: each call is guarded, the failure is ignored, and the other listeners still run.
 */
export function jobAccepted(): void {
  listeners.forEach((fn) => {
    try {
      fn()
    } catch {
      // the job was started; whoever listens is not the caller's concern
    }
  })
}
