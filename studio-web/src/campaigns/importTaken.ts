/*
 * An import whose campaign id is already taken: what the server said about it, and the new id a person may choose instead.
 * The server's 409 keeps its refusal; its details name the campaign that holds the id and an id that is free now.
 */
import type { ApiErrorDetails } from '../api/types'

export interface IdTaken {
  /** The id the brief file asks for, which a campaign already holds. */
  existingId: string
  /** The name of that campaign, when the server could read it. */
  existingName?: string
  /** An id no campaign holds, to start from. */
  suggestedId: string
}

/** What the server said about a taken id, or undefined when the details are not that answer. */
export function idTakenOf(details: ApiErrorDetails | undefined): IdTaken | undefined {
  if (!details || typeof details.existingId !== 'string' || typeof details.suggestedId !== 'string') return undefined
  return {
    existingId: details.existingId,
    existingName: typeof details.existingName === 'string' ? details.existingName : undefined,
    suggestedId: details.suggestedId
  }
}

const SLUG = /^[a-z0-9]+(-[a-z0-9]+)*$/

const DEVICE_NAMES = new Set([
  'con',
  'prn',
  'aux',
  'nul',
  ...Array.from({ length: 9 }, (_, i) => 'com' + (i + 1)),
  ...Array.from({ length: 9 }, (_, i) => 'lpt' + (i + 1))
])

/** True for a name Windows cannot create (the server's rule): the part before the first dot, in any case, is a device name. */
export function isReservedId(id: string): boolean {
  return DEVICE_NAMES.has(id.split('.')[0].toLowerCase())
}

/** True for an id the studio accepts: lowercase letters and digits in groups joined by single hyphens, at most 64 characters, and not a Windows device name. */
export function isCampaignId(id: string): boolean {
  return id.length <= 64 && SLUG.test(id) && !isReservedId(id)
}

/** The name a campaign imported under [id] gets (the server's rule): hyphens become spaces and the first letter is a capital. */
export function nameOfId(id: string): string {
  const spaced = id.replace(/-/g, ' ')
  return spaced.charAt(0).toUpperCase() + spaced.slice(1)
}
