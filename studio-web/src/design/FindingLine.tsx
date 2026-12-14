import type { Finding } from './findingText'
import './finding-line.css'

/**
 * A sentence cut at its first colon: what it says in the ink color, why in the muted one. The colon stays in the text for a screen reader and a
 * copy, so the sentence reads as the studio wrote it.
 */
export function FindingLine({ head, reason }: Finding) {
  return (
    <>
      <span className="lm-fnd-head">{head}</span>
      {reason === undefined ? null : (
        <>
          <span className="sr-only">: </span>
          <span className="lm-fnd-why">{reason}</span>
        </>
      )}
    </>
  )
}
