/*
 * Crop mode (contract I.4, B.1). Entering it shows the whole picture, dimmed, round the layer's window; dragging moves
 * the focus (the point of the picture that sits at the center of the window); the slider or the wheel zooms, 1 to 8.
 * Enter or "Done" keeps the crop as ONE undo step, Esc puts it back.
 *
 * The crop is a drag that stays open: crop mode opens a gesture on the session and every change is a preview of it,
 * so nothing becomes an undo entry (and nothing is saved) until Done. While the pointer moves the window shows the
 * picture itself, moved locally at once; the real sprite is requested through the session at the rates of D.4 (one in
 * flight, one every 120 ms, a last one on release), so it is already there when crop mode ends.
 *
 * The geometry is the server's (B.1): the picture is scaled to cover the box, then by the zoom; the point
 * (focusX, focusY) of the picture goes to the center of the box; the offset is then held so that no part of the box
 * is empty. The functions at the top are that geometry, with no screen.
 */
import { useSyncExternalStore } from 'react'
import { getAsset } from '../../../api/assets'
import { isApiError } from '../../../api/http'
import type { Crop, ImageLayer, Layer } from '../../../api/types'
import { useEditorEnv } from '../../context'
import { layerById, patchLayers } from '../../layers/ops/basics'
import type { EditorSession } from '../../session/session'
import { ownsKey, sheetFacts, sheetHasKeys, targetOf, type KeyTarget } from '../../keys/shortcuts'
import { screenToDoc, wheelFactor, type Viewport } from '../viewport'

export const CROP_MIN_ZOOM = 1
export const CROP_MAX_ZOOM = 8
export const DEFAULT_CROP: Crop = { focusX: 0.5, focusY: 0.5, zoom: 1 }

export interface Size {
  width: number
  height: number
}

/** The picture as it sits in the box: its size and the position of its top left corner, both in box pixels. */
export interface CropGeometry {
  /** Box pixels per picture pixel. */
  scale: number
  width: number
  height: number
  x: number
  y: number
}

const clamp = (n: number, lo: number, hi: number) => (hi < lo ? (lo + hi) / 2 : Math.min(hi, Math.max(lo, n)))
const round4 = (n: number) => Math.round(n * 10000) / 10000

export function clampZoom(zoom: number): number {
  return clamp(Number.isFinite(zoom) ? zoom : 1, CROP_MIN_ZOOM, CROP_MAX_ZOOM)
}

/** Where the picture sits in the box for a crop: the server's rule, so the window shows what the sprite will. */
export function cropGeometry(box: Size, image: Size, crop: Crop): CropGeometry {
  const scale = Math.max(box.width / image.width, box.height / image.height) * clampZoom(crop.zoom)
  const width = image.width * scale
  const height = image.height * scale
  return {
    scale,
    width,
    height,
    x: clamp(box.width / 2 - crop.focusX * width, box.width - width, 0),
    y: clamp(box.height / 2 - crop.focusY * height, box.height - height, 0)
  }
}

/** The crop with its zoom in range and its focus held where the picture still covers the box. */
export function clampCrop(box: Size, image: Size, crop: Crop): Crop {
  const zoom = clampZoom(crop.zoom)
  const g = cropGeometry(box, image, { ...crop, zoom })
  const lo = (half: number, whole: number) => half / whole
  return {
    zoom: round4(zoom),
    focusX: round4(clamp(crop.focusX, lo(box.width / 2, g.width), 1 - lo(box.width / 2, g.width))),
    focusY: round4(clamp(crop.focusY, lo(box.height / 2, g.height), 1 - lo(box.height / 2, g.height)))
  }
}

/** Moving the picture by (dx, dy) box pixels moves the focus the other way. */
export function dragCrop(box: Size, image: Size, start: Crop, dx: number, dy: number): Crop {
  const g = cropGeometry(box, image, start)
  return clampCrop(box, image, {
    zoom: start.zoom,
    focusX: start.focusX - dx / g.width,
    focusY: start.focusY - dy / g.height
  })
}

