/*
 * TypeScript mirror of the studio's JSON shapes.
 *
 * Source of truth: the studio's Kotlin API: the document model, layout failure and formats, render metrics and checks, pipeline events,
 * the application model, the error envelope and views, the request and response bodies, and the ARCH shape kind.
 *
 * Field names and discriminators are the Kotlin ones. Every Kotlin enum constant is written in lower
 * camel case (CENTER is "center", IN_PRODUCTION is "inProduction"). The Kotlin side encodes defaults and
 * omits nulls, so a field that is nullable in Kotlin is optional here, and a field that has a Kotlin
 * default is always present on what the browser receives.
 */

// ---------------------------------------------------------------- JSON

export type JsonValue = string | number | boolean | null | JsonValue[] | { [key: string]: JsonValue }
export type JsonObject = { [key: string]: JsonValue }

// ---------------------------------------------------------------- style

/** "#RRGGBB", "#RRGGBBAA", or "brand:<token>". */
export type ColorRef = string

export type BrandColorToken = 'primary' | 'secondary' | 'accent' | 'surface' | 'ink' | 'onPrimary' | 'onAccent'

export type ShapeKind = 'rect' | 'ellipse' | 'polygon' | 'arch'
export type ImageFit = 'cover' | 'contain'
export type HAlign = 'left' | 'center' | 'right'
export type VAlign = 'top' | 'middle' | 'bottom'
export type TextTransform = 'none' | 'uppercase'
export type CtaIcon = 'none' | 'arrow' | 'chevron'
export type BadgeShape = 'circle' | 'burst' | 'pill' | 'ribbon'
export type LogoVariant = 'primary' | 'secondary' | 'mark' | 'light' | 'dark'
export type LinkField =
  'eyebrow' | 'headline' | 'subheadline' | 'cta' | 'legal' | 'badge' | 'hero' | 'logo' | 'backdrop' | 'product'

export interface FontRef {
  /** A family in the font registry, or "brand:display" / "brand:text". */
  family: string
  weight: number
  italic: boolean
}

export interface GradientStop {
  offset: number
  color: ColorRef
  opacity: number
}

export interface SolidFill {
  type: 'solid'
  color: ColorRef
}

export interface LinearFill {
  type: 'linear'
  /** Degrees: 0 runs left to right, 90 top to bottom. */
  angle: number
  stops: GradientStop[]
}

export type Fill = SolidFill | LinearFill

export interface Stroke {
  color: ColorRef
  width: number
}

export interface Shadow {
  color: ColorRef
  dx: number
  dy: number
  blur: number
  opacity: number
}

export type ToneMode = 'none' | 'mono' | 'tinted' | 'deep'

/** How a picture is toned: mono draws it in grays, deep in darker grays with more contrast, tinted lays `tint` over the grays at `amount` in 100 (70 when left out). */
export interface ImageTone {
  mode: ToneMode
  tint?: ColorRef
  amount?: number
}

export interface Crop {
  focusX: number
  focusY: number
  zoom: number
}

export interface Point {
  x: number
  y: number
}

export interface Mask {
  shape: ShapeKind
  cornerRadius: number
  points: Point[]
}

export interface TextFit {
  minSize: number
  maxSize: number
  maxLines: number
}

export interface Insets {
  top: number
  right: number
  bottom: number
  left: number
}

// ---------------------------------------------------------------- document

export interface Artboard {
  width: number
  height: number
  /** Omitted = transparent. */
  background?: ColorRef
  safeArea: Insets
}

/** Why a slot of a creative is not shown: deleted by the person, or left out by the layout (the rest). */
export type DropKind = 'deleted' | 'noRoom' | 'notInLayout' | 'noHero' | 'tooLong'

export interface DroppedSlot {
  slot: string
  reason: string
  /** Absent in a document stored before kinds existed. */
  kind?: Exclude<DropKind, 'deleted'>
}

export interface Origin {
  templateId: string
  formatId: string
  productId: string
  locale: string
  dropped: DroppedSlot[]
  templateOverridden: boolean
  /** Text the layout had to set below the template's minimum size (the review's "text_squeezed" check). */
  squeezed?: SqueezedSlot[]
  /** True when the brief marks the legal line required, so that the layout keeps it and the review blocks a creative that no longer shows it; absent in a document stored before the field. */
  legalRequired?: boolean
  /** True when the headline's accent word asked for a second face that cannot set it, so it kept the headline's face; absent otherwise. */
  accentFaceDropped?: boolean
  /** Says why a directed design's wash was left out of this size, where the contrast of the copy on it decided so; absent otherwise. */
  washNote?: string
  /** The px that an upright size's words had their gaps spread by; absent when none were. */
  wordsSpread?: number
  /** Says a strip set its headline in the family's case or in plain capitals; absent otherwise. */
  stripNote?: string
  /** The box a cut-out's product was let stand in when it crosses the seam's edge; absent in every other creative. */
  productReach?: Box
  /** Says a corner stroke slid along an edge of its corner at this size; absent otherwise. */
  slideNote?: string
  /** Says a seam's outline is not drawn at this size because the product stands over most of it; absent otherwise. */
  outlineNote?: string
  /** Says the words began further from the seam so that the product could stand across it; absent otherwise. */
  roomNote?: string
  /** Says a seam's ghost is not drawn at this size because the product stands over most of it; absent otherwise. */
  ghostNote?: string
  /** Says a story left out the lines of a seam's echo that would lie over its copy, its logo, the plate or the badge; absent otherwise. */
  ringNote?: string
  /** Says why a device of a seam's rider (an outline, an echo, a fan of dots or a frame inside the photograph) was left out whole at this size; absent otherwise. */
  deviceNote?: string
  /** Says why the headline stays level at this size though the design asked for an angle; absent otherwise. */
  tiltNote?: string
  /** Says the build seated the logo inward or drew it smaller, kept the words off its plate or held the plate away from the frame's edges; absent otherwise. */
  plateNote?: string
  /** Says the finishing build moved the legal line or the button, or narrowed the subheadline; absent otherwise. */
  polishNote?: string
  /** The zoom a single photograph is drawn at where its window was drawn closer on a small located product; absent otherwise. */
  closerZoom?: number
  /** Says a strip's words stand beside the logo because the column under it was too low for them; absent otherwise. */
  besideNote?: string
  /** Says the logo is drawn without the plate the design asked for, because it can be read on the flat color it stands on; absent otherwise. */
  logoNote?: string
  /** Says a headline that fell on one line has its accent on its first or last word and not on the line it asked for; absent otherwise. */
  accentNote?: string
}

