/** Asks the studio for one preview, keeps its picture, and says what came of it in words the tile can show. */
import { picturePreview, renderDocument, type PreviewImage } from '../../api/previews'
import { isAbortError, isApiError } from '../../api/http'
import type { RenderScale } from '../../api/types'
import { errorText } from '../../shared/errors'
import { LoadQueue, PreviewCache } from './previewCache'
import { patchedDocument, type PreviewFormat, type PreviewTarget } from './previewModel'

/** One sheet's previews: what it has drawn, and the queue that keeps it to two requests at a time. */
export interface PreviewStore {
  cache: PreviewCache
  queue: LoadQueue
}

export const createPreviewStore = (): PreviewStore => ({ cache: new PreviewCache(), queue: new LoadQueue() })

export type PreviewState =
  | { state: 'placing' }
  | { state: 'ready' | 'own'; url: string }
  /** refused: the studio will not draw this picture here (it does not fit the role); asking again cannot change that. */
  | { state: 'failed'; message: string; refused: boolean }

export const PLACING_STATE: PreviewState = { state: 'placing' }

/** The preview already drawn for a key, as a state; undefined when none is. */
export function cachedState(store: PreviewStore, key: string): PreviewState | undefined {
  const hit = store.cache.get(key)
  return hit ? { state: hit.shows === 'own' ? 'own' : 'ready', url: hit.url } : undefined
}

/** The studio refused the picture for this role (400 or 409): its sentence is the answer. */
export const isRefusal = (e: unknown): boolean => isApiError(e) && (e.status === 400 || e.status === 409)

/** The request a target stands for. */
export function fetchPreview(
  target: PreviewTarget,
  assetId: string | undefined,
  format: PreviewFormat,
  scale: RenderScale,
  signal: AbortSignal
): Promise<PreviewImage> {
  if (target.kind === 'here') {
    const document = patchedDocument(target.document, target.layerId, assetId)
    return renderDocument(target.campaignId, { locale: target.locale, scale, document }, { signal })
  }
  if (assetId === undefined) return Promise.reject(new Error('There is no picture to place.'))
  return picturePreview(
    target.campaignId,
    { productId: target.productId, formatId: format.id, locale: target.locale, assetId, role: target.role, scale },
    { signal }
  )
}

/**
 * The drawn preview of a key: from the cache, else asked for through the queue and kept. A failure is an answer, not an exception,
 * and is not kept (asking again tries again). A cancelled load throws the cancellation.
 */
export async function loadPreview(
  store: PreviewStore,
  key: string,
  fetcher: (signal: AbortSignal) => Promise<PreviewImage>,
  signal: AbortSignal
): Promise<PreviewState> {
  const hit = cachedState(store, key)
  if (hit) return hit
  try {
    const drawn = await store.queue.run(() => fetcher(signal), signal)
    if (signal.aborted) throw new DOMException('The request was cancelled.', 'AbortError')
    const url = URL.createObjectURL(drawn.image)
    store.cache.set(key, { url, shows: drawn.shows })
    return { state: drawn.shows === 'own' ? 'own' : 'ready', url }
  } catch (e) {
    if (isAbortError(e)) throw e
    return { state: 'failed', message: errorText(e), refused: isRefusal(e) }
  }
}
