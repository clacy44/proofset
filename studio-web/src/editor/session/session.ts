/*
 * The editor's document store: one open creative. It holds the document, its history, the selection, the metrics
 * of the layers, the pending resets and the save state, and it runs autosave.
 *
 *  - History: one entry per committed gesture (a drag, a run of typing) or command. In memory only, 100 entries.
 *  - Saving: 800 ms after the last commit, PUT with the revision the server last told us. The server's copy of the
 *    document is the truth afterwards: it replaces ours unless the user has gone on editing meanwhile.
 *  - A 409 reloads the server's document and clears the history; a 422 keeps the local state and lists the problems.
 */
import { getDocument, rebuildDocument as rebuildRequest, saveDocument as saveRequest } from '../../api/documents'
import { isApiError, type CreativeRef } from '../../api/http'
import type {
  CreativeDocument,
  DocumentView,
  Layer,
  LayerMetrics,
  NotShownSlot,
  RebuildDocumentRequest,
  ResetOverride,
  SaveDocumentRequest
} from '../../api/types'
import * as H from './history'
import { sameValue, topLevelSelection } from '../layers/ops/basics'
import { INITIAL_SAVE, Saver, type SaveOutcome, type SaveState } from './saveMachine'
import type { FetchMode } from '../canvas/sprites/sprites'

export interface SessionApi {
  get: (ref: CreativeRef) => Promise<DocumentView>
  save: (ref: CreativeRef, body: SaveDocumentRequest) => Promise<DocumentView>
  rebuild: (ref: CreativeRef, body: RebuildDocumentRequest) => Promise<DocumentView>
}

const defaultApi: SessionApi = {
  get: (r) => getDocument(r),
  save: (r, b) => saveRequest(r, b),
  rebuild: (r, b) => rebuildRequest(r, b)
}

export interface SessionNotice {
  tone: 'info' | 'error'
  text: string
  problems?: string[]
}

export interface SessionState {
  doc: CreativeDocument
  metrics: Record<string, LayerMetrics>
  brandRevision: number
  /** The slots of the creative that have no layer, and why: as the studio last said. */
  notShown: NotShownSlot[]
  selection: string[]
  /** A group whose members are being picked one by one (double click). */
  enteredGroup: string | null
  canUndo: boolean
  canRedo: boolean
  save: SaveState
  /** How the latest change to the document came about, for the sprite store's rates. */
  interaction: FetchMode
  /** True while a drag or a run of typing is open. */
  gesturing: boolean
  notice: SessionNotice | null
  /** Counts every change of the document: the stage uses it to know a change happened. */
  version: number
}

export const TYPING_PAUSE_MS = 600

/** Saves still on their way when a creative is left: a creative opened again waits for them. */
const leaving = new Map<string, Promise<void>>()

export function waitForPendingSave(ref: CreativeRef): Promise<void> {
  return leaving.get(refKey(ref)) ?? Promise.resolve()
}

export function refKey(r: CreativeRef): string {
  return r.campaignId + '/' + r.productId + '/' + r.formatId + '/' + r.locale
}

/** Reuses the objects of the old document for every part the new one has unchanged. */
export function mergeDocument(prev: CreativeDocument, next: CreativeDocument): CreativeDocument {
  const old = new Map(prev.layers.map((l) => [l.id, l]))
  let same = prev.layers.length === next.layers.length
  const layers = next.layers.map((l, i) => {
    const o = old.get(l.id)
    const keep = o && sameValue(o, l) ? o : l
    if (keep !== prev.layers[i]) same = false
    return keep
  })
  const artboard = sameValue(prev.artboard, next.artboard) ? prev.artboard : next.artboard
  const origin = sameValue(prev.origin, next.origin) ? prev.origin : next.origin
  const removedSlots = sameValue(prev.removedSlots, next.removedSlots) ? prev.removedSlots : next.removedSlots
  if (
    same &&
    artboard === prev.artboard &&
    origin === prev.origin &&
    removedSlots === prev.removedSlots &&
    prev.revision === next.revision &&
    prev.schema === next.schema
  )
    return prev
  return { ...next, layers: same ? prev.layers : layers, artboard, origin, removedSlots }
}

