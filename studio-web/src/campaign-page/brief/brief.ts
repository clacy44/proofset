/*
 * The guided brief form's model: the form state, its mapping to and from the API's shapes, and the rules the form
 * applies on its own. Pure functions; the form and its tests share them.
 */
import type {
  BrandView,
  BriefFields,
  Campaign,
  CampaignCopy,
  CreateCampaignRequest,
  DesignMode,
  Product,
  ProductMedia
} from '../../api/types'
import { BASE_LANGUAGE, canonicalTag, LANGUAGE_TAG_PATTERN } from '../../shared/languages'
import { isRightToLeft, languageOptions, likelyLocaleFor, regionName, regionOptions } from '../../shared/languageList'
import { numberedName, slugify, uniqueId } from '../../campaigns/list'

export interface ProductDraft extends Product {
  /** A stable key for the list; not part of the API. */
  key: string
  /** The identifier is fixed once the product has been saved with it; before that it follows the name. */
  idLocked: boolean
}

export interface CopyDraft {
  eyebrow: string
  subheadline: string
  cta: string
  legal: string
  badge: string[]
  legalRequired: boolean
  /** The fields of this language that Gemini wrote and no person has confirmed or edited since (see translation.ts). Absent when there are none. */
  machineTranslated?: string[]
}

export interface BriefDraft {
  name: string
  id: string
  brandId: string
  objective: string
  region: string
  locale: string
  audience: string
  /** The headline in English: the brief's message. */
  message: string
  translations: Record<string, string>
  products: ProductDraft[]
  copy: Record<string, CopyDraft>
  media: Record<string, ProductMedia>
  templateId: string
  formatIds: string[]
  /** Who designs the creatives. Left out on the page of a campaign that does not exist yet until the person chooses: the form then says "ai" while the model can be used. */
  designMode?: DesignMode
  /** One line for the model; blank when there is none (it is then not sent). */
  designDirection: string
}

export const EMPTY_COPY: CopyDraft = {
  eyebrow: '',
  subheadline: '',
  cta: '',
  legal: '',
  badge: [],
  legalRequired: false
}

/** Advisory lengths: the counts beside the fields. The layout engine, not the form, decides what fits. */
export const COPY_LIMITS = {
  eyebrow: 26,
  headline: 40,
  subheadline: 80,
  cta: 18,
  legal: 120,
  badgeLine: 24,
  badgeLines: 3
} as const

const sameTag = (a: string, b: string): boolean => a.toLowerCase() === b.toLowerCase()

/** Whether a tag is the base language itself ("en"); an English variant such as "en-GB" is a language of its own. */
export const isBaseLanguage = (tag: string): boolean => sameTag(tag, BASE_LANGUAGE)

/** Whether a locale is in the English language, whatever its region: the pipeline's market rule (a market in English adds no language). */
export const isEnglish = (locale: string): boolean => locale.split('-')[0]!.toLowerCase() === BASE_LANGUAGE

/**
 * The languages a brief is made in: the base language first, then the market's language (when it is not English), then every
 * key of `translations`, then every key of `copy`, none twice (case aside). Copy is written for these.
 */
export function formLocales(d: Pick<BriefDraft, 'locale' | 'translations' | 'copy'>): string[] {
  const out: string[] = [BASE_LANGUAGE]
  const add = (tag: string) => {
    if (tag.trim() !== '' && !isBaseLanguage(tag) && !out.some((t) => sameTag(t, tag))) out.push(tag)
  }
  if (!isEnglish(d.locale)) add(d.locale)
  for (const tag of Object.keys(d.translations)) add(tag)
  for (const tag of Object.keys(d.copy)) add(tag)
  return out
}

/** The headline of a language: the brief's message for the base language, its translation for another one ("" when it has none). */
export const headlineOf = (d: Pick<BriefDraft, 'message' | 'translations'>, tag: string): string =>
  isBaseLanguage(tag) ? d.message : (d.translations[tag] ?? '')

/** An empty copy for one language; its own badge list, so no two languages share one. */
export const emptyCopy = (): CopyDraft => ({ ...EMPTY_COPY, badge: [] })

/**
 * Sets the headline of a language. A language other than the base one also gets its copy entry, so it stays one of the
 * campaign's languages when the headline is cleared (an empty translation is not saved).
 */