export interface SqueezedSlot {
  slot: string
  size: number
  minimum: number
}

/** The fourteen properties every layer type declares first. */
export interface LayerCommon {
  id: string
  name: string
  /** Template slot this layer fills; omitted for a layer the user added. */
  slot?: string
  /** Id of a group layer; groups do not nest. */
  groupId?: string
  x: number
  y: number
  width: number
  height: number
  rotation: number
  opacity: number
  visible: boolean
  locked: boolean
  link?: LinkField
  /** Property names changed by hand in this document. */
  overrides: string[]
}

/** Which line of a text is drawn in another color: the first, the middle or the last of the lines that have words. */
export type AccentLine = 'first' | 'middle' | 'last'

/** A solid plate behind what an accent colors, in the brand color the letters could not be read in; the accent's own color is then the one that reads on it. */
export interface AccentPlate {
  color: ColorRef
}

export interface TextAccent {
  line: AccentLine
  color: ColorRef
  /** What the accent colors: the line (the default; absent when it is), or the first or the last word of the text. */
  target?: 'line' | 'firstWord' | 'lastWord'
  /** The face the first or last word is set in; absent when it is the line's own face. */
  font?: FontRef
  /** A plate behind the line or the word, drawn by the server; absent when there is none. */
  plate?: AccentPlate
}

export interface TextLayer extends LayerCommon {
  type: 'text'
  text: string
  font: FontRef
  fontSize: number
  fit?: TextFit
  lineHeight: number
  letterSpacing: number
  align: HAlign
  verticalAlign: VAlign
  color: ColorRef
  transform: TextTransform
  maxLines?: number
  shadow?: Shadow
  outline?: Stroke
  /** One line, or the first or last word, in another color, drawn by the server; a line accent is none on one line. */
  accent?: TextAccent
}

export interface ShapeLayer extends LayerCommon {
  type: 'shape'
  shape: ShapeKind
  cornerRadius: number
  points: Point[]
  fill?: Fill
  stroke?: Stroke
}

export interface ImageLayer extends LayerCommon {
  type: 'image'
  asset: string
  fit: ImageFit
  crop: Crop
  mask?: Mask
  stroke?: Stroke
  /** Drawn by the server under the picture, following what is drawn: a cut-out's own transparency, else the mask or the box. */
  shadow?: Shadow
  /** Applied to the picture's pixels before they are drawn; left out for a picture that keeps its colors. */
  tone?: ImageTone
}

export interface LogoLayer extends LayerCommon {
  type: 'logo'
  variant: LogoVariant
  asset?: string
  align: HAlign
}

export interface CtaLayer extends LayerCommon {
  type: 'cta'
  text: string
  font: FontRef
  fontSize: number
  textColor: ColorRef
  fill?: Fill
  stroke?: Stroke
  cornerRadius: number
  paddingX: number
  paddingY: number
  icon: CtaIcon
  letterSpacing: number
  transform: TextTransform
  hug: boolean
  anchor: HAlign
  shadow?: Shadow
}

export interface BadgeLayer extends LayerCommon {
  type: 'badge'
  shape: BadgeShape
  lines: string[]
  font: FontRef
  fontSize: number
  textColor: ColorRef
  fill: Fill
  stroke?: Stroke
  transform: TextTransform
}

export interface GroupLayer extends LayerCommon {
  type: 'group'
}

export type Layer = TextLayer | ShapeLayer | ImageLayer | LogoLayer | CtaLayer | BadgeLayer | GroupLayer
export type LayerType = Layer['type']

export interface CreativeDocument {
  schema: number
  /** Owned by the store: +1 on every save; the client never sets it. */
  revision: number
  artboard: Artboard
  /** Draw order: index 0 is drawn first (bottom). */
  layers: Layer[]
  origin?: Origin
  removedSlots: string[]
}

// ---------------------------------------------------------------- layout failure, formats

export interface LayoutFailure {
  templateId: string
  formatId: string
  productId: string
  locale: string
  slot: string
  reason: string
  neededPx?: number
  availablePx?: number
}

export type FormatGroup = 'social' | 'display' | 'web' | 'email' | 'custom'

export interface Format {
  id: string
  name: string
  group: FormatGroup
  width: number
  height: number
  /** Omitted: the default safe area. */
  safeArea?: Insets
  inDefaultSet: boolean
}

// ---------------------------------------------------------------- render metrics and requests

export interface Box {
  x: number
  y: number
  width: number
  height: number
}

export interface TextMetrics {
  fontSize: number
  lines: number
  contentHeight: number
  baselines: number[]
  lineWidths: number[]
  overflow: boolean
  missingGlyphs: boolean
  fontFallback: boolean
}

export interface LayerMetrics {
  id: string
  /** What is actually drawn, unrotated, artboard px; may exceed the layer box. */
  bounds: Box
  /** Region the sprite image covers: bounds union box, rounded out to whole pixels. */
  sprite: Box
  text?: TextMetrics
}

