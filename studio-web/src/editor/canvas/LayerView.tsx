import { memo } from 'react'
import type { Layer } from '../../api/types'
import { useSprite } from '../context'
import { useIsCropping } from './crop/crop'

export interface LayerViewProps {
  layer: Layer
  visible: boolean
  locked: boolean
  /** The layer's opacity times its group's. */
  opacity: number
  /** False while the first paint is still showing the saved picture behind. */
  ready: boolean
}

/**
 * One layer: a div of its box size, turned about its center, holding its server-drawn sprite (contract D.4). The
 * div is not what a press lands on: the editor finds the layer under the pointer from the document, where the layer
 * is drawn (hitTest.ts), so the transparent part of a layer's box takes no press. A hidden layer takes no part and a
 * locked one is transparent to the pointer. While a new sprite is pending the last good one stays, stretched to the
 * new box.
 */
export const LayerView = memo(function LayerView({ layer, visible, locked, opacity, ready }: LayerViewProps) {
  const slot = useSprite(layer.id)
  const cropping = useIsCropping(layer.id) // crop mode shows the picture itself in its place (crop.ts)
  const e = slot.shown
  const sx = e && e.boxW > 0 ? layer.width / e.boxW : 1
  const sy = e && e.boxH > 0 ? layer.height / e.boxH : 1
  return (
    <div
      className="ed-layer"
      data-layer-id={layer.id}
      data-locked={locked || undefined}
      style={{
        width: layer.width,
        height: layer.height,
        transform: 'translate(' + layer.x + 'px, ' + layer.y + 'px) rotate(' + layer.rotation + 'deg)',
        opacity,
        display: visible ? undefined : 'none',
        visibility: ready ? undefined : 'hidden',
        pointerEvents: locked ? 'none' : undefined
      }}
    >
      {e ? (
        <img
          className="ed-sprite"
          src={e.url}
          alt=""
          draggable={false}
          style={{
            left: e.ox * sx,
            top: e.oy * sy,
            width: e.w * sx,
            height: e.h * sy,
            visibility: cropping ? 'hidden' : undefined
          }}
        />
      ) : null}
      {slot.pending ? (
        <svg className="ed-wait" aria-hidden="true">
          <rect x="0.5" y="0.5" width="100%" height="100%" />
        </svg>
      ) : null}
      {slot.error ? (
        <span className="ed-layer-error" title={slot.error}>
          Could not be drawn
        </span>
      ) : null}
    </div>
  )
})
