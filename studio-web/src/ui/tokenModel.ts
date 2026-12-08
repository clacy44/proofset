/*
 * The rules of a token field as pure functions: what typing, pasting and keys do, and what is announced. The
 * component only wires them to the page, so the behaviour is tested here without a browser.
 */

export interface TokenLimits {
  /** At most this many chips. */
  max?: number
  /** At most this many characters in one chip. */
  maxLength?: number
}

/*
 * splitOnComma (true unless said otherwise) is whether a comma ends a token as well as a line break. A field of whole
 * sentences ("Fresh, every morning.") turns it off: then only Enter or a line break makes a chip.
 */

/** Characters that end a token in typed or pasted text: a comma (when it splits) or a line break. */
export const hasSeparator = (text: string, splitOnComma = true): boolean =>
  (splitOnComma ? /[,\r\n]/ : /[\r\n]/).test(text)

/** Splits pasted text at commas (when it splits) and line breaks; each part is trimmed and empty parts are dropped. */
export function splitTokens(text: string, splitOnComma = true): string[] {
  return text
    .split(splitOnComma ? /[,\r\n]+/ : /[\r\n]+/)
    .map((p) => p.trim())
    .filter((p) => p.length > 0)
}

/** The same word: case is ignored, so "Garantizado" and "garantizado" are one chip. */
export const sameToken = (a: string, b: string): boolean => a.toLowerCase() === b.toLowerCase()

export interface AddOutcome {
  /** The values after the add. The same array when nothing was added. */
  next: string[]
  /** What became a chip, trimmed. */
  added: string[]
  /** The chips that already held what was offered, as they are stored: the one to pulse. */
  duplicates: string[]
  /** Parts longer than maxLength: not added. */
  tooLong: string[]
  /** Parts that would not fit under max: not added. */
  overflow: string[]
}

/** Adds what was offered to the values, in order, leaving out what is empty, repeated, too long or beyond the limit. */
export function addTokens(values: readonly string[], offered: readonly string[], limits: TokenLimits = {}): AddOutcome {
  const next = [...values]
  const out: AddOutcome = { next, added: [], duplicates: [], tooLong: [], overflow: [] }
  for (const raw of offered) {
    const part = raw.trim()
    if (!part) continue
    const same = next.find((v) => sameToken(v, part))
    if (same !== undefined) {
      if (!out.duplicates.includes(same)) out.duplicates.push(same)
    } else if (limits.maxLength !== undefined && part.length > limits.maxLength) {
      out.tooLong.push(part)
    } else if (limits.max !== undefined && next.length >= limits.max) {
      out.overflow.push(part)
    } else {
      next.push(part)
      out.added.push(part)
    }
  }
  if (out.added.length === 0) out.next = [...values]
  return out
}

/** The text of a field that has a separator in it after typing or pasting: the parts to add, and what stays in the input. */
export function takeFromText(text: string, complete: boolean, splitOnComma = true): { parts: string[]; rest: string } {
  const parts = splitTokens(text, splitOnComma)
  if (complete || (splitOnComma ? /[,\r\n]\s*$/ : /[\r\n]\s*$/).test(text)) return { parts, rest: '' }
  const lastEnd = Math.max(splitOnComma ? text.lastIndexOf(',') : -1, text.lastIndexOf('\n'), text.lastIndexOf('\r'))
  const rest = text.slice(lastEnd + 1).replace(/^\s+/, '')
  return { parts: parts.slice(0, -1), rest }
}

/** The most chips whose names an announcement lists; beyond that it says how many. */
const NAMED = 3

