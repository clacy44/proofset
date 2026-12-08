/*
 * The save indicator's state machine (contract I.4): "Saved", "Saving", "Unsaved changes" and "Not saved: <reason>".
 * A pure reducer; the Saver below drives it from timers and requests.
 */

export type SaveStatus = 'saved' | 'unsaved' | 'saving' | 'failed'
export type FailureKind = 'conflict' | 'invalid' | 'network' | 'other'

export interface SaveState {
  status: SaveStatus
  /** Set when status is failed. */
  kind?: FailureKind
  /** A sentence for "Not saved: ...". */
  reason?: string
  /** The pipeline's own problem messages for a 422. */
  problems?: string[]
  /** An edit arrived while the request was in flight: another save is due when it ends. */
  editedWhileSaving: boolean
}

export const INITIAL_SAVE: SaveState = { status: 'saved', editedWhileSaving: false }

export type SaveEvent =
  | { type: 'edit' }
  | { type: 'start' }
  | { type: 'ok' }
  | { type: 'fail'; kind: FailureKind; reason: string; problems?: string[] }
  /** The document was replaced by the server's copy: nothing is pending. */
  | { type: 'reload' }

export function reduceSave(s: SaveState, e: SaveEvent): SaveState {
  switch (e.type) {
    case 'edit':
      if (s.status === 'saving') return { ...s, editedWhileSaving: true }
      return { status: 'unsaved', editedWhileSaving: false }
    case 'start':
      return { status: 'saving', editedWhileSaving: false }
    case 'ok':
      return s.editedWhileSaving
        ? { status: 'unsaved', editedWhileSaving: false }
        : { status: 'saved', editedWhileSaving: false }
    case 'fail':
      return { status: 'failed', kind: e.kind, reason: e.reason, problems: e.problems, editedWhileSaving: false }
    case 'reload':
      return INITIAL_SAVE
  }
}

/**
 * The words the indicator shows. A failed save says only that it failed: the sentence about why is the inline notice's for every
 * failure (the session raises it), and saveReason keeps it for the indicator's tooltip.
 */
export function saveLabel(s: SaveState): string {
  switch (s.status) {
    case 'saved':
      return 'Saved'
    case 'saving':
      return 'Saving'
    case 'unsaved':
      return 'Unsaved changes'
    case 'failed':
      return 'Not saved'
  }
}

/** Why a save failed, as the studio gave it; undefined while nothing failed. */
export function saveReason(s: SaveState): string | undefined {
  return s.status === 'failed' ? (s.reason ?? 'the change could not be saved') : undefined
}

// ---------------------------------------------------------------- the driver

export type SaveOutcome =
  | { type: 'ok' }
  | { type: 'conflict'; message: string }
  | { type: 'invalid'; message: string; problems: string[] }
  | { type: 'network'; message: string }
  | { type: 'other'; message: string }

export interface SaverOptions {
  /** Quiet time after the last commit before the request, in ms (contract: 800). */
  delayMs?: number
  /** Wait before trying again after a network failure, in ms. */
  retryMs?: number
  /** Sends the current document; resolves with what happened. Never rejects. */
  send: () => Promise<SaveOutcome>
  /** True while a gesture is open: the save waits until it ends. */
  busy?: () => boolean
  onState: (s: SaveState) => void
  /** Called on a 409, after the state shows the failure: the owner reloads the server's copy. */
  onConflict?: (message: string) => void
}

/** Sends the document 800 ms after the last commit; one request at a time; a final request after any edit made during one. */
export class Saver {
  private state: SaveState = INITIAL_SAVE
  private timer: ReturnType<typeof setTimeout> | undefined
  private inflight: Promise<void> | null = null
  private disposed = false
  private readonly delayMs: number
  private readonly retryMs: number

  constructor(private readonly opts: SaverOptions) {
    this.delayMs = opts.delayMs ?? 800
    this.retryMs = opts.retryMs ?? 5000
  }

  get current(): SaveState {
    return this.state
  }

  private dispatch(e: SaveEvent): void {
    this.state = reduceSave(this.state, e)
    this.opts.onState(this.state)
  }

  /** A change was committed: save after the quiet time. */
  markDirty(): void {
    if (this.disposed) return
    this.dispatch({ type: 'edit' })
    this.arm(this.delayMs)
  }

  private arm(ms: number): void {
    if (this.timer !== undefined) clearTimeout(this.timer)
    this.timer = setTimeout(() => {
      this.timer = undefined
      void this.run()
    }, ms)
  }

  /** The server's copy replaced ours: nothing is pending any more. */
  reloaded(): void {
    if (this.timer !== undefined) clearTimeout(this.timer)
    this.timer = undefined
    this.dispatch({ type: 'reload' })
  }

  /** Sends now (the page is closing, or the creative is being left) and resolves when the answer is in. */
  async flush(): Promise<void> {
    if (this.timer !== undefined) {
      clearTimeout(this.timer)
      this.timer = undefined
    }
    if (this.inflight) await this.inflight
    if (this.state.status === 'unsaved' || (this.state.status === 'failed' && this.state.kind === 'network'))
      await this.run()
  }

  dispose(): void {
    this.disposed = true
    if (this.timer !== undefined) clearTimeout(this.timer)
    this.timer = undefined
  }

  private run(): Promise<void> {
    if (this.disposed) return Promise.resolve()
    if (this.inflight) return this.inflight
    if (this.opts.busy?.()) {
      this.arm(200)
      return Promise.resolve()
    }
    this.dispatch({ type: 'start' })
    const p = this.opts
      .send()
      .then((out) => this.finish(out))
      .finally(() => {
        this.inflight = null
      })
    this.inflight = p
    return p
  }

  private finish(out: SaveOutcome): void {
    if (out.type === 'ok') {
      this.dispatch({ type: 'ok' })
      if (this.state.status === 'unsaved') this.arm(this.delayMs)
      return
    }
    if (out.type === 'conflict') {
      this.dispatch({ type: 'fail', kind: 'conflict', reason: out.message })
      this.opts.onConflict?.(out.message)
      return
    }
    if (out.type === 'invalid') {
      this.dispatch({ type: 'fail', kind: 'invalid', reason: out.message, problems: out.problems })
      return
    }
    this.dispatch({ type: 'fail', kind: out.type === 'network' ? 'network' : 'other', reason: out.message })
    if (out.type === 'network') this.arm(this.retryMs)
  }
}