export function withHeadline(d: BriefDraft, tag: string, text: string): BriefDraft {
  if (isBaseLanguage(tag)) return { ...d, message: text }
  return {
    ...d,
    translations: { ...d.translations, [tag]: text },
    copy: tag in d.copy ? d.copy : { ...d.copy, [tag]: emptyCopy() }
  }
}

const COPY_TEXT_FIELDS = ['eyebrow', 'subheadline', 'cta', 'legal'] as const

/** Whether a language holds any words: a headline, or a line of its copy. Removing such a language asks first. */
export function languageHasText(d: BriefDraft, tag: string): boolean {
  if (headlineOf(d, tag).trim() !== '') return true
  const copy = d.copy[tag]
  return (
    copy !== undefined &&
    (COPY_TEXT_FIELDS.some((f) => copy[f].trim() !== '') || copy.badge.some((l) => l.trim() !== ''))
  )
}

/**
 * Adds a language to the campaign: an empty copy entry for it, and the market's language when the campaign has none yet and the
 * language is not an English one. The same tag twice, or the base language, changes nothing.
 */
export function addLanguage(d: BriefDraft, tag: string): BriefDraft {
  const text = tag.trim()
  if (text === '' || formLocales(d).some((t) => sameTag(t, text))) return d
  const needsMarketLanguage = d.locale.trim() === '' || isEnglish(d.locale)
  return {
    ...d,
    locale: needsMarketLanguage && !isEnglish(text) ? text : d.locale,
    copy: { ...d.copy, [text]: emptyCopy() }
  }
}

/**
 * Removes a language and everything written in it. When it was the market's language, the market language moves to the next
 * language of the campaign that is not English, or back to the base language.
 */
export function removeLanguage(d: BriefDraft, tag: string): BriefDraft {
  if (isBaseLanguage(tag)) return d
  const keep = <T>(m: Record<string, T>): Record<string, T> =>
    Object.fromEntries(Object.entries(m).filter(([k]) => !sameTag(k, tag)))
  const rest: BriefDraft = { ...d, translations: keep(d.translations), copy: keep(d.copy) }
  if (!sameTag(d.locale, tag)) return rest
  return { ...rest, locale: formLocales({ ...rest, locale: '' }).find((t) => !isEnglish(t)) ?? BASE_LANGUAGE }
}

let regions: { code: string; name: string }[] | undefined

/** Every country or region by name (made once). */
export const allRegions = (): { code: string; name: string }[] => (regions ??= regionOptions())

/** The region a text names, ignoring case and the space round it. */
export function regionNamed(text: string): { code: string; name: string } | undefined {
  const wanted = text.trim().toLowerCase()
  return wanted === '' ? undefined : allRegions().find((r) => r.name.toLowerCase() === wanted)
}

/**
 * Words the market as typed: any text is a market. A name that is a country is written as the platform names it, and, when the
 * campaign has no other language yet, proposes the language that country most likely speaks as the market's language.
 * `from` is the market the draft had before the person started typing in the box, because the box writes the region on every key.
 * That market's proposed language is dropped when it holds no words, and English never is.
 */
export function chooseMarket(d: BriefDraft, text: string, from: string = d.region): BriefDraft {
  const found = regionNamed(text)
  const proposal = found ? likelyLocaleFor(found.code) : undefined
  const region = found?.name ?? text
  const previous = sameMarket(from, region) ? undefined : proposedBy(d, from)
  const left = previous === undefined || holdsWords(d, previous) ? d : removeLanguage(d, previous)
  const alone = formLocales(left).length === 1
  const next = { ...left, region, ...(alone && proposal ? { locale: proposal } : {}) }
  // A market whose proposal stayed (it holds words) still proposes its own language beside it.
  return !alone && previous !== undefined && proposal !== undefined && !isEnglish(proposal)
    ? addLanguage(next, proposal)
    : next
}

/** The language of the market the draft names, when it names a country the platform knows. */
export function marketLanguage(d: Pick<BriefDraft, 'region'>): string | undefined {
  const found = regionNamed(d.region)
  return found ? likelyLocaleFor(found.code) : undefined
}

/** Whether two texts name the same market: the same country, or else the same text ignoring case and the space round it. */
export function sameMarket(a: string, b: string): boolean {
  const x = regionNamed(a),
    y = regionNamed(b)
  return x && y ? x.code === y.code : a.trim().toLowerCase() === b.trim().toLowerCase()
}

