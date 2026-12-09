/*
 * Pointer gestures on the stage: pan, click and marquee selection, move, resize, rotate. The engine reads pointer
 * positions in screen pixels (measured from the stage's top left corner), turns them into document coordinates with
 * the viewport, and changes the document only through the session, so a gesture is one history entry. Geometry
 * changes (move, rotate, resize) never fetch a sprite by themselves: the sprite store's key ignores them, except
 * the size of the box.
 */
import type { CreativeDocument, Layer } from '../../api/types'
import {
  boundsOf,
  rectFromPoints,
  rectsIntersect,
  resizeBox,
  rotationFromPointer,
  centerOf,
  HANDLE_VECTORS,
  type BoxLike,
  type HandleId,
  type Rect,
  type Vec
} from './geometry'
import {
  boxOf,
  coversArtboard,
  effectiveStates,
  layerBounds,
  layerById,
  moveFrom,
  patchLayers,
  pickTarget,
  recomputeGroupBoxes,
  snapshotMovable,
  topLevelSelection
} from '../layers/ops/basics'
import { cropFor } from './crop/crop'
import { hitLayer, layersAt, paintsWholeArtboard } from './hitTest'
import type { EditorSession } from '../session/session'
import { collectTargets, snapRect, SNAP_SCREEN_PX, type Anchor, type SnapLine, type SnapTarget } from './snapping'
import { screenToDoc, type Viewport } from './viewport'

/** The tools of the rail: pick, pan, and three that place a new layer by a click or a drag. */
export type Tool = 'select' | 'hand' | 'text' | 'rect' | 'ellipse'

/** The tools that place a layer. */
export const PLACE_TOOLS: readonly Tool[] = ['text', 'rect', 'ellipse']

/** Where the user asked for a new layer: a click (a point) or a dragged rectangle, in artboard px. */
export interface PlaceRequest {
  at?: Vec
  rect?: Rect
}

/** What the overlay draws on top of the artboard while a gesture is going on. */
export interface OverlayState {
  guides: SnapLine[]
  /** The marquee rectangle in screen pixels. */
  marquee: Rect | null
  hover: string | null
  /** A short readout beside the pointer: the size while resizing, the angle while rotating. */
  readout: { text: string; x: number; y: number } | null
}

export const EMPTY_OVERLAY: OverlayState = { guides: [], marquee: null, hover: null, readout: null }

export interface EngineEnv {
  session: EditorSession
  getViewport: () => Viewport
  setViewport: (vp: Viewport) => void
  tool: () => Tool
  spaceHeld: () => boolean
  safeAreaOn: () => boolean
  setOverlay: (patch: Partial<OverlayState>) => void
  /** Asks the shell to bring the content field of the inspector into focus. */
  focusContent: () => void
  /** A placing tool was used on the canvas: the shell makes the layer. */
  place?: (tool: Tool, where: PlaceRequest) => void
}

/** A pointer event reduced to what the engine needs; the stage fills it in. */
export interface PointerInfo {
  /** Screen position, from the stage's top left corner. */
  x: number
  y: number
  button: number
  shift: boolean
  alt: boolean
  /** Control, or Command on a Mac: switches snapping off while held. */
  mod: boolean
  /** The element under the pointer. */
  target: Element | null
}

/** The layer a stack of elements (topmost first) lies over: the first that is, or sits inside, a layer's drawing. */
export function layerIdFromStack(stack: readonly { closest(selector: string): unknown }[]): string | null {
  for (const el of stack) {
    const id = (el.closest('[data-layer-id]') as { dataset?: DOMStringMap } | null)?.dataset?.layerId
    if (id) return id
  }
  return null
}

const MOVE_THRESHOLD = 3

/** A layer that is the canvas itself: it paints the whole artboard, so a drag on it (unselected) is a marquee, not a move. */
function isBackdrop(doc: CreativeDocument, l: Layer): boolean {
  return l.type !== 'group' && paintsWholeArtboard(doc, l)
}

