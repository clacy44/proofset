/** What a sentence says first and what it says because of it: the words before its first colon, and the words after it. */
export interface Finding {
  head: string
  reason?: string
}

const SEPARATOR = ': '

/** Splits a sentence at its first colon that is followed by a space; a sentence without one, or with nothing after it, is the head alone. */
export function splitFinding(text: string): Finding {
  const at = text.indexOf(SEPARATOR)
  if (at <= 0 || at + SEPARATOR.length >= text.length) return { head: text }
  return { head: text.slice(0, at), reason: text.slice(at + SEPARATOR.length) }
}

/** The sentence a finding was split from, word for word. */
export const findingText = (f: Finding): string => (f.reason === undefined ? f.head : f.head + SEPARATOR + f.reason)
