import { findingText, splitFinding, type Finding } from './findingText'
import { hasQuotationMark, looksLikeSizeName, SHAPE_WORDS, shapeOfSize } from './shapeWords'

/** The size a check's sentence names: its name, its pixels as the studio wrote them, and the parts in its brackets (shape, languages, copy). */
export interface ProofSize {
  name: string
  pixels: string
  tags: string[]
}

/** What the check found at one size (or, with no size, what it found of the design as a whole), one finding to a sentence. */
export interface ProofBlock {
  size?: ProofSize
  findings: Finding[]
}

export interface ProofView {
  blocks: ProofBlock[]
}

const SIZE_NOTE = /^(.+?) ((\d+)[x\u00d7](\d+)) \(([^)]+)\): (.+)$/s

/**
 * A note's size, read from what it begins with; absent when the words before the pixels hold a quotation mark, when its brackets do not begin
 * with a shape word, or when those words cannot be a size's name and the shape is not that of the pixels.
 */
function sizeOf(m: RegExpExecArray | null): ProofSize | undefined {
  if (!m) return undefined
  const tags = m[5].split(', ')
  const shaped = (SHAPE_WORDS as readonly string[]).includes(tags[0])
  const named =
    shaped &&
    !hasQuotationMark(m[1]) &&
    (looksLikeSizeName(m[1]) || tags[0] === shapeOfSize(Number(m[3]), Number(m[4])))
  return named ? { name: m[1], pixels: m[2], tags } : undefined
}

/** What a note says before its finding, as the studio wrote it: the size, its pixels, its brackets and the colon. */
export function sizeText(size: ProofSize): string {
  return size.name + ' ' + size.pixels + ' (' + size.tags.join(', ') + '): '
}

/** The sentence a finding was made from, word for word. */
export function proofNoteText(size: ProofSize | undefined, finding: Finding): string {
  const said = findingText(finding)
  return size === undefined ? said : sizeText(size) + said
}

/**
 * The notes of a check, one block for each size they name (in the order of the first note about it) and one for the notes that name none.
 */
export function proofView(notes: readonly string[]): ProofView {
  const blocks = new Map<string, ProofBlock>()

  for (const note of notes) {
    const m = SIZE_NOTE.exec(note)
    const size = sizeOf(m)
    const key = size ? sizeText(size) : ''
    const block = blocks.get(key) ?? { size, findings: [] }
    block.findings.push(splitFinding(size && m ? m[6] : note))
    blocks.set(key, block)
  }

  return { blocks: [...blocks.values()] }
}
