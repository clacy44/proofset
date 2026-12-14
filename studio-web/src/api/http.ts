/*
 * The HTTP side of the studio API client: one request function, and one error type carrying the error envelope.
 * The endpoints are in the other files of this folder, one per resource.
 *
 * A request that is aborted rejects with the browser's own AbortError, unchanged, so callers can tell
 * "I cancelled it" from "it failed". Every other failure is an ApiError.
 */
import { jobAccepted } from './jobAccepted'
import type { ApiErrorCode, ApiErrorDetails, ErrorEnvelope, ExportFormat, PreviewQuery, RenderScale } from './types'

/** A code the server did not send: the connection failed, or the answer was not an envelope. */
export type ClientErrorCode = 'network' | 'unknown'

/** Every non-2xx answer of the studio, with the error envelope unpacked. */
export class ApiError extends Error {
  /** HTTP status; 0 when the server could not be reached. */
  readonly status: number
  readonly code: ApiErrorCode | ClientErrorCode
  readonly details: ApiErrorDetails | undefined
  /** The envelope as received; undefined when the answer was not one. */
  readonly envelope: ErrorEnvelope | undefined

  constructor(init: {
    status: number
    code: ApiErrorCode | ClientErrorCode
    message: string
    details?: ApiErrorDetails
    envelope?: ErrorEnvelope
  }) {
    super(init.message)
    this.name = 'ApiError'
    this.status = init.status
    this.code = init.code
    this.details = init.details
    this.envelope = init.envelope
  }

  /** 409 revision_conflict: the revision the server holds now, when it said. */
  get currentRevision(): number | undefined {
    return this.code === 'revision_conflict' ? this.details?.currentRevision : undefined
  }

  /** 422 invalid: the pipeline's own validator messages. */
  get problems(): string[] {
    return this.details?.problems ?? []
  }
}

export function isApiError(e: unknown): e is ApiError {
  return e instanceof ApiError
}

export function isAbortError(e: unknown): boolean {
  return typeof e === 'object' && e !== null && (e as { name?: unknown }).name === 'AbortError'
}

const KNOWN_CODES: ReadonlySet<string> = new Set<ApiErrorCode>([
  'bad_request',
  'not_found',
  'conflict',
  'revision_conflict',
  'asset_in_use',
  'brand_in_use',
  'blocking_issues',
  'brand_kit_missing',
  'not_reviewed',
  'no_hero_source',
  'cannot_cut_out',
  'already_separate',
  'stand_in',
  'already_cut_out',
  'already_separating',
  'photoroom_limit',
  'photoroom_failed',
  'no_hero',
  'not_separate',
  'not_studio_cut',
  'generated_photograph',
  'provider_unavailable',
  'layout_limit',
  'layout_refused',
  'legal_required',
  'in_use',
  'not_accepted',
  'job_finished',
  'too_large',
  'unsupported_media',
  'invalid',
  'forbidden',
  'busy',
  'length_required',
  'internal',
  'keys_fixed',
  'settings_file_unsafe',
  'settings_file_unreadable',
  'settings_not_saved',
  'key_from_environment',
  'no_key',
  'key_unusable',
  'setting_from_environment',
  'delivery_off',
  'nothing_to_deliver',
  'delivered_already',
  'delivery_running',
  'confirm_needed',
  'delivery_record_unreadable',
  'font_in_use'
])

/** The code the API gives a status, for an answer that carries no envelope (a proxy error page, say). */
export function codeForStatus(status: number): ApiErrorCode {
  switch (status) {
    case 400:
      return 'bad_request'
    case 404:
      return 'not_found'
    case 409:
      return 'conflict'
    case 403:
      return 'forbidden'
    case 411:
      return 'length_required'
    case 413:
      return 'too_large'
    case 415:
      return 'unsupported_media'
    case 422:
      return 'invalid'
    case 429:
      return 'busy'
    default:
      return 'internal'
  }
}

function isEnvelope(value: unknown): value is ErrorEnvelope {
  if (typeof value !== 'object' || value === null) return false
  const err = (value as { error?: unknown }).error
  if (typeof err !== 'object' || err === null) return false
  const e = err as { code?: unknown; message?: unknown }
  return typeof e.code === 'string' && typeof e.message === 'string'
}

/** A plain sentence for a refusal that arrives without the studio's envelope (a proxy in between, say). */
function noEnvelopeSentence(status: number): string | undefined {
  switch (status) {
    case 403:
      return 'The studio refused this request. Open the studio from its own address and try again.'
    case 411:
      return 'The studio needs to know how large an upload is before it starts, and this one did not say.'
    case 429:
      return 'The studio is busy with other work. Wait for it to finish, or cancel a job, and try again.'
    default:
      return undefined
  }
}

