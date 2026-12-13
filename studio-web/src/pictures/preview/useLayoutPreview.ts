import { useEffect, useMemo, useRef, useState } from 'react'
import type { RenderScale } from '../../api/types'
import { usePreview } from './PreviewContext'
import { cachedState, fetchPreview, loadPreview, PLACING_STATE, type PreviewState } from './previewLoad'
import { previewKey, type PreviewFormat, type PreviewTarget } from './previewModel'

export interface LayoutPreview {
  state: PreviewState['state']
  /** The picture of a ready or own preview. */
  url?: string
  /** The studio's sentence for a failed one. */
  message?: string
  /** The studio will not draw this picture here: no second try. */
  refused?: boolean
  /** Asks again after a failure. */
  retry: () => void
}

/**
 * The preview of one picture in one size: placing until the studio has drawn it, then ready (or own: the creative keeps a
 * picture of its own), or failed with the studio's sentence. What was drawn before is answered at once. Cancelled when the tile goes away.
 */
export function useLayoutPreview(
  target: PreviewTarget,
  assetId: string | undefined,
  format: PreviewFormat,
  scale: RenderScale
): LayoutPreview {
  const store = usePreview()?.store
  if (!store) throw new Error('useLayoutPreview needs a PicturePreviewProvider above it')
  const key = useMemo(() => previewKey(target, assetId, format, scale), [target, assetId, format, scale])
  const latest = useRef({ target, assetId, format, scale })
  latest.current = { target, assetId, format, scale }
  const [attempt, setAttempt] = useState(0)
  const [answer, setAnswer] = useState<{ key: string; state: PreviewState }>()

  useEffect(() => {
    if (cachedState(store, key)) return
    const stop = new AbortController()
    setAnswer({ key, state: PLACING_STATE })
    const now = latest.current
    loadPreview(
      store,
      key,
      (signal) => fetchPreview(now.target, now.assetId, now.format, now.scale, signal),
      stop.signal
    ).then(
      (state) => {
        if (!stop.signal.aborted) setAnswer({ key, state })
      },
      () => undefined
    )
    return () => stop.abort()
  }, [store, key, attempt])

  const shown = cachedState(store, key) ?? (answer?.key === key ? answer.state : PLACING_STATE)
  return {
    state: shown.state,
    url: 'url' in shown ? shown.url : undefined,
    message: shown.state === 'failed' ? shown.message : undefined,
    refused: shown.state === 'failed' ? shown.refused : undefined,
    retry: () => setAttempt((n) => n + 1)
  }
}
