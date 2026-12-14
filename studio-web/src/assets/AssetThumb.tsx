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
  /**
   * A picture with transparency is drawn from the original with its clear areas left clear, so the ground behind the
   * thumbnail shows through. The library thumbnail has its own light checker drawn into it and cannot show a ground.
   */
  clear?: boolean
}

/** An asset's thumbnail. An image with transparency sits on a checker so its edges can be seen. */
export function AssetThumb({ asset, fit = 'cover', className, decorative, clear }: AssetThumbProps) {
  const bare = clear && asset.file.hasAlpha
  return (
    <span className={cx('athumb', asset.file.hasAlpha && 'athumb-alpha', bare && 'athumb-clear', className)}>
      <img
        src={bare ? urls.assetOriginal(asset.id) : urls.assetThumbnail(asset.id)}
        alt={decorative ? '' : asset.name}
        loading="lazy"
        decoding="async"
        style={{ objectFit: asset.file.hasAlpha ? 'contain' : fit }}
      />
    </span>
  )
}
