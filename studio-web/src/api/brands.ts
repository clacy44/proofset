/** The studio API: brand kits. */
import type { BrandSaveCheck, BrandView, CreateBrandRequest, PaletteSuggestion, UpdateBrandRequest } from './types'
import { type RequestOptions, request, seg } from './http'

export const listBrands = (o?: RequestOptions) => request<BrandView[]>('GET', '/api/brands', undefined, o)

export const createBrand = (body: CreateBrandRequest, o?: RequestOptions) =>
  request<BrandView>('POST', '/api/brands', body, o)

export const getBrand = (brandId: string, o?: RequestOptions) =>
  request<BrandView>('GET', '/api/brands/' + seg(brandId), undefined, o)

export const updateBrand = (brandId: string, body: UpdateBrandRequest, o?: RequestOptions) =>
  request<BrandView>('PUT', '/api/brands/' + seg(brandId), body, o)

/** Asks what saving this exact body would do to approvals, without saving anything: the PUT's own validation and conflict answers apply. */
export const checkBrandSave = (brandId: string, body: UpdateBrandRequest, o?: RequestOptions) =>
  request<BrandSaveCheck>('POST', '/api/brands/' + seg(brandId) + '/save-check', body, o)

export const deleteBrand = (brandId: string, o?: RequestOptions) =>
  request<void>('DELETE', '/api/brands/' + seg(brandId), undefined, o)

export const getPaletteSuggestion = (brandId: string, assetId: string, o: RequestOptions = {}) =>
  request<PaletteSuggestion>('GET', '/api/brands/' + seg(brandId) + '/palette-suggestion', undefined, {
    ...o,
    query: { assetId, ...o.query },
  })
