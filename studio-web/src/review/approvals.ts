/*
 * Approving a creative, and what to say when the studio refuses. The refusals are the studio's own (contract G.2):
 * 409 not_reviewed, 409 blocking_issues (with the blocking outcomes) and 409 revision_conflict.
 */
import { approveDocument } from '../api/reviews'
import { isApiError, type CreativeRef } from '../api/http'
import type { Approval, CheckOutcome } from '../api/types'
import { errorText } from '../shared/errors'

export type Refusal =
  | { kind: 'notReviewed'; text: string }
  | { kind: 'blocking'; text: string; outcomes: CheckOutcome[] }
  | { kind: 'changed'; text: string }
  | { kind: 'other'; text: string }

/** An approval's refusal in plain words. Anything the studio did not name is given as its own message. */
export function refusalOf(e: unknown): Refusal {
  if (isApiError(e)) {
    if (e.code === 'not_reviewed') {
      return {
        kind: 'notReviewed',
        text: 'This creative has not been reviewed since its last change, so it cannot be approved yet.'
      }
    }
    if (e.code === 'blocking_issues') {
      const outcomes = (e.details?.outcomes ?? []).filter((o) => o.status === 'blocking')
      return {
        kind: 'blocking',
        text:
          outcomes.length === 1
            ? 'This creative has something to fix, so it cannot be approved yet. Fix it first:'
            : 'This creative has things to fix, so it cannot be approved yet. Fix these first:',
        outcomes: outcomes.length > 0 ? outcomes : (e.details?.outcomes ?? [])
      }
    }
    if (e.code === 'revision_conflict') {
      return {
        kind: 'changed',
        text: 'This creative changed after the review you are looking at, so the approval was not recorded. Review it again to approve the current version.'
      }
    }
  }
  return { kind: 'other', text: errorText(e) }
}

export interface Refused {
  key: string
  refusal: Refusal
}

export interface BulkApproveResult {
  approved: string[]
  refused: Refused[]
}

export interface ApproveTarget {
  ref: CreativeRef
  revision: number
}

/**
 * Approves the creatives one by one, in the order given, never stopping at a refusal. `onProgress` hears how many
 * are done after each one. `approve` is the studio's call; it is a parameter so that the loop can be tested.
 */
export async function approveOneByOne(
  targets: readonly ApproveTarget[],
  onProgress?: (done: number, total: number) => void,
  approve: (ref: CreativeRef, revision: number) => Promise<Approval> = (ref, revision) =>
    approveDocument(ref, { revision })
): Promise<BulkApproveResult> {
  const out: BulkApproveResult = { approved: [], refused: [] }
  let done = 0
  for (const t of targets) {
    const key = t.ref.productId + '/' + t.ref.formatId + '/' + t.ref.locale
    try {
      await approve(t.ref, t.revision)
      out.approved.push(key)
    } catch (e) {
      out.refused.push({ key, refusal: refusalOf(e) })
    }
    done += 1
    onProgress?.(done, targets.length)
  }
  return out
}
