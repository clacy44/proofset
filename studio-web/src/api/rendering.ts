/** The studio API: drawing a layer. */
import type { LayerMetrics, RenderLayerRequest } from './types'
import { ApiError, type RequestOptions, send, seg } from './http'

/** A drawn layer: the PNG, its metrics (X-Layer-Metrics) and the server's time (X-Render-Ms). */
export interface LayerSpriteResponse {
  image: Blob
  metrics: LayerMetrics
  renderMs: number | undefined
}

/** Decodes the X-Layer-Metrics header: base64url of the LayerMetrics JSON (D.4). */
export function decodeLayerMetrics(header: string): LayerMetrics {
  const base64 = header.replace(/-/g, '+').replace(/_/g, '/')
  const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4)
  const binary = atob(padded)
  const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0))
  return JSON.parse(new TextDecoder().decode(bytes)) as LayerMetrics
}

/** POSTs the layer as the client has it, saved or not. A group answers 204: resolves to null. */
export async function renderLayer(
  campaignId: string,
  body: RenderLayerRequest,
  o: RequestOptions = {},
): Promise<LayerSpriteResponse | null> {
  const res = await send('POST', '/api/campaigns/' + seg(campaignId) + '/render/layer', body, {
    ...o,
    headers: { Accept: 'image/png', ...o.headers },
  })
  if (res.status === 204) return null
  const header = res.headers.get('X-Layer-Metrics')
  if (header === null) {
    throw new ApiError({
      status: res.status,
      code: 'unknown',
      message: 'The studio drew the layer but sent no metrics for it.',
    })
  }
  const ms = res.headers.get('X-Render-Ms')
  return {
    image: await res.blob(),
    metrics: decodeLayerMetrics(header),
    renderMs: ms === null ? undefined : Number(ms),
  }
}