/** What a person who cannot see the field is told after an add: what went in, and what did not and why. */
export function announceAdd(o: AddOutcome, limits: TokenLimits = {}): string {
  const said: string[] = []
  if (o.added.length === 1) said.push('Added ' + o.added[0] + '.')
  else if (o.added.length > 1)
    said.push('Added ' + o.added.length + (o.added.length <= NAMED ? ': ' + o.added.join(', ') : '') + '.')
  if (o.duplicates.length === 1) said.push(o.duplicates[0] + ' is already there.')
  else if (o.duplicates.length > 1) said.push(o.duplicates.length + ' were already there.')
  if (o.tooLong.length > 0)
    said.push(
      (o.tooLong.length === 1 ? 'Too long' : o.tooLong.length + ' too long') +
        ': ' +
        limits.maxLength +
        ' characters at most.'
    )
  if (o.overflow.length > 0) said.push('Only ' + limits.max + ' allowed.')
  return said.join(' ')
}

/** True when the announcement is a refusal the person should also see, not only hear. */
export const isRefusal = (o: AddOutcome): boolean => o.tooLong.length > 0 || o.overflow.length > 0

export const announceRemove = (value: string): string => 'Removed ' + value + '.'

/**
 * What a screen reader hears about the chips already in the field, as the description of its input: "4 words: a, b, c,
 * …and 1 more." Nothing when there are none. The first three are named, so a long list is not read out in full.
 */
export function describeChips(values: readonly string[]): string {
  if (values.length === 0) return ''
  const named = values.slice(0, NAMED).join(', ')
  const more = values.length > NAMED ? ', …and ' + (values.length - NAMED) + ' more' : ''
  return values.length + (values.length === 1 ? ' word: ' : ' words: ') + named + more + '.'
}

// ---------------------------------------------------------------- keys

export interface InputKey {
  key: string
  /** What is typed in the input now. */
  text: string
  selectionStart: number | null
  selectionEnd: number | null
  /** An input method is composing text: its keys are not ours. */
  composing?: boolean
  /** The key is held down and auto-repeating. */
  repeat?: boolean
  /** How many chips there are. */
  count: number
  /** A comma ends a token (the default). False: only Enter does, and a comma is an ordinary character. */
  splitOnComma?: boolean
}

/**
 * What a key in the input does. "commit" adds what is typed (and the key's own character is not typed); "selectLast"
 * moves the selection to the last chip (Backspace or Left in an empty input); null leaves the key alone.
 */
export function inputKeyAction(k: InputKey): 'commit' | 'selectLast' | null {
  if (k.composing) return null
  if (k.key === 'Enter' || (k.key === ',' && k.splitOnComma !== false)) return 'commit'
  if (k.count === 0 || k.repeat) return null
  const atStart = k.selectionStart === 0 && k.selectionEnd === 0
  if (k.key === 'Backspace' && k.text === '') return 'selectLast'
  // Left at the start of half-typed text is the caret's own: only an empty input hands over to the chips.
  if (k.key === 'ArrowLeft' && atStart && k.text === '') return 'selectLast'
  return null
}

export type ChipKeyAction = { type: 'remove' } | { type: 'chip'; index: number } | { type: 'input' } | null

/** What a key does on a chip that has the focus. The ends do not wrap: Right on the last chip goes back to typing. */
export function chipKeyAction(key: string, index: number, count: number, repeat = false): ChipKeyAction {
  switch (key) {
    case 'ArrowLeft':
      return index > 0 ? { type: 'chip', index: index - 1 } : null
    case 'ArrowRight':
      return index < count - 1 ? { type: 'chip', index: index + 1 } : { type: 'input' }
    case 'Home':
      return { type: 'chip', index: 0 }
    case 'End':
      return { type: 'chip', index: count - 1 }
    case 'Backspace':
    case 'Delete':
      // a held key would eat the whole field: one chip per press
      return repeat ? null : { type: 'remove' }
    case 'Escape':
    case 'Enter':
      return { type: 'input' }
    default:
      return null
  }
}

/** Where the focus goes after the chip at index is removed: the chip that took its place, or the input. */
export function focusAfterRemove(
  index: number,
  countAfter: number
): { type: 'chip'; index: number } | { type: 'input' } {
  return index < countAfter ? { type: 'chip', index } : { type: 'input' }
}