type Drag =
  | { kind: 'pan'; from: Vec; vp: Viewport }
  | {
      kind: 'move'
      from: Vec
      ids: string[]
      start: Map<string, Rect>
      bounds: Rect
      targets: SnapTarget[]
      moved: boolean
      /** The layer clicked, for narrowing a multi-selection on release. */
      clicked: string
      wasSelected: boolean
      /** A layer that paints the whole artboard: dragging it makes a marquee, not a move. */
      backdrop: boolean
      /** The press was on a layer drawn over the selected one: a click without a drag selects the layer clicked. */
      clickSelects: boolean
    }
  | {
      kind: 'resize'
      id: string
      handle: HandleId
      start: BoxLike
      targets: SnapTarget[]
      began: boolean
      aspect: boolean
    }
  | { kind: 'rotate'; id: string; start: BoxLike; began: boolean }
  | { kind: 'marquee'; from: Vec; base: string[]; additive: boolean }
  | { kind: 'place'; tool: Tool; from: Vec; moved: boolean }

/** Whether a layer keeps its proportions when resized by default (Shift turns it the other way). */
export function keepsAspect(l: Layer): boolean {
  if (l.type === 'logo') return true
  if (l.type === 'badge') return l.shape === 'circle' || l.shape === 'burst'
  if (l.type === 'image') return l.fit === 'contain'
  if (l.type === 'shape') return l.shape === 'ellipse' && Math.abs(l.width - l.height) < 0.5
  return false
}

/** The handles a layer offers: a CTA that hugs its label has no width to drag. */
export function handlesFor(l: Layer): HandleId[] {
  if (l.type === 'cta' && l.hug) return ['n', 's']
  return ['nw', 'n', 'ne', 'e', 'se', 's', 'sw', 'w']
}

export class GestureEngine {
  private drag: Drag | null = null

  constructor(private readonly env: EngineEnv) {}

  get active(): boolean {
    return this.drag !== null
  }

  private doc(): CreativeDocument {
    return this.env.session.doc
  }

  private toDoc(p: Vec): Vec {
    return screenToDoc(this.env.getViewport(), p)
  }

  private snapTargets(exclude: ReadonlySet<string>): SnapTarget[] {
    const doc = this.doc()
    const eff = effectiveStates(doc)
    const layers: Rect[] = []
    for (const l of doc.layers) {
      if (exclude.has(l.id) || l.type === 'group' || !eff.get(l.id)?.visible) continue
      layers.push(layerBounds(l))
    }
    return collectTargets({
      artboard: doc.artboard,
      safeArea: this.env.safeAreaOn() ? doc.artboard.safeArea : undefined,
      layers
    })
  }

  private threshold(): number {
    return SNAP_SCREEN_PX / this.env.getViewport().zoom
  }

  // ---------------------------------------------------------------- down

  pointerDown(e: PointerInfo): boolean {
    const session = this.env.session
    const pos = { x: e.x, y: e.y }
    // Crop mode takes every press on the canvas (a drag moves the picture); its own bar and the pan keys are the exceptions.
    const crop = cropFor(session)
    if (crop.active && e.button === 0 && !(this.env.spaceHeld() || this.env.tool() === 'hand'))
      return crop.pointerDown(e)
    if (e.button === 1 || (e.button === 0 && (this.env.spaceHeld() || this.env.tool() === 'hand'))) {
      this.drag = { kind: 'pan', from: pos, vp: this.env.getViewport() }
      return true
    }
    if (e.button !== 0) return false
    const tool = this.env.tool()
    if (PLACE_TOOLS.includes(tool)) {
      this.drag = { kind: 'place', tool, from: pos, moved: false }
      return true
    }
    const doc = this.doc()
    const handleEl = e.target?.closest('[data-handle]') as HTMLElement | null
    if (handleEl) {
      const id = session.getState().selection[0]
      const layer = id ? layerById(doc, id) : undefined
      if (layer) {
        const handle = handleEl.dataset.handle as string
        if (handle === 'rotate') this.drag = { kind: 'rotate', id: layer.id, start: boxOf(layer), began: false }
        else {
          this.drag = {
            kind: 'resize',
            id: layer.id,
            handle: handle as HandleId,
            start: boxOf(layer),
            targets: this.snapTargets(new Set([layer.id])),
            began: false,
            aspect: keepsAspect(layer)
          }
        }
        return true
      }
    }
    // The layer is the one drawn under the pointer (hitTest.ts), not the one whose box the browser found.
    const stack = layersAt(doc, this.toDoc(pos), this.env.getViewport().zoom)
    const raw = stack[0] ? layerById(doc, stack[0]) : undefined
    if (raw) {
      const pick = this.pickOf(raw)
      const current = session.getState().selection
      const wasSelected = current.includes(pick)
      if (e.shift) {
        session.select([pick], 'toggle')
        this.drag = null
        return true
      }
      if (!wasSelected) {
        // A selected layer that is drawn under the pointer, but covered by this one, keeps the press: a drag moves the
        // selection, and a click (no movement) selects the layer on top. A layer that is the canvas does not keep it.
        const held = stack.some((id) => {
          const under = layerById(doc, id)
          const t = under ? layerById(doc, this.pickOf(under)) : undefined
          return !!t && current.includes(t.id) && !isBackdrop(doc, t)
        })
        if (held) {
          this.startMove(pos, session.selectedTopLevel(), pick, true, false, true)
          return true
        }
        session.select([pick])
      }
      const picked = layerById(doc, pick) as Layer
      this.startMove(pos, session.selectedTopLevel(), pick, wasSelected, !wasSelected && isBackdrop(doc, picked), false)
      return true
    }
    // Empty ground: a marquee, and a click clears the selection.
    const base = e.shift ? session.getState().selection : []
    if (!e.shift) session.select([])
    this.drag = { kind: 'marquee', from: pos, base, additive: e.shift }
    return true
  }

