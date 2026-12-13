import { AssetThumb } from '../../assets/AssetThumb'
import type { Asset } from '../../api/types'
import { previewScale } from '../../design/layoutModel'
import { LayoutFrame } from './LayoutFrame'
import { usePreview } from './PreviewContext'
import { previewAssetId } from './previewModel'

export interface CandidatePictureProps {
  asset: Asset
  /** The tile is the picture the creative shows now ("Current"). */
  current?: boolean
  /** Opens the focus view; the control is given the button so the focus can go back to it. Absent: no "Larger". */
  onLarger?: (opener: HTMLElement) => void
}

/** The picture of a tile: alone, as before, or placed in the real layout when the sheet offers that and the person chose it. */
export function CandidatePicture({ asset, current = false, onLarger }: CandidatePictureProps) {
  const pv = usePreview()
  if (!pv || pv.view !== 'layout' || !pv.format) return <AssetThumb asset={asset} fit="contain" />
  return (
    <>
      <LayoutFrame
        asset={asset}
        target={pv.target}
        assetId={previewAssetId(pv.target, asset.id, current)}
        format={pv.format}
        scale={previewScale(pv.format, 400)}
        size="tile"
        alt={asset.name + ' in ' + pv.format.name}
      />
      {onLarger ? (
        <button
          type="button"
          className="gp-full pv-larger"
          aria-label={'Open ' + asset.name + ' larger'}
          onClick={(e) => onLarger(e.currentTarget)}
        >
          Larger
        </button>
      ) : null}
    </>
  )
}
