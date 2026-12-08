/*
 * The five-step path, computed from what the server reports about a campaign: each step's state and words, and the address of each step.
 * Pure functions: nothing here fetches or renders. The "next step" band is in nextStep.ts; the top bar's tally is in tally.ts.
 */
import type { CampaignView, HeroState, Matrix, ReviewResult } from '../api/types'
import { staleBecause, staleTally } from '../review/reviewModel'
import { needReviewWords } from '../shared/creativeState'
import { campaignPath, editorPath, exportPath, picturesPath, reviewPath } from '../shared/paths'
import { plural } from '../shared/text'

export type StepKey = 'brief' | 'assets' | 'design' | 'review' | 'export'
export type StepState = 'done' | 'current' | 'todo' | 'locked'

export const STEP_ORDER: readonly StepKey[] = ['brief', 'assets', 'design', 'review', 'export']
export const STEP_LABELS: Record<StepKey, string> = {
  brief: 'Brief',
  assets: 'Assets',
  design: 'Design',
  review: 'Review',
  export: 'Export'
}

/** What the screens know about one campaign. */
export interface CampaignFacts {
  view: CampaignView
  /** The matrix, when it has loaded: its failures give reasons, its cells say what was reviewed. */
  matrix?: Matrix
  /** How many export records exist. */
  exportCount: number
  /** The stored reviews, when they were read: they say which reviews are out of date and why. */
  reviews?: readonly ReviewResult[]
}

export interface StepSummary {
  key: StepKey
  label: string
  state: StepState
  /** The real state in a few words, at most about 14 characters. */
  text: string
  /** The longer wording, for a tooltip. */
  detail: string
  /** The text needs attention. */
  attention: boolean
  /** Not finished, and not an error: drawn in amber ("1 stand-in"). */
  warn: boolean
  done: boolean
  locked: boolean
  /** Why a locked step is not available yet. Only a locked step has one. */
  lockedReason?: string
}

export interface HeroProduct {
  id: string
  /** The name a person gave the product; a product with no name is numbered, never shown by its identifier. */
  name: string
}

/** The products whose hero picture is in the given state, as the studio reports it (the campaign view's `heroes`). */
export function productsWithHero(view: CampaignView, state: HeroState): HeroProduct[] {
  const out: HeroProduct[] = []
  view.campaign.brief.products.forEach((p, i) => {
    if (view.heroes[p.id] === state) out.push({ id: p.id, name: p.name.trim() || 'Product ' + (i + 1) })
  })
  return out
}

export interface Basics {
  problems: number
  products: number
  expected: number
  documents: number
  failed: number
  blocking: number
  warnings: number
  approved: number
  /** Created creatives whose stored review counts as they are now (the studio's own count). */
  reviewed: number
  /** Products whose hero is a real or generated picture, nothing, or a stand-in. */
  heroPictures: number
  noHero: number
  standIns: number
  exports: number
  /** Reviews that no longer count, by the studio's reason; undefined when the reviews were not read. */
  stale: ReturnType<typeof staleTally> | undefined
}

/** The numbers the step texts and the next-step band are worked out from. */
export function basics(f: CampaignFacts): Basics {
  const { view } = f
  const products = view.campaign.brief.products.length
  const noHero = productsWithHero(view, 'none').length
  const standIns = productsWithHero(view, 'standIn').length
  return {
    problems: view.briefProblems.length,
    products,
    heroPictures: products - noHero - standIns,
    noHero,
    standIns,
    ...view.counts,
    exports: f.exportCount,
    stale: f.reviews ? staleTally(f.reviews) : undefined
  }
}

/** How many created creatives have no current review, from the studio's own counts: the number the top bar tally counts too (needs review + unknown). */
export const needCount = (b: Basics) => Math.max(0, b.documents - b.reviewed)

/** The short state of the review step: the worst thing first ("1 to fix"), then how far approval has come ("12/60 approved"). */
function reviewText(b: Basics, blocked: boolean, allApproved: boolean): string {
  if (blocked) return b.blocking + ' to fix'
  if (allApproved) return 'All approved'
  if (b.stale && b.stale.total > 0) return needReviewWords(Math.max(b.stale.total, needCount(b)))
  if (b.reviewed === 0) return 'Not reviewed'
  if (b.approved > 0) {
    const of = b.approved + '/' + b.expected + ' approved'
    return of.length <= 14 ? of : b.approved + ' approved'
  }
  if (b.warnings > 0) return plural(b.warnings, 'warning')
  if (b.reviewed < b.documents) return needReviewWords(b.documents - b.reviewed)
  return '0 approved'
}

/** The same in full, for the tooltip: every part of the review that has something to say. */
function reviewDetail(b: Basics, blocked: boolean, allApproved: boolean): string {
  if (allApproved) return 'All approved'
  if (b.reviewed === 0 && !(b.stale && b.stale.total > 0)) return 'Not reviewed'
  const parts = [
    blocked ? b.blocking + ' to fix' : '',
    b.stale && b.stale.total > 0
      ? 'Needs review: ' + Math.max(b.stale.total, needCount(b)) + ' (' + staleBecause(b.stale) + ')'
      : '',
    b.approved + ' of ' + b.expected + ' approved',
    b.warnings > 0 ? plural(b.warnings, 'warning') : '',
    b.reviewed < b.documents && !(b.stale && b.stale.total > 0)
      ? b.documents - b.reviewed + ' without a current review'
      : ''
  ]
  return parts.filter(Boolean).join(', ')
}

