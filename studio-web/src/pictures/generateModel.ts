/*
 * The logic of generating pictures and producing a campaign, as pure functions: no fetching, no rendering.
 *
 * Everything shown comes from what the server reported (contract G.2 and H.1): the providers and what each can
 * take, the prompt it composed, the events of a job, the assets it saved, the jobs it holds. Where a rule of the
 * contract is applied here (the placeholder makes one picture), the sentence says why.
 */
import { isApiError } from '../api/http'
import type {
  AcceptAssetRequest,
  Asset,
  GenerateHeroRequest,
  GeneratePurpose,
  ImageLayer,
  Job,
  JobEvent,
  JobKind,
  JobStatus,
  JobSummary,
  JsonValue,
  ProviderInfo,
  PromptSuggestion
} from '../api/types'
import { errorText } from '../shared/errors'
import { elapsedMs, formatElapsed } from '../jobs/jobView'

// ---------------------------------------------------------------- shapes and count

export type Shape = '1:1' | '9:16' | '16:9'

export interface ShapeChoice {
  value: Shape
  label: string
  /** What the shape is for, in a few words. */
  detail: string
}

export const SHAPES: readonly ShapeChoice[] = [
  { value: '1:1', label: 'Square', detail: '1:1, feeds and most sizes' },
  { value: '9:16', label: 'Tall', detail: '9:16, stories and skyscrapers' },
  { value: '16:9', label: 'Wide', detail: '16:9, banners and covers' }
]

/** The shape whose proportions are closest to a box (contract C.9: the smallest difference of logarithms, a tie goes to the square). */
export function shapeForBox(width: number, height: number): Shape {
  if (!(width > 0) || !(height > 0)) return '1:1'
  const want = Math.log(width / height)
  const ratio: Record<Shape, number> = { '1:1': 1, '9:16': 9 / 16, '16:9': 16 / 9 }
  let best: Shape = '1:1'
  let gap = Math.abs(want - Math.log(ratio['1:1']))
  for (const s of ['9:16', '16:9'] as const) {
    const g = Math.abs(want - Math.log(ratio[s]))
    if (g < gap - 1e-9) {
      best = s
      gap = g
    }
  }
  return best
}

// ---------------------------------------------------------------- purpose

export type Purpose = GeneratePurpose

/** What a picture of this purpose is called on screen, one and several. */
export const PURPOSE_NOUNS: Record<Purpose, { one: string; many: string }> = {
  hero: { one: 'picture', many: 'pictures' },
  background: { one: 'backdrop', many: 'backdrops' },
  product: { one: 'product picture', many: 'product pictures' }
}

/** The words of the toast after a generated picture was added to a creative. */
export const addedWords = (purpose: Purpose): string =>
  purpose === 'background' ? 'Backdrop added.' : purpose === 'product' ? 'Product added.' : 'Picture added.'

/** What the layer made from a generated picture is called in the layers list (not the asset's own long name). */
export const generatedLayerName = (purpose: Purpose): string =>
  purpose === 'background' ? 'Generated backdrop' : purpose === 'product' ? 'Generated product' : 'Generated picture'

/** What a picture of this kind is for when nothing else says: a backdrop for a background, the product alone for a cut-out, a picture for any other. */
const purposeOfKind = (asset: Pick<Asset, 'kind'> | undefined): Purpose =>
  asset?.kind === 'background' ? 'background' : asset?.kind === 'cutout' ? 'product' : 'hero'

/**
 * What the sheet that replaces a layer's picture makes. A layer that follows the campaign's backdrop or product makes that, and
 * the hero makes a picture, whatever the picture shows now; any other layer is read from the kind of its picture.
 */
export function purposeForLayer(layer: Pick<ImageLayer, 'link'>, asset: Pick<Asset, 'kind'> | undefined): Purpose {
  switch (layer.link) {
    case 'backdrop':
      return 'background'
    case 'product':
      return 'product'
    case 'hero':
      return 'hero'
    default:
      return purposeOfKind(asset)
  }
}

/** A candidate belongs to the screen that asks for this purpose: backdrops with backdrops, cut-outs with product pictures, everything else with pictures. */
export const matchesPurpose = (asset: Pick<Asset, 'kind'>, purpose: Purpose): boolean =>
  purposeOfKind(asset) === purpose

/** Whether a job (as the server recorded its request) was asked for this purpose. A request that does not say is a hero picture. */
export const jobHasPurpose = (request: Job['request'] | undefined, purpose: Purpose): boolean =>
  (request?.purpose ?? 'hero') === purpose