/** Body of POST /api/campaigns/{cid}/render/layer. */
export interface RenderLayerRequest {
  locale: string
  artboard: Artboard
  layer: Layer
  /** One of 0.25, 0.5, 1, 2. */
  scale: number
}

export type RenderScale = 0.25 | 0.5 | 1 | 2

// ---------------------------------------------------------------- checks

export type Status = 'pass' | 'info' | 'notChecked' | 'warning' | 'blocking'

/** Ordered, worst last. */
export const STATUS_ORDER: readonly Status[] = ['pass', 'info', 'notChecked', 'warning', 'blocking']

export interface CheckOutcome {
  check: string
  status: Status
  /** An actionable sentence. */
  message: string
  layerId?: string
  measured?: string
  limit?: string
}

// ---------------------------------------------------------------- pipeline events

export type Stage = 'localize' | 'legalCheck' | 'resolveHeroes' | 'composeAndCheck' | 'report'
export type HeroSource = 'supplied' | 'generatedEarlier' | 'generatedNow' | 'placeholder'

export interface LegalFlag {
  locale: string
  word: string
  message: string
}

export interface StageStarted {
  type: 'stageStarted'
  stage: Stage
}
export interface StageFinished {
  type: 'stageFinished'
  stage: Stage
  ms: number
}
export interface HeroStarted {
  type: 'heroStarted'
  productId: string
  shape: string
  generator: string
  prompt: string
  withReference: boolean
}
export interface HeroResolved {
  type: 'heroResolved'
  productId: string
  shape: string
  source: HeroSource
  fromReference: boolean
  key?: string
  ms: number
}
export interface HeroFailed {
  type: 'heroFailed'
  productId: string
  shape: string
  message: string
}
export interface CreativeDone {
  type: 'creativeDone'
  productId: string
  formatId: string
  locale: string
  file: string
  worst: Status
}
export interface CreativeFailed {
  type: 'creativeFailed'
  productId: string
  formatId: string
  locale: string
  reason: string
}
export interface RunWarning {
  type: 'warning'
  message: string
}
export interface LegalFlagged {
  type: 'legalFlag'
  flag: LegalFlag
}

export type PipelineEvent =
  | StageStarted
  | StageFinished
  | HeroStarted
  | HeroResolved
  | HeroFailed
  | CreativeDone
  | CreativeFailed
  | RunWarning
  | LegalFlagged

// ---------------------------------------------------------------- pipeline brief and brand

export interface Market {
  region: string
  locale: string
}

export interface Product {
  id: string
  name: string
  description: string
}

export type AspectRatioLabel = '1:1' | '9:16' | '16:9'

/** The pipeline's own brief (GET /api/campaigns/{cid}/brief.json; the body of an import). */
export interface PipelineBrief {
  campaignId: string
  market: Market
  audience: string
  message: string
  translations: Record<string, string>
  products: Product[]
  aspectRatios?: AspectRatioLabel[]
}

export interface BrandColors {
  primary: string
  secondary: string
  surface: string
  ink: string
  onAccent: string
}

export interface Typography {
  display: FontRef
  text: FontRef
}

export interface AdCopy {
  cta?: string
  legal?: string
}

// ---------------------------------------------------------------- application model

export interface BriefFields {
  market: Market
  audience: string
  message: string
  translations: Record<string, string>
  products: Product[]
}

export interface CampaignCopy {
  eyebrow?: string
  subheadline?: string
  cta?: string
  legal?: string
  badge: string[]
  legalRequired: boolean
  /**
   * The fields of this language that Gemini wrote and no person has confirmed or edited since, by field name
   * ("headline", "eyebrow", "subheadline", "cta", "legal", "badge"). The review reports each as machine-translated. The studio always sends it; a copy with none leaves it out.
   */
  machineTranslated?: string[]
}

export interface ProductMedia {
  heroAssetId?: string
  referenceAssetId?: string
  /** The product alone (a cut-out). A creative is shown as two layers, Product and Backdrop, only when both of these are set. */
  productAssetId?: string
  /** The picture behind the product. Set together with productAssetId, never alone. */
  backdropAssetId?: string
}

export interface Campaign {
  id: string
  name: string
  brandId: string
  revision: number
  archived: boolean
  seeded: boolean
  brief: BriefFields
  objective: string
  templateId: string
  formatIds: string[]
  /** Locale -> copy beyond the message. */
  copy: Record<string, CampaignCopy>
  /** productId -> chosen images. */
  media: Record<string, ProductMedia>
  createdAt: string
  updatedAt: string
  /** Who designs the creatives: the model ("ai") or one of the standard designs ("standard"). The studio always sends it; absent is read as "standard". */
  designMode?: DesignMode
  /** What the model is told about the look it should make (one line, at most 200 characters); absent when there is none. */
  designDirection?: string
}

/** "ai": the model designs the creatives from the brief and the brand kit. "standard": one of the standard designs (twelve today; the server lists them) is used. */
export type DesignMode = 'ai' | 'standard'

export type CampaignStatus = 'draft' | 'ready' | 'inProduction' | 'approved' | 'archived'

export interface BrandKitMeta {
  id: string
  name: string
  revision: number
  /** Set by the studio when it makes the kit (a client value is ignored): the web reads it and never sends it. */
  instance?: string
  /** Sealed to by reviews and approvals; moves only when drawing or review would change. Absent: read as revision. */
  sealRevision?: number
  /** Asset ids; primary is required. */
  logoAssets: { primary: string } & Partial<Record<LogoVariant, string>>
  voice: string
  tone: string
  guidelines: string
  approvedMessaging: string[]
  packagingReferences: string[]
  referenceImagery: string[]
  createdAt: string
  updatedAt: string
}

