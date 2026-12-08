/** The top bar's tally of a campaign's creatives, from the studio's counts and the review screen's own state counts. */
import type { Counts } from '../api/types'
import { FILTER_STATES, type StateTally } from '../review/reviewModel'
import type { CreativeStateKey } from '../shared/creativeState'

/** One state of the top bar's tally: the review screen's own word and count. */
export interface TallyState {
  key: CreativeStateKey
  count: number
}

/** What the top bar's tally says about the campaign's creatives. */
export interface Tally {
  creatives: number
  /** "none": nothing is made, so there is nothing to review. "notReviewed": nobody has reviewed any creative. "states": at least one has been. */
  review: 'none' | 'notReviewed' | 'states'
  /**
   * The states of the review screen's segmented control, in its order (To fix, To look at, Ready, Approved). "To fix" is always
   * there, a zero included: it is the answer to "can this go on". The others are there when a creative is in them. Empty until the
   * matrix and the reviews have been read.
   */
  states: TallyState[]
  /** Creatives with no review that counts. Zero until the matrix and the reviews have been read. */
  needReview: number
}

/**
 * The tally from the studio's counts: "Not reviewed" is told apart from a review with nothing to fix by the counts' own `reviewed`
 * (contract S8), and from a review that is out of date by `stored`, how many reviews are on record (undefined: not read). The states are the review screen's own, counted by the same function (tallyStates over the matrix and the stored
 * reviews); a creative whose review has not been read is counted as needing one.
 */
export function tallyOf(counts: Counts, states?: StateTally, stored?: number): Tally {
  // "Not reviewed" is said only of creatives nobody has reviewed. A review that exists but no longer counts (the brand kit or the
  // creative changed since) makes them "need review": the same words as the band. With the stored reviews unread (still loading,
  // or a screen that does not read them) nothing can be said of them, so only the count is.
  const never = counts.reviewed === 0 && stored === 0
  const unread = counts.reviewed === 0 && stored === undefined
  const review = counts.documents === 0 ? 'none' : never ? 'notReviewed' : 'states'
  if (review !== 'states' || !states || unread)
    return { creatives: counts.documents, review, states: [], needReview: 0 }
  const needReview = states.counts.needsReview + states.unknown
  // When every creative needs a review there is no current result to count: "To fix 0" would claim something nobody has checked.
  const nothingCurrent = states.total > 0 && needReview === states.total
  return {
    creatives: counts.documents,
    review,
    states: nothingCurrent
      ? []
      : FILTER_STATES.filter((k) => k === 'toFix' || states.counts[k] > 0).map((key) => ({
          key,
          count: states.counts[key]
        })),
    needReview
  }
}
