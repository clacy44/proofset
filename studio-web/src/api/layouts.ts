/** The studio API: layouts made by a model. */
import type {
  GenerateLayoutsRequest,
  JobStarted,
  LayoutChoicesAnswer,
  LayoutList,
  LayoutQuery,
  MadeLayoutView,
  ReusableLayoutPage
} from './types'
import { type RequestOptions, request, seg } from './http'

/** 202: a job of kind designLayout. Refusals before it (409 provider_unavailable, 422 invalid and legal_required, 409 conflict and layout_limit, 429 busy) start no job. */
export const designLayouts = (campaignId: string, body: GenerateLayoutsRequest = {}, o?: RequestOptions) =>
  request<JobStarted>('POST', '/api/campaigns/' + seg(campaignId) + '/layouts/generate', body, o)

/** Which style goes with which density, from the studio. 404 from a studio that does not have the route yet. */
export const layoutChoices = (o?: RequestOptions) =>
  request<LayoutChoicesAnswer>('GET', '/api/layouts/choices', undefined, o)

/** Newest first. campaignId is the campaign a layout was made for, not the brand. */
export const listLayouts = (query: LayoutQuery = {}, o: RequestOptions = {}) =>
  request<LayoutList>('GET', '/api/layouts', undefined, { ...o, query: { ...query, ...o.query } })

/** 409 conflict when it was rejected; 422 invalid when its file can no longer be read. */
export const acceptLayout = (layoutId: string, o?: RequestOptions) =>
  request<MadeLayoutView>('POST', '/api/layouts/' + seg(layoutId) + '/accept', undefined, o)

/** 409 in_use (campaignIds) when a campaign or a creative uses it. */
export const rejectLayout = (layoutId: string, o?: RequestOptions) =>
  request<MadeLayoutView>('POST', '/api/layouts/' + seg(layoutId) + '/reject', undefined, o)

/** 204; 409 in_use as for reject. */
export const deleteLayout = (layoutId: string, o?: RequestOptions) =>
  request<void>('DELETE', '/api/layouts/' + seg(layoutId), undefined, o)

/** The accepted made designs of the brands other than this campaign's, newest first. 404 when the campaign does not exist. */
export const listReusableLayouts = (campaignId: string, o?: RequestOptions) =>
  request<ReusableLayoutPage>('GET', '/api/campaigns/' + seg(campaignId) + '/layouts/reusable', undefined, o)

/**
 * 201: a new accepted design of this campaign's brand, made from the plan of one of another brand's (no body; no model is asked). 404 for a
 * campaign or a design that is not there; 409 conflict when the design is this brand's own; 409 layout_limit when the store is full and nothing may go;
 * 422 layout_refused (details.problems) when the plan does not fit this campaign's words, fonts, languages and sizes.
 */
export const takeLayout = (campaignId: string, layoutId: string, o?: RequestOptions) =>
  request<MadeLayoutView>('POST', '/api/campaigns/' + seg(campaignId) + '/layouts/from/' + seg(layoutId), undefined, o)
