/** The studio API: templates, formats, fonts, providers and translation. */
import type {
  CreateFormatRequest,
  Format,
  FontFamilyInfo,
  ProviderInfo,
  TemplateInfo,
  TranslateRequest,
  TranslateResponse
} from './types'
import { type RequestOptions, queryString, request } from './http'

export const listTemplates = (o?: RequestOptions) => request<TemplateInfo[]>('GET', '/api/templates', undefined, o)

/** The layouts a campaign can choose: the standard designs that come with the studio (twelve today; the server's list decides), then the accepted layouts made for its brand. */
export const listCampaignTemplates = (campaignId: string, o: RequestOptions = {}) =>
  request<TemplateInfo[]>('GET', '/api/templates', undefined, { ...o, query: { campaignId, ...o.query } })

export const listFormats = (o?: RequestOptions) => request<Format[]>('GET', '/api/formats', undefined, o)

export const createFormat = (body: CreateFormatRequest, o?: RequestOptions) =>
  request<Format>('POST', '/api/formats', body, o)

/** The families a page can offer: the studio's own, the fonts added to the studio and, with a brand kit's id, the ones added to that kit. */
export const listFonts = (o: RequestOptions & { brandId?: string } = {}) =>
  request<FontFamilyInfo[]>('GET', '/api/fonts', undefined, { ...o, query: { brandId: o.brandId, ...o.query } })

/** The address of a font's TrueType file (a page draws a font choice in that font from it); a brand kit's own font names the kit. */
export const fontFileUrl = (family: string, weight: number, brandId?: string): string =>
  '/api/fonts/' + encodeURIComponent(family) + '/' + weight + queryString({ brandId })

export const listProviders = (o?: RequestOptions) => request<ProviderInfo[]>('GET', '/api/providers', undefined, o)

/**
 * Asks Gemini to write the words of a brief in another language. Nothing is saved: the answer fills the form. 409 provider_unavailable (no key),
 * 422 translation_declined, 429 (the account is limited), 504 (no answer in time) and 502 each come with a sentence fit to show.
 */
export const translateWords = (body: TranslateRequest, o?: RequestOptions) =>
  request<TranslateResponse>('POST', '/api/translations', body, o)
