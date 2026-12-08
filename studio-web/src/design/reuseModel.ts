/*
 * Taking a design of another brand into a campaign: what the list says about each design, and what each answer of the studio means to the
 * page. Pure functions (the one call is passed in). Nothing is invented: a design is taken only when the studio answered 201, and every
 * sentence of a refusal is the studio's own.
 */
import { isApiError } from '../api/http'
import { takeLayout } from '../api/layouts'
import type { MadeLayoutView, ReusableLayout } from '../api/types'
import { errorText } from '../shared/errors'
import { writerLine } from './layoutModel'

/** The words the page says itself here (the studio's own sentences are never in this list). */
export const REUSE_WORDS = {
  /** The quiet control under the cards. */
  open: 'From other brands',
  reading: 'Reading the designs\u2026',
  empty: 'No design from another brand has been accepted yet.',
  use: 'Use here',
  /** The button while the studio proves the design against this campaign's words, fonts, languages and sizes. */
  checking: 'Checking it against this campaign\u2026',
  /** Above the studio's sentences when it refused the design. */
  doesNotFit: 'This design does not fit this campaign:'
} as const

/** "Made for MigaSol": the brand the design was made for (the studio always names one). */
export const madeForLine = (l: Pick<ReusableLayout, 'brandName'>): string => 'Made for ' + l.brandName

/** Who wrote the design ("Gemini · gemini-3-pro"), only when the studio says; nothing for an imported one. */
export const writtenBy = (l: Pick<ReusableLayout, 'provider' | 'model'>): string | undefined =>
  l.provider ? writerLine(l.provider, l.model) : undefined

/** The line that says a taken design is the brand's now. */
export const belongsLine = (name: string): string => name + ' now belongs to this brand too.'

/** The studio's sentence about the design it removed to make room (the last of the proof's notes, appended after the proof's own). */
const REMOVED = /^The oldest unused made design, [\s\S]* was removed to make room for a new one\.$/

/** That sentence, as the studio wrote it, when the proof's notes hold it. */
export const removalSentence = (notes: readonly string[]): string | undefined =>
  [...notes].reverse().find((n) => REMOVED.test(n))

export type TakeOutcome =
  /** 201: the design is this brand's now. `removal` is the studio's sentence when it had to remove another design for room. */
  | { kind: 'taken'; layout: MadeLayoutView; line: string; removal?: string }
  /** 422: the design does not fit this campaign; the studio's sentences, as it wrote them. */
  | { kind: 'refused'; lead: string; problems: string[] }
  /** Anything else (409, 404, 400, the studio not reached): one sentence, as the studio or the page's usual words have it. */
  | { kind: 'said'; message: string }

export function takenOutcome(layout: MadeLayoutView): TakeOutcome {
  const removal = removalSentence(layout.proof.notes)
  return { kind: 'taken', layout, line: belongsLine(layout.name), ...(removal ? { removal } : {}) }
}

/** What a failed taking means: a 422 with the studio's sentences is a refusal; every other failure is one sentence. */
export function failedOutcome(e: unknown): Exclude<TakeOutcome, { kind: 'taken' }> {
  if (isApiError(e) && e.status === 422 && e.code === 'layout_refused' && e.problems.length > 0)
    return { kind: 'refused', lead: REUSE_WORDS.doesNotFit, problems: e.problems }
  return { kind: 'said', message: errorText(e) }
}

/** Takes the design into the campaign: the one outcome that says what happened (no success without a 201). */
export async function takeHere(
  campaignId: string,
  layout: Pick<ReusableLayout, 'id'>,
  take: typeof takeLayout = takeLayout
): Promise<TakeOutcome> {
  try {
    return takenOutcome(await take(campaignId, layout.id))
  } catch (e) {
    return failedOutcome(e)
  }
}