  /** What a press on a layer selects: its group, unless that group is the one entered. */
  private pickOf(l: Layer): string {
    const entered = this.env.session.getState().enteredGroup
    return entered && l.groupId === entered ? l.id : pickTarget(this.doc(), l.id)
  }

  /** Begins a move of the layers with these ids (a group with its members); the bounds of the whole selection are what snaps. */
  private startMove(
    from: Vec,
    ids: string[],
    clicked: string,
    wasSelected: boolean,
    backdrop: boolean,
    clickSelects: boolean
  ): void {
    const doc = this.doc()
    this.drag = {
      kind: 'move',
      from,
      ids,
      start: snapshotMovable(doc, ids),
      bounds: this.selectionBox(ids) ?? boundsOf({ ...layerBounds(layerById(doc, clicked) as Layer), rotation: 0 }),
      targets: [],
      moved: false,
      clicked,
      wasSelected,
      backdrop,
      clickSelects
    }
  }

  private selectionBox(ids: readonly string[]): Rect | null {
    const doc = this.doc()
    const rects = topLevelSelection(doc, ids).map((id) => layerBounds(layerById(doc, id) as Layer))
    if (rects.length === 0) return null
    const x1 = Math.min(...rects.map((r) => r.x))
    const y1 = Math.min(...rects.map((r) => r.y))
    const x2 = Math.max(...rects.map((r) => r.x + r.width))
    const y2 = Math.max(...rects.map((r) => r.y + r.height))
    return { x: x1, y: y1, width: x2 - x1, height: y2 - y1 }
  }

  // ---------------------------------------------------------------- move