export type AssetKind =
  'packshot' | 'cutout' | 'hero' | 'lifestyle' | 'background' | 'logo' | 'icon' | 'decor' | 'reference' | 'export'
export type AssetStatus = 'active' | 'candidate' | 'rejected'
export type AssetOrigin = 'uploaded' | 'generated' | 'edited' | 'derived' | 'seeded' | 'exported'

export interface AssetFile {
  name: string
  mediaType: string
  width: number
  height: number
  bytes: number
  sha256: string
  hasAlpha: boolean
}

export interface Provenance {
  origin: AssetOrigin
  derivedFrom: string[]
  /** "gemini" | "openai" | "photoroom" | "placeholder" */
  provider?: string
  model?: string
  /** The full prompt sent. */
  prompt?: string
  /** The editable part of it. */
  creativePrompt?: string
  /** "1:1" | "9:16" | "16:9" */
  shape?: string
  jobId?: string
  pipelineKey?: string
  placeholder: boolean
  durationMs?: number
  note?: string
  createdAt: string
}

/**
 * What is known of a cut-out: the picture it was cut from was canvasWidth x canvasHeight pixels, and the file (the product,
 * trimmed) stood at x, y in it. "ground" is the "#RRGGBB" color that was removed, absent when the picture was already transparent.
 * "pieces" is how many separate things the cut-out holds, counted only for a cut-out built from a service's outline; for any other cut-out,
 * and for a record written before the number, it is 1 and says nothing about the picture.
 */
export interface CutoutFacts {
  canvasWidth: number
  canvasHeight: number
  x: number
  y: number
  ground?: string
  pieces: number
}

export interface Asset {
  id: string
  name: string
  kind: AssetKind
  brandId: string
  campaignId?: string
  productId?: string
  tags: string[]
  description: string
  status: AssetStatus
  file: AssetFile
  provenance: Provenance
  /** Present on a picture the studio cut the product out of. */
  cutout?: CutoutFacts
  createdAt: string
  updatedAt: string
}

export type JobKind = 'generateHero' | 'produce' | 'export' | 'designLayout' | 'deliver' | 'separate'
export type JobStatus = 'queued' | 'running' | 'succeeded' | 'failed' | 'cancelled'

export interface JobEvent {
  seq: number
  at: string
  /** One of JOB_EVENT_TYPES. */
  type: string
  stage?: string
  message: string
  /** The PipelineEvent fields, without the discriminator. */
  data?: JsonObject
}

/** The job event types named by the API. */
export const JOB_EVENT_TYPES = [
  'queued',
  'started',
  'stageStarted',
  'stageFinished',
  'heroStarted',
  'heroResolved',
  'heroFailed',
  'providerCall',
  'layoutsCast',
  'candidateStarted',
  'candidateStopped',
  'layoutRefused',
  'layoutMended',
  'layoutSaved',
  'layoutLooked',
  'candidateSaved',
  'creativeDone',
  'creativeFailed',
  'warning',
  'legalFlag',
  'finished',
  'failed',
  'cancelled'
] as const
export type JobEventType = (typeof JOB_EVENT_TYPES)[number]

export interface Job {
  id: string
  kind: JobKind
  campaignId: string
  status: JobStatus
  request: JsonObject
  createdAt: string
  startedAt?: string
  finishedAt?: string
  events: JobEvent[]
  /** GENERATE_HERO {"assetIds"}; PRODUCE {"runId","built","failed","blocked"}; EXPORT {"exportId"}; DESIGN_LAYOUT {"layoutIds","refused"}; DELIVER {"delivered","held"}. */
  result?: JsonObject
  error?: string
}

/** What GET /api/campaigns/{cid}/jobs returns: the job without its events. */
export type JobSummary = Omit<Job, 'events'> & { events?: JobEvent[] }

/** Why a review or an approval no longer counts: the creative wins when both changed. */
export type StaleReason = 'creativeChanged' | 'brandKitChanged'

/** What a screen shows of an approval: which revision, when, and the note (absent when there is none). */
export interface ApprovalSummary {
  revision: number
  approvedAt: string
  note?: string
  /** Which incarnation of the brand kit the approval was given for: the studio's own bookkeeping, never shown or sent. */
  brandInstance?: string
}

export interface ReviewResult {
  key: string
  revision: number
  reviewedAt: string
  worst: Status
  outcomes: CheckOutcome[]
  documentHash?: string | null
  /** The brand kit's seal (BrandKitMeta.sealRevision, or revision when absent); never compare it with meta.revision. */
  brandRevision?: number | null
  /** Beside brandRevision: which incarnation of the kit it was. Not shown, not sent; staleness is read from stale and staleReason. */
  brandInstance?: string | null
  /** True when the creative, or its brand kit, changed since this review: it no longer counts. */
  stale?: boolean
  /** Set with `stale`; absent when the result counts. The creative wins when both changed. */
  staleReason?: StaleReason
  /** The creative's approval; present only when it exists and counts for the creative as it is now. */
  approval?: ApprovalSummary
}

export interface Approval {
  key: string
  revision: number
  approvedAt: string
  note: string
}

export type ExportFormat = 'png' | 'jpeg'

export interface ExportItem {
  key: string
  file: string
  revision: number
  worst: Status
  approved: boolean
  bytes: number
  /** The brand kit's seal (BrandKitMeta.sealRevision, or revision when absent); never compare it with meta.revision. */
  brandRevision?: number
  /** The studio's bookkeeping, as for a review: not shown, not sent. */
  brandInstance?: string
}

/** A creative an export left out, and why (the server's own sentence). */
export interface ExportSkip {
  key: string
  reason: string
}

/** GET /api/storage: where the studio saves everything. [location] is "s3://<bucket>/<prefix>" in S3 mode and null on this computer. */
export interface StorageInfo {
  mode: 's3' | 'local'
  location: string | null
}