/** The language of a market as the draft has it, when that language is not English. */
function proposedBy(d: BriefDraft, market: string): string | undefined {
  const proposal = marketLanguage({ region: market })
  return proposal === undefined || isEnglish(proposal) ? undefined : formLocales(d).find((t) => sameTag(t, proposal))
}

/** Whether a language holds words under any key the tag matches, whatever the key's case. */
const holdsWords = (d: BriefDraft, tag: string): boolean =>
  [tag, ...Object.keys(d.translations), ...Object.keys(d.copy)].some((k) => sameTag(k, tag) && languageHasText(d, k))

/** How a search compares text: ignoring case and accents. */
const plain = (s: string): string =>
  s
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()

/**
 * The items whose name contains every word of the search (case and accents aside). An item whose `extra` text is the search itself comes
 * first, then names that start with it. All of them for an empty search.
 */
export function searchByName<T extends { name: string }>(
  items: readonly T[],
  query: string,
  extra: (item: T) => string = () => ''
): T[] {
  const words = plain(query).split(/\s+/).filter(Boolean)
  if (words.length === 0) return [...items]
  const first = words[0]!
  const hits = items.filter((i) => {
    const hay = plain(i.name) + ' ' + plain(extra(i))
    return words.every((w) => hay.includes(w))
  })
  const whole = words.join(' ')
  const rank = (i: T) => (plain(extra(i)) === whole ? 0 : plain(i.name).startsWith(first) ? 1 : 2)
  return hits
    .map((item, at) => ({ item, at }))
    .sort((a, b) => rank(a.item) - rank(b.item) || a.at - b.at)
    .map((x) => x.item)
}

/** The language a typed text names as a tag the list does not have ("fr-CA"), when it is a well-formed one, left to right and not in the campaign. */
export function typedLanguage(text: string, have: readonly string[]): string | undefined {
  const t = text.trim()
  if (!LANGUAGE_TAG_PATTERN.test(t)) return undefined
  const tag = canonicalTag(t)
  if (
    !tag ||
    isRightToLeft(tag) ||
    have.some((h) => sameTag(h, tag!)) ||
    languageOptions().some((o) => sameTag(o.tag, tag!))
  )
    return undefined
  return tag
}

/** What "Add language" offers: every language the campaign does not have, the market's most likely language first. */
export function addableLanguages(d: BriefDraft): { tag: string; name: string }[] {
  const options = languageOptions(formLocales(d))
  const likely = marketLanguage(d)
  const at = likely === undefined ? -1 : options.findIndex((o) => sameTag(o.tag, likely))
  return at > 0 ? [options[at]!, ...options.slice(0, at), ...options.slice(at + 1)] : options
}

let counter = 0
const nextKey = () => 'p' + ++counter

export function productDraft(p: Product, idLocked: boolean): ProductDraft {
  return { ...p, key: nextKey(), idLocked }
}

function copyDraft(c: CampaignCopy | undefined): CopyDraft {
  return {
    eyebrow: c?.eyebrow ?? '',
    subheadline: c?.subheadline ?? '',
    cta: c?.cta ?? '',
    legal: c?.legal ?? '',
    badge: [...(c?.badge ?? [])],
    legalRequired: c?.legalRequired ?? false,
    ...(c?.machineTranslated?.length ? { machineTranslated: [...c.machineTranslated] } : {})
  }
}

export function draftFromCampaign(c: Campaign): BriefDraft {
  return {
    name: c.name,
    id: c.id,
    brandId: c.brandId,
    objective: c.objective,
    region: c.brief.market.region,
    locale: c.brief.market.locale,
    audience: c.brief.audience,
    message: c.brief.message,
    translations: { ...c.brief.translations },
    products: c.brief.products.map((p) => productDraft(p, true)),
    copy: Object.fromEntries(Object.entries(c.copy).map(([l, v]) => [l, copyDraft(v)])),
    media: structuredClone(c.media),
    templateId: c.templateId,
    formatIds: [...c.formatIds],
    designMode: c.designMode ?? 'standard',
    designDirection: c.designDirection ?? ''
  }
}

/** A blank brief: no market, English only. A new campaign starts from {@link startingDraft}, never from this. */
export function emptyDraft(brandId: string, templateId: string, formatIds: string[]): BriefDraft {
  return {
    name: '',
    id: '',
    brandId,
    objective: '',
    region: '',
    locale: BASE_LANGUAGE,
    audience: '',
    message: '',
    translations: {},
    products: [],
    copy: {},
    media: {},
    templateId,
    formatIds,
    designDirection: ''
  }
}

