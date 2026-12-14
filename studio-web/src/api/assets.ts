/** The studio API: the asset library. */
import type {
  AcceptAssetRequest,
  Asset,
  AssetPage,
  AssetPatch,
  AssetQuery,
  Dependent,
  SeparateProductResponse
} from './types'
import { type RequestOptions, request, seg } from './http'

export const listAssets = (query: AssetQuery, o: RequestOptions = {}) =>
  request<AssetPage>('GET', '/api/assets', undefined, { ...o, query: { ...query, ...o.query } })

export const getAsset = (assetId: string, o?: RequestOptions) =>
  request<Asset>('GET', '/api/assets/' + seg(assetId), undefined, o)

export const patchAsset = (assetId: string, body: AssetPatch, o?: RequestOptions) =>
  request<Asset>('PATCH', '/api/assets/' + seg(assetId), body, o)

export const getAssetUsage = (assetId: string, o?: RequestOptions) =>
  request<Dependent[]>('GET', '/api/assets/' + seg(assetId) + '/usage', undefined, o)

/** 409 asset_in_use carries details.dependents. */
export const deleteAsset = (assetId: string, o?: RequestOptions) =>
  request<void>('DELETE', '/api/assets/' + seg(assetId), undefined, o)

export const acceptAsset = (assetId: string, body: AcceptAssetRequest = {}, o?: RequestOptions) =>
  request<Asset>('POST', '/api/assets/' + seg(assetId) + '/accept', body, o)

export const rejectAsset = (assetId: string, o?: RequestOptions) =>
  request<Asset>('POST', '/api/assets/' + seg(assetId) + '/reject', undefined, o)

/** Cuts the product out of a picture: answers the new cut-out asset (201). A refusal is 422 cannot_cut_out, in a sentence fit to show. */
export const cutOutAsset = (assetId: string, o?: RequestOptions) =>
  request<Asset>('POST', '/api/assets/' + seg(assetId) + '/cutout', undefined, o)

/**
 * Keeps only the largest thing of a cut-out that holds several: answers the new cut-out asset (201) and leaves the source as it was.
 * A refusal (not a cut-out, or one thing already) is 422 cannot_cut_out, in a sentence fit to show. Nothing is sent to any service.
 */
export const keepLargestOfAsset = (assetId: string, o?: RequestOptions) =>
  request<Asset>('POST', '/api/assets/' + seg(assetId) + '/cutout/largest', undefined, o)

/** Turns a product's one photograph into a product and a backdrop in every format. 409 already_separate or no_hero, 422 cannot_cut_out. */
export const separateProduct = (campaignId: string, productId: string, o?: RequestOptions) =>
  request<SeparateProductResponse>(
    'POST',
    '/api/campaigns/' + seg(campaignId) + '/products/' + seg(productId) + '/separate',
    undefined,
    o
  )
