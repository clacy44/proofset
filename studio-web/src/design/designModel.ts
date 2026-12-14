/*
 * What a design is, as the screens say it: pure functions (no fetching, no rendering).
 *
 * A design is one of the studio's standard designs (the twelve that come with it) or a made one (written by a model for a brand, or
 * imported from a file). Everything here is read from what the studio listed (TemplateInfo); nothing is guessed: a made design with
 * no provider named is said to be imported, and the model is shown only when the studio names it.
 */
import type {
  CampaignDesignView,
  DesignInfo,
  DesignMode,
  Format,
  Job,
  JobEvent,
  JsonObject,
  ProduceDesign,
  ProviderInfo,
  TemplateInfo
} from '../api/types'
import { providerName } from '../pictures/generateModel'
import { LAYOUT_WORDS, designerWords, layoutProvider } from './layoutModel'

/** Where a design comes from: a model wrote it, a file brought it, or it is one that comes with the studio. */
export type DesignSource = 'model' | 'imported' | 'standard'

type Listed = Pick<TemplateInfo, 'source' | 'provider' | 'model'>

/** A design that was made (by a model, or imported), as against a standard one. */
export const isMade = (t: Pick<TemplateInfo, 'source'>): boolean => t.source === 'made'

/** Revise asks a model to change a made design: a standard design has nothing to revise. The one place that says so. */
export const canRevise = (t: Pick<TemplateInfo, 'source'>): boolean => t.source === 'made'

/** Made designs first, standard ones second, each group in the order the studio listed them. */
export function madeFirst<T extends Pick<TemplateInfo, 'source'>>(templates: readonly T[]): T[] {
  return [...templates.filter(isMade), ...templates.filter((t) => !isMade(t))]
}

/** Where a design comes from: a made design with a provider was written by a model; one without was imported from a file. */
export function sourceOf(t: Listed): DesignSource {
  if (!isMade(t)) return 'standard'
  return t.provider ? 'model' : 'imported'
}

/** The quiet line under a design's name, in its two parts: who made it ("Gemini", "Imported" or "Standard design"), and the model when the studio names one. */
export function byParts(t: Listed): { who: string; model?: string } {
  const source = sourceOf(t)
  if (source === 'model') return { who: providerName(t.provider), ...(t.model ? { model: t.model } : {}) }
  return { who: source === 'imported' ? LAYOUT_WORDS.imported : LAYOUT_WORDS.standard }
}

/** What the spark on a made design's card says: "Made by Gemini", or "Imported" for one brought in from a file. */
export function madeBy(t: Listed): string {
  return sourceOf(t) === 'model' ? 'Made by ' + providerName(t.provider) : LAYOUT_WORDS.imported
}

/**
 * The maker's name in the brief: "New designs" when the design the campaign has saved is a made one (there is something to start from),
 * "Design now" otherwise. The saved choice, not the one being picked: it does not change while a person looks at the cards.
 */
export const tileLabel = (saved: Pick<TemplateInfo, 'source'> | undefined): string =>
  saved && isMade(saved) ? LAYOUT_WORDS.tile : LAYOUT_WORDS.designNow

// ---------------------------------------------------------------- twelve standard designs without a wall

/** How many rows of standard designs a list shows before the rest wait behind "Show all". */
export const FOLD_ROWS = 2

/** What a list of designs shows, and whether it offers to show more or fewer. */
export interface Folded<T> {
  /** The designs drawn, in the order they were given. */
  shown: T[]
  /** How many are held back (0 when all are drawn). */
  hidden: number
  /** Whether the list is long enough to fold at all: false means there is no control. */
  foldable: boolean
  /** Whether all are drawn. */
  open: boolean
  /** Whether "Show fewer" would be honest: false while the chosen design is one that folding would hide (it is never hidden). */
  canFold: boolean
}

/**
 * The standard designs in [FOLD_ROWS] rows of [columns], the rest behind a control. Three rules: a list that would hide less than a
 * row is drawn whole (a control for one card is noise); the chosen design is never hidden (when it sits past the fold the whole list is
 * drawn and cannot be folded); and the order is the one given, never rearranged.
 */