/**
 * Whether the purpose can start from a reference photo. A hero picture and a product picture can; a backdrop is made from the
 * description alone, as the sheet that makes one offers no reference photo to send.
 */
export const takesReference = (purpose: Purpose): boolean => purpose === 'hero' || purpose === 'product'

/**
 * Whether "Use the current picture" is offered: only while a picture is being replaced, only for a provider that takes a reference
 * photo, only for a picture or a product (never for a backdrop), and only when there is a picture to use.
 */
export const offersCurrentPicture = (
  provider: Pick<ProviderInfo, 'usesReference'> | undefined,
  purpose: Purpose,
  currentAssetId: string | undefined
): boolean => provider?.usesReference === true && takesReference(purpose) && currentAssetId !== undefined

/** The picture "Use earlier picture" puts back: the hero photograph for a hero picture, and the picture that held the role for a product or a backdrop. */
export const earlierPicture = (
  purpose: Purpose,
  heroAssetId: string | undefined,
  roleAssetId: string | undefined
): string | undefined => (purpose === 'hero' ? heroAssetId : roleAssetId)

/** The shape a new picture starts on: the square for a picture, the shape closest to the artboard for a backdrop that will fill it. */
export const startShape = (purpose: Purpose, artboard: { width: number; height: number }): Shape =>
  purpose === 'background' ? shapeForBox(artboard.width, artboard.height) : '1:1'

/** The words on the button that opens the sheet: what the layer's link says it makes. Other layers say "a picture". */
export function generateButtonLabel(link: ImageLayer['link']): string {
  return link === 'backdrop'
    ? 'Generate a backdrop'
    : link === 'product'
      ? 'Generate the product'
      : 'Generate a picture'
}

/** The title of the sheet: backdrops for the product, the product on its own, or pictures for it. */
export function generateSheetTitle(purpose: Purpose, productName: string): string {
  return purpose === 'background'
    ? 'Backdrops for ' + productName
    : purpose === 'product'
      ? productName + ' on its own'
      : 'Pictures for ' + productName
}

/** What the person is told once a picture is used in this creative only. */
export const hereWords = (purpose: Purpose): string =>
  purpose === 'background'
    ? 'The backdrop is used in this creative only.'
    : purpose === 'product'
      ? 'The product is used in this creative only.'
      : 'The picture is used in this creative only.'

/** Whether a picture made for this purpose is offered for every format of a layer with this link: the hero, the product and the backdrop each have their own place in the campaign. */
export function offersEveryFormat(link: ImageLayer['link'], purpose: Purpose): boolean {
  return (
    (link === 'hero' && purpose === 'hero') ||
    (link === 'product' && purpose === 'product') ||
    (link === 'backdrop' && purpose === 'background')
  )
}

/** What a picture becomes for a product in every format: its hero picture, the product alone, or the picture behind it. */
export type PictureRole = 'hero' | 'product' | 'backdrop'

/** The role a picture made for this purpose takes when it is used for every format. */
export const roleOfPurpose = (purpose: Purpose): PictureRole => (purpose === 'background' ? 'backdrop' : purpose)

/**
 * The body of POST accept for "Use for every format". The hero is asked as it always was ("useAsHeroFor"), so that request is unchanged;
 * the product and the backdrop say what the picture becomes and for which product ("useAs", "forProduct"). The two forms are never sent together.
 */
export function everyFormatRequest(role: PictureRole, campaignId: string, productId: string): AcceptAssetRequest {
  return role === 'hero' ? { campaignId, useAsHeroFor: productId } : { campaignId, useAs: role, forProduct: productId }
}

export const MIN_COUNT = 1
export const MAX_COUNT = 4

export const shapeLabel = (shape: string | undefined): string =>
  SHAPES.find((s) => s.value === shape)?.label ?? shape ?? ''

// ---------------------------------------------------------------- providers

/** The words for a provider id. */
export function providerName(p: Pick<ProviderInfo, 'id' | 'isPlaceholder'> | string | undefined): string {
  const id = typeof p === 'string' ? p : p?.id
  if (!id) return ''
  if (id === 'openai') return 'OpenAI'
  if (id === 'placeholder') return 'Placeholder'
  return id.charAt(0).toUpperCase() + id.slice(1)
}

/** Only the providers that can be used now. */
export const usableProviders = (list: readonly ProviderInfo[]): ProviderInfo[] => list.filter((p) => p.available)