export interface ExportRecord {
  id: string
  campaignId: string
  createdAt: string
  format: ExportFormat
  items: ExportItem[]
  zip: string
  /** Keys asked for but not exported; the server sends the list on every record. */
  skipped: ExportSkip[]
}

// ---------------------------------------------------------------- envelope and views

export type ApiErrorCode =
  | 'bad_request'
  | 'not_found'
  | 'conflict'
  | 'revision_conflict'
  | 'asset_in_use'
  | 'brand_in_use'
  | 'blocking_issues'
  | 'brand_kit_missing'
  | 'not_reviewed'
  | 'no_hero_source'
  | 'cannot_cut_out'
  | 'already_separate'
  | 'stand_in'
  | 'already_cut_out'
  | 'already_separating'
  | 'photoroom_limit'
  | 'photoroom_failed'
  | 'no_hero'
  | 'not_separate'
  | 'not_studio_cut'
  | 'generated_photograph'
  | 'provider_unavailable'
  | 'layout_limit'
  | 'layout_refused'
  | 'legal_required'
  | 'in_use'
  | 'not_accepted'
  | 'job_finished'
  | 'too_large'
  | 'unsupported_media'
  | 'invalid'
  | 'forbidden'
  | 'busy'
  | 'length_required'
  | 'internal'
  /** The key routes (studio/keys/routes/KeyRoutes.kt): see api/keys.ts. */
  | 'keys_fixed'
  | 'settings_file_unsafe'
  | 'settings_file_unreadable'
  | 'settings_not_saved'
  | 'key_from_environment'
  | 'no_key'
  | 'key_unusable'
  /** The model routes (studio/keys/routes/ModelRoutes.kt): see api/models.ts. */
  | 'setting_from_environment'
  /** The delivery webhook's routes (studio/delivery/routes/DeliveryRoutes.kt): see api/delivery.ts. */
  | 'delivery_off'
  | 'nothing_to_deliver'
  | 'delivered_already'
  | 'delivery_running'
  | 'confirm_needed'
  | 'delivery_record_unreadable'
  /** The font routes (studio/font/routes/FontRoutes.kt): see api/fonts.ts. */
  | 'font_in_use'

export type ProblemKind = 'blank' | 'tooFew' | 'tooMany' | 'tooLong' | 'invalid' | 'reserved' | 'duplicate' | 'unknown'

/** One validation sentence with its machine-readable twin: what it is about (field, key, index) and what is wrong (kind, limit, actual). */
export interface InputProblem {
  field: string
  kind: ProblemKind
  /** The server's own sentence; shown only as the fallback for a kind the page does not word. */
  message: string
  key?: string
  index?: number
  limit?: number
  actual?: number
}

/** Detail payloads the API names; any error may carry others. */
export interface ApiErrorDetails {
  currentRevision?: number
  /** 400 on a model setting's new value, and 409 setting_from_environment: the name of the setting the sentence is about. */
  setting?: string
  /** 409 conflict of an import whose campaign id is taken: the id, the name of the campaign that holds it, and an id that is free. */
  existingId?: string
  existingName?: string
  suggestedId?: string
  /** 409 confirm_needed on a delivery start: how many creatives, and whether the summary, may already be in the scenario. */
  creatives?: number
  summary?: boolean
  /** 422 invalid: the pipeline's own validator messages. */
  problems?: string[]
  /** 422 invalid and 400 bad_request from the brief, campaign and brand checks: the problems with field and kind, in the order of problems. */
  issues?: InputProblem[]
  /** 422 invalid: a layout failure. */
  failure?: LayoutFailure
  /** 409 asset_in_use. */
  dependents?: Dependent[]
  /** 409 no_hero_source. */
  productIds?: string[]
  /** 409 in_use: the campaigns that use the layout. 409 font_in_use: the campaigns whose creatives are drawn in the font. */
  campaignIds?: string[]
  /** 409 font_in_use: the brand kits whose typography names the font. */
  brandIds?: string[]
  /** 409 blocking_issues. */
  outcomes?: CheckOutcome[]
  [key: string]: JsonValue | LayoutFailure | Dependent[] | CheckOutcome[] | InputProblem[] | undefined
}

export interface ErrorEnvelope {
  error: {
    code: ApiErrorCode
    message: string
    details?: ApiErrorDetails
  }
}

export interface Counts {
  expected: number
  documents: number
  failed: number
  blocking: number
  warnings: number
  approved: number
  /** Creatives whose stored review counts for them as they are now. */
  reviewed: number
}

/** What a product's chosen hero picture is: nothing, a real photo, a generated picture, or a stand-in made by the placeholder provider. */
export type HeroState = 'none' | 'photo' | 'generated' | 'standIn'

export interface CampaignView {
  campaign: Campaign
  status: CampaignStatus
  locales: string[]
  briefProblems: string[]
  /** briefProblems again, in the same order, each with its field and kind. */
  briefIssues: InputProblem[]
  /** One entry per product id of the brief. */
  heroes: Record<string, HeroState>
  counts: Counts
}

export interface CampaignSummary {
  id: string
  name: string
  brandId: string
  brandName: string
  status: CampaignStatus
  archived: boolean
  seeded: boolean
  /** The moment of the campaign's latest activity: the campaign's own change, the newest review or approval of its creatives, or its newest export, whichever is latest. */
  updatedAt: string
  coverKey?: string
  counts: Counts
}

/** The brand without the file paths, which the server owns. */
export interface BrandInput {
  name: string
  textColor: string
  accentColor: string
  imageStyle: string
  promptTemplate: string
  prohibitedWords: string[]
  prohibitedWordsByLocale: Record<string, string[]>
  colors?: BrandColors
  typography?: Typography
  template: string
  formats: string[]
  adCopy: Record<string, AdCopy>
}

