import type { CSSProperties } from 'react'
import type { Asset, RenderScale } from '../../api/types'
import { AssetThumb } from '../../assets/AssetThumb'
import { Button, cx, Spinner } from '../../ui'
import { useLayoutPreview, type LayoutPreview } from './useLayoutPreview'
import { frameRatio, KEEPS_OWN, NOT_PLACED, PLACING, type PreviewFormat, type PreviewTarget } from './previewModel'
import './preview.css'

/** Where a frame is: a tile of the grid, one of the pair in the focus view, or a small one of the other sizes. */
export type FrameSize = 'tile' | 'focus' | 'strip'

export interface PreviewFrameProps {
  /** The picture alone, shown while the layout is placed and when it cannot be. Absent: nothing stands in. */
  asset?: Asset
  format: PreviewFormat
  size: FrameSize
  alt: string
  preview: LayoutPreview
}

/** One preview of a picture in the layout, in the state it is in. */
export function PreviewFrame({ asset, format, size, alt, preview }: PreviewFrameProps) {
  const { state } = preview
  const stand = asset ? (
    <div className="pv-alone">
      <AssetThumb asset={asset} fit="contain" decorative />
    </div>
  ) : null
  return (
    <div
      className={cx('pv-frame', 'pv-frame-' + size)}
      style={{ '--pv-ratio': frameRatio(format) } as CSSProperties}
      data-state={state}
      aria-busy={state === 'placing' || undefined}
    >
      {state === 'placing' ? (
        <>
          {stand}
          <p className="pv-placing" role="status">
            <Spinner size={16} label="" />
            {PLACING}
          </p>
        </>
      ) : state === 'failed' ? (
        <>
          {stand}
          <div className="pv-foot pv-foot-failed" role="status">
            <span>{preview.refused ? preview.message : NOT_PLACED + preview.message}</span>
            {preview.refused ? null : (
              <Button size="sm" variant="quiet" onClick={preview.retry}>
                Try again
              </Button>
            )}
          </div>
        </>
      ) : (
        <>
          <img className="pv-img" src={preview.url} alt={alt} />
          {state === 'own' ? <p className="pv-foot">{KEEPS_OWN}</p> : null}
        </>
      )}
    </div>
  )
}

export interface LayoutFrameProps extends Omit<PreviewFrameProps, 'preview'> {
  target: PreviewTarget
  /** The picture drawn in the layout; undefined: this creative as it is. */
  assetId: string | undefined
  scale: RenderScale
}

/** A frame that asks the studio for its own preview. */
export function LayoutFrame({ target, assetId, scale, ...frame }: LayoutFrameProps) {
  const preview = useLayoutPreview(target, assetId, frame.format, scale)
  return <PreviewFrame {...frame} preview={preview} />
}
