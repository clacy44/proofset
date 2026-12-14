/*
 * The Product pictures screen as data: the two pictures of a product (the product alone and its backdrop), where each one's sheet
 * opens, what each is called, and what a finished production says, worst outcome first. Pure functions: no fetching and no rendering.
 *
 * The state of each product's flat picture comes from the studio's own answer (CampaignView.heroes). What the studio does with a
 * product's pictures (two layers when it has a product picture, one flat picture otherwise) is read from the campaign's media as
 * the studio keeps it; the sentences here say what its production does and no rule of the studio is copied beyond that.
 */
import type { Asset, AssetKind, HeroState, Job, ProductMedia } from '../api/types'
import { KIND_LABELS, PRODUCT_IMAGE_KINDS } from '../assets/kinds'
import { matchesPurpose, produceResult, providerName, type PictureRole, type Purpose } from './generateModel'

export type HeroTab = 'generate' | 'library'

/** The two pictures a product has on the Product pictures screen: the product alone, and the backdrop behind it. */
export type Well = 'product' | 'backdrop'

export interface SheetTarget {
  productId: string
  well: Well
  tab: HeroTab
}

/**
 * The sheet the address asks for: undefined when there is no product parameter or the campaign has no such product. The well is the
 * Product unless it says backdrop, and the tab is Generate unless it says library.
 */
export function sheetOf(params: URLSearchParams, productIds: readonly string[]): SheetTarget | undefined {
  const productId = params.get('product')
  if (!productId || !productIds.includes(productId)) return undefined
  return {
    productId,
    well: params.get('well') === 'backdrop' ? 'backdrop' : 'product',
    tab: params.get('tab') === 'library' ? 'library' : 'generate'
  }
}

/** What each well is called on screen, and what its sheet makes. */
export const WELL_NAMES: Record<Well, string> = { product: 'Product picture', backdrop: 'Backdrop' }

/** What a picture made for a well is for: the product alone, or a scene with no product in it. */
export const wellPurpose = (well: Well): Purpose => (well === 'backdrop' ? 'background' : 'product')

/** What a picture used in a well becomes for the product in every format. */
export const wellRole = (well: Well): PictureRole => (well === 'backdrop' ? 'backdrop' : 'product')

/** The title of a well's sheet: "Citrus Sparkling Water \u00b7 Backdrop". */
export const sheetTitle = (productName: string, well: Well): string => productName + ' \u00b7 ' + WELL_NAMES[well]

/** The name of the control that opens a filled well: "Change the backdrop of Citrus Sparkling Water". */
export const changeWellLabel = (well: Well, productName: string): string =>
  'Change the ' + WELL_NAMES[well].toLowerCase() + ' of ' + productName

/** The title of the notice after a picture was used in a well. */
export const wellChangedTitle = (well: Well): string =>
  well === 'backdrop' ? 'Backdrop changed' : 'Product picture changed'

/** What the studio does with the pictures a product has: two layers (a product picture and its backdrop), one flat picture, or nothing to show. */
export type PictureSet = 'layers' | 'flat' | 'empty'

/**
 * How a product's pictures are held. A product with a product picture or a backdrop is shown as two layers in every creative (the flat
 * picture, when it still has one, is not used there). A product with only a flat picture is shown as one layer. The studio sets the
 * product picture and the backdrop together, so a product with either is "layers".
 */
export function pictureSetOf(media: ProductMedia | undefined): PictureSet {
  if (media?.productAssetId || media?.backdropAssetId) return 'layers'
  return media?.heroAssetId ? 'flat' : 'empty'
}

/** The picture that fills a well now. */
export const wellAssetId = (media: ProductMedia | undefined, well: Well): string | undefined =>
  well === 'backdrop' ? media?.backdropAssetId : media?.productAssetId

export const FLAT_TITLE = 'One flat picture'
export const FLAT_NOTE =
  'The product and its scene are one picture here, so they move together in a creative. Split it, or make the two pictures.'
