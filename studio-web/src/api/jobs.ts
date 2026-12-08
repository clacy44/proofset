/** The studio API: picture generation and jobs. */
import type {
  GenerateHeroRequest,
  Job,
  JobStarted,
  JobSummary,
  PromptQuery,
  PromptSuggestion,
  ProduceRequest
} from './types'
import { type RequestOptions, request, seg } from './http'

export const getPrompt = (campaignId: string, q: PromptQuery, o: RequestOptions = {}) =>
  request<PromptSuggestion>('GET', '/api/campaigns/' + seg(campaignId) + '/prompt', undefined, {
    ...o,
    query: { ...q, ...o.query }
  })

export const generateHero = (campaignId: string, body: GenerateHeroRequest, o?: RequestOptions) =>
  request<JobStarted>('POST', '/api/campaigns/' + seg(campaignId) + '/generations', body, o)

export const produce = (campaignId: string, body: ProduceRequest = {}, o?: RequestOptions) =>
  request<JobStarted>('POST', '/api/campaigns/' + seg(campaignId) + '/produce', body, o)

export const listJobs = (campaignId: string, o?: RequestOptions) =>
  request<JobSummary[]>('GET', '/api/campaigns/' + seg(campaignId) + '/jobs', undefined, o)

export const getJob = (jobId: string, o?: RequestOptions) =>
  request<Job>('GET', '/api/jobs/' + seg(jobId), undefined, o)

export const cancelJob = (jobId: string, o?: RequestOptions) =>
  request<Job>('POST', '/api/jobs/' + seg(jobId) + '/cancel', undefined, o)
