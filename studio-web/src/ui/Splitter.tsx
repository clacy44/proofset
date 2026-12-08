import { useCallback, useEffect, useState, type KeyboardEvent, type PointerEvent, type WheelEventHandler } from 'react'
import { cx } from './cx'
import { browserStore } from './browserStore'
import {
  currentWidth,
  limitsFor,
  readWidth,
  widthForDrag,
  widthForKey,
  writeWidth,
  type SplitterLimits,
  type SplitterSpec
} from './splitterModel'
import './splitter.css'

export interface UseSplitterOptions extends SplitterSpec {
  /** Where the chosen width is remembered (localStorage). */
  storageKey: string
}

export interface SplitterController {
  /** The width the panel has now, inside the limits for this window. */
  width: number
  limits: SplitterLimits
  dragging: boolean
  /** Back to the default width, and forget the choice. */
  reset: () => void
  /** What the handle needs: pointer, key and double-click handling, and the separator's own attributes. */
  handleProps: {
    onPointerDown: (e: PointerEvent<HTMLDivElement>) => void
    onPointerMove: (e: PointerEvent<HTMLDivElement>) => void
    onPointerUp: (e: PointerEvent<HTMLDivElement>) => void
    onPointerCancel: (e: PointerEvent<HTMLDivElement>) => void
    onKeyDown: (e: KeyboardEvent<HTMLDivElement>) => void
    onDoubleClick: () => void
  }
}

const viewportWidth = () => (typeof window === 'undefined' ? 1440 : window.innerWidth)

/**
 * The width of a panel that can be dragged, moved with the keys, and set back to its default. The width is remembered
 * under `storageKey` and kept inside the limits again whenever the window changes size; the limits are not written back,
 * so a width chosen on a large screen returns when the window grows again.
 */
export function useSplitter(spec: UseSplitterOptions): SplitterController {
  const { storageKey, min, maxShare, fallback } = spec
  const [stored, setStored] = useState<number | undefined>(() => readWidth(browserStore(), storageKey))
  const [viewport, setViewport] = useState(viewportWidth)
  const [drag, setDrag] = useState<{ pointer: number; x: number; width: number } | null>(null)

  useEffect(() => {
    const onResize = () => setViewport(window.innerWidth)
    window.addEventListener('resize', onResize)
    return () => window.removeEventListener('resize', onResize)
  }, [])

  const shape = { min, maxShare, fallback }
  const limits = limitsFor(shape, viewport)
  const width = currentWidth(stored, shape, viewport)

  const choose = useCallback(
    (next: number, remember: boolean) => {
      setStored(next)
      if (remember) writeWidth(browserStore(), storageKey, next)
    },
    [storageKey]
  )
  const reset = useCallback(() => {
    setStored(undefined)
    writeWidth(browserStore(), storageKey, undefined)
  }, [storageKey])

  // While a drag is on, the page does not select text and keeps the resize cursor wherever the pointer goes.
  const dragging = drag !== null
  useEffect(() => {
    if (!dragging) return
    document.body.classList.add('splitter-dragging')
    return () => document.body.classList.remove('splitter-dragging')
  }, [dragging])

  const handleProps: SplitterController['handleProps'] = {
    onPointerDown: (e) => {
      if (e.button !== 0) return
      try {
        e.currentTarget.setPointerCapture(e.pointerId)
      } catch {
        /* a pointer that has already gone: the drag simply does not start */
        return
      }
      setDrag({ pointer: e.pointerId, x: e.clientX, width })
    },
    onPointerMove: (e) => {
      if (drag && e.pointerId === drag.pointer) choose(widthForDrag(drag.width, drag.x, e.clientX, limits), false)
    },
    onPointerUp: (e) => {
      if (!drag || e.pointerId !== drag.pointer) return
      if (e.currentTarget.hasPointerCapture(e.pointerId)) e.currentTarget.releasePointerCapture(e.pointerId)
      setDrag(null)
      choose(widthForDrag(drag.width, drag.x, e.clientX, limits), true)
    },
    onPointerCancel: (e) => {
      if (!drag || e.pointerId !== drag.pointer) return
      setDrag(null)
      writeWidth(browserStore(), storageKey, width)
    },
    onKeyDown: (e) => {
      const next = widthForKey(e.key, width, limits, e.shiftKey)
      if (next === undefined) return
      e.preventDefault()
      choose(next, true)
    },
    onDoubleClick: reset
  }
  return { width, limits, dragging, reset, handleProps }
}

export interface SplitterProps {
  controller: SplitterController
  /** The accessible name: what the handle resizes ("Resize the brief"). */
  label: string
  /** The id of the panel it resizes. */
  controls?: string
  /** Where the wheel goes when it turns over the handle, which has nothing to scroll itself. */
  onWheel?: WheelEventHandler<HTMLDivElement>
  className?: string
}

/**
 * The handle on the inner edge of a panel on the left: a separator that is dragged, moved with Left and Right (Shift for
 * larger steps), sent to the limits with Home and End, and reset by a double click. It positions itself at the panel's
 * width, so the element that holds both the panel and the handle must be positioned.
 */
export function Splitter({ controller, label, controls, onWheel, className }: SplitterProps) {
  const { width, limits, dragging, handleProps } = controller
  return (
    <div
      role="separator"
      aria-orientation="vertical"
      aria-label={label}
      aria-controls={controls}
      aria-valuenow={width}
      aria-valuemin={limits.min}
      aria-valuemax={limits.max}
      tabIndex={0}
      className={cx('splitter', dragging && 'splitter-on', className)}
      style={{ left: width - 1 }}
      onWheel={onWheel}
      {...handleProps}
    />
  )
}