/** The notice titles after a flat picture was split, and when the split did not happen for a reason other than the studio's refusal. */
export const SPLIT_DONE_TITLE = 'Split into two layers'
export const SPLIT_FAILED_TITLE = 'Not split'
export const PRODUCT_EMPTY = 'No product picture yet.'
export const BACKDROP_FIRST = 'Make the product picture first: the backdrop goes behind it.'
export const BACKDROP_ALONE = 'No backdrop yet. Creatives do not show the product picture until it has one.'
export const CUT_OUT_NOTE =
  'The studio cuts the product out of the picture. It works when the product stands on a plain ground.'

/**
 * The sentence of an empty well. A product with no product picture cannot take a backdrop (the studio refuses it), so its backdrop well says what comes
 * first; a product that has a product picture and no backdrop is not shown as two layers yet, which is also said.
 */
export function emptyWellLine(well: Well, media: ProductMedia | undefined): string {
  if (well === 'product') return PRODUCT_EMPTY
  return media?.productAssetId ? BACKDROP_ALONE : 'No backdrop yet. ' + BACKDROP_FIRST
}

/** Whether a well can be filled now: a backdrop goes behind a product picture, so it waits for one. */
export const wellOpen = (well: Well, media: ProductMedia | undefined): boolean =>
  well === 'product' || !!media?.productAssetId

/**
 * The plain picture in the brand's color that the studio makes behind a product picture when there is no backdrop. The studio names it
 * plain-backdrop.png (AssetRoutes.kt, plainBackdrop) and derives it from the first cut-out; it stays the backdrop when the product picture changes
 * later, so it is known by what the studio stamped on it and not by the product picture now in use.
 */
export const isPlainBackdrop = (asset: Pick<Asset, 'kind' | 'provenance' | 'file'>): boolean =>
  asset.kind === 'background' && asset.provenance.origin === 'derived' && asset.file.name === 'plain-backdrop.png'

/** How a cut-out came to be: made by Photoroom, or cut from a photograph by the studio itself. */
const cutOutOrigin = (asset: Pick<Asset, 'provenance'>): string =>
  asset.provenance.provider === 'photoroom' ? 'Cut out by Photoroom' : 'Cut from a photo'

/**
 * How a picture came to be, in a few words, from what the studio stored: who generated it, that it was uploaded, that it was cut from a
 * photograph. Undefined when the stored origin says nothing a person needs.
 */
export function pictureOrigin(asset: Pick<Asset, 'kind' | 'provenance' | 'cutout'>): string | undefined {
  const p = asset.provenance
  switch (p.origin) {
    case 'generated':
      return 'Generated' + (p.provider ? ' with ' + providerName(p.provider) : '')
    case 'uploaded':
      return 'Uploaded'
    case 'seeded':
      return 'From the example content'
    case 'derived':
    case 'edited':
      return asset.cutout ? cutOutOrigin(asset) : asset.kind === 'background' ? 'Made from a photo' : undefined
    default:
      return undefined
  }
}

/** The words after a filled well's name: how the picture came to be, or that it is the plain ground the studio makes in the brand's color. */
export const wellFacts = (asset: Pick<Asset, 'kind' | 'provenance' | 'cutout'>, plain: boolean): string | undefined =>
  plain ? "Plain, in the brand's color" : pictureOrigin(asset)

/** What a creative of a product with both pictures says about its layers; nothing when the product does not have both. */
export const layersLine = (media: ProductMedia | undefined): string | undefined =>
  media?.productAssetId && media.backdropAssetId ? 'Two layers in every creative' : undefined

/** Which well a waiting picture would go to: a cut-out is a product picture, a background is a backdrop, and any other is a flat picture. */
export const wellOfCandidate = (asset: Pick<Asset, 'kind'>): Well | 'flat' =>
  matchesPurpose(asset, 'product') ? 'product' : matchesPurpose(asset, 'background') ? 'backdrop' : 'flat'

/** The title of a picture-making job of the history: generateModel's, so the campaign file names the same jobs in the same words. */
export { pictureJobTitle } from './generateModel'