/** A real provider when one is available, else the placeholder; undefined when none is. */
export function defaultProvider(list: readonly ProviderInfo[]): ProviderInfo | undefined {
  const usable = usableProviders(list)
  return usable.find((p) => !p.isPlaceholder) ?? usable[0]
}

/** What the studio answers when the stand-in generator is asked for a product alone: it draws a pattern, so there is nothing to cut out. */
export const STAND_IN_CANNOT_MAKE_PRODUCT =
  'The placeholder draws a pattern, not a product, so it cannot make the product alone. Choose an image provider.'

/**
 * The sentence that says the chosen provider cannot make this purpose, so the panel can say it before Generate is pressed. Only the stand-in
 * generator (the provider the studio reports as a placeholder) is limited, and only for the product alone; the studio reports no list of purposes per provider.
 */
export const cannotMake = (
  provider: Pick<ProviderInfo, 'isPlaceholder'> | undefined,
  purpose: Purpose
): string | undefined =>
  provider?.isPlaceholder === true && purpose === 'product' ? STAND_IN_CANNOT_MAKE_PRODUCT : undefined

/** The providers that are not available, with the server's own reason, so the screen can say why they are missing. */
export const unavailableProviders = (list: readonly ProviderInfo[]): ProviderInfo[] => list.filter((p) => !p.available)

/** The providers of the "Made with" menu: the ones that can be used first, then the ones that are not set up (shown, and not choosable). */
export const providerChoices = (list: readonly ProviderInfo[]): ProviderInfo[] => [
  ...usableProviders(list),
  ...unavailableProviders(list)
]

export interface CountRule {
  /** The number of pictures that will be asked for. */
  count: number
  /** The stepper cannot be moved. */
  fixed: boolean
  /** Why, when it is fixed. */
  reason?: string
}

/** The placeholder draws the same picture every time, so it makes one whatever is asked (contract H.1 step 4). */
export function countRule(provider: ProviderInfo | undefined, wanted: number): CountRule {
  if (provider?.isPlaceholder) return { count: 1, fixed: true, reason: 'The placeholder always makes one picture.' }
  return { count: Math.max(MIN_COUNT, Math.min(MAX_COUNT, Math.round(wanted) || MIN_COUNT)), fixed: false }
}

// ---------------------------------------------------------------- prompt

/** The part of the full prompt the studio always adds: what follows the creative part. Undefined when the two do not line up. */
export function fixedPart(prompt: PromptSuggestion): string | undefined {
  if (!prompt.fullPrompt.startsWith(prompt.creativePrompt)) return undefined
  const rest = prompt.fullPrompt.slice(prompt.creativePrompt.length).trim()
  return rest.length > 0 ? rest : undefined
}

export interface RequestInput {
  productId: string
  shape: Shape
  count: number
  provider: ProviderInfo
  /** What the person wrote; null while they have left the suggestion alone. */
  edited: string | null
  suggestion: PromptSuggestion | undefined
  referenceAssetId: string | undefined
  /** Left out for a hero picture. */
  purpose?: Purpose
}

/**
 * The body of POST generations. The creative prompt is sent only when it differs from the suggestion, so an untouched prompt stays the server's own.
 * "purpose" is sent unless it is hero, so the body of a hero picture is exactly what it always was. A hero picture and a product picture may start
 * from a reference photo (when the provider takes one); a backdrop is made from the description alone.
 */
export function generationRequest(i: RequestInput): GenerateHeroRequest {
  const body: GenerateHeroRequest = {
    productId: i.productId,
    shape: i.shape,
    count: countRule(i.provider, i.count).count,
    provider: i.provider.id
  }
  const text = i.edited?.trim()
  if (text && text !== i.suggestion?.creativePrompt.trim()) body.creativePrompt = text
  const purpose = i.purpose ?? 'hero'
  if (purpose !== 'hero') body.purpose = purpose
  if (takesReference(purpose) && i.provider.usesReference && i.referenceAssetId)
    body.referenceAssetId = i.referenceAssetId
  return body
}

// ---------------------------------------------------------------- events of a generation

const str = (v: JsonValue | undefined): string | undefined => (typeof v === 'string' && v.length > 0 ? v : undefined)
const num = (v: JsonValue | undefined): number | undefined =>
  typeof v === 'number' && Number.isFinite(v) ? v : undefined

/** The assets the job saved as candidates, in the order the events announced them, each once. */
export function savedCandidateIds(events: readonly JobEvent[]): string[] {
  const out: string[] = []
  for (const e of events) {
    if (e.type !== 'candidateSaved') continue
    const id = str(e.data?.assetId)
    if (id && !out.includes(id)) out.push(id)
  }
  return out
}