/**
 * The properties that were changed in this session and have since come back to the value they had when the creative
 * was opened: they are sent as resets, so that the server forgets that they were ever edited (a move undone leaves
 * the layer following the template again).
 */
export function revertedOverrides(
  baseline: CreativeDocument,
  current: CreativeDocument,
  server: CreativeDocument
): ResetOverride[] {
  const out: ResetOverride[] = []
  const base = new Map(baseline.layers.map((l) => [l.id, l]))
  const srv = new Map(server.layers.map((l) => [l.id, l]))
  for (const l of current.layers) {
    const b = base.get(l.id)
    const s = srv.get(l.id)
    if (!b || !s || !l.slot) continue
    const props = s.overrides.filter(
      (p) =>
        !b.overrides.includes(p) &&
        sameValue((l as unknown as Record<string, unknown>)[p], (b as unknown as Record<string, unknown>)[p])
    )
    if (props.length > 0) out.push({ layerId: l.id, properties: props })
  }
  return out
}

type Listener = () => void

export class EditorSession {
  private history: H.History<CreativeDocument>
  private snapshot: SessionState
  private listeners = new Set<Listener>()
  private serverRevision: number
  private lastServer: CreativeDocument
  private baseline: CreativeDocument
  private pendingResets: ResetOverride[] = []
  private coalesceKey: string | null = null
  private coalesceTimer: ReturnType<typeof setTimeout> | undefined
  private readonly saver: Saver
  private stopped = false
  /** Called when the history makes the saved document differ from what the sprites were told. */
  onReloaded?: () => void

  constructor(
    readonly ref: CreativeRef,
    view: DocumentView,
    private readonly api: SessionApi = defaultApi
  ) {
    this.history = H.createHistory(view.document)
    this.serverRevision = view.document.revision
    this.lastServer = view.document
    this.baseline = view.document
    this.snapshot = {
      doc: view.document,
      metrics: view.metrics,
      brandRevision: view.brandRevision,
      notShown: view.notShown,
      selection: [],
      enteredGroup: null,
      canUndo: false,
      canRedo: false,
      save: INITIAL_SAVE,
      interaction: 'immediate',
      gesturing: false,
      notice: null,
      version: 0
    }
    this.saver = new Saver({
      send: () => this.send(),
      busy: () => this.history.gesture !== null,
      onState: (save) => this.patch({ save }),
      onConflict: () => void this.reloadAfterConflict()
    })
  }

  // ---------------------------------------------------------------- reading

  getState = (): SessionState => this.snapshot

  subscribe = (fn: Listener): (() => void) => {
    this.listeners.add(fn)
    return () => this.listeners.delete(fn)
  }

  get doc(): CreativeDocument {
    return this.history.present
  }

  private patch(p: Partial<SessionState>): void {
    this.snapshot = { ...this.snapshot, ...p }
    for (const fn of this.listeners) fn()
  }

  private publish(interaction: FetchMode, extra: Partial<SessionState> = {}): void {
    const doc = this.history.present
    const valid = new Set(doc.layers.map((l) => l.id))
    const selection = this.snapshot.selection.filter((id) => valid.has(id))
    const enteredGroup =
      this.snapshot.enteredGroup && valid.has(this.snapshot.enteredGroup) ? this.snapshot.enteredGroup : null
    this.patch({
      doc,
      selection: selection.length === this.snapshot.selection.length ? this.snapshot.selection : selection,
      enteredGroup,
      canUndo: H.canUndo(this.history),
      canRedo: H.canRedo(this.history),
      gesturing: this.history.gesture !== null,
      interaction,
      version: this.snapshot.version + (doc === this.snapshot.doc ? 0 : 1),
      ...extra
    })
  }

  // ---------------------------------------------------------------- selection

