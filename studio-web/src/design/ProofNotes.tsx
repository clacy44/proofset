import type { MadeLayoutView } from '../api/types'
import { plural } from '../shared/text'
import { FindingLine } from './FindingLine'
import { proofView, sizeText } from './proofModel'
import './proof-notes.css'

/** The words the page says itself about what a design's check found. */
export const PROOF_WORDS = {
  heading: (sizes: number) => 'What the check found at ' + plural(sizes, 'size'),
  none: 'Nothing to report at any size.'
} as const

/**
 * What the check of a design found at its sizes, as the studio wrote it: a block for each size it names (the size, its pixels, and the parts in
 * its brackets as small tags), with one row for each sentence under it, the finding first and its reason after. A sentence that names no size is
 * a row of its own. A design checked before the studio counted the sizes has one sentence for each size, and those are shown the same way. The
 * size above a block is for the eye: each row carries its own size in hidden text, so that a screen reader reads the row as the sentence the
 * studio wrote, brackets and colons included. A design that was not checked at any size says nothing: there is nothing to report on and nothing to say
 * about it.
 */
export function ProofNotes({ proof, className }: { proof: MadeLayoutView['proof']; className?: string }) {
  if (proof.sizes <= 0 && proof.notes.length === 0) return null
  const { blocks } = proofView(proof.notes)
  const heading = PROOF_WORDS.heading(proof.sizes)
  return (
    <span className={className ? 'lm-proof ' + className : 'lm-proof'} data-proof="">
      <span className="lm-proof-h">{heading}</span>
      {blocks.length > 0 ? (
        <>
          <span className="lm-proof-list" role="region" aria-label={heading} tabIndex={0}>
            {blocks.map((block, b) => (
              <span key={b} className="lm-proof-block">
                {block.size ? (
                  <span className="lm-proof-size" aria-hidden="true">
                    <span className="lm-proof-name">{block.size.name}</span>
                    <span className="lm-proof-px">{block.size.pixels}</span>
                    {block.size.tags.map((tag, t) => (
                      <span key={t} className="lm-proof-tag">
                        {tag}
                      </span>
                    ))}
                  </span>
                ) : null}
                <span className="lm-proof-notes" role="list">
                  {block.findings.map((finding, i) => (
                    <span key={i} className="lm-proof-note" role="listitem">
                      {block.size ? <span className="sr-only">{sizeText(block.size)}</span> : null}
                      <FindingLine head={finding.head} reason={finding.reason} />
                    </span>
                  ))}
                </span>
              </span>
            ))}
          </span>
        </>
      ) : (
        <span className="lm-proof-none">{PROOF_WORDS.none}</span>
      )}
    </span>
  )
}