/** Maps a non-2xx response to an ApiError; reads the body once. */
export async function errorFromResponse(res: Response): Promise<ApiError> {
  let parsed: unknown
  try {
    const text = await res.text()
    parsed = text.length > 0 ? JSON.parse(text) : undefined
  } catch {
    parsed = undefined
  }
  if (isEnvelope(parsed)) {
    const { code, message, details } = parsed.error
    return new ApiError({
      status: res.status,
      code: KNOWN_CODES.has(code) ? code : codeForStatus(res.status),
      message,
      details,
      envelope: parsed
    })
  }
  const statusText = res.statusText.length > 0 ? ' ' + res.statusText : ''
  return new ApiError({
    status: res.status,
    code: codeForStatus(res.status),
    message:
      noEnvelopeSentence(res.status) ??
      'The studio answered HTTP ' + res.status + statusText + ' without an error message.'
  })
}

// ---------------------------------------------------------------- the request function

export interface RequestOptions {
  signal?: AbortSignal
  /** Lets the request finish after the page is left or reloaded (a small body only). */
  keepalive?: boolean
  headers?: Record<string, string>
  /** Appended as a query string; undefined, null and empty values are left out. */
  query?: Record<string, string | number | boolean | undefined | null>
}

export function queryString(query: RequestOptions['query']): string {
  if (!query) return ''
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value === undefined || value === null || value === '') continue
    params.set(key, String(value))
  }
  const text = params.toString()
  return text.length > 0 ? '?' + text : ''
}

/**
 * Every request that changes something carries this header, so a page from another origin cannot make the studio act
 * (the studio refuses a request other than GET, HEAD or OPTIONS without it). Every sender of such a request uses it:
 * send() below, and the upload with progress, which does not go through fetch.
 */
export const GUARD_HEADER = 'X-Studio-Request'
export const GUARD_VALUE = '1'

/** True for a request the guard applies to. */
export const needsGuard = (method: string): boolean => !['GET', 'HEAD', 'OPTIONS'].includes(method.toUpperCase())

/** Sends the request and returns the response when it is 2xx; throws ApiError otherwise. */
export async function send(
  method: string,
  path: string,
  body?: unknown,
  options: RequestOptions = {}
): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json', ...options.headers }
  if (needsGuard(method)) headers[GUARD_HEADER] = GUARD_VALUE
  const init: RequestInit = { method, headers }
  if (options.signal) init.signal = options.signal
  if (options.keepalive) init.keepalive = true
  if (body instanceof FormData) {
    init.body = body // the browser sets the multipart boundary
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    init.body = JSON.stringify(body)
  }
  let res: Response
  try {
    res = await fetch(path + queryString(options.query), init)
  } catch (e) {
    if (isAbortError(e)) throw e
    throw new ApiError({
      status: 0,
      code: 'network',
      message: 'The studio server could not be reached. Check that it is running, then try again.'
    })
  }
  if (!res.ok) throw await errorFromResponse(res)
  if (res.status === 202) jobAccepted()
  return res
}

/** JSON in, JSON out. A 204 answer resolves to undefined. */
export async function request<T>(
  method: string,
  path: string,
  body?: unknown,
  options: RequestOptions = {}
): Promise<T> {
  const res = await send(method, path, body, options)
  if (res.status === 204) return undefined as T
  const text = await res.text()
  if (text.length === 0) return undefined as T
  try {
    return JSON.parse(text) as T
  } catch {
    throw new ApiError({
      status: res.status,
      code: 'unknown',
      message: 'The studio answered with something that is not JSON.'
    })
  }
}

// ---------------------------------------------------------------- paths

export const seg = encodeURIComponent

/** Identifies one creative. */
export interface CreativeRef {
  campaignId: string
  productId: string
  formatId: string
  locale: string
}

export function docPath(r: CreativeRef): string {
  return (
    '/api/campaigns/' +
    seg(r.campaignId) +
    '/documents/' +
    seg(r.productId) +
    '/' +
    seg(r.formatId) +
    '/' +
    seg(r.locale)
  )
}

/** Links for the browser to load directly (images, downloads): no request is made here. */
export const urls = {
  assetThumbnail: (assetId: string) => '/api/assets/' + seg(assetId) + '/thumbnail',
  assetOriginal: (assetId: string) => '/api/assets/' + seg(assetId) + '/original',
  briefJson: (campaignId: string) => '/api/campaigns/' + seg(campaignId) + '/brief.json',
  campaignJson: (campaignId: string) => '/api/campaigns/' + seg(campaignId) + '/campaign.json',
  renderPng: (r: CreativeRef, scale: RenderScale = 1) => docPath(r) + '/render.png' + queryString({ scale }),
  download: (r: CreativeRef, format: ExportFormat) => docPath(r) + '/download' + queryString({ format }),
  preview: (campaignId: string, q: PreviewQuery) =>
    '/api/campaigns/' + seg(campaignId) + '/preview.png' + queryString({ ...q }),
  jobEvents: (jobId: string) => '/api/jobs/' + seg(jobId) + '/events',
  exportZip: (campaignId: string, exportId: string) =>
    '/api/campaigns/' + seg(campaignId) + '/exports/' + seg(exportId) + '/zip',
  pipelineFolder: (campaignId: string) => '/api/campaigns/' + seg(campaignId) + '/pipeline-folder.zip'
}
