import { useEffect, useRef, type CSSProperties } from 'react'
import { urls } from '../../../api/http'
import type { ImageLayer } from '../../../api/types'
import { Button } from '../../../ui'
import { useEditorEnv, useSessionState } from '../../context'
import { CROP_MAX_ZOOM, CROP_MIN_ZOOM, DEFAULT_CROP, cropGeometry, sameCrop, useCrop } from './crop'
import { maskStyle } from '../../inspectors/shapeModel'
import type { Viewport } from '../viewport'
import { toneFilter, toneTint } from './tone'

/** How much of itself the picture outside the window keeps (the opacity of .ed-crop-pic in crop.css), which a tint over it keeps too. */
const DIMMED = 0.38

function useLatest<T>(value: T) {
  const r = useRef(value)
  r.current = value
  return r
}

/**
 * Crop mode on the stage: the whole picture dimmed round the layer's window, the window itself showing the picture at
 * full strength, and a small bar with the zoom and the two ways out. All in screen pixels, turned with the layer.
 */
export function CropOverlay({ vp }: { vp: Viewport }) {
  const crop = useCrop()
  const { brand } = useEditorEnv()
  const vpRef = useLatest(vp)
  const layer = useSessionState((s) => (crop.layerId ? s.doc.layers.find((l) => l.id === crop.layerId) : undefined)) as
    ImageLayer | undefined

  // The wheel zooms the picture, not the view, while crop mode is open. The stage listens for the wheel too: this
  // listener runs first (capture) and keeps it to itself.
  useEffect(() => {
    if (!crop.active) return
    const stage = document.querySelector<HTMLElement>('.ed-stage')
    if (!stage) return
    const onWheel = (e: WheelEvent) => {
      e.preventDefault()
      e.stopImmediatePropagation()
      crop.ctl.wheel(e, stage.getBoundingClientRect(), vpRef.current)
    }
    stage.addEventListener('wheel', onWheel, { capture: true, passive: false })
    return () => stage.removeEventListener('wheel', onWheel, { capture: true })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [crop.active, crop.ctl])

  // Leaving the editor keeps the crop.
  useEffect(() => () => crop.ctl.commit(), [crop.ctl])

  if (!crop.active || !layer || layer.type !== 'image') return null
  const z = vp.zoom
  const g = crop.image ? cropGeometry(layer, crop.image, layer.crop) : null
  const src = urls.assetOriginal(layer.asset)
  const frame: CSSProperties = {
    left: vp.panX + layer.x * z,
    top: vp.panY + layer.y * z,
    width: layer.width * z,
    height: layer.height * z,
    transform: layer.rotation ? 'rotate(' + layer.rotation + 'deg)' : undefined
  }
  const pic = g ? { left: g.x * z, top: g.y * z, width: g.width * z, height: g.height * z } : undefined
  const mask = maskStyle(layer.mask, layer.width * z, layer.height * z)
  // A toned picture is shown toned while it is cropped, as the server draws it: greys, and for a tinted one the colour laid over them.
  const filter = toneFilter(layer.tone)
  const tint = toneTint(layer.tone, brand?.tokens)
  return (
    <>
      <div className="ed-crop" style={frame} data-testid="crop-frame">
        {pic ? (
          <img
            className="ed-crop-pic"
            data-crop-surface
            src={src}
            alt=""
            draggable={false}
            style={{ ...pic, filter }}
          />
        ) : null}
        {pic && tint ? (
          <div
            className="ed-crop-tint ed-crop-tint-dim"
            style={{ ...pic, background: tint.color, opacity: tint.opacity * DIMMED }}
          />
        ) : null}
        <div className="ed-crop-window" data-crop-surface style={mask}>
          {pic ? <img className="ed-crop-live" src={src} alt="" draggable={false} style={{ ...pic, filter }} /> : null}
          {pic && tint ? (
            <div className="ed-crop-tint" style={{ ...pic, background: tint.color, opacity: tint.opacity }} />
          ) : null}
        </div>
        <div className="ed-crop-edge" style={mask} />
        {pic ? <div className="ed-crop-extent" style={pic} /> : null}
      </div>
      <div className="ed-crop-bar" data-crop-ui role="group" aria-label="Crop">
        <b>Zoom</b>
        <input
          type="range"
          className="ed-slider ed-crop-zoom"
          aria-label="Crop zoom"
          min={CROP_MIN_ZOOM}
          max={CROP_MAX_ZOOM}
          step={0.01}
          value={layer.crop.zoom}
          style={
            {
              '--fill': ((layer.crop.zoom - CROP_MIN_ZOOM) / (CROP_MAX_ZOOM - CROP_MIN_ZOOM)) * 100 + '%'
            } as CSSProperties
          }
          disabled={!crop.image}
          onChange={(e) => crop.ctl.setZoom(Number(e.target.value))}
        />
        <span className="mono ed-crop-zoomval">
          {layer.crop.zoom.toFixed(2)}
          {'\u00d7'}
        </span>
        <Button
          size="sm"
          variant="quiet"
          disabled={sameCrop(layer.crop, DEFAULT_CROP)}
          onClick={() => crop.ctl.reset()}
        >
          Reset
        </Button>
        <Button size="sm" variant="secondary" onClick={() => crop.ctl.cancel()}>
          Cancel
        </Button>
        <Button size="sm" variant="primary" onClick={() => crop.ctl.commit()}>
          Done
        </Button>
      </div>
    </>
  )
}
