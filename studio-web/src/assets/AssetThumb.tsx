import { urls } from '../api/http'
import type { Asset } from '../api/types'
import { cx } from '../ui'

export interface AssetThumbProps {
  asset: Pick<Asset, 'id' | 'name' | 'file'>
  /** contain shows the whole image on the checker (logos, cutouts); cover fills the box (photographs). */
  fit?: 'contain' | 'cover'
  className?: string
  /** The picture is decoration: the name is shown beside it. */
  decorative?: boolean
}

/** An asset's thumbnail. An image with transparency sits on a checker so its edges can be seen. */
export function AssetThumb({ asset, fit = 'cover', className, decorative }: AssetThumbProps) {
  return (
    <span className={cx('athumb', asset.file.hasAlpha && 'athumb-alpha', className)}>
      <img
        src={urls.assetThumbnail(asset.id)}
        alt={decorative ? '' : asset.name}
        loading="lazy"
        style={{ objectFit: asset.file.hasAlpha ? 'contain' : fit }}
      />
    </span>
  )
}