// ---------------------------------------------------------------- a new campaign starts filled in

/** The region a new campaign starts in when its brand has no earlier campaign to start from. */
export const DEFAULT_REGION_CODE = 'US'
export const DEFAULT_AUDIENCE = 'Adults 25 to 44 who shop online'
const PRODUCT_ORDINALS = ['first', 'second'] as const

/** The name a product starts with, numbered when the campaign already has one of that name. */
export const NEW_PRODUCT_NAME = 'New product'

/** The name a product has while it is still the one it started with: "New product", or "New product 2". */
const STARTING_NAME = new RegExp('^' + NEW_PRODUCT_NAME + '( \\d+)?$')

/** A product added to the brief: a name and a sentence to replace, no picture. */
export function newProduct(existing: readonly ProductDraft[], brandName: string | undefined): ProductDraft {
  const name = numberedName(
    NEW_PRODUCT_NAME,
    existing.map((p) => p.name)
  )
  return productDraft(
    {
      id: '',
      name,
      description: brandName?.trim() ? 'A new product from ' + brandName.trim() + '.' : 'A new product.'
    },
    false
  )
}

export interface StartInput {
  /** Absent only while no brand kit exists at all. */
  brand: BrandView | undefined
  /** The first design the studio lists, and the sizes it makes by default: what a brief with nothing to start from has. */
  templateId: string
  formatIds: readonly string[]
  /** Every design and size the studio lists now: an earlier campaign's choice is kept only where it is still there. */
  templateIds: readonly string[]
  knownFormatIds: readonly string[]
  /** The brand's most recently changed campaign, when it has one. */
  earlier?: Campaign
  /** The names of the campaigns that exist, so the new name is fresh. */
  takenNames: readonly string[]
}

export interface Start {
  draft: BriefDraft
  /** The name of the campaign the values came from; absent when they are the studio's own. */
  from?: string
}

/** The brand kit a new campaign starts with: the kit of the most recently changed campaign that still exists, else the first (the only one, when there is one). */
export function startingBrandId(brandIds: readonly string[], recentFirst: readonly string[]): string {
  return recentFirst.find((id) => brandIds.includes(id)) ?? brandIds[0] ?? ''
}

/** The kit's first approved line that fits a headline, else a sentence of the brand's. */
function firstHeadline(brand: BrandView | undefined): string {
  const line = brand?.meta.approvedMessaging
    .map((l) => l.trim())
    .find((l) => l !== '' && l.length <= COPY_LIMITS.headline)
  return line ?? 'Something new from ' + (brand?.brand.name ?? 'Your brand')
}

/** Products the brief can be created with: named, described, and at least two of them. */
const completeProducts = (products: readonly Product[]): boolean =>
  products.length >= 2 && products.every((p) => p.name.trim() !== '' && p.description.trim() !== '')

/**
 * A new campaign's first values: all valid, so it can be created as it stands. With an earlier campaign of the brand, its market,
 * languages, audience, products with their pictures, copy, direction and sizes (a value it lacks is the studio's own); a fresh
 * name either way. Who designs is left unset, so the model designs while it can be used.
 */
