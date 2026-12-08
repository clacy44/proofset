/*
 * The one vocabulary of a creative's state, for every screen. A creative is in exactly one of five states, each with
 * one word, one tone and one shape, so the matrix, the review, the export and the editor never say it differently.
 *
 *   To fix        a blocking check failed; it cannot be approved until it is fixed
 *   To look at    a warning, or something the studio could not check; a person decides
 *   Ready         every check passed and nobody has approved it yet
 *   Approved      a person approved it, and the approval still counts
 *   Needs review  never reviewed, or edited (or its brand kit saved) since its last review
 *
 * "Not created" and "does not fit" are not states of a creative: nothing exists to be in a state, so the mapping
 * below answers undefined for them and the screen says what is missing in its own words.
 */
import type { MatrixCell, Status } from '../api/types'
import type { BadgeGlyph } from '../ui/StatusBadge'

export type CreativeStateKey = 'toFix' | 'toLookAt' | 'ready' | 'approved' | 'needsReview'

/** The colour family of a state: block (red), warn (amber), ok (green), quiet (ink). */
export type CreativeTone = 'block' | 'warn' | 'ok' | 'quiet'

export interface CreativeStateSpec {
  key: CreativeStateKey
  /** The word, in sentence case, as it is shown everywhere. */
  label: string
  tone: CreativeTone
  /** The shape that tells it apart without colour. */
  icon: BadgeGlyph
  /** One sentence for a tooltip or a legend. */
  meaning: string
}

export const CREATIVE_STATES: Record<CreativeStateKey, CreativeStateSpec> = {
  toFix: {
    key: 'toFix',
    label: 'To fix',
    tone: 'block',
    icon: 'square',
    meaning: 'A check failed. It cannot be approved until it is fixed.'
  },
  toLookAt: {
    key: 'toLookAt',
    label: 'To look at',
    tone: 'warn',
    icon: 'triangle',
    meaning: 'Worth a look before approving: a warning, or something the studio could not check.'
  },
  needsReview: {
    key: 'needsReview',
    label: 'Needs review',
    tone: 'quiet',
    icon: 'dot',
    meaning: 'Not reviewed yet, or changed since it was reviewed.'
  },
  ready: {
    key: 'ready',
    label: 'Ready',
    tone: 'ok',
    icon: 'ring',
    meaning: 'Every check passed. Waiting for a person to approve it.'
  },
  approved: { key: 'approved', label: 'Approved', tone: 'ok', icon: 'check', meaning: 'A person approved it.' }
}

/** Worst first: the order a list of states is read in, and the order a legend shows them. */
export const CREATIVE_STATE_ORDER: readonly CreativeStateKey[] = [
  'toFix',
  'toLookAt',
  'needsReview',
  'ready',
  'approved'
]

/** The states the review screen and the matrix model already name (ReviewState, and the created cases of CellState). */
export type ServerState = 'blocked' | 'warning' | 'notChecked' | 'passed' | 'approved' | 'notReviewed' | 'outOfDate'

/** One of the studio's review states as a creative state. */
export function creativeStateOfState(state: ServerState): CreativeStateKey {
  switch (state) {
    case 'blocked':
      return 'toFix'
    case 'warning':
    case 'notChecked':
      return 'toLookAt'
    case 'passed':
      return 'ready'
    case 'approved':
      return 'approved'
    case 'notReviewed':
    case 'outOfDate':
      return 'needsReview'
    default:
      // A state the studio did not send before: something it could not check, so a person decides.
      return 'toLookAt'
  }
}

export interface WorstFlags {
  /** A person's approval that still counts for the creative as it is now. */
  approved?: boolean
  /** The review (or the approval) no longer counts: the creative or its brand kit changed since. */
  stale?: boolean
}

/**
 * A creative's state from the worst outcome of its review. No review (null or undefined) is "Needs review", and so is
 * a review that no longer counts: a stale result is never read as passed or failed. A value this code does not know
 * is "To look at": the studio could not check it, and a person decides.
 */
export function creativeStateOfWorst(worst: Status | null | undefined, flags: WorstFlags = {}): CreativeStateKey {
  if (flags.approved) return 'approved'
  if (worst == null || flags.stale) return 'needsReview'
  switch (worst) {
    case 'blocking':
      return 'toFix'
    case 'warning':
    case 'notChecked':
      return 'toLookAt'
    case 'pass':
    case 'info':
      return 'ready'
    default:
      return 'toLookAt'
  }
}

/**
 * The state of a matrix cell, from what the studio sends today (exists, approved, worst, approvalStale). undefined when
 * nothing has been created. reviewStale is the review model's own flag for a stored review that no longer counts.
 *
 * An approval that no longer counts (approvalStale) does not make the review stale: the cell is read by its review
 * again, so a blocking fault still reads "To fix". The studio sends `worst` only for a review that counts, and
 * `approved` only for an approval that counts; only reviewStale (the review model's own flag) turns a review into
 * "Needs review". That is the one difference from the matrix model's cellState, which has no such flag.
 */
export function creativeStateOfCell(
  cell: Pick<MatrixCell, 'exists' | 'approved' | 'worst' | 'approvalStale'> & { reviewStale?: boolean }
): CreativeStateKey | undefined {
  if (!cell.exists) return undefined
  return creativeStateOfWorst(cell.worst, { approved: cell.approved, stale: cell.reviewStale })
}

/** "1 needs review", "2 need review": the one sentence for how many creatives wait for a review, on every screen that says it. */
export function needReviewWords(count: number): string {
  return count + (count === 1 ? ' needs review' : ' need review')
}

/** "3 To fix": a count before the word, for a tab, a filter or a summary. */
export function creativeStateCount(key: CreativeStateKey, count: number): string {
  return count + ' ' + CREATIVE_STATES[key].label
}
