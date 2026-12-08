/*
 * Every address of a page under /campaigns, built in one place. Each part of an address is encoded here, so a campaign
 * id with a space or a slash in it is safe. The patterns the router matches are in app/routes.tsx; these build the
 * addresses that go into a link or a navigate call.
 */

const seg = encodeURIComponent

/** The campaign list. */
export const CAMPAIGNS_PATH = '/campaigns'

/** The guided brief for a new campaign. */
export const NEW_CAMPAIGN_PATH = '/campaigns/new'

/** The campaign page: the brief on the left, the creatives and the campaign file on the right. */
export const campaignPath = (campaignId: string): string => CAMPAIGNS_PATH + '/' + seg(campaignId)

/**
 * The campaign page with the brief opened at a field: the key "problem" is the first field with a problem. A language
 * selects that language in the field; it is added only when there is a field.
 */
export const briefPath = (campaignId: string, focus?: string, lang?: string): string =>
  campaignPath(campaignId) + (focus ? '?focus=' + seg(focus) + (lang ? '&lang=' + seg(lang) : '') : '')

/** The asset library of one campaign. */
export const assetsPath = (campaignId: string): string => campaignPath(campaignId) + '/assets'

/**
 * The Product pictures screen, with one product's sheet open when a product is named. The well names which picture the sheet is for
 * and the tab which of its tabs; the Product well and the Generate tab are what an address without them opens.
 */
export function picturesPath(
  campaignId: string,
  productId?: string,
  tab?: 'generate' | 'library',
  well?: 'product' | 'backdrop'
): string {
  const base = campaignPath(campaignId) + '/generate'
  if (!productId) return base
  return base + '?product=' + seg(productId) + (well ? '&well=' + well : '') + (tab === 'library' ? '&tab=library' : '')
}

/** The review screen, on one creative when its key (productId/formatId/locale) is given. */
export function reviewPath(campaignId: string, key?: string): string {
  const base = campaignPath(campaignId) + '/review'
  return key ? base + '?creative=' + seg(key) : base
}

/** The export screen. */
export const exportPath = (campaignId: string): string => campaignPath(campaignId) + '/export'

/** The three parts that name one creative. */
export interface CreativeParts {
  productId: string
  formatId: string
  locale: string
}

/** Where a creative opens in the editor, each part encoded as one piece of the address. */
export function editorPath(campaignId: string, c: CreativeParts): string {
  return campaignPath(campaignId) + '/editor/' + seg(c.productId) + '/' + seg(c.formatId) + '/' + seg(c.locale)
}

/**
 * Where a creative opens in the editor, from its key (productId/formatId/locale). Each piece of the key is encoded where it stands, so
 * a key is never reshaped; `editorPath` encodes a part that holds a slash as one piece instead.
 */
export const editorPathOfKey = (campaignId: string, key: string): string =>
  campaignPath(campaignId) + '/editor/' + key.split('/').map(seg).join('/')
