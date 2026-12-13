import type { MadeLayoutView } from '../api/types'
import { plural } from '../shared/text'

/** The words the page says itself about what a design's check found. */
export const PROOF_WORDS = {
  heading: (sizes: number) => 'What the check found at ' + plural(sizes, 'size'),
  none: 'Nothing to report at any size.'
} as const

/**
 * What the check of a design found at its sizes, one sentence to a line, as the studio wrote them (a design checked before the
 * studio counted the sizes has one line for each size, and those are shown as they are). A design that was not checked at any size
 * says nothing: there is nothing to report on and nothing to say about it.
 */
export function ProofNotes({ proof, className }: { proof: MadeLayoutView['proof']; className?: string }) {
  if (proof.sizes <= 0 && proof.notes.length === 0) return null
  return (
    <span className={className ? 'lm-proof ' + className : 'lm-proof'} data-proof="">
      <span className="lm-proof-h">{PROOF_WORDS.heading(proof.sizes)}</span>
      {proof.notes.length > 0 ? (
        <span className="lm-proof-list" role="list">
          {proof.notes.map((n, i) => (
            <span key={i} className="lm-proof-note" role="listitem">
              {n}
            </span>
          ))}
        </span>
      ) : (
        <span className="lm-proof-none">{PROOF_WORDS.none}</span>
      )}
    </span>
  )
}
