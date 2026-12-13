/*
 * What happens when a person chooses Deliver or Retry on an export: one request, and what its answer asks of the screen. The studio's API
 * is passed in, so a test runs every answer against a fake one.
 */
import { isConfirmNeeded, isRecordUnreadable, startDelivery } from '../api/delivery'
import type { JobStarted } from '../api/types'
import { errorText } from '../shared/errors'

export type StartDelivery = (campaignId: string, exportId: string, confirmed: boolean) => Promise<JobStarted>

/** What the screen does with the answer of a start. */
export type StartOutcome =
  /** A delivery job is running: the view is read again and follows it. */
  | { kind: 'started' }
  /** The studio's view was newer than the page's: ask the sheet, with the studio's sentence as its body. */
  | { kind: 'ask'; sentence: string }
  /** The record of the export's delivery cannot be read, so nothing was sent: the studio's sentence goes in a notice. */
  | { kind: 'unreadable'; sentence: string }
  /** Any other refusal (409, 429, or the studio not reached): the studio's sentence goes in a toast. */
  | { kind: 'refused'; sentence: string }

/** Starts the delivery. `confirmed` is true only after a person has answered the sheet. */
export async function startOutcome(
  start: StartDelivery,
  campaignId: string,
  exportId: string,
  confirmed: boolean
): Promise<StartOutcome> {
  try {
    await start(campaignId, exportId, confirmed)
    return { kind: 'started' }
  } catch (e) {
    const sentence = errorText(e)
    if (isConfirmNeeded(e)) return { kind: 'ask', sentence }
    return isRecordUnreadable(e) ? { kind: 'unreadable', sentence } : { kind: 'refused', sentence }
  }
}

/** The studio's own route. */
export const studioStartDelivery: StartDelivery = (campaignId, exportId, confirmed) =>
  startDelivery(campaignId, exportId, confirmed)