export function startingDraft(i: StartInput): Start {
  const brand = i.brand?.brand.name ?? 'Your brand'
  const e = i.earlier
  const home = regionName(DEFAULT_REGION_CODE)
  const fallbackProducts: Product[] = PRODUCT_ORDINALS.map((ordinal, n) => ({
    id: '',
    name: brand + ' product ' + (n + 1),
    description: 'A ' + ordinal + ' product from ' + brand + '.'
  }))
  const own = e !== undefined && completeProducts(e.brief.products)
  const synced = syncProductIds((own ? e.brief.products : fallbackProducts).map((p) => productDraft(p, false)))
  // An earlier campaign's pictures follow its products to their new identifiers.
  const media: Record<string, ProductMedia> = {}
  if (own)
    e.brief.products.forEach((p, n) => {
      const m = e.media[p.id]
      const id = synced[n]?.id
      if (m && id) media[id] = structuredClone(m)
    })
  const formatIds = e ? e.formatIds.filter((f) => i.knownFormatIds.includes(f)) : []
  const hasMarket = e !== undefined && e.brief.market.region.trim() !== '' && e.brief.market.locale.trim() !== ''
  const draft: BriefDraft = {
    name: numberedName(brand + ' campaign', i.takenNames),
    id: '',
    brandId: i.brand?.id ?? '',
    objective: '',
    region: hasMarket ? e.brief.market.region : home,
    locale: hasMarket ? e.brief.market.locale : (likelyLocaleFor(DEFAULT_REGION_CODE) ?? BASE_LANGUAGE),
    audience: e && e.brief.audience.trim() !== '' ? e.brief.audience : DEFAULT_AUDIENCE,
    message: e && e.brief.message.trim() !== '' ? e.brief.message : firstHeadline(i.brand),
    translations: e ? { ...e.brief.translations } : {},
    products: synced,
    copy: e ? Object.fromEntries(Object.entries(e.copy).map(([l, v]) => [l, copyDraft(v)])) : {},
    media,
    templateId: e && i.templateIds.includes(e.templateId) ? e.templateId : i.templateId,
    formatIds: formatIds.length > 0 ? formatIds : [...i.formatIds],
    designDirection: e?.designDirection ?? ''
  }
  return e ? { draft, from: e.name } : { draft }
}

const sameProducts = (a: BriefDraft, b: BriefDraft): boolean =>
  a.products.length === b.products.length &&
  a.products.every((p, n) => p.name === b.products[n]!.name && p.description === b.products[n]!.description) &&
  JSON.stringify(a.media) === JSON.stringify(b.media)
const sameList = (a: readonly string[], b: readonly string[]): boolean =>
  a.length === b.length && a.every((x, n) => x === b[n])

/**
 * The brief after its brand kit changed. `was` is what the old kit's starting values were and `now` what the new kit's are: every value
 * the person left as it was is replaced by the new one, every value they changed stays. Pictures belong to the kit they were chosen
 * from, so products the person changed keep their words and lose their pictures.
 */
export function rebase(current: BriefDraft, was: BriefDraft, now: BriefDraft): BriefDraft {
  const untouched = {
    name: current.name === was.name,
    market: current.region === was.region && current.locale === was.locale,
    audience: current.audience === was.audience,
    products: sameProducts(current, was),
    words:
      current.message === was.message &&
      JSON.stringify(current.translations) === JSON.stringify(was.translations) &&
      JSON.stringify(current.copy) === JSON.stringify(was.copy),
    design:
      current.templateId === was.templateId &&
      current.designMode === was.designMode &&
      current.designDirection === was.designDirection &&
      sameList(current.formatIds, was.formatIds)
  }
  return {
    ...current,
    ...(untouched.name ? { name: now.name } : {}),
    ...(untouched.market ? { region: now.region, locale: now.locale } : {}),
    ...(untouched.audience ? { audience: now.audience } : {}),
    ...(untouched.products ? { products: now.products, media: now.media } : { media: {} }),
    ...(untouched.words ? { message: now.message, translations: now.translations, copy: now.copy } : {}),
    ...(untouched.design
      ? {
          templateId: now.templateId,
          formatIds: now.formatIds,
          designMode: now.designMode,
          designDirection: now.designDirection
        }
      : {})
  }
}

/** Gives every product whose identifier is not yet fixed an identifier from its name, unique among the others. */
export function syncProductIds(products: readonly ProductDraft[]): ProductDraft[] {
  const taken = new Set(products.filter((p) => p.idLocked).map((p) => p.id))
  return products.map((p) => {
    if (p.idLocked) return p
    const id = uniqueId(slugify(p.name) || 'product', taken)
    taken.add(id)
    return p.id === id ? p : { ...p, id }
  })
}

/**
 * Replaces the product list. An identifier that follows the name changes as the name is typed, so the product's chosen
 * images follow it to the new identifier instead of being left behind.
 */
export function applyProducts(d: BriefDraft, next: readonly ProductDraft[]): BriefDraft {
  const products = syncProductIds(next)
  const media: Record<string, ProductMedia> = {}
  const before = new Map(d.products.map((p) => [p.key, p.id]))
  for (const p of products) {
    const old = before.get(p.key)
    const m = d.media[old ?? p.id] ?? d.media[p.id]
    if (m) media[p.id] = m
  }
  return { ...d, products, media }
}