  select(ids: readonly string[], mode: 'replace' | 'add' | 'toggle' = 'replace'): void {
    const doc = this.history.present
    const valid = new Set(doc.layers.map((l) => l.id))
    let next: string[]
    const wanted = ids.filter((id) => valid.has(id))
    if (mode === 'replace') next = wanted
    else if (mode === 'add') next = [...new Set([...this.snapshot.selection, ...wanted])]
    else {
      const cur = new Set(this.snapshot.selection)
      for (const id of wanted) {
        if (cur.has(id)) cur.delete(id)
        else cur.add(id)
      }
      next = [...cur]
    }
    // Keep document order so that "the first selected" is stable.
    const order = new Map(doc.layers.map((l, i) => [l.id, i]))
    next.sort((a, b) => (order.get(a) ?? 0) - (order.get(b) ?? 0))
    const same =
      next.length === this.snapshot.selection.length && next.every((id, i) => id === this.snapshot.selection[i])
    if (same) return
    this.patch({ selection: next })
  }

  /** The layer as the server last had it: what "edited for this format" is measured against. */
  savedLayer(id: string): Layer | undefined {
    return this.lastServer.layers.find((l) => l.id === id)
  }

  /** Picks the members of a group one by one. */
  enterGroup(id: string | null): void {
    if (this.snapshot.enteredGroup !== id) this.patch({ enteredGroup: id })
  }

  /** The selection reduced to the layers a command acts on: members whose group is selected too are left out. */
  selectedTopLevel(): string[] {
    return topLevelSelection(this.history.present, this.snapshot.selection)
  }

  // ---------------------------------------------------------------- changing the document

  /** A discrete command: one history entry. */
  apply(fn: (doc: CreativeDocument) => CreativeDocument, mode: FetchMode = 'immediate'): boolean {
    this.endCoalesce()
    const before = this.history.present
    this.history = H.commit(this.history, fn(before))
    if (this.history.present === before) return false
    this.publish(mode)
    this.saver.markDirty()
    return true
  }

  /** A change that belongs with the ones just before it (typing, a slider, arrow keys): one entry per 600 ms of calm. */
  applyCoalesced(key: string, fn: (doc: CreativeDocument) => CreativeDocument, mode: FetchMode = 'type'): void {
    if (this.coalesceKey !== key) this.endCoalesce()
    const before = this.history.present
    const next = fn(before)
    if (next === before) {
      if (this.coalesceKey === key) this.armCoalesce()
      return
    }
    this.history = H.beginGesture(this.history)
    this.history = H.preview(this.history, next)
    this.coalesceKey = key
    this.armCoalesce()
    this.publish(mode)
    this.saver.markDirty() // the indicator says so at once; the request waits for the run to close
  }

  private armCoalesce(): void {
    if (this.coalesceTimer !== undefined) clearTimeout(this.coalesceTimer)
    this.coalesceTimer = setTimeout(() => this.endCoalesce(), TYPING_PAUSE_MS)
  }

  /** Closes a run of typing: it becomes one entry and the save is scheduled. Called on blur too. */
  endCoalesce(): void {
    if (this.coalesceTimer !== undefined) clearTimeout(this.coalesceTimer)
    this.coalesceTimer = undefined
    if (this.coalesceKey === null) return
    this.coalesceKey = null
    this.finishGesture('immediate')
  }

  /** Opens a drag, resize or rotate. */
  beginGesture(): void {
    this.endCoalesce()
    this.history = H.beginGesture(this.history)
    this.publish(this.snapshot.interaction, { gesturing: true })
  }

  /** A step of the open gesture: shows the change without making an entry. */
  previewChange(fn: (doc: CreativeDocument) => CreativeDocument, mode: FetchMode = 'drag'): void {
    if (this.history.gesture === null) this.history = H.beginGesture(this.history)
    const next = fn(this.history.present)
    if (next === this.history.present) return
    this.history = H.preview(this.history, next)
    this.publish(mode)
    this.saver.markDirty() // the request waits for the gesture to close (the saver's busy check)
  }

  /** Closes the drag: one entry, and a final sprite request for what was drawn. */
  endGesture(): void {
    this.finishGesture('immediate')
  }

  private finishGesture(mode: FetchMode): void {
    if (this.history.gesture === null) return
    const changed = this.history.gesture !== this.history.present
    this.history = H.endGesture(this.history)
    this.publish(mode)
    if (changed) this.saver.markDirty()
  }