/** The asset ids of a finished GENERATE_HERO job's result. */
export function resultAssetIds(result: Job['result']): string[] {
  const ids = result?.assetIds
  return Array.isArray(ids) ? ids.filter((x): x is string => typeof x === 'string') : []
}

export interface CallRow {
  seq: number
  provider: string
  model?: string
  shape?: string
  /** Milliseconds the call took, as the server measured them. */
  ms?: number
  ok: boolean
  error?: string
  placeholder: boolean
  withReference: boolean
}

/** One row for each provider call the events report, with the fields the server sent and no others. */
export function providerCalls(events: readonly JobEvent[]): CallRow[] {
  const rows: CallRow[] = []
  for (const e of events) {
    if (e.type !== 'providerCall') continue
    const d = e.data
    rows.push({
      seq: e.seq,
      provider: str(d?.provider) ?? '',
      model: str(d?.model),
      shape: str(d?.shape),
      ms: num(d?.ms),
      ok: d?.ok !== false,
      error: str(d?.error),
      placeholder: d?.placeholder === true,
      withReference: d?.withReference === true
    })
  }
  return rows
}

/** "41 ms" under a second, "21 s" above: the milliseconds the server measured, not rounded to a tenth of a second. */
export function formatMs(ms: number): string {
  return ms < 1000 ? Math.round(ms) + ' ms' : formatElapsed(ms)
}

// ---------------------------------------------------------------- candidates

/** "Gemini, gemini-nano-banana-2.1" for a saved asset, from its provenance; no timing, which is not what a person chooses by. */
export function candidateLine(asset: Asset): string {
  const { provider, model } = asset.provenance
  const parts: string[] = []
  if (provider) parts.push(providerName(provider))
  if (model) parts.push(model)
  return parts.join(', ')
}

/** Newest first, so the pictures made now are above the earlier ones. */
export const newestFirst = (a: Asset, b: Asset): number => Date.parse(b.createdAt) - Date.parse(a.createdAt)

/** The candidates to show: the ones this job saved (in the order announced), then the earlier ones that are still candidates, newest first. */
export function orderCandidates(
  fresh: readonly string[],
  assets: readonly Asset[],
  hidden: ReadonlySet<string>
): { fresh: Asset[]; earlier: Asset[] } {
  const byId = new Map(assets.map((a) => [a.id, a]))
  const live = (a: Asset | undefined): a is Asset => a !== undefined && a.status === 'candidate' && !hidden.has(a.id)
  const first = fresh.map((id) => byId.get(id)).filter(live)
  const taken = new Set(first.map((a) => a.id))
  const earlier = assets.filter((a) => live(a) && !taken.has(a.id)).sort(newestFirst)
  return { fresh: first, earlier }
}

/** How many creatives a server-reported usage list names. */
export function documentCount(usage: readonly { type: string }[]): number {
  return usage.filter((u) => u.type === 'document').length
}

// ---------------------------------------------------------------- jobs

export const JOB_KIND_LABELS: Record<JobKind, string> = {
  generateHero: 'Product pictures',
  produce: 'Creatives created',
  export: 'Export',
  designLayout: 'Redesign'
}

/** A production under way, and one that ended with nothing to report: the action it was, never "created" (ruling G4). */
const PRODUCING_TITLE = 'Creating creatives'
const PRODUCE_ACTION_TITLE = 'Create creatives'

/**
 * What a production is called once it ended (ruling G4): "Creatives created" when it made some, or when the job carries no count
 * (an old one); "No creatives created" when the studio counted none. A count of 0 is the studio's own, never a guess.
 */
export function producedTitle(result: Job['result']): string {
  return produceResult(result)?.built === 0 ? 'No creatives created' : JOB_KIND_LABELS.produce
}

/**
 * The title of a picture-making job: what was made, by the product's name when it is known. The Product pictures history and the campaign
 * file name a job with these words alone. A job from before the screen made two pictures asked for one flat picture (no purpose), and says so.
 */
export function pictureJobTitle(request: Job['request'] | undefined, productName: string): string {
  const name = productName.trim()
  const purpose = request?.purpose
  const what = purpose === 'product' ? 'Product picture' : purpose === 'background' ? 'Backdrop' : 'Flat picture'
  return name ? what + ' for ' + name : what
}

/**
 * The job's kind in plain words, with the product's name when the request names one and the lookup knows it (never its
 * identifier: without a name, no product is named). A production is named by how it stands (ruling G4): "Creating
 * creatives" while it waits or runs; once it failed or was cancelled, "Create creatives" (it made nothing to call
 * "created") unless the studio counted some ("Creatives created") or none ("No creatives created"); once it finished,
 * by what it made (producedTitle).
 */
