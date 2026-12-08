/*
 * Where the studio keeps everything, as the line in the app's frame and the export result say it. Pure functions; the answer of
 * GET /api/storage comes in as unknown and is trusted for nothing but its two fields.
 */
import type { StorageInfo } from '../api/types'

/** The answer of GET /api/storage as far as it is well formed; anything else (an older server, a wrong shape) is nothing. */
export function parseStorage(value: unknown): StorageInfo | undefined {
  if (typeof value !== 'object' || value === null) return undefined
  const { mode, location } = value as { mode?: unknown; location?: unknown }
  if (mode === 'local') return { mode, location: null }
  if (mode === 's3' && typeof location === 'string') {
    const place = bucketPath(location)
    return place ? { mode, location } : undefined
  }
  return undefined
}

/** "bucket/prefix" from "s3://bucket/prefix" (a trailing slash dropped); undefined when it is not an s3 address with a bucket. */
export function bucketPath(location: string): string | undefined {
  const m = /^s3:\/\/([^/]+(?:\/.*)?)$/.exec(location.trim())
  const path = m?.[1]?.replace(/\/+$/, '')
  return path ? path : undefined
}

/** The quiet line of the frame: "Saved in Amazon S3: bucket/prefix" or "Saved on this computer"; nothing when the studio did not say. */
export function storageLine(info: StorageInfo | undefined): string | undefined {
  if (!info) return undefined
  if (info.mode === 'local') return 'Saved on this computer'
  const place = info.location ? bucketPath(info.location) : undefined
  return place ? 'Saved in Amazon S3: ' + place : undefined
}

/** Where one export lies in the bucket (the location, then the export's own folder), or undefined when the studio saves on this computer or did not say. */
export function exportBucketPlace(
  info: StorageInfo | undefined,
  campaignId: string,
  exportId: string
): string | undefined {
  if (info?.mode !== 's3' || !info.location) return undefined
  const place = bucketPath(info.location)
  return place ? place + '/campaigns/' + campaignId + '/exports/' + exportId + '/' : undefined
}