  undo(): void {
    this.endCoalesce()
    const before = this.history.present
    this.history = H.undo(this.history)
    if (this.history.present === before) return
    this.publish('immediate')
    this.saver.markDirty()
  }

  redo(): void {
    this.endCoalesce()
    const before = this.history.present
    this.history = H.redo(this.history)
    if (this.history.present === before) return
    this.publish('immediate')
    this.saver.markDirty()
  }

  // ---------------------------------------------------------------- the metrics of drawn layers

  setMetrics(m: LayerMetrics): void {
    if (this.snapshot.metrics[m.id] === m) return
    this.patch({ metrics: { ...this.snapshot.metrics, [m.id]: m } })
  }

  // ---------------------------------------------------------------- notices

  setNotice(notice: SessionNotice | null): void {
    this.patch({ notice })
  }

  // ---------------------------------------------------------------- saving

  /** "Use campaign copy": the server puts the campaign's value back, and forgets that the layer was edited. */
  resetToCampaign(layerId: string, properties: string[]): void {
    this.endCoalesce()
    const existing = this.pendingResets.find((r) => r.layerId === layerId)
    if (existing) existing.properties = [...new Set([...existing.properties, ...properties])]
    else this.pendingResets.push({ layerId, properties: [...properties] })
    this.resetSave = true
    this.saver.markDirty()
    void this.saver.flush()
  }

  private resetSave = false

  /** The notice raised for the latest lost connection or refusal: the same sentence is not raised again once it has been dismissed. */
  private failureNotice: SessionNotice | null = null

  private tellFailure(text: string): void {
    if (this.failureNotice?.text === text) return
    this.failureNotice = { tone: 'error', text }
    this.patch({ notice: this.failureNotice })
  }

  private async send(): Promise<SaveOutcome> {
    const snapshot = this.history.present
    const auto = revertedOverrides(this.baseline, snapshot, this.lastServer)
    const resets: ResetOverride[] = [...this.pendingResets]
    for (const a of auto) {
      const have = resets.find((r) => r.layerId === a.layerId)
      if (have) have.properties = [...new Set([...have.properties, ...a.properties])]
      else resets.push(a)
    }
    const sentPending = this.pendingResets
    const wasReset = this.resetSave
    this.pendingResets = []
    this.resetSave = false
    const body: SaveDocumentRequest = { baseRevision: this.serverRevision, document: snapshot }
    if (resets.length > 0) body.reset = resets
    try {
      const view = await this.api.save(this.ref, body)
      this.serverRevision = view.document.revision
      this.lastServer = view.document
      const merged = mergeDocument(this.history.present === snapshot ? snapshot : this.history.present, view.document)
      if (this.history.present === snapshot && this.history.gesture === null) {
        // Nothing was edited meanwhile: the server's normalized copy is the truth.
        this.history = wasReset && merged !== snapshot ? H.commit(this.history, merged) : H.adopt(this.history, merged)
        this.publish(this.snapshot.interaction, {
          metrics: view.metrics,
          brandRevision: view.brandRevision,
          notShown: this.sameNotShown(view.notShown)
        })
      } else {
        this.patch({
          metrics: view.metrics,
          brandRevision: view.brandRevision,
          notShown: this.sameNotShown(view.notShown)
        })
      }
      if (this.failureNotice) {
        if (this.snapshot.notice === this.failureNotice) this.patch({ notice: null })
        this.failureNotice = null
      }
      return { type: 'ok' }
    } catch (e) {
      this.pendingResets = [...sentPending, ...this.pendingResets]
      if (wasReset) this.resetSave = true
      if (isApiError(e)) {
        if (e.code === 'revision_conflict') {
          return {
            type: 'conflict',
            message:
              'This creative was updated elsewhere (campaign copy or another tab); your last change was not saved.'
          }
        }
        if (e.status === 422) {
          const problems = e.problems.length > 0 ? e.problems : [e.message]
          this.patch({
            notice: {
              tone: 'error',
              text:
                problems.length === 1
                  ? 'The creative was not saved: ' + problems[0]
                  : 'The creative was not saved: ' + problems.length + ' problems.',
              problems
            }
          })
          return {
            type: 'invalid',
            message: problems.length === 1 ? (problems[0] as string) : problems.length + ' problems',
            problems
          }
        }
        if (e.code === 'network') {
          this.tellFailure('The creative was not saved: the studio server could not be reached.')
          return { type: 'network', message: 'the studio server could not be reached' }
        }
        this.tellFailure('The creative was not saved: ' + e.message)
        return { type: 'other', message: e.message }
      }
      this.tellFailure(
        'The creative was not saved: ' + (e instanceof Error ? e.message : 'the change could not be saved')
      )
      return { type: 'other', message: e instanceof Error ? e.message : 'the change could not be saved' }
    }
  }

