/** The studio API: the matrix and the creative documents. */
import type {
  BuildDocumentsRequest,
  BuildDocumentsResponse,
  DocumentView,
  Matrix,
  RebuildDocumentRequest,
  SaveDocumentRequest
} from './types'
import { type RequestOptions, request, seg, type CreativeRef, docPath } from './http'

export const getMatrix = (campaignId: string, o?: RequestOptions) =>
  request<Matrix>('GET', '/api/campaigns/' + seg(campaignId) + '/matrix', undefined, o)

export const buildDocuments = (campaignId: string, body: BuildDocumentsRequest, o?: RequestOptions) =>
  request<BuildDocumentsResponse>('POST', '/api/campaigns/' + seg(campaignId) + '/documents/build', body, o)

export const getDocument = (r: CreativeRef, o?: RequestOptions) =>
  request<DocumentView>('GET', docPath(r), undefined, o)

/** 409 revision_conflict: the document changed since baseRevision; 422 invalid lists the problems. */
export const saveDocument = (r: CreativeRef, body: SaveDocumentRequest, o?: RequestOptions) =>
  request<DocumentView>('PUT', docPath(r), body, o)

export const rebuildDocument = (r: CreativeRef, body: RebuildDocumentRequest = {}, o?: RequestOptions) =>
  request<DocumentView>('POST', docPath(r) + '/rebuild', body, o)