/** A product the server can hold: it has a name, or it was saved before (and so has an identifier already). */
export const canSave = (p: ProductDraft): boolean => p.idLocked || p.name.trim() !== ''

/** What an autosave may send: every product that can be saved. A product with no name yet stays on the screen until it has one. */
export function savable(d: BriefDraft): BriefDraft {
  return { ...d, products: d.products.filter(canSave) }
}

/** The products an autosave cannot send yet: they have no name. */
export const unsavedProducts = (d: BriefDraft): ProductDraft[] => d.products.filter((p) => !canSave(p))

/**
 * Fixes the identifier of every product about to be saved for the first time, so it no longer follows the name while the
 * name is still being typed. Returns the same draft when there is nothing to fix.
 */
export function lockForSave(d: BriefDraft): BriefDraft {
  const locks = (p: ProductDraft): boolean =>
    !p.idLocked && p.name.trim() !== '' && !(STARTING_NAME.test(p.name.trim()) && d.media[p.id] === undefined)
  if (!d.products.some(locks)) return d
  const synced = syncProductIds(d.products)
  return { ...d, products: synced.map((p) => (locks(p) ? { ...p, idLocked: true } : p)) }
}

export type SaveKind = 'saved' | 'dirty' | 'saving' | 'failed' | 'conflict'

/** The words beside "Creative brief". "Not saved yet" while a product cannot be saved; "saved" is never said while something is left out. */
export function saveWords(kind: SaveKind, unsaved: number): string {
  if (kind === 'saving') return 'Saving'
  if (kind === 'failed' || kind === 'conflict') return 'Not saved'
  if (unsaved > 0) return 'Not saved yet'
  return kind === 'dirty' ? 'Changes not saved yet' : 'All changes saved'
}

function briefFields(d: BriefDraft): BriefFields {
  const translations: Record<string, string> = {}
  for (const [loc, text] of Object.entries(d.translations)) if (text.trim() !== '') translations[loc] = text
  return {
    market: { region: d.region, locale: d.locale },
    audience: d.audience,
    message: d.message,
    translations,
    products: d.products.map((p) => ({ id: p.id, name: p.name, description: p.description }))
  }
}

/** An empty field is left out, as the server omits a null. */
const orUndefined = (s: string): string | undefined => (s.trim() === '' ? undefined : s)

function copyFields(c: CopyDraft): CampaignCopy {
  return {
    eyebrow: orUndefined(c.eyebrow),
    subheadline: orUndefined(c.subheadline),
    cta: orUndefined(c.cta),
    legal: orUndefined(c.legal),
    badge: c.badge.map((l) => l.trim()).filter(Boolean),
    legalRequired: c.legalRequired,
    // The mark goes to the studio only while it holds; none is left out, and the studio reads that as none.
    ...(c.machineTranslated?.length ? { machineTranslated: [...c.machineTranslated] } : {})
  }
}

/** Every picture a product can have chosen. The form owns none of them; each one is kept as the server sent it. */
const MEDIA_FIELDS = ['heroAssetId', 'referenceAssetId', 'productAssetId', 'backdropAssetId'] as const

/** Media of products still in the brief; a choice with no image left is dropped. A product and its backdrop are kept with the hero, or saving the brief would turn the creatives back into one photograph. */
function mediaFields(d: BriefDraft): Record<string, ProductMedia> {
  const out: Record<string, ProductMedia> = {}
  for (const p of d.products) {
    const m = d.media[p.id]
    if (!m) continue
    const kept: ProductMedia = {}
    for (const field of MEDIA_FIELDS) if (m[field]) kept[field] = m[field]
    if (Object.keys(kept).length > 0) out[p.id] = kept
  }
  return out
}

function copyMap(d: BriefDraft): Record<string, CampaignCopy> {
  const out: Record<string, CampaignCopy> = {}
  for (const [loc, c] of Object.entries(d.copy)) out[loc] = copyFields(c)
  return out
}

/** The body of POST /api/campaigns. */
export function toCreateRequest(d: BriefDraft): CreateCampaignRequest {
  return {
    id: d.id,
    name: d.name.trim(),
    brandId: d.brandId,
    brief: briefFields(d),
    objective: d.objective,
    templateId: d.templateId,
    formatIds: d.formatIds,
    copy: copyMap(d),
    media: mediaFields(d),
    designMode: d.designMode ?? 'standard',
    designDirection: orUndefined(d.designDirection.trim())
  }
}