/** The five steps with their state. `active` is the step the person is looking at; it takes the "current" mark. */
export function computeSteps(f: CampaignFacts, active?: StepKey): StepSummary[] {
  const b = basics(f)
  const allApproved = b.expected > 0 && b.approved === b.expected
  const created = b.documents > 0
  const blocked = b.blocking > 0

  // "text" is the short state under a stage (about 14 characters at most); "detail" is the full wording for a tooltip.
  const raw: Record<
    StepKey,
    {
      done: boolean
      locked: boolean
      lockedReason?: string
      text: string
      detail?: string
      attention: boolean
      warn?: boolean
    }
  > = {
    brief: {
      done: b.problems === 0,
      locked: false,
      // A brief with no creative yet is a draft, not a fault: "N left" (ruling G6). Once creatives exist the same problems are "to fix".
      text: b.problems === 0 ? 'Complete' : b.problems + (created ? ' to fix' : ' left'),
      detail:
        b.problems === 0
          ? 'The brief is complete'
          : plural(b.problems, 'thing') + (created ? ' to fix in the brief' : ' left in the brief'),
      attention: b.problems > 0
    },
    // A stand-in picture is not a finished hero: every creative that uses it is marked To fix in review.
    assets: {
      done: b.products > 0 && b.noHero === 0 && b.standIns === 0,
      locked: false,
      // A picture the person chose to use (a stand-in included) counts in the fraction; the amber says a stand-in is among them.
      text:
        b.products === 0
          ? 'No products'
          : b.noHero === 0 && b.standIns > 0
            ? plural(b.standIns, 'stand-in')
            : b.heroPictures + b.standIns + '/' + b.products + ' pictures',
      detail:
        b.products === 0
          ? 'No products yet'
          : b.noHero === 0 && b.standIns > 0
            ? b.standIns +
              ' of ' +
              b.products +
              (b.standIns === 1 ? ' products has a stand-in picture' : ' products have stand-in pictures')
            : b.heroPictures +
              b.standIns +
              ' of ' +
              b.products +
              ' products have a picture' +
              (b.standIns > 0 ? ', ' + plural(b.standIns, 'stand-in') + ' among them' : ''),
      attention: false,
      warn: b.products > 0 && b.standIns > 0
    },
    design: {
      done: created && b.documents === b.expected,
      locked: b.problems > 0,
      lockedReason: 'Finish the brief first',
      text:
        b.failed > 0
          ? b.failed + ' failed'
          : created
            ? plural(b.documents, 'creative')
            : b.problems > 0
              ? 'Waiting'
              : 'Not created',
      detail:
        b.failed > 0
          ? b.documents + ' created, ' + b.failed + ' failed'
          : created
            ? plural(b.documents, 'creative') + ' of ' + b.expected
            : b.problems > 0
              ? 'Waits for the brief'
              : 'No creatives created yet',
      attention: b.failed > 0
    },
    review: {
      done: allApproved,
      locked: !created,
      lockedReason: 'Create creatives first',
      text: !created ? 'Waiting' : reviewText(b, blocked, allApproved),
      detail: !created ? 'Waits for creatives' : reviewDetail(b, blocked, allApproved),
      attention: blocked
    },
    // The export page offers "All", "Selected" and "Approved", so a creative can be exported before it is approved. The step follows
    // the page: it waits only while nothing is created. With creatives and none approved it is open and reads "0 approved".
    export: {
      done: allApproved && b.exports > 0,
      locked: !created,
      lockedReason: 'Create creatives first',
      text: !created ? 'Waiting' : b.exports > 0 ? plural(b.exports, 'export') : b.approved + ' approved',
      detail: !created
        ? 'Nothing to export yet'
        : b.exports > 0
          ? plural(b.exports, 'export')
          : b.approved + ' approved',
      attention: false
    }
  }

  return STEP_ORDER.map((key) => {
    const s = raw[key]
    const state: StepState = key === active ? 'current' : s.locked ? 'locked' : s.done ? 'done' : 'todo'
    return {
      key,
      label: STEP_LABELS[key],
      state,
      text: s.text,
      detail: s.detail ?? s.text,
      attention: s.attention,
      warn: s.warn ?? false,
      done: s.done,
      locked: s.locked,
      ...(s.locked ? { lockedReason: s.lockedReason } : {})
    }
  })
}

/** The screen of each step of the path. The Design step's work is done on the campaign page (the creatives pane) and in the editor. */
export const stepAddress = (campaignId: string, step: StepKey): string => {
  switch (step) {
    case 'brief':
      return campaignPath(campaignId)
    case 'assets':
      return picturesPath(campaignId)
    case 'design':
      return campaignPath(campaignId)
    case 'review':
      return reviewPath(campaignId)
    case 'export':
      return exportPath(campaignId)
  }
}

/**
 * The first creative that exists, in the order the studio lists them: product, then size, then language. undefined when none exists
 * (or the list has not been read).
 */
export function firstCreative(
  matrix: Pick<Matrix, 'products' | 'formats' | 'locales' | 'cells'> | undefined
): { productId: string; formatId: string; locale: string } | undefined {
  if (!matrix) return undefined
  const made = new Set(
    matrix.cells.filter((c) => c.exists).map((c) => JSON.stringify([c.productId, c.formatId, c.locale]))
  )
  for (const p of matrix.products) {
    for (const f of matrix.formats) {
      for (const locale of matrix.locales) {
        if (made.has(JSON.stringify([p.id, f.id, locale]))) return { productId: p.id, formatId: f.id, locale }
      }
    }
  }
  return undefined
}

/**
 * Where the step bar's "Design" step goes: the editor, on the first creative that exists; the campaign page, whose creatives pane offers
 * "Create creatives", when none does.
 */
export function designAddress(
  campaignId: string,
  matrix: Pick<Matrix, 'products' | 'formats' | 'locales' | 'cells'> | undefined
): string {
  const first = firstCreative(matrix)
  return first ? editorPath(campaignId, first) : stepAddress(campaignId, 'design')
}
