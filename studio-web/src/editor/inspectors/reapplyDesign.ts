/*
 * What "Re-apply design" says. The link sits at the end of the Design section with one plain line under it, and once the studio
 * has answered a toast says only what happened: a creative that nobody changed comes back as it was, and then nothing is laid out
 * differently; otherwise the layout was redone and what the person changed by hand stays.
 * (It never offers an undo: whether there is one to offer is the Undo button's to say.)
 */
export const LAID_OUT_AGAIN = {
  nothing: 'Already laid out: nothing changed.',
  done: 'Laid out again. Your own changes were kept.',
  /** The text of the quiet link at the end of the Design section. */
  link: 'Re-apply design',
  /** The one line under the link: what it does, and what it keeps. It is short on purpose, to fit one line of the panel. */
  explain: 'Fits this size to the design again. Edits are kept.',
  /** The whole sentence, the link's title (hover and screen readers), so the brief and the brand kit are still said. */
  full: 'Fits this size to the design again, with the latest brief and brand kit. Your own changes are kept.',
} as const

/** The sentence for the answer: `unchanged` is true when the layers and the artboard are the same before and after. */
export function laidOutWords(unchanged: boolean): string {
  return unchanged ? LAID_OUT_AGAIN.nothing : LAID_OUT_AGAIN.done
}

/**
 * Whether a creative can be laid out again: one that was built from a design has an origin, and the studio refuses the others
 * (they were not built from a design, so there is nothing to fit them to).
 */
export function canReapply(doc: { origin?: unknown }): boolean {
  return doc.origin !== undefined && doc.origin !== null
}