export interface BrandView {
  id: string
  brand: BrandInput
  meta: BrandKitMeta
  /** Token -> "#RRGGBB", after derivation. */
  tokens: Record<string, string>
  display: FontRef
  text: FontRef
}

export interface MatrixCell {
  key: string
  productId: string
  formatId: string
  locale: string
  exists: boolean
  revision?: number
  /** The worst outcome of a review that counts; null (or absent) when the review does not count or there is none. */
  worst?: Status | null
  /** True only when the approval counts for the creative as it is now. */
  approved: boolean
  /** True when an approval exists but no longer counts. */
  approvalStale: boolean
  failure?: LayoutFailure
}

/** A slot the creative does not show, and why. [reason] is the layout's sentence; a deleted slot has none. */
export interface NotShownSlot {
  slot: string
  kind: DropKind
  reason?: string
}

/** What a Restore did for one slot: whether the layer is in the saved creative now and, when it is not, why (absent when the campaign has no text for it). */
export interface RestoreOutcome {
  slot: string
  shown: boolean
  kind?: DropKind
}

export interface DocumentView {
  key: string
  document: CreativeDocument
  metrics: Record<string, LayerMetrics>
  /** The brand kit's seal (BrandKitMeta.sealRevision, or revision when absent); never compare it with meta.revision. */
  brandRevision: number
  /** Beside brandRevision; not shown, not sent. */
  brandInstance?: string
  /** Every slot missing from the creative, deleted ones first. */
  notShown: NotShownSlot[]
  /** Present only on the answer to a rebuild that restored slots. */
  restored?: RestoreOutcome[]
}

export type DependentType =
  | 'document'
  | 'campaignHero'
  | 'campaignProduct'
  | 'campaignBackdrop'
  | 'campaignReference'
  | 'brandLogo'
  | 'brandReference'

export type UsageRole = 'hero' | 'reference' | 'creative' | 'brandLogo' | 'other'

export interface Dependent {
  type: DependentType
  label: string
  campaignId?: string
  key?: string
  brandId?: string
  role: UsageRole
  campaignName?: string
  productId?: string
  productName?: string
  formatId?: string
  formatName?: string
  locale?: string
  brandName?: string
}

export interface ProviderInfo {
  id: string
  available: boolean
  usesReference: boolean
  model?: string
  /** On the entry of the provider that writes layouts only, and only when it is available: the model that would write layouts. Absent otherwise. */
  layoutModel?: string
  /** The model this provider writes designs with when a request chooses it: present when its key can be sent and its model name can go into a request, whether or not it is the provider that writes layouts. */
  designModel?: string
  /** True on the entry of the provider that writes layouts (the studio's setting LAYOUT_PROVIDER), whether or not it is available. A studio that does not say writes layouts with gemini. */
  writesLayouts?: boolean
  isPlaceholder: boolean
  note: string
}

// ---------------------------------------------------------------- writing a language with Gemini

/** The words of a campaign in one language, as the brief form holds them. */
export interface TranslateWords {
  headline: string
  eyebrow: string
  subheadline: string
  cta: string
  legal: string
  badge: string[]
}

/** POST /api/translations: write the English `source` in `targetLocale`, for the market and audience, in the tone of the brand kit. */
export interface TranslateRequest {
  brandId: string
  targetLocale: string
  region: string
  audience: string
  /** The names of the campaign's products, which stay as they are. */
  productNames: string[]
  source: TranslateWords
}

/** What came of one field: the lines that passed every check, or the problem that says why there are none. */
export interface TranslatedField {
  lines: string[]
  problem?: string
}

/** The usage counts of the call as the provider sent them; a count it did not send is left out. */
export interface TranslateUsage {
  inputTokens?: number
  outputTokens?: number
  thoughtTokens?: number
  totalTokens?: number
}

/** The answer: one entry for each field that was asked for, the time the studio measured, and the counts the provider returned (none when it returned none). */
export interface TranslateResponse {
  locale: string
  provider: string
  model: string
  elapsedMs: number
  fields: Record<string, TranslatedField>
  usage?: TranslateUsage
}

export interface TemplateInfo {
  id: string
  name: string
  description: string
  categories: string[]
  /** "made": a design written for a brand (only listed when the catalog is asked for a campaign). */
  source: 'builtIn' | 'made'
  /** A made design: who wrote it, when the studio says (today's studio does not). Absent for the standard designs. */
  provider?: string
  /** A made design: the model that wrote it, when the studio says (older studios do not). */
  model?: string
  /** A made design: the standard design its wide and strip sizes follow (the id of one of them). */
  family?: string
  /** The name of that standard design. */
  familyName?: string
}

/** Where a font family comes from: the studio's own files, a font a person added to the studio, one added to a brand kit, or the kit's own font file. */
export type FontSource = 'bundled' | 'studio' | 'kit' | 'brand'

export interface FontFamilyInfo {
  family: string
  weights: number[]
  source: FontSource
}

/** One font a person added, to the studio or to a brand kit; "missing" means its file is gone or changed, so it is listed but not drawn. */
export interface AddedFont {
  id: string
  family: string
  weight: number
  italic: boolean
  sha256: string
  bytes: number
  addedAt: string
  rightsConfirmed: boolean
  state: 'ready' | 'missing'
}

/** A brand kit whose current creatives are drawn differently once a font is added: how many of them, so their reviews and approvals are out of date. */
export interface FontChange {
  brandId: string
  name: string
  creatives: number
}

/** The studio's answer to an add: the font, and the kits whose creatives it changed (ordered by kit name; absent from a studio that does not say). */
export interface AddedFontAnswer extends AddedFont {
  changed?: FontChange[]
}

// ---------------------------------------------------------------- request and response bodies

