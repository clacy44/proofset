/*
 * Who chose each design's system, and why: read from the events of a design job, as pure functions.
 *
 * The server tells the cast in two places: one layoutsCast event for the whole request (every place, who chose it, and the studio's notes
 * when it chose or replaced a place) and, for each candidate, its candidateStarted event (the same facts for that candidate). Nothing is
 * invented: a job whose events hold neither has no cast, and nothing is said about it. A sentence the model wrote is cut to 200 characters
 * and is only ever shown as text.
 */
import type { JobEvent, JsonObject, JsonValue, MadeLayoutView } from '../api/types'
import { STYLE_LABELS, STYLES, type DesignStyle } from './choicesModel'

type CastView = Pick<MadeLayoutView, 'cast' | 'castReason' | 'system'>

/** Who chose a candidate's system: the model that read the campaign, or the studio's own choice. */
export type CastBy = 'model' | 'studio'

export interface CastInfo {
  by: CastBy
  /** The system in plain words: the style and the five axis values, as a person would say them. Empty when the events carried none. */
  system: string
  /** The model's own one-line reason, cut to CAST_TEXT_MAX characters. Only a place the model chose has one. */
  reason?: string
  /** The studio's notes about the cast, as the server said them. Only a place the studio chose has them. */
  notes: string[]
}

/** The most a sentence a model wrote is shown with. */
export const CAST_TEXT_MAX = 200

/** The words the page says itself about the cast. */
export const CAST_WORDS = {
  byModel: 'System chosen by the model: ',
  byStudio: 'System chosen by the studio',
  reasonLabel: 'The model\u2019s reason:',
  notesLabel: 'the studio\u2019s choice',
  /** What a slot says while the cast call is out (the page's own progress language: a word and an ellipsis). */
  choosing: 'Choosing a system\u2026'
} as const

const str = (v: JsonValue | undefined): string | undefined =>
  typeof v === 'string' && v.trim().length > 0 ? v.trim() : undefined
const num = (v: JsonValue | undefined): number | undefined =>
  typeof v === 'number' && Number.isFinite(v) ? v : undefined
const obj = (v: JsonValue | undefined): JsonObject | undefined =>
  v !== null && typeof v === 'object' && !Array.isArray(v) ? v : undefined

/** A text at most CAST_TEXT_MAX characters long (counted as people count them), cut with an ellipsis. */
export function cutText(text: string, max: number = CAST_TEXT_MAX): string {
  const chars = Array.from(text.trim())
  return chars.length <= max
    ? chars.join('')
    : chars
        .slice(0, max - 1)
        .join('')
        .trimEnd() + '\u2026'
}

/** The axes of a cell, in the order a person reads them. The photograph is said apart. */
const AXES = ['skeleton', 'riders', 'ground', 'photograph', 'type contrast'] as const

const PHOTO = /photo\.end\s+"([^"]*)"\s+and\s+photo\.upright\s+"([^"]*)"/

/** The photograph's phrase (photo.end "X" and photo.upright "Y") in plain words; a phrase of another form is kept as it came. */
export function photographWords(phrase: string): string {
  const m = PHOTO.exec(phrase)
  return m ? 'photograph at the ' + m[1] + ' of wide sizes and at the ' + m[2] + ' of tall sizes' : phrase
}

const isStyle = (s: string): s is DesignStyle => STYLES.some((known) => known === s)

/** The style as the maker's choices say it, in lower case inside a sentence ("photo-led"); a style the page has no label for is kept as it came. */
export function styleWords(style: string): string {
  return isStyle(style) ? STYLE_LABELS[style].toLowerCase() : style
}

/** "bold, a split with a diagonal edge, paint, a dark ground": the style, then each axis value that was given. */
export function systemWords(style: string | undefined, cell: JsonObject | undefined): string {
  const parts = [style === undefined ? undefined : styleWords(style), ...AXES.map((axis) => str(cell?.[axis]))]
    .filter((p): p is string => p !== undefined)
    .map((p) => cutText(PHOTO.test(p) ? photographWords(p) : p))
  return parts.join(', ')
}

function infoOf(
  by: JsonValue | undefined,
  style: JsonValue | undefined,
  cell: JsonValue | undefined,
  reason: JsonValue | undefined,
  note: JsonValue | undefined,
  fallback: string[]
): CastInfo | undefined {
  if (by !== 'model' && by !== 'studio') return undefined
  const said = by === 'model' ? str(reason) : undefined
  const own = str(note)
  return {
    by,
    system: systemWords(str(style), obj(cell)),
    ...(said ? { reason: cutText(said) } : {}),
    // A place the studio chose says why in its own note; the cast's notes are told only when that place has none.
    notes: by === 'studio' ? (own ? [own] : fallback) : []
  }
}

/**
 * The cast of each candidate, by its number (from 1). The layoutsCast event gives every place at once, before any candidate is asked;
 * a candidate's own candidateStarted event then says the same of that candidate and wins. A place the studio chose carries its own note, or the cast's notes when it has none.
 * Undefined for every place of a job that was not cast.
 */
export function castFromEvents(events: readonly JobEvent[]): Map<number, CastInfo> {
  const found = new Map<number, CastInfo>()
  const ordered = [...events].sort((a, b) => a.seq - b.seq)
  const told = ordered.find((e) => e.type === 'layoutsCast')
  const notes = Array.isArray(told?.data?.notes)
    ? told.data.notes.filter((n): n is string => typeof n === 'string' && n.length > 0)
    : []
  for (const c of Array.isArray(told?.data?.cells) ? told.data.cells : []) {
    const cell = obj(c)
    const index = num(cell?.index)
    const info = cell ? infoOf(cell.by, cell.style, cell.cell, cell.reason, cell.note, notes) : undefined
    if (index !== undefined && info) found.set(index, info)
  }
  for (const e of ordered) {
    if (e.type !== 'candidateStarted') continue
    const index = num(e.data?.index)
    const info = infoOf(e.data?.cast, e.data?.style, e.data?.cell, e.data?.reason, e.data?.note, notes)
    if (index !== undefined && info) found.set(index, info)
  }
  return found
}

/**
 * True while the cast call is out: the ask stage said it will ask the model for a cast (data.cast is "model"), and neither the cast nor a
 * candidate's start has come, nor has the job ended. A job whose ask stage says nothing of a cast is never pending.
 */
export function castPending(events: readonly JobEvent[]): boolean {
  const ask = events.find((e) => e.type === 'stageStarted' && e.stage === 'ask')
  if (ask?.data?.cast !== 'model') return false
  return !events.some(
    (e) =>
      e.type === 'candidateStarted' ||
      e.type === 'layoutsCast' ||
      e.type === 'failed' ||
      e.type === 'cancelled' ||
      e.type === 'finished'
  )
}

/** The words the progress of a job says while the cast call is out. */
export const CHOOSING_HEADLINE = 'Choosing a system for each design'

/**
 * The cast of a saved design as the studio's view of it says: who chose, the model's reason and the system. Undefined for a layout saved
 * without a cast (the view has none of the keys), so nothing is shown for it. The job's own events, when held, win over this.
 */
export function castFromView(layout: CastView): CastInfo | undefined {
  if (layout.cast !== 'model' && layout.cast !== 'studio') return undefined
  const said = layout.cast === 'model' ? str(layout.castReason) : undefined
  return {
    by: layout.cast,
    system: systemWords(layout.system?.style, layout.system?.cell),
    ...(said ? { reason: cutText(said) } : {}),
    notes: []
  }
}
