/** The studio API: exports. */
import type { ExportRecord, ExportRequest, JobStarted } from './types'
import { type RequestOptions, request, seg } from './http'

/** 202: the job's result holds exportId. */
export const createExport = (campaignId: string, body: ExportRequest, o?: RequestOptions) =>
  request<JobStarted>('POST', '/api/campaigns/' + seg(campaignId) + '/exports', body, o)

export const listExports = (campaignId: string, o?: RequestOptions) =>
  request<ExportRecord[]>('GET', '/api/campaigns/' + seg(campaignId) + '/exports', undefined, o)

export const getExport = (campaignId: string, exportId: string, o?: RequestOptions) =>
  request<ExportRecord>('GET', '/api/campaigns/' + seg(campaignId) + '/exports/' + seg(exportId), undefined, o)