/** A new zoom that keeps the picture point under an anchor (box pixels; the center when omitted) where it is. */
export function zoomCrop(box: Size, image: Size, crop: Crop, zoom: number, anchor?: { x: number; y: number }): Crop {
  const before = cropGeometry(box, image, crop)
  const next = clampZoom(zoom)
  const a = anchor ?? { x: box.width / 2, y: box.height / 2 }
  const after = cropGeometry(box, image, { ...crop, zoom: next })
  // The picture point under the anchor, as a fraction of the picture.
  const u = (a.x - before.x) / before.width
  const v = (a.y - before.y) / before.height
  const left = a.x - u * after.width
  const top = a.y - v * after.height
  return clampCrop(box, image, {
    zoom: next,
    focusX: (box.width / 2 - left) / after.width,
    focusY: (box.height / 2 - top) / after.height
  })
}

export function sameCrop(a: Crop, b: Crop): boolean {
  return (
    Math.abs(a.focusX - b.focusX) < 1e-6 && Math.abs(a.focusY - b.focusY) < 1e-6 && Math.abs(a.zoom - b.zoom) < 1e-6
  )
}

/** A vector in artboard pixels, as it is in the layer's own (rotated) box. */
export function toBoxVector(dx: number, dy: number, rotation: number): { x: number; y: number } {
  const r = (rotation * Math.PI) / 180
  const c = Math.cos(r)
  const s = Math.sin(r)
  return { x: dx * c + dy * s, y: -dx * s + dy * c }
}

/** A point in artboard pixels, as it is in the layer's box: its top left corner is (0, 0). */
export function toBoxPoint(
  box: { x: number; y: number; width: number; height: number; rotation: number },
  p: { x: number; y: number }
): { x: number; y: number } {
  const cx = box.x + box.width / 2
  const cy = box.y + box.height / 2
  const v = toBoxVector(p.x - cx, p.y - cy, box.rotation)
  return { x: v.x + box.width / 2, y: v.y + box.height / 2 }
}

// ---------------------------------------------------------------- the controller

export interface CropState {
  active: boolean
  layerId: string | null
  /** The picture's size in pixels, once known. */
  image: Size | null
}

const IDLE: CropState = { active: false, layerId: null, image: null }

interface Drag {
  from: { x: number; y: number }
  start: Crop
  moved: boolean
  onPicture: boolean
}

/**
 * What a key press does in crop mode: Enter keeps the crop, Esc puts it back, and every other key is not crop mode's.
 * A control that uses the key itself keeps it (the shortcuts module's rule, so the two never disagree): a text field has
 * every key, a menu has Enter and the arrows, a button has Enter and Space. A slider or a menu that had the focus does
 * not keep Esc from crop mode, and a slider does not keep Enter.
 */
export function cropKey(target: KeyTarget | null, key: string): 'commit' | 'cancel' | null {
  if (ownsKey(target, key)) return null
  if (key === 'Escape') return 'cancel'
  if (key === 'Enter') return 'commit'
  return null
}

/** Crop mode of one open creative. */
export class CropController {
  private state: CropState = IDLE
  private readonly listeners = new Set<() => void>()
  private drag: Drag | null = null
  private unsubscribe: (() => void) | undefined
  private startDoc: ReturnType<EditorSession['getState']>['doc'] | null = null
  private ticket = 0

  constructor(private readonly session: EditorSession) {}

  getState = (): CropState => this.state

  subscribe = (fn: () => void): (() => void) => {
    this.listeners.add(fn)
    return () => void this.listeners.delete(fn)
  }

  private set(next: CropState): void {
    this.state = next
    for (const fn of this.listeners) fn()
  }

  get active(): boolean {
    return this.state.active
  }

  isCropping(layerId: string): boolean {
    return this.state.active && this.state.layerId === layerId
  }