export function jobTitle(
  job: Pick<Job, 'kind' | 'request'> & { result?: Job['result']; status?: JobStatus },
  productName?: (id: string) => string
): string {
  const product = str(job.request?.productId)
  if (job.kind === 'generateHero')
    return pictureJobTitle(job.request, product && productName ? productName(product) : '')
  if (job.kind === 'produce') {
    if (job.status === 'queued' || job.status === 'running') return PRODUCING_TITLE
    if (job.status === 'failed' || job.status === 'cancelled') {
      const built = produceResult(job.result)?.built
      return built === undefined ? PRODUCE_ACTION_TITLE : producedTitle(job.result)
    }
    return producedTitle(job.result)
  }
  return JOB_KIND_LABELS[job.kind]
}

/** A job's state in one word, the same on the Hero pictures history, the campaign file and the cards ("Finished", as the card's own line says it). */
export function jobStatusLabel(status: JobSummary['status']): string {
  switch (status) {
    case 'queued':
      return 'Waiting'
    case 'running':
      return 'Working'
    case 'succeeded':
      return 'Finished'
    case 'failed':
      return 'Failed'
    case 'cancelled':
      return 'Cancelled'
  }
}

/** What the server's result says about a finished job, in one phrase; undefined when it said nothing usable. */
export function jobOutcome(job: Pick<JobSummary, 'kind' | 'status' | 'result'>): string | undefined {
  if (job.status !== 'succeeded' && job.status !== 'failed') return undefined
  const r = job.result
  if (!r) return undefined
  if (job.kind === 'produce') {
    const done = produceResult(r)
    if (!done) return undefined
    return [
      done.built + ' created',
      done.failed > 0 ? done.failed + ' failed' : '',
      done.blocked > 0 ? done.blocked + ' to fix' : ''
    ]
      .filter(Boolean)
      .join(', ')
  }
  if (job.kind === 'generateHero') {
    const n = resultAssetIds(r).length
    return n + (n === 1 ? ' picture' : ' pictures')
  }
  return undefined
}

/** The duration of a job from its own timestamps; undefined while it has not finished or a stamp is unreadable. */
export function jobDuration(job: Pick<Job, 'createdAt' | 'startedAt' | 'finishedAt'>): string | undefined {
  if (!job.finishedAt) return undefined
  const ms = elapsedMs(job, 0)
  return ms === undefined ? undefined : formatElapsed(ms)
}

/** The sentence under a cancelled job: what the provider may still do. Nothing when no provider was named: the job's own "Cancelled" says all there is. */
export function cancelSentence(job: Pick<Job, 'status' | 'request'>): string | undefined {
  if (job.status !== 'cancelled') return undefined
  const provider = str(job.request?.provider)
  if (provider === 'placeholder') return 'Cancelled. The placeholder calls no provider, so nothing was billed.'
  if (provider)
    return 'Cancelled. A request already sent to the provider may still finish and be billed; its image is discarded.'
  return undefined
}

// ---------------------------------------------------------------- production

/** The result of a finished production, from the job's own result. A job recorded before the studio counted blocked creatives has no count: 0. */
export function produceResult(result: Job['result']): { built: number; failed: number; blocked: number } | undefined {
  const built = num(result?.built)
  const failed = num(result?.failed)
  return built === undefined ? undefined : { built, failed: failed ?? 0, blocked: num(result?.blocked) ?? 0 }
}

export interface Refusal {
  title: string
  message: string
  /** The products with no hero picture, when that is what the studio refused for. */
  productIds?: string[]
  problems?: string[]
}

/** The studio's refusal of a production, in its own words, with a title for what it was. */
export function refusalOf(e: unknown): Refusal {
  if (isApiError(e)) {
    if (e.code === 'no_hero_source')
      return {
        title: 'Some products have no picture',
        message: e.message,
        productIds:
          Array.isArray(e.details?.productIds) && e.details.productIds.length > 0 ? e.details.productIds : undefined
      }
    if (e.code === 'invalid') return { title: 'The brief is not ready', message: e.message, problems: e.problems }
    if (e.code === 'busy') return { title: 'The studio is busy', message: e.message }
    if (e.code === 'forbidden') return { title: 'The studio refused the request', message: e.message }
    return { title: 'Creatives were not created', message: e.message }
  }
  return { title: 'Creatives were not created', message: errorText(e) }
}