export function foldDesigns<T extends { id: string }>(
  items: readonly T[],
  columns: number,
  chosenId: string | undefined,
  expanded: boolean
): Folded<T> {
  const cols = Math.max(1, Math.floor(columns))
  const limit = cols * FOLD_ROWS
  if (items.length - limit < cols) return { shown: [...items], hidden: 0, foldable: false, open: true, canFold: false }
  const chosenAt = chosenId === undefined ? -1 : items.findIndex((t) => t.id === chosenId)
  const hiddenChosen = chosenAt >= limit
  if (expanded || hiddenChosen)
    return { shown: [...items], hidden: 0, foldable: true, open: true, canFold: !hiddenChosen }
  return { shown: items.slice(0, limit), hidden: items.length - limit, foldable: true, open: false, canFold: true }
}

/** The control's words: it says how many there are when it shows them all. */
export const foldWords = (total: number, open: boolean): string =>
  open ? LAYOUT_WORDS.showFewer : LAYOUT_WORDS.showAll + ' ' + total + ' ' + LAYOUT_WORDS.standardDesigns.toLowerCase()

/**
 * The card an arrow key moves the focus to in a group of [count] cards (focus only: choosing is Enter or Space). Right and Down go on,
 * Left and Up go back, Home and End go to the ends; the ends do not wrap. undefined for any other key and for a group with no card.
 * Where the card is past the last one drawn the caller draws the rest first (a folded list opens).
 */
export function arrowTarget(count: number, index: number, key: string): number | undefined {
  if (count <= 0) return undefined
  switch (key) {
    case 'ArrowRight':
    case 'ArrowDown':
      return Math.min(count - 1, index + 1)
    case 'ArrowLeft':
    case 'ArrowUp':
      return Math.max(0, index - 1)
    case 'Home':
      return 0
    case 'End':
      return count - 1
    default:
      return undefined
  }
}

// ---------------------------------------------------------------- who designs: the mode, and the model that can be asked

/** The providers as the studio listed them, and whether that read failed: all a screen knows about whether the model can be used. */
export interface Writer {
  providers: readonly ProviderInfo[] | undefined
  failed: boolean
}

/** "ready": the studio can ask its provider (Gemini or OpenAI) for designs; "none": it cannot (the provider says so); "loading": not read yet; "unknown": the read failed. */
export type WriterState = 'loading' | 'ready' | 'none' | 'unknown'

export function writerState(w: Writer): WriterState {
  if (w.providers !== undefined) return layoutProvider(w.providers)?.available ? 'ready' : 'none'
  return w.failed ? 'unknown' : 'loading'
}

/** The studio's own sentence about why the provider that writes designs cannot be used (the provider's note); undefined when it can, or when the studio says nothing. */
export function writerNote(w: Writer): string | undefined {
  const writer = layoutProvider(w.providers)
  return writer && !writer.available && writer.note.trim() !== '' ? writer.note : undefined
}

/**
 * The mode a campaign has, or will be made with: the one the draft holds; a draft of a campaign that does not exist yet holds none until
 * the person chooses, and then it is "ai" while the model can be used and "standard" while it cannot (loading and a failed read count as cannot).
 */
export const designModeOf = (draft: { designMode?: DesignMode }, w: Writer): DesignMode =>
  draft.designMode ?? (writerState(w) === 'ready' ? 'ai' : 'standard')

/**
 * The mode the screen shows. A campaign set to "ai" on a studio that cannot ask the model is shown as a standard one: the design it will use is
 * the standard one it has, and the cards of the standard designs must be there to choose from (a switch to the model would do nothing).
 * The exception is a campaign whose design is a made one (imported, or made by the model earlier): the studio keeps that design with no key,
 * so the screen keeps showing it as the campaign's design.
 */
export const shownModeOf = (
  mode: DesignMode,
  state: WriterState,
  current?: Pick<TemplateInfo, 'source'>
): DesignMode => (state === 'none' && !(current && isMade(current)) ? 'standard' : mode)

