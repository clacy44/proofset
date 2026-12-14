/**
 * The studio API: Photoroom, the outside service that removes a photograph's background. A photograph leaves this computer
 * only through the two requests here, each sent on one click. Cutting one picture out sends that picture to Photoroom as asked,
 * with no cut-out of the studio's own tried first; separating a product's photograph tries the studio's own cut-out first and
 * sends the photograph to Photoroom only when the studio refuses.
 */
import type { Asset, JobStarted } from './types'
import { type RequestOptions, request, seg } from './http'

/** A picture Photoroom cut out: the new asset, and a sentence to show beside it when one is due. */
export interface PhotoroomCutoutAnswer {
  asset: Asset
  warning?: string
}

/** What a finished separation made, as the job reports it. */
export interface SeparationResult {
  productAssetId: string
  backdropAssetId: string
  /** Who cut the product out: the studio itself, or Photoroom. */
  cutBy: 'studio' | 'photoroom'
  /** The backdrop is the photograph's own ground, one a picture provider drew, or a plain color. */
  backdrop: 'photo' | 'generated' | 'plain'
  /** The provider that drew the backdrop; present only when it was generated. */
  backdropBy?: string
}

/**
 * Sends this picture to Photoroom, which removes its background and uses one image of the Photoroom account; answers the new
 * cut-out asset (201). Nothing else is sent. 404 not_found; 409 provider_unavailable (no usable key), stand_in or already_cut_out;
 * 422 photoroom_limit or invalid; 502 photoroom_failed, in a sentence fit to show.
 */
export const cutOutWithPhotoroom = (assetId: string, o?: RequestOptions) =>
  request<PhotoroomCutoutAnswer>('POST', '/api/assets/' + seg(assetId) + '/cutout/photoroom', undefined, o)

/**
 * Separates a product's flat photograph in one job: the studio's own cut-out first, and only if it refuses, the photograph is sent to
 * Photoroom; then the backdrop and both layers. Answers the job (202). 404 not_found; 409 already_separate, no_hero, provider_unavailable,
 * stand_in or already_separating.
 */
export const separateWithPhotoroom = (campaignId: string, productId: string, o?: RequestOptions) =>
  request<JobStarted>(
    'POST',
    '/api/campaigns/' + seg(campaignId) + '/products/' + seg(productId) + '/separate/photoroom',
    undefined,
    o
  )
