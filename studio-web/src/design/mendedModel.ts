import type { JsonValue } from '../api/types'
import { splitFinding, type Finding } from './findingText'
import { hasQuotationMark, looksLikeSizeName, SHAPE_WORDS, shapeOfSize } from './shapeWords'

/** One correction the studio made, taken apart for the page: its words are the server's, cut at its colons and at nothing else. */
export interface MendedRow extends Finding {
  /** A size name with its pixels that the sentence began with ("Leaderboard 728x90"), told apart from the words that follow it. */
  size?: string
  /** A shape word that the sentence began with ("tall: ..."), told apart from the words that follow it. */
  shapeLead?: string
  /** The size family the correction is about (a shape word, or "story"); absent for a correction of the whole design. */
  family?: string
}

/** The corrections about one family, in the order the studio told them. */
export interface MendedGroup {
  family: string | undefined
  label: string
  rows: MendedRow[]
}

/** What the page calls the corrections that are about no size family. */
const WHOLE_DESIGN = 'Whole design'

const FAMILY_WORDS = [...SHAPE_WORDS, 'story'].join('|')
const THE_FAMILY = new RegExp('^The (' + FAMILY_WORDS + ')\\b')
const FAMILY_LEAD = new RegExp('^(' + FAMILY_WORDS + '): (.+)$', 's')
const SIZE_HEAD = /^(.+) (\d+)[x\u00d7](\d+)$/s

/** The family an older record's "The story ..." sentence is filed under, as the studio files it: the story is a tall size. */
const STORY_FAMILY = 'tall'

const capital = (word: string): string => word.charAt(0).toUpperCase() + word.slice(1)

/** The label of a family of corrections: its word with a capital, or the whole design's. */
export const familyLabel = (family: string | undefined): string => (family ? capital(family) : WHOLE_DESIGN)

/**
 * A correction taken apart. The family is the shape the studio said it was made in when it said so ([shape]); a correction the studio said is
 * about no shape (null) has none, and its words are shown whole, cut only at their first colon. Without a word from the studio the family is the
 * shape word the sentence begins with ("The wide ...", "tall: ..."; "The story ..." is filed as tall); else the shape of the size it begins
 * with ("Leaderboard 728x90: ..."), a size that must end at the sentence's first colon; where the studio said nothing, its name must also look
 * like a size's name (letters, spaces and hyphens, five words at most), so that a quoted name is not taken for one. A head with a quotation mark is never a size's name,
 * whatever the studio said: the row keeps the studio's family and shows no size. A sentence that fits none of these has no family and is shown
 * whole, cut only at its first colon.
 */
export function mendedRow(sentence: string, shape?: string | null): MendedRow {
  if (shape === null) return splitFinding(sentence)
  const first = splitFinding(sentence)
  const size = first.reason === undefined ? null : SIZE_HEAD.exec(first.head)
  const named = size !== null && !hasQuotationMark(size[1]) && (shape !== undefined || looksLikeSizeName(size[1]))
  if (size && named && first.reason !== undefined) {
    const family = shape ?? shapeOfSize(Number(size[2]), Number(size[3]))
    return { size: first.head, ...splitFinding(first.reason), family }
  }

  const lead = FAMILY_LEAD.exec(sentence)
  if (lead) return { shapeLead: lead[1], ...splitFinding(lead[2]), family: shape ?? lead[1] }
  const word = THE_FAMILY.exec(sentence)?.[1]
  return { ...first, family: shape ?? (word === 'story' ? STORY_FAMILY : word) }
}

/** The sentence a row was made from, word for word. */
export function mendedText(row: MendedRow): string {
  const lead = row.size ?? row.shapeLead
  const rest = row.reason === undefined ? row.head : row.head + ': ' + row.reason
  return lead === undefined ? rest : lead + ': ' + rest
}

/** The corrections grouped by family, the families in the order they first appear. */
export function mendedGroups(
  sentences: readonly string[],
  shapes: readonly (string | null | undefined)[] = []
): MendedGroup[] {
  const groups = new Map<string, MendedGroup>()
  sentences.forEach((sentence, i) => {
    const row = mendedRow(sentence, shapes[i])
    const key = row.family ?? ''
    const group = groups.get(key) ?? { family: row.family, label: familyLabel(row.family), rows: [] }
    group.rows.push(row)
    groups.set(key, group)
  })
  return [...groups.values()]
}

/**
 * The shape each sentence of a layoutMended event was made in, as the event's "mends" say it: the shape word, null where the studio said the
 * correction is about the whole design, and undefined where the event did not say (no mends, or none that matches the sentence).
 */
export function mendShapes(mends: JsonValue | undefined, sentences: readonly string[]): (string | null | undefined)[] {
  return sentences.map((sentence, i) => {
    const mend = Array.isArray(mends) ? mends[i] : undefined
    if (typeof mend !== 'object' || mend === null || Array.isArray(mend) || mend.sentence !== sentence) return undefined
    if (mend.shape === null) return null
    return typeof mend.shape === 'string' && mend.shape.length > 0 ? mend.shape : undefined
  })
}
