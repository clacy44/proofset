/*
 * The plain names of the devices a seam's design draws, for every screen that shows one to a person (the layers list, a
 * review's "Left out" chip, a toast). The engine names these layers for itself ("rider-2-swath-1", "Rider 2 swath 1",
 * "seam-wedge-top"); a designer would say "corner stroke" and "seam panel". This is only what is shown: slots, ids and
 * stored names are never changed because of it, and a name that does not match a pattern below is left to the caller.
 *
 * What the engine can emit:
 *   rider-N                  the rider itself, as a slot a layout may leave out (its kind is not in the slot)
 *   rider-N-band             a band along the seam
 *   rider-N-ghost            a faint copy of the band
 *   rider-N-outline[-k]      a line along the seam, in one piece or in parts
 *   rider-N-echo-k           a line repeating the seam, one part per line
 *   rider-N-swath-k          a stroke of a swath in a corner, one part per stroke
 *   rider-N-dots-k           a dot of a fan of dots in a corner
 *   seam-wedge-<side>        the panel between the photograph's edge and the seam; the side is top, bottom, left or right
 * and its stored names: "Rider N <kind>" with " k" for a part, "Seam wedge <side>".
 */

const KIND_WORDS: Readonly<Record<string, string>> = {
  band: 'Seam band',
  ghost: 'Faint seam band',
  outline: 'Seam outline',
  echo: 'Echo line',
  swath: 'Corner stroke',
  dots: 'Dot'
}

const RIDER_SLOT = /^rider-(\d+)(?:-(band|ghost|outline|echo|swath|dots)(?:-(\d+))?)?$/
const WEDGE_SLOT = /^seam-wedge-(top|bottom|left|right)$/
const RIDER_NAME = /^Rider (\d+) (band|ghost|outline|echo|swath|dots)(?: (\d+))?$/
const WEDGE_NAME = /^Seam wedge (top|bottom|left|right)$/

/** The slot a device's stored name stands for ("Rider 2 swath 1" is "rider-2-swath-1"), or undefined when the name is not one the engine gives. */
export function deviceSlotOfName(name: string): string | undefined {
  const r = RIDER_NAME.exec(name)
  if (r) return 'rider-' + r[1] + '-' + r[2] + (r[3] ? '-' + r[3] : '')
  const w = WEDGE_NAME.exec(name)
  return w ? 'seam-wedge-' + w[1] : undefined
}

/** True for a stored name the engine gave a device itself: a name the person typed is never replaced. */
export function isDeviceName(name: string): boolean {
  return RIDER_NAME.test(name) || WEDGE_NAME.test(name)
}

/**
 * The plain name of the device in this slot, or undefined when the slot is not one of a seam's devices. `all` is every slot of
 * the creative (or the design): with it, the parts of one device say "1 of 3", and a kind drawn by two riders says which set
 * ("set 2"). Without it a part carries only its own number.
 */
export function deviceName(slot: string, all?: readonly string[]): string | undefined {
  const w = WEDGE_SLOT.exec(slot)
  if (w) return 'Seam panel, ' + w[1]
  const m = RIDER_SLOT.exec(slot)
  if (!m) return undefined
  const [, rider, kind, part] = m
  if (!kind) return 'Decoration ' + rider
  let name = KIND_WORDS[kind]!
  if (part === undefined) {
    // An outline drawn in parts also has one in a single piece; the single piece has no number.
    return name + sets(kind, rider, all)
  }
  if (all) {
    const same = all.filter((s) => {
      const o = RIDER_SLOT.exec(s)
      return o !== null && o[1] === rider && o[2] === kind && o[3] !== undefined
    })
    name += same.length > 1 ? ' ' + part + ' of ' + same.length : ''
  } else {
    name += ' ' + part
  }
  return name + sets(kind, rider, all)
}

/** ", set 2" when two or more riders of the creative draw the same kind of device; nothing when it is only one or the slots are not known. */
function sets(kind: string, rider: string, all: readonly string[] | undefined): string {
  if (!all) return ''
  const riders = [
    ...new Set(
      all.flatMap((s) => {
        const o = RIDER_SLOT.exec(s)
        return o !== null && o[2] === kind ? [o[1]!] : []
      })
    )
  ].sort()
  return riders.length > 1 ? ', set ' + (riders.indexOf(rider) + 1) : ''
}

/** What the whole of a rider is called when a sentence of the studio names its kind: the seam's band, a stroke of a swath, and so on. */
const RIDER_WORDS: Readonly<Record<string, string>> = {
  band: 'Seam band',
  ghost: 'Faint seam band',
  outline: 'Seam outline',
  echo: 'Echo lines',
  swath: 'Corner stroke',
  dots: 'Dots'
}

const SENTENCE_KIND = /\bthe seam's (band|ghost|outline|echo|swath|dots)\b|\bits (stroke) was\b/

/**
 * The name of an item a layout left out, for the review's "Left out" line: the slot of a rider alone ("rider-1") does not say
 * what the rider is, so where the studio's sentence about it does ("the seam's band was left out", "its stroke was moved") the
 * kind is taken from there; else the slot's own plain name. A slot that is not a rider is named as slotName names it.
 */
export function leftOutName(slot: string, sentence: string | undefined, fallback: (slot: string) => string): string {
  if (/^rider-\d+$/.test(slot) && sentence !== undefined) {
    const m = SENTENCE_KIND.exec(sentence)
    const kind = m?.[1] ?? (m?.[2] === undefined ? undefined : 'swath')
    if (kind !== undefined) return RIDER_WORDS[kind]!
  }
  return fallback(slot)
}
