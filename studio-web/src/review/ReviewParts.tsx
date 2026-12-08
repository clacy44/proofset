/** Small pieces the review screen's list and detail share. */

/** A quiet separator between two facts on one line. */
export function Dot() {
  return (
    <span className="rv-dot" aria-hidden="true">
      &middot;
    </span>
  )
}

/** A refusal of the studio, in its own words, next to the button that was pressed; the screen stays usable. */
export function InlineProblem({ text, block }: { text: string; block?: boolean }) {
  return (
    <span className="inline-problem" data-block={block ? 'true' : undefined} role="alert">
      {text}
    </span>
  )
}
