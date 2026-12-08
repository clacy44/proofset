/** The studio API: where the studio keeps its files. */
import type { StorageInfo } from './types'
import { type RequestOptions, request } from './http'

export const getStorage = (o?: RequestOptions) => request<StorageInfo>('GET', '/api/storage', undefined, o)