export interface CreateCampaignRequest {
  id: string
  name: string
  brandId: string
  brief: BriefFields
  objective?: string
  templateId?: string
  formatIds?: string[]
  copy?: Record<string, CampaignCopy>
  media?: Record<string, ProductMedia>
  /** Always sent by the web; the studio reads a request without it as "standard". */
  designMode?: DesignMode
  /** Sent only when it is not blank. */
  designDirection?: string
}

export interface UpdateCampaignRequest {
  baseRevision: number
  campaign: Campaign
}

export interface DuplicateCampaignRequest {
  id: string
  name: string
}

export interface CreateBrandRequest {
  id: string
  brand: BrandInput
  meta: BrandKitMeta
}

export interface UpdateBrandRequest {
  baseRevision: number
  brand: BrandInput
  meta: BrandKitMeta
}

/** What a brand-kit save would do to one campaign's reviews and approvals. */
export interface BrandSaveImpact {
  campaignId: string
  campaignName: string
  reviewed: number
  approved: number
}

/** The answer to POST /api/brands/{id}/save-check: whether the save takes reviews and approvals away, and from which campaigns. */
export interface BrandSaveCheck {
  resets: boolean
  campaigns: BrandSaveImpact[]
}

export interface PaletteSuggestion {
  /** Five "#RRGGBB" colors. */
  colors: string[]
  method: string
}

export type AssetSort = 'newest' | 'name'

export interface AssetQuery {
  /** Required by the server. */
  brandId: string
  campaignId?: string
  productId?: string
  kind?: AssetKind
  /** Server default: active. */
  status?: AssetStatus
  q?: string
  sort?: AssetSort
  cursor?: string
  /** Server default 60, at most 100. */
  limit?: number
}

export interface AssetPage {
  items: Asset[]
  nextCursor?: string
}

/** The "meta" part of the multipart upload. */
export interface AssetUploadMeta {
  brandId: string
  kind: AssetKind
  name?: string
  campaignId?: string
  productId?: string
  tags?: string[]
  description?: string
}

export interface AssetPatch {
  name?: string
  kind?: AssetKind
  tags?: string[]
  description?: string
  productId?: string
  campaignId?: string
}

/** What an accepted picture becomes for a product, in every format. Sent with forProduct; "useAsHeroFor" alone means useAs "hero". Never both forms. */
export type AcceptUse = 'hero' | 'product' | 'backdrop'

export interface AcceptAssetRequest {
  campaignId?: string
  useAsHeroFor?: string
  useAs?: AcceptUse
  forProduct?: string
}

/** The answer of POST separate: the product alone and the picture behind it. */
export interface SeparateProductResponse {
  product: Asset
  backdrop: Asset
}

export interface CreateFormatRequest {
  name: string
  width: number
  height: number
}

export interface Matrix {
  products: Product[]
  formats: Format[]
  locales: string[]
  cells: MatrixCell[]
}

export type BuildMode = 'missing' | 'rebuild'

export interface BuildDocumentsRequest {
  keys?: string[]
  mode: BuildMode
}

export interface BuildDocumentsResponse {
  built: string[]
  failed: LayoutFailure[]
}

export interface ResetOverride {
  layerId: string
  properties: string[]
}

export interface SaveDocumentRequest {
  baseRevision: number
  document: CreativeDocument
  reset?: ResetOverride[]
}

export interface RebuildDocumentRequest {
  restoreSlots?: string[]
  templateId?: string
}

export interface PreviewQuery {
  productId: string
  formatId: string
  locale: string
  templateId?: string
  scale?: RenderScale
}

/** Query of GET /api/campaigns/{cid}/preview/picture.png: a candidate picture drawn as "use for every format" would show it, nothing saved. */
export interface PicturePreviewQuery {
  productId: string
  formatId: string
  locale: string
  assetId: string
  role: 'hero' | 'product' | 'backdrop'
  scale: RenderScale
}

/** Body of POST /api/campaigns/{cid}/render/document: a document drawn as sent, saved or not, and never stored. */
export interface RenderDocumentRequest {
  locale: string
  scale: RenderScale
  document: CreativeDocument
}

/** What a generated picture is for: a product's hero picture, an empty backdrop that sits behind the product, or the product alone on a plain ground (cut out by the studio). */
export type GeneratePurpose = 'hero' | 'background' | 'product'

export interface PromptQuery {
  productId: string
  shape: string
  withReference?: boolean
  /** Left out for a hero picture. */
  purpose?: GeneratePurpose
  /** The provider the picture is made with: one that takes a reference is sent the brand's logo when no photograph is chosen, and the prompt says so. */
  provider?: string
}

export interface PromptSuggestion {
  creativePrompt: string
  fullPrompt: string
}

export interface GenerateHeroRequest {
  productId: string
  /** "1:1" | "9:16" | "16:9" */
  shape: string
  /** 1..4 */
  count: number
  provider: string
  creativePrompt?: string
  referenceAssetId?: string
  /** Left out for a hero picture (the studio's default), so that request stays as it always was. A backdrop takes no reference photo. */
  purpose?: GeneratePurpose
}

export interface ProduceRequest {
  productIds?: string[]
  formatIds?: string[]
  provider?: string
  /**
   * What the production does about the design: "auto" (the studio decides, and is what an absent field means), "new" or "keep". The web sends
   * none of them; only a script that must not call the model says "keep".
   */
  design?: 'auto' | 'new' | 'keep'
}

export interface JobStarted {
  jobId: string
}

// ---------------------------------------------------------------- layouts written by a model

export type LayoutStatus = 'candidate' | 'accepted' | 'rejected'
/** model: written by the provider; file: imported through POST /api/campaigns/{id}/layouts. */
export type LayoutSource = 'model' | 'file'

