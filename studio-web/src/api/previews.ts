/** The studio API: a picture seen in the real layout before it is used (nothing is saved by these calls). */
import type { PicturePreviewQuery, RenderDocumentRequest } from './types'
import { type RequestOptions, send, seg } from './http'

/** "candidate": the picture is what the creative shows. "own": the creative keeps a picture chosen for it alone. */
export type PreviewShows = 'candidate' | 'own'

/** A drawn preview: the PNG, what it shows (X-Preview-Shows) and the server's time (X-Render-Ms). */
export interface PreviewImage {
  image: Blob
  shows: PreviewShows
  renderMs: number | undefined
}

async function imageOf(res: Response): Promise<PreviewImage> {
  const ms = Number(res.headers.get('X-Render-Ms'))
  return {
    image: await res.blob(),
    shows: res.headers.get('X-Preview-Shows') === 'own' ? 'own' : 'candidate',
    renderMs: res.headers.get('X-Render-Ms') !== null && Number.isFinite(ms) ? ms : undefined
  }
}

const asPng = (o: RequestOptions): RequestOptions => ({ ...o, headers: { Accept: 'image/png', ...o.headers } })

/** The candidate as "use for every format" would show it, in one size: the studio builds it from the campaign with the candidate in place. */
export async function picturePreview(
  campaignId: string,
  q: PicturePreviewQuery,
  o: RequestOptions = {}
): Promise<PreviewImage> {
  const res = await send(
    'GET',
    '/api/campaigns/' + seg(campaignId) + '/preview/picture.png',
    undefined,
    asPng({ ...o, query: { ...q } })
  )
  return imageOf(res)
}

/** A document drawn as sent ("use in this creative": the editor's own document with the candidate patched in). */
export async function renderDocument(
  campaignId: string,
  body: RenderDocumentRequest,
  o: RequestOptions = {}
): Promise<PreviewImage> {
  const res = await send('POST', '/api/campaigns/' + seg(campaignId) + '/render/document', body, asPng(o))
  return imageOf(res)
}
