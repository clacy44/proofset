/*
 * Upload with progress. fetch cannot report how much of a request body has gone, so this uses XMLHttpRequest for the same
 * multipart request the studio's POST /api/assets takes: the file part, and a plain "meta" field holding the JSON text.
 * A rejection carries the server's own message (415 for a GIF, 413 for a large file, 422 for an unreadable one).
 */
import { ApiError, GUARD_HEADER, GUARD_VALUE, errorFromResponse } from '../api/http'
import type { Asset, AssetUploadMeta } from '../api/types'

export interface UploadOptions {
  /** 0 to 1, as the browser sends the body. */
  onProgress?: (fraction: number) => void
  signal?: AbortSignal
}

/** The most the server accepts in one upload (contract G: 25 MB). */
export const MAX_UPLOAD_BYTES = 25 * 1024 * 1024

/** The message for a file over the limit; the same wording the server's 413 carries. */
export const tooLargeMessage = (name: string): string => name + ' is larger than 25 MB. Choose a smaller picture.'

export function uploadWithProgress(file: File, meta: AssetUploadMeta, options: UploadOptions = {}): Promise<Asset> {
  // The server stops reading a body this large and drops the connection, which a browser cannot tell from an outage,
  // so the size is checked here first.
  if (file.size > MAX_UPLOAD_BYTES)
    return Promise.reject(new ApiError({ status: 413, code: 'too_large', message: tooLargeMessage(file.name) }))
  return new Promise<Asset>((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('POST', '/api/assets')
    xhr.setRequestHeader('Accept', 'application/json')
    xhr.setRequestHeader(GUARD_HEADER, GUARD_VALUE)
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && e.total > 0) options.onProgress?.(e.loaded / e.total)
    }
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        options.onProgress?.(1)
        try {
          resolve(JSON.parse(xhr.responseText) as Asset)
        } catch {
          reject(
            new ApiError({
              status: xhr.status,
              code: 'unknown',
              message: 'The studio answered with something that is not JSON.'
            })
          )
        }
        return
      }
      void errorFromResponse(new Response(xhr.responseText, { status: xhr.status >= 200 ? xhr.status : 500 })).then(
        reject
      )
    }
    xhr.onerror = () =>
      reject(
        new ApiError({
          status: 0,
          code: 'network',
          message: 'The studio server could not be reached. Check that it is running, then try again.'
        })
      )
    const abort = () => {
      xhr.abort()
      reject(new DOMException('The upload was cancelled.', 'AbortError'))
    }
    if (options.signal) {
      if (options.signal.aborted) return abort()
      options.signal.addEventListener('abort', abort, { once: true })
    }
    const form = new FormData()
    form.append('file', file, file.name)
    form.append('meta', JSON.stringify(meta))
    xhr.send(form)
  })
}
