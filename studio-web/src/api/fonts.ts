/** The studio API: the fonts a person adds, to the whole studio or to one brand kit. */
import type { AddedFont, AddedFontAnswer } from './types'
import { type RequestOptions, request, seg } from './http'

/** The most the studio takes for one font file (10 MB). */
export const MAX_FONT_BYTES = 10 * 1024 * 1024

/** The same sentence the studio's 413 carries; the page checks first because a body this large is not read to its end. */
export const FONT_TOO_LARGE = 'That file is larger than 10 MB.'

/** The sentence for a file with nothing in it; the page stops it before any request. */
export const FONT_EMPTY = 'That file is empty.'

/** The routes of one place fonts are added to. */
export interface FontsApi {
  list: (o?: RequestOptions) => Promise<AddedFont[]>
  /** The file and the person's confirmation that their license allows it: 201 with the font, or a refusal in a sentence fit to show. */
  add: (file: File, o?: RequestOptions) => Promise<AddedFontAnswer>
  /** 204; 409 font_in_use names what draws the font (details.brandIds, details.campaignIds). */
  remove: (fontId: string, o?: RequestOptions) => Promise<void>
}

/** The multipart body of an add: the file part, and the confirmation of the rights. */
function addBody(file: File): FormData {
  const form = new FormData()
  form.append('file', file, file.name)
  form.append('rights', 'confirmed')
  return form
}

function routes(base: string): FontsApi {
  return {
    list: (o) => request<AddedFont[]>('GET', base, undefined, o),
    add: (file, o) => request<AddedFontAnswer>('POST', base, addBody(file), o),
    remove: (fontId, o) => request<void>('DELETE', base + '/' + seg(fontId), undefined, o)
  }
}

/** The fonts every brand kit can use. */
export const studioFontsApi: FontsApi = routes('/api/studio-fonts')

/** The fonts one brand kit has of its own. */
export const kitFontsApi = (brandId: string): FontsApi => routes('/api/brands/' + seg(brandId) + '/fonts')