  /** Puts the server's document in place of ours: after a conflict, a rebuild. */
  private replaceWith(view: DocumentView, history: 'clear' | 'push', notice: SessionNotice | null): void {
    this.failureNotice = null
    this.endCoalesce()
    const merged = mergeDocument(this.history.present, view.document)
    this.serverRevision = view.document.revision
    this.lastServer = view.document
    this.baseline = view.document
    this.history = history === 'clear' ? H.reset(merged) : H.commit(this.history, merged)
    this.saver.reloaded()
    this.publish('immediate', {
      metrics: view.metrics,
      brandRevision: view.brandRevision,
      notShown: this.sameNotShown(view.notShown),
      notice
    })
    this.onReloaded?.()
  }

  /** The list the studio just sent, or the one already held when it says the same (a screen reading it does not redraw). */
  private sameNotShown(next: NotShownSlot[]): NotShownSlot[] {
    return sameValue(this.snapshot.notShown, next) ? this.snapshot.notShown : next
  }

  private async reloadAfterConflict(): Promise<void> {
    try {
      const view = await this.api.get(this.ref)
      this.replaceWith(view, 'clear', {
        tone: 'error',
        text: 'This creative was updated elsewhere (campaign copy or another tab); your last change was not saved.'
      })
    } catch (e) {
      this.patch({
        notice: { tone: 'error', text: e instanceof Error ? e.message : 'The creative could not be reloaded.' }
      })
    }
  }

  /** Re-adapt the layout, restore slots or try another template: the server builds again from the template. Resolves to the studio's answer (a restore says per slot whether the layer is there now). */
  async rebuild(
    body: RebuildDocumentRequest,
    options: { clearHistory?: boolean; notice?: SessionNotice } = {}
  ): Promise<DocumentView> {
    await this.flush()
    if (this.snapshot.save.status === 'failed')
      throw new Error('Fix the save problem first: ' + (this.snapshot.save.reason ?? ''))
    const view = await this.api.rebuild(this.ref, body)
    // The rebuilt document is already the server's: nothing is waiting to be saved.
    this.replaceWith(view, options.clearHistory ? 'clear' : 'push', options.notice ?? null)
    return view
  }

  /**
   * Takes the studio's copy of this creative when it is a newer one than ours and nothing of ours is waiting to be saved: what a production
   * changed meanwhile. Resolves to true when the copy was taken (the undo history starts again and the notice is shown), false otherwise.
   */
  async adoptServer(notice: SessionNotice): Promise<boolean> {
    await this.flush()
    if (this.snapshot.save.status === 'failed') return false
    const view = await this.api.get(this.ref)
    if (view.document.revision === this.serverRevision) return false
    this.replaceWith(view, 'clear', notice)
    return true
  }

  /** Sends what is pending now and waits for the answer. */
  async flush(): Promise<void> {
    this.endCoalesce()
    await this.saver.flush()
  }

  /** The creative is being left: send what is pending, and let a reopening wait for it. */
  stop(): void {
    if (this.stopped) return
    this.stopped = true
    this.endCoalesce()
    const p = this.saver.flush().finally(() => {
      if (leaving.get(refKey(this.ref)) === p) leaving.delete(refKey(this.ref))
      this.saver.dispose()
    })
    leaving.set(refKey(this.ref), p)
  }

  /** True when the browser should warn before the tab closes. */
  get hasUnsaved(): boolean {
    return this.snapshot.save.status !== 'saved' || this.history.gesture !== null
  }

  /** Forces another attempt after a failure. */
  retry(): void {
    this.saver.markDirty()
  }
}