  /** The layer being cropped, as the document has it now. */
  layer(): ImageLayer | undefined {
    const id = this.state.layerId
    const l = id ? layerById(this.session.doc, id) : undefined
    return l && l.type === 'image' ? l : undefined
  }

  /** Starts cropping the selected image. Says why in a notice when it cannot. */
  async enter(): Promise<boolean> {
    if (this.state.active) return true
    const session = this.session
    const ids = session.selectedTopLevel()
    const layer = ids.length === 1 ? layerById(session.doc, ids[0] as string) : undefined
    if (!layer || layer.type !== 'image') {
      session.setNotice({ tone: 'info', text: 'Select a picture first, then crop it.' })
      return false
    }
    if (layer.fit !== 'cover') {
      session.setNotice({
        tone: 'info',
        text: 'Crop works on a picture that fills its box. Set Fit to "Fill the box" first.'
      })
      return false
    }
    if (layer.locked) {
      session.setNotice({ tone: 'info', text: 'This picture is locked. Unlock it to crop it.' })
      return false
    }
    const ticket = ++this.ticket
    session.beginGesture() // what Esc goes back to
    this.startDoc = session.doc
    this.set({ active: true, layerId: layer.id, image: null })
    this.watch()
    window.addEventListener('keydown', this.onKey, true)
    try {
      const asset = await getAsset(layer.asset)
      if (ticket !== this.ticket || !this.state.active) return false
      this.set({ ...this.state, image: { width: asset.file.width, height: asset.file.height } })
      return true
    } catch (e) {
      if (ticket === this.ticket) {
        this.finish('cancel')
        session.setNotice({
          tone: 'error',
          text:
            isApiError(e) && e.status === 404
              ? 'The picture is not in the library any more, so it cannot be cropped.'
              : 'The picture could not be opened for cropping.'
        })
      }
      return false
    }
  }

  /** Crop mode ends when the selection moves away, or the history takes the gesture (undo): keep what was done. */
  private watch(): void {
    this.unsubscribe?.()
    this.unsubscribe = this.session.subscribe(() => {
      if (!this.state.active) return
      const s = this.session.getState()
      if (!s.gesturing) {
        this.finish(null)
        return
      }
      if (s.selection.length !== 1 || s.selection[0] !== this.state.layerId || !this.layer()) this.finish('commit')
    })
  }

  private onKey = (e: KeyboardEvent): void => {
    if (!this.state.active || e.defaultPrevented) return
    // An open sheet (the shortcuts, a confirmation) has the keys, wherever the focus is: Escape closes the sheet and the crop stays as it is.
    if (sheetHasKeys(sheetFacts(e.target))) return
    // An open information button takes Escape first (it closes the popover); the crop stays.
    if (e.key === 'Escape' && document.querySelector('.infotip-pop:not([hidden])')) return
    const how = cropKey(targetOf(e.target), e.key)
    if (!how) return
    e.preventDefault()
    e.stopImmediatePropagation()
    this.finish(how)
  }

  /** Keeps the crop as one undo step. */
  commit(): void {
    this.finish('commit')
  }

  /** Puts the crop back as it was when crop mode began. */
  cancel(): void {
    this.finish('cancel')
  }

  /** null: the gesture has already been closed elsewhere. */
  private finish(how: 'commit' | 'cancel' | null): void {
    if (!this.state.active) return
    window.removeEventListener('keydown', this.onKey, true)
    this.unsubscribe?.()
    this.unsubscribe = undefined
    this.drag = null
    this.ticket++
    const start = this.startDoc
    this.startDoc = null
    this.set(IDLE)
    if (how === 'cancel' && start) this.session.previewChange(() => start, 'immediate')
    if (how !== null) this.session.endGesture()
  }

  // ---------------------------------------------------------------- changing the crop

  private write(next: Crop, mode: 'drag' | 'immediate' = 'drag'): void {
    const id = this.state.layerId
    if (!id) return
    this.session.previewChange(
      (d) =>
        patchLayers(d, [id], (l) =>
          l.type === 'image' && !sameCrop(l.crop, next) ? ({ crop: next } as Partial<Layer>) : null
        ),
      mode
    )
  }

