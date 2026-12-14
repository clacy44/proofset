import type { AddedFont } from '../api/types'
import type { FontsApi } from '../api/fonts'
import { useLoad, type Loaded } from '../shared/useLoad'

/** The fonts added to one place, read again when its key changes (another brand kit). */
export function useAddedFonts(api: FontsApi, key: string): Loaded<AddedFont[]> {
  return useLoad((signal) => api.list({ signal }), [key])
}