/** The card that is checked: with the model designing, no standard card is, whatever the saved id is (the id is only what a fallback would use). */
export function checkedValue(
  mode: DesignMode,
  templateId: string,
  templates: readonly Pick<TemplateInfo, 'id' | 'source'>[]
): string {
  return mode === 'ai' && !templates.some((t) => t.id === templateId && isMade(t)) ? '' : templateId
}

/** Whether the picker has a card to choose: a made design always, a standard one only when they are drawn. */
export const hasRadio = (templates: readonly Pick<TemplateInfo, 'source'>[], showStandard: boolean): boolean =>
  templates.some((t) => isMade(t) || showStandard)

/** The closed row's words for the design: the design's name; with the model designing and no design of its own yet, who will design. */
export function designWords(
  mode: DesignMode,
  template: Pick<TemplateInfo, 'name' | 'source'> | undefined,
  writerName?: string
): string | undefined {
  if (mode === 'ai' && !(template && isMade(template))) return designerWords(writerName).willDesign
  return template?.name
}

/** What the brief's lead says: a title, a quiet line under it, and whether the spark (a model made this) is drawn. Nothing while the model's state is not known. */
export interface Lead {
  title: string
  line?: string
  spark: boolean
}

export function designLead(
  mode: DesignMode,
  current: Pick<TemplateInfo, 'source' | 'provider'> | undefined,
  state: WriterState,
  note: string | undefined,
  writerName?: string
): Lead | undefined {
  if (state === 'loading') return undefined
  if (mode === 'standard')
    return { title: LAYOUT_WORDS.standard, ...(state === 'none' && note ? { line: note } : {}), spark: false }
  const source = current ? sourceOf(current) : 'standard'
  // "Designed by" is said only of a design a model made and the studio names the maker of.
  if (source === 'model')
    return {
      title: LAYOUT_WORDS.designedBy + ' ' + providerName(current?.provider),
      line: LAYOUT_WORDS.fromBrief,
      spark: true
    }
  if (source === 'imported') return { title: LAYOUT_WORDS.importedDesign, spark: false }
  return { title: designerWords(writerName).willDesign, line: LAYOUT_WORDS.fromBrief, spark: false }
}

// ---------------------------------------------------------------- banners follow a standard design

/** The studio's wide bound (2.2 to 1, inclusive): a size at least this much wider than it is tall follows the design's family, not the design. */
export const isBanner = (f: Pick<Format, 'width' | 'height'>): boolean => f.height > 0 && f.width / f.height >= 2.2

/** The standard design a made design's wide and strip sizes follow: the studio's name for it, or the name of the standard design of that id. */
export function familyName(
  t: Pick<TemplateInfo, 'family' | 'familyName'>,
  templates: readonly Pick<TemplateInfo, 'id' | 'name'>[]
): string | undefined {
  return t.familyName ?? (t.family ? templates.find((x) => x.id === t.family)?.name : undefined)
}

/** "Banners follow Arch" once a made design with a family is the campaign's, "Banners follow a standard design" before; nothing when no chosen size is a banner. */
export function bannerLine(
  formats: readonly Pick<Format, 'width' | 'height'>[],
  current: Pick<TemplateInfo, 'source' | 'family' | 'familyName'> | undefined,
  templates: readonly Pick<TemplateInfo, 'id' | 'name'>[]
): string | undefined {
  if (!formats.some(isBanner)) return undefined
  const family = current && isMade(current) ? familyName(current, templates) : undefined
  return family ? LAYOUT_WORDS.bannersFollow + ' ' + family : LAYOUT_WORDS.bannersStandard
}

// ---------------------------------------------------------------- what a production did about the design

const OUTCOMES: ReadonlySet<string> = new Set(['made', 'kept', 'fallback'])

const str = (v: unknown): string | undefined => (typeof v === 'string' && v !== '' ? v : undefined)

