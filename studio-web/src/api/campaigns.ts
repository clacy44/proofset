/** The studio API: campaigns. */
import type {
  CampaignDesignView,
  CampaignView,
  CampaignSummary,
  CreateCampaignRequest,
  DuplicateCampaignRequest,
  PipelineBrief,
  UpdateCampaignRequest
} from './types'
import { type RequestOptions, request, seg } from './http'

export const listCampaigns = (archived = false, o: RequestOptions = {}) =>
  request<CampaignSummary[]>('GET', '/api/campaigns', undefined, { ...o, query: { archived, ...o.query } })

export const createCampaign = (body: CreateCampaignRequest, o?: RequestOptions) =>
  request<CampaignView>('POST', '/api/campaigns', body, o)

export const getCampaign = (campaignId: string, o?: RequestOptions) =>
  request<CampaignView>('GET', '/api/campaigns/' + seg(campaignId), undefined, o)

/** Who designs a campaign's creatives, whether the model can be asked now (and why not), what the next production does about it, and the design it has. */
export const getCampaignDesign = (campaignId: string, o?: RequestOptions) =>
  request<CampaignDesignView>('GET', '/api/campaigns/' + seg(campaignId) + '/design', undefined, o)

export const updateCampaign = (campaignId: string, body: UpdateCampaignRequest, o?: RequestOptions) =>
  request<CampaignView>('PUT', '/api/campaigns/' + seg(campaignId), body, o)

export const duplicateCampaign = (campaignId: string, body: DuplicateCampaignRequest, o?: RequestOptions) =>
  request<CampaignView>('POST', '/api/campaigns/' + seg(campaignId) + '/duplicate', body, o)

export const archiveCampaign = (campaignId: string, o?: RequestOptions) =>
  request<CampaignView>('POST', '/api/campaigns/' + seg(campaignId) + '/archive', undefined, o)

export const unarchiveCampaign = (campaignId: string, o?: RequestOptions) =>
  request<CampaignView>('POST', '/api/campaigns/' + seg(campaignId) + '/unarchive', undefined, o)

export const deleteCampaign = (campaignId: string, o?: RequestOptions) =>
  request<void>('DELETE', '/api/campaigns/' + seg(campaignId), undefined, o)

/** Imports a pipeline brief JSON as a campaign of the given brand. */
export const importCampaign = (brandId: string, brief: PipelineBrief, o: RequestOptions = {}) =>
  request<CampaignView>('POST', '/api/campaigns/import', brief, { ...o, query: { brandId, ...o.query } })