/** The products whose hero is in a state, in the brief's order. */
export const productsWith = (
  heroes: Readonly<Record<string, HeroState>>,
  ids: readonly string[],
  state: HeroState
): string[] => ids.filter((id) => heroes[id] === state)

/** One outcome of a production: what happened, how many, and (for the worst) where to go next. */
export interface Outcome {
  kind: 'failed' | 'blocked' | 'created'
  count: number
  /** The sentence beside the count: "created", "blocked: Citrus uses a stand-in". */
  text: string
}

/** "Citrus Sparkling Water uses a stand-in", "2 products use stand-ins". */
export function standInSentence(names: readonly string[]): string {
  if (names.length === 1) return names[0] + ' uses a stand-in'
  return names.length + ' products use stand-ins'
}

/**
 * What a finished production says, the worst first: creatives that could not be laid out, creatives that were
 * created but cannot be approved (a stand-in picture is the one cause the studio names for a product), then the
 * creatives that were created. An outcome with a count of zero is left out. `standIns` are the names of the products whose
 * hero is a stand-in now.
 */
export function produceOutcomes(result: Job['result'], standIns: readonly string[]): Outcome[] {
  const r = produceResult(result)
  if (!r) return []
  const out: Outcome[] = []
  if (r.failed > 0) out.push({ kind: 'failed', count: r.failed, text: 'could not be laid out' })
  if (r.blocked > 0)
    out.push({
      kind: 'blocked',
      count: r.blocked,
      text: standIns.length > 0 ? 'to fix: ' + standInSentence(standIns) : 'to fix'
    })
  if (r.built > 0) out.push({ kind: 'created', count: r.built, text: 'created' })
  return out
}

/** The pictures of the Library tab: the one in use first, then this product's, then the rest, each group newest first as the studio sent it. */
export function libraryOrder(assets: readonly Asset[], productId: string, heroAssetId: string | undefined): Asset[] {
  const rank = (a: Asset): number => (a.id === heroAssetId ? 0 : a.productId === productId ? 1 : 2)
  return assets
    .map((a, i) => ({ a, i }))
    .sort((x, y) => rank(x.a) - rank(y.a) || x.i - y.i)
    .map((x) => x.a)
}

/** What a person can choose as the backdrop: the kinds the studio accepts there (a cut-out is never one). */
export const BACKDROP_KINDS: readonly AssetKind[] = ['background', 'hero', 'lifestyle', 'packshot']

/** Whether a picture is a cut-out the studio can use as the product as it is: it was cut out, and the studio kept where the product stood. */
export const isCutOut = (asset: Pick<Asset, 'kind' | 'cutout'>): boolean =>
  asset.kind === 'cutout' && asset.cutout !== undefined

/**
 * The pictures of a well's Library part. The backdrop lists the pictures that are not cut-outs. The product lists the pictures that are already cut out first
 * and then the others (the studio cuts the product out of one of those when it is chosen). Inside each group the order is libraryOrder's.
 */
export function wellLibrary(
  assets: readonly Asset[],
  well: Well,
  productId: string,
  currentId: string | undefined
): Asset[] {
  const kinds = well === 'backdrop' ? BACKDROP_KINDS : PRODUCT_IMAGE_KINDS
  const fitting = assets.filter((a) => kinds.includes(a.kind))
  if (well === 'backdrop') return libraryOrder(fitting, productId, currentId)
  return [
    ...libraryOrder(fitting.filter(isCutOut), productId, currentId),
    ...libraryOrder(
      fitting.filter((a) => !isCutOut(a)),
      productId,
      currentId
    )
  ]
}

/** What a library picture's kind is called on this screen: the "hero" kind is a flat picture here. */
export const libraryKindLabel = (kind: AssetKind): string =>
  kind === 'hero' ? 'Flat picture' : kind === 'cutout' ? 'Cut-out' : KIND_LABELS[kind]

/** What a changed hero picture does to the creatives that use it; nothing is said when none uses it. */
export function reviewAgainLine(creatives: number | undefined): string | undefined {
  if (creatives === undefined || creatives <= 0) return undefined
  return creatives === 1 ? '1 creative needs review again.' : creatives + ' creatives need review again.'
}