/** result.design of a production, read defensively: undefined for anything that is not the block the studio writes. */
export function produceDesignOf(result: JsonObject | undefined): ProduceDesign | undefined {
  const d = result?.design
  if (typeof d !== 'object' || d === null || Array.isArray(d)) return undefined
  const o = d as JsonObject
  const outcome = str(o.outcome)
  const templateId = str(o.templateId)
  const name = str(o.name)
  if (!outcome || !OUTCOMES.has(outcome) || !templateId || !name) return undefined
  const source = o.source === 'model' || o.source === 'file' || o.source === 'standard' ? o.source : 'standard'
  const candidates = Array.isArray(o.candidates) ? o.candidates.filter((c): c is string => typeof c === 'string') : []
  const index = typeof o.index === 'number' ? o.index : undefined
  const reason = str(o.reason)
  const message = str(o.message)
  return {
    outcome: outcome as ProduceDesign['outcome'],
    templateId,
    name,
    source,
    candidates,
    ...(index !== undefined ? { index } : {}),
    ...(reason ? { reason } : {}),
    ...(message ? { message } : {})
  }
}

/**
 * The studio's sentence when the last production could not make a design and used a standard one: only while the campaign still has the model
 * designing and still has the design that production used (a later choice makes it out of date). Never the code.
 */
export function designNote(
  design: (Pick<CampaignDesignView, 'mode'> & { current: Pick<DesignInfo, 'templateId'> }) | undefined,
  produced: ProduceDesign | undefined
): string | undefined {
  if (
    !design ||
    !produced ||
    produced.outcome !== 'fallback' ||
    design.mode !== 'ai' ||
    design.current.templateId !== produced.templateId
  )
    return undefined
  return produced.message
}

/** The design stage's own finish event of a job: who made the design, when the studio names them. */
function designFinish(events: readonly JobEvent[] | undefined): JobEvent | undefined {
  return events?.find((e) => e.type === 'stageFinished' && e.stage === 'design')
}

/** What the production card says about the design: a made design with its name and maker, or the studio's sentence when a standard one was used instead. Nothing for a kept design. */
export type DesignLine =
  | { kind: 'made'; name: string; /** The maker, as the studio names it ("Gemini"). */ by?: string }
  | { kind: 'fallback'; message: string }

export function designLine(job: Pick<Job, 'result' | 'events'>): DesignLine | undefined {
  const d = produceDesignOf(job.result)
  if (!d) return undefined
  if (d.outcome === 'fallback') return d.message ? { kind: 'fallback', message: d.message } : undefined
  if (d.outcome !== 'made') return undefined
  const data = designFinish(job.events)?.data
  const provider = str(data?.provider)
  // The maker is named only when the studio's own event names it.
  return { kind: 'made', name: d.name, ...(provider ? { by: providerName(provider) } : {}) }
}

// ---------------------------------------------------------------- the matrix's Design row

/** A design as the studio describes it, in the shape the cards use. */
export const listedOf = (
  d: DesignInfo
): Pick<TemplateInfo, 'source' | 'provider' | 'model' | 'family' | 'familyName'> => ({
  source: d.source === 'model' || d.source === 'file' ? 'made' : 'builtIn',
  ...(d.source === 'model' && d.provider ? { provider: d.provider } : {}),
  ...(d.model ? { model: d.model } : {}),
  ...(d.family ? { family: d.family } : {}),
  ...(d.familyName ? { familyName: d.familyName } : {})
})

/** What the next production does about the design, in a few words; nothing when it just uses the design the campaign has. */
export function nextWords(
  v: Pick<CampaignDesignView, 'next'> & { current: Pick<DesignInfo, 'source'> },
  writerName?: string
): string | undefined {
  // A campaign that has a standard design already and will use one again has nothing new to say.
  return v.next === 'design'
    ? designerWords(writerName).nextDesign
    : v.next === 'fallback' && v.current.source !== 'standard'
      ? LAYOUT_WORDS.nextStandard
      : undefined
}

/** The studio's sentence for why the next production will use a standard design: only the one it gives (the model is not set up); other reasons are codes. */
export const nextReasonNote = (
  v: Pick<CampaignDesignView, 'next' | 'nextReason' | 'unavailableNote'>
): string | undefined => (v.next === 'fallback' && v.nextReason === 'unavailable' ? v.unavailableNote : undefined)