  /** The zoom of the slider; the picture point at the center stays there. */
  setZoom(zoom: number, anchor?: { x: number; y: number }): void {
    const layer = this.layer()
    const image = this.state.image
    if (!layer || !image) return
    this.write(zoomCrop(layer, image, layer.crop, zoom, anchor))
  }

  /** Back to the whole picture, centered. */
  reset(): void {
    const layer = this.layer()
    if (!layer) return
    this.write({ ...DEFAULT_CROP }, 'immediate')
  }

  /** The wheel: zoom about the pointer when it is over the window. */
  wheel(
    e: { clientX: number; clientY: number; deltaY: number; deltaMode: number },
    stage: DOMRect,
    vp: Viewport
  ): void {
    const layer = this.layer()
    if (!layer) return
    const doc = screenToDoc(vp, { x: e.clientX - stage.left, y: e.clientY - stage.top })
    const p = toBoxPoint(layer, doc)
    const inside = p.x >= 0 && p.y >= 0 && p.x <= layer.width && p.y <= layer.height
    this.setZoom(layer.crop.zoom * wheelFactor(e.deltaY, e.deltaMode), inside ? p : undefined)
  }

  // ---------------------------------------------------------------- the pointer (called by the gesture engine)

  /** Returns true when crop mode takes the press. */
  pointerDown(e: { x: number; y: number; target: Element | null }): boolean {
    if (!this.state.active) return false
    if (e.target?.closest('[data-crop-ui]')) return false
    const layer = this.layer()
    if (!layer) return true
    this.drag = {
      from: { x: e.x, y: e.y },
      start: layer.crop,
      moved: false,
      onPicture: !!e.target?.closest('[data-crop-surface]')
    }
    return true
  }

  pointerMove(e: { x: number; y: number }, vp: Viewport): void {
    const d = this.drag
    const layer = this.layer()
    const image = this.state.image
    if (!d || !layer || !image) return
    if (!d.moved && Math.hypot(e.x - d.from.x, e.y - d.from.y) < 3) return
    d.moved = true
    const v = toBoxVector((e.x - d.from.x) / vp.zoom, (e.y - d.from.y) / vp.zoom, layer.rotation)
    this.write(dragCrop(layer, image, d.start, v.x, v.y))
  }

  pointerUp(): void {
    const d = this.drag
    this.drag = null
    // A plain click on the bare ground round the picture is "I am done".
    if (d && !d.moved && !d.onPicture) this.finish('commit')
  }

  cancelDrag(): void {
    this.drag = null
  }
}

const controllers = new WeakMap<EditorSession, CropController>()

/** The crop mode of a session. */
export function cropFor(session: EditorSession): CropController {
  let c = controllers.get(session)
  if (!c) controllers.set(session, (c = new CropController(session)))
  return c
}

/** The command behind the Crop button and the C shortcut: crops the selected picture. */
export function enterCrop(session: EditorSession): boolean {
  void cropFor(session).enter()
  const ids = session.selectedTopLevel()
  const l = ids.length === 1 ? layerById(session.doc, ids[0] as string) : undefined
  return !!l && l.type === 'image' && l.fit === 'cover' && !l.locked
}

export function isCropping(session: EditorSession): boolean {
  return cropFor(session).active
}

/** The crop state of the open creative, for the screen. */
export function useCrop(): CropState & { ctl: CropController } {
  const { session } = useEditorEnv()
  const ctl = cropFor(session)
  const state = useSyncExternalStore(ctl.subscribe, ctl.getState)
  return { ...state, ctl }
}

/** True while this layer is the one being cropped. */
export function useIsCropping(layerId: string): boolean {
  const { session } = useEditorEnv()
  const ctl = cropFor(session)
  return useSyncExternalStore(ctl.subscribe, () => ctl.isCropping(layerId))
}