export interface LayoutProof {
  /** How many sizes the layout was proved on. */
  sizes: number
  /** At most 10 sentences about what the layout leaves out or squeezes (not failures). */
  notes: string[]
}

/** A layout made for a brand: GET /api/layouts and the answers of accept, reject and import. */
export interface MadeLayoutView {
  /** "made-" and 8 characters. Never shown. */
  id: string
  name: string
  /** The plan's idea; may be "". */
  idea: string
  status: LayoutStatus
  source: LayoutSource
  /** Omitted for a file. */
  provider?: string
  /** Omitted for a file. */
  model?: string
  /** The campaign it was made for. */
  campaignId: string
  createdAt: string
  /** The calls it took: 1 or 2 for a model, 0 for a file. */
  attempts: number
  proof: LayoutProof
  /** Only for a file that can no longer be read. */
  problem?: string
  /** "directed" for a design the studio expanded from an art direction; omitted for a plan the model wrote. */
  path?: string
  /** The style the design was asked for; omitted for any style. */
  style?: string
  /** The density the design was asked for (quiet, balanced or rich); omitted when none was. */
  density?: string
  /** Who chose the system of a design that was cast: "model" or "studio"; omitted when no cast was asked. */
  cast?: string
  /** The model's reason for this design's place in the cast; omitted when the studio chose or no cast was asked. */
  castReason?: string
  /** One sentence on what this design shares with another of the campaign's designs (the same arrangement at some sizes); omitted when it shares nothing, never empty. */
  arrangementNote?: string
  /** The system the design was made in, from the saved plan's own direction (the keys and phrases of a cast cell); omitted for a plan with no direction. */
  system?: { style?: string; cell?: Record<string, string> }
}

export interface LayoutList {
  items: MadeLayoutView[]
}

/** An accepted made design of another brand that a campaign may take in: GET /api/campaigns/{campaignId}/layouts/reusable (nothing of the plan beyond its name and idea). */
export interface ReusableLayout {
  /** "made-" and 8 characters. Never shown. */
  id: string
  name: string
  /** The plan's idea; may be "". */
  idea: string
  /** The brand it was made for: the kit's name, or the kit's id when the kit can no longer be read. Never empty. */
  brandName: string
  createdAt: string
  /** Who wrote it, when the studio knows (an imported plan has none). */
  provider?: string
  model?: string
}

export interface ReusableLayoutPage {
  items: ReusableLayout[]
}

export interface GenerateLayoutsRequest {
  /** 1 to 3. */
  count?: number
  direction?: string
  provider?: string
  fromLayoutId?: string
  /** minimal, editorial, geometric, organic, bold or photoLed; absent is any. Never sent with fromLayoutId. */
  style?: string
  /** quiet, balanced or rich; absent is no band. Never sent with fromLayoutId. */
  density?: string
}

/** A density a style does not allow, and the studio's sentence about it. */
export interface DesignUnavailable {
  density: string
  why: string
}

/** One style with the densities it allows (the studio's own rule, the one that answers the 400). */
export interface DesignStyleEntry {
  word: string
  densities: string[]
  unavailable: DesignUnavailable[]
}

/** The answer of GET /api/layouts/choices: one entry per style, in the order the dialog lists them. */
export interface LayoutChoicesAnswer {
  styles: DesignStyleEntry[]
  densities: string[]
}

export interface LayoutQuery {
  campaignId?: string
  status?: LayoutStatus
}

export interface ApprovalRequest {
  revision: number
  note?: string
}

export interface ReviewCampaignRequest {
  keys?: string[]
}

export interface ReviewCampaignResponse {
  results: ReviewResult[]
}

export type ExportSelection = 'keys' | 'approved' | 'all'

export interface ExportRequest {
  selection: ExportSelection
  keys?: string[]
  format: ExportFormat
}

/**
 * What a production did about the design (result.design of a production of a campaign the model designs).
 * "made": it used a design the model made now; "kept": it used the design the campaign already had; "fallback": it could not make one
 * and used a standard design, and `message` says why in the studio's own sentence (`reason` is a code and is never shown).
 */
export interface ProduceDesign {
  outcome: 'made' | 'kept' | 'fallback'
  templateId: string
  name: string
  source: 'standard' | 'model' | 'file'
  /** The made designs this production saved, by candidate number. */
  candidates: string[]
  /** "made" only: which of the three was used (1 to 3). */
  index?: number
  /** "fallback" only: a code (unavailable, legalRequired, limit, keyInBrief, nonePassed, timeLimit, callsFailed, changed). */
  reason?: string
  /** "fallback" only: the studio's sentence. */
  message?: string
}

/** One design as the studio describes it (GET /api/campaigns/{id}/design: "current"). */
export interface DesignInfo {
  templateId: string
  source: 'standard' | 'model' | 'file' | 'missing'
  name: string
  idea: string
  status?: LayoutStatus
  provider?: string
  model?: string
  createdAt?: string
  jobId?: string
  direction?: string
  /** A made design: the standard design its wide and strip sizes follow (lowercase id), and its name. */
  family?: string
  familyName?: string
  problem?: string
}

/** What the studio says about a campaign's design (GET /api/campaigns/{id}/design). */
export interface CampaignDesignView {
  campaignId: string
  mode: DesignMode
  direction?: string
  /** Whether the model can be asked for designs now; `unavailableNote` is the studio's sentence when it cannot. */
  writerAvailable: boolean
  writerModel?: string
  unavailableNote?: string
  legalRequired: boolean
  /** What the next production will do about the design: design (ask the model), fallback (use a standard design), keep (use the one it has) or standard. */
  next: 'design' | 'fallback' | 'keep' | 'standard'
  /** A code; never shown. */
  nextReason?: string
  current: DesignInfo
  lastProduction?: { jobId: string; finishedAt?: string; design: ProduceDesign }
}