  pointerMove(e: PointerInfo): void {
    const d = this.drag
    const pos = { x: e.x, y: e.y }
    if (!d) {
      const crop = cropFor(this.env.session)
      if (crop.active) {
        crop.pointerMove(e, this.env.getViewport())
        return
      }
      let hover: string | null = null
      const id = e.target?.closest('[data-handle]')
        ? null
        : hitLayer(this.doc(), this.toDoc(pos), this.env.getViewport().zoom)
      const raw = id ? layerById(this.doc(), id) : undefined
      if (raw) hover = this.pickOf(raw)
      this.env.setOverlay({ hover })
      return
    }
    if (d.kind === 'pan') {
      this.env.setViewport({ ...d.vp, panX: d.vp.panX + (pos.x - d.from.x), panY: d.vp.panY + (pos.y - d.from.y) })
      return
    }
    if (d.kind === 'marquee') {
      this.marquee(d, pos)
      return
    }
    if (d.kind === 'place') {
      if (!d.moved && Math.hypot(pos.x - d.from.x, pos.y - d.from.y) >= MOVE_THRESHOLD) d.moved = true
      if (d.moved) this.env.setOverlay({ marquee: rectFromPoints(d.from, pos), hover: null })
      return
    }
    if (d.kind === 'move') {
      if (!d.moved) {
        if (Math.hypot(pos.x - d.from.x, pos.y - d.from.y) < MOVE_THRESHOLD) return
        if (d.backdrop) {
          // Dragging a background starts a marquee instead of moving the background.
          this.env.session.select([])
          this.drag = { kind: 'marquee', from: d.from, base: [], additive: false }
          this.marquee(this.drag, pos)
          return
        }
        d.moved = true
        d.targets = this.snapTargets(new Set(d.start.keys()))
        this.env.session.beginGesture()
      }
      const zoom = this.env.getViewport().zoom
      let dx = (pos.x - d.from.x) / zoom
      let dy = (pos.y - d.from.y) / zoom
      if (e.shift) {
        if (Math.abs(dx) > Math.abs(dy)) dy = 0
        else dx = 0
      }
      let guides: SnapLine[] = []
      if (!e.mod) {
        const snapped = snapRect({ ...d.bounds, x: d.bounds.x + dx, y: d.bounds.y + dy }, d.targets, this.threshold())
        dx += snapped.dx
        dy += snapped.dy
        guides = snapped.lines
      }
      this.env.session.previewChange((doc) => recomputeGroupBoxes(moveFrom(doc, d.start, dx, dy)), 'drag')
      this.env.setOverlay({ guides, readout: null, hover: null })
      return
    }
    if (d.kind === 'resize') {
      this.resize(d, pos, e)
      return
    }
    if (d.kind === 'rotate') {
      this.rotate(d, pos, e)
    }
  }

  private marquee(d: Extract<Drag, { kind: 'marquee' }>, pos: Vec): void {
    const screen = rectFromPoints(d.from, pos)
    const vp = this.env.getViewport()
    const a = screenToDoc(vp, { x: screen.x, y: screen.y })
    const b = screenToDoc(vp, { x: screen.x + screen.width, y: screen.y + screen.height })
    const area = rectFromPoints(a, b)
    const doc = this.doc()
    const eff = effectiveStates(doc)
    const hits: string[] = []
    for (const l of doc.layers) {
      if (l.groupId) continue
      const s = eff.get(l.id)
      if (!s || !s.visible || s.locked) continue
      const bounds = layerBounds(l)
      if (!rectsIntersect(area, bounds)) continue
      // A background is selected only by a marquee that takes in the whole of it.
      if (coversArtboard(doc, l) && l.type !== 'group') {
        const whole =
          area.x <= bounds.x &&
          area.y <= bounds.y &&
          area.x + area.width >= bounds.x + bounds.width &&
          area.y + area.height >= bounds.y + bounds.height
        if (!whole) continue
      }
      hits.push(l.id)
    }
    this.env.session.select(d.additive ? [...new Set([...d.base, ...hits])] : hits)
    this.env.setOverlay({ marquee: screen, hover: null })
  }

  // ---------------------------------------------------------------- resize and rotate

  private resize(d: Extract<Drag, { kind: 'resize' }>, pos: Vec, e: PointerInfo): void {
    const doc = this.doc()
    const layer = layerById(doc, d.id)
    if (!layer) return
    if (!d.began) {
      this.env.session.beginGesture()
      d.began = true
    }
    const v = HANDLE_VECTORS[d.handle]
    const keepAspect = e.shift ? !d.aspect : d.aspect
    const opts = { keepAspect, fromCenter: e.alt }
    let pointer = this.toDoc(pos)
    let box = resizeBox(d.start, d.handle, pointer, opts)
    let guides: SnapLine[] = []
    if (!e.mod && d.start.rotation === 0 && !e.alt) {
      const ax: Anchor[] = v.x === 0 ? [] : [v.x > 0 ? 'end' : 'start']
      const ay: Anchor[] = v.y === 0 ? [] : [v.y > 0 ? 'end' : 'start']
      const s = snapRect(box, d.targets, this.threshold(), { x: ax, y: ay })
      if (s.dx !== 0 || s.dy !== 0) {
        pointer = { x: pointer.x + s.dx, y: pointer.y + s.dy }
        box = resizeBox(d.start, d.handle, pointer, opts)
        guides = snapRect(box, d.targets, 0.001, { x: ax, y: ay }).lines
      }
    }
    const { x, y, width, height } = box
    this.env.session.previewChange(
      (cur) => recomputeGroupBoxes(patchLayers(cur, [d.id], () => ({ x, y, width, height }))),
      'drag'
    )
    const vp = this.env.getViewport()
    this.env.setOverlay({
      guides,
      hover: null,
      readout: {
        text: Math.round(width) + ' \u00d7 ' + Math.round(height),
        x: vp.panX + (x + width / 2) * vp.zoom,
        y: vp.panY + (y + height) * vp.zoom + 22
      }
    })
  }

