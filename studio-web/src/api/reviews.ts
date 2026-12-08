/** The studio API: review and approval. */
import type { Approval, ApprovalRequest, ReviewCampaignRequest, ReviewCampaignResponse, ReviewResult } from './types'
import { type RequestOptions, request, seg, type CreativeRef, docPath } from './http'

export const reviewDocument = (r: CreativeRef, o?: RequestOptions) =>
  request<ReviewResult>('POST', docPath(r) + '/review', undefined, o)

export const getReview = (r: CreativeRef, o?: RequestOptions) =>
  request<ReviewResult>('GET', docPath(r) + '/review', undefined, o)

/** Every stored review of the campaign, each with its stale reason and its approval; no check is run. */
export const getReviews = (campaignId: string, o?: RequestOptions) =>
  request<ReviewCampaignResponse>('GET', '/api/campaigns/' + seg(campaignId) + '/reviews', undefined, o)

export const reviewCampaign = (campaignId: string, body: ReviewCampaignRequest = {}, o?: RequestOptions) =>
  request<ReviewCampaignResponse>('POST', '/api/campaigns/' + seg(campaignId) + '/review', body, o)

/** 409 revision_conflict, not_reviewed, or blocking_issues (details.outcomes). */
export const approveDocument = (r: CreativeRef, body: ApprovalRequest, o?: RequestOptions) =>
  request<Approval>('POST', docPath(r) + '/approval', body, o)

export const revokeApproval = (r: CreativeRef, o?: RequestOptions) =>
  request<void>('DELETE', docPath(r) + '/approval', undefined, o)