/** The campaign to send with PUT: the one the server last sent, with everything the form owns replaced. */
export function toCampaign(base: Campaign, d: BriefDraft): Campaign {
  return {
    ...base,
    name: d.name.trim(),
    objective: d.objective,
    brief: briefFields(d),
    templateId: d.templateId,
    formatIds: d.formatIds,
    copy: copyMap(d),
    media: mediaFields(d),
    designMode: d.designMode ?? base.designMode ?? 'standard',
    // A blank line is no direction: the studio drops it (the field is left out, as a null is).
    designDirection: orUndefined(d.designDirection.trim())
  }
}

// ---------------------------------------------------------------- the legal pre-check

const escapeRegex = (s: string): string => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')

/** The prohibited words a text uses, whole words only and ignoring case, as the server's legal check reads them. */
export function findProhibited(text: string, words: readonly string[]): string[] {
  const hits: string[] = []
  for (const w of words) {
    const word = w.trim()
    if (!word) continue
    const re = new RegExp('(?<![\\p{L}\\p{N}])' + escapeRegex(word) + '(?![\\p{L}\\p{N}])', 'iu')
    if (re.test(text) && !hits.includes(word)) hits.push(word)
  }
  return hits
}

/** Prohibited words for a locale: the brand's general list plus the list kept for exactly that locale, as the server's legal check reads them. */
export function wordsForLocale(
  brand: { prohibitedWords: string[]; prohibitedWordsByLocale: Record<string, string[]> },
  locale: string
): string[] {
  const own = brand.prohibitedWordsByLocale[locale] ?? []
  return [...brand.prohibitedWords, ...own]
}

/** "Words to avoid: guaranteed, free": what a field says about the prohibited words it uses. It is advice: the brief still saves. */
export const avoidWordsLine = (hits: readonly string[]): string => 'Words to avoid: ' + hits.join(', ')

/** Every text of the copy written for one language: the headline, the supporting line, the eyebrow, the button text, the badge lines and the legal line. */
export function copyTexts(d: BriefDraft, locale: string): string[] {
  const own = d.copy[locale] ?? EMPTY_COPY
  const headline = headlineOf(d, locale)
  return [headline, own.subheadline, own.eyebrow, own.cta, own.badge.join('\n'), own.legal]
}

/** The prohibited words the copy uses in any of its languages, each once, in the order they are found. Nothing is flagged without a brand kit to read them from. */
export function avoidedWords(
  d: BriefDraft,
  brand: { prohibitedWords: string[]; prohibitedWordsByLocale: Record<string, string[]> } | undefined
): string[] {
  if (!brand) return []
  const found: string[] = []
  for (const locale of formLocales(d)) {
    const words = wordsForLocale(brand, locale)
    for (const text of copyTexts(d, locale))
      for (const hit of findProhibited(text, words)) if (!found.includes(hit)) found.push(hit)
  }
  return found
}

/**
 * What a saved brief took away, in the studio's own numbers: how many approvals counted before the save and how many count in the
 * studio's answer to it. Nothing (undefined) when none went; never a number the studio did not give.
 */
export function approvalsResetWords(before: number, after: number): string | undefined {
  const lost = before - after
  return lost > 0 ? lost + (lost === 1 ? ' approval reset' : ' approvals reset') : undefined
}

// ---------------------------------------------------------------- how far a new brief has got

export type PartKey = 'campaign' | 'brand' | 'products' | 'copy' | 'template'
export const PART_ORDER: readonly PartKey[] = ['campaign', 'brand', 'products', 'copy', 'template']

export interface PartState {
  key: PartKey
  done: boolean
}

export function partStates(d: BriefDraft, templateChosen: boolean): PartState[] {
  const productsOk = d.products.length >= 2 && d.products.every((p) => p.name.trim() && p.description.trim())
  const done: Record<PartKey, boolean> = {
    campaign: d.name.trim() !== '' && d.audience.trim() !== '' && d.region.trim() !== '' && d.locale.trim() !== '',
    brand: d.brandId !== '',
    products: productsOk,
    copy: d.message.trim() !== '',
    template: templateChosen
  }
  return PART_ORDER.map((key) => ({ key, done: done[key] }))
}

export const firstOpenPart = (parts: readonly PartState[]): PartKey | undefined => parts.find((p) => !p.done)?.key