  private rotate(d: Extract<Drag, { kind: 'rotate' }>, pos: Vec, e: PointerInfo): void {
    if (!d.began) {
      this.env.session.beginGesture()
      d.began = true
    }
    const c = centerOf(d.start)
    const rotation = rotationFromPointer(c, this.toDoc(pos), e.shift ? { step: 15 } : { magnet: 2.5 })
    this.env.session.previewChange((cur) => patchLayers(cur, [d.id], () => ({ rotation })), 'drag')
    const vp = this.env.getViewport()
    this.env.setOverlay({
      hover: null,
      guides: [],
      readout: {
        text: Math.round(rotation * 10) / 10 + '\u00b0',
        x: vp.panX + c.x * vp.zoom,
        y: vp.panY + (d.start.y + d.start.height) * vp.zoom + 22
      }
    })
  }

  // ---------------------------------------------------------------- up

  pointerUp(e: PointerInfo): void {
    const d = this.drag
    this.drag = null
    if (!d) {
      const crop = cropFor(this.env.session)
      if (crop.active) crop.pointerUp()
      return
    }
    if (d.kind === 'place') {
      this.env.setOverlay({ guides: [], marquee: null, readout: null })
      const a = this.toDoc(d.from)
      const b = this.toDoc({ x: e.x, y: e.y })
      this.env.place?.(d.tool, d.moved ? { rect: rectFromPoints(a, b) } : { at: a })
      return
    }
    if (d.kind === 'move') {
      if (d.moved) this.env.session.endGesture()
      else if (d.clickSelects) this.env.session.select([d.clicked])
      else if (!e.shift && d.wasSelected && d.ids.length > 1) this.env.session.select([d.clicked])
    } else if (d.kind === 'resize' || d.kind === 'rotate') {
      if (d.began) this.env.session.endGesture()
    }
    this.env.setOverlay({ guides: [], marquee: null, readout: null })
  }

  cancel(): void {
    if (this.drag) {
      this.drag = null
      this.env.session.endGesture()
      this.env.setOverlay({ guides: [], marquee: null, readout: null })
    }
  }

  // ---------------------------------------------------------------- double click

  /**
   * The layer is the one drawn where the pointer is, not the event's target: a press on the canvas captures the pointer on
   * the stage, so the double click's target is the stage itself and no layer. With nothing drawn under the pointer, the one
   * text, button or badge that is selected is used when the pointer is on its box.
   */
  doubleClick(e: PointerInfo): void {
    if (cropFor(this.env.session).active) return
    const doc = this.doc()
    const session = this.env.session
    const at = this.toDoc({ x: e.x, y: e.y })
    let id = hitLayer(doc, at, this.env.getViewport().zoom)
    if (!id) {
      const sel = session.getState().selection
      const one = sel.length === 1 ? layerById(doc, sel[0] as string) : undefined
      const b = one ? layerBounds(one) : undefined
      if (
        one &&
        b &&
        (one.type === 'text' || one.type === 'cta' || one.type === 'badge') &&
        at.x >= b.x &&
        at.x <= b.x + b.width &&
        at.y >= b.y &&
        at.y <= b.y + b.height
      )
        id = one.id
    }
    const raw = id ? layerById(doc, id) : undefined
    if (!raw) return
    if (raw.groupId && session.getState().enteredGroup !== raw.groupId) {
      session.enterGroup(raw.groupId)
      session.select([raw.id])
      if (raw.type === 'text' || raw.type === 'cta' || raw.type === 'badge') this.env.focusContent()
      return
    }
    session.select([raw.id])
    if (raw.type === 'text' || raw.type === 'cta' || raw.type === 'badge') this.env.focusContent()
  }
}
