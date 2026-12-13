/*
 * The "Not shown" list of the layers panel: why each slot of the creative has no layer, in one or two words, and the one
 * action that helps. The reasons come from the studio (DocumentView.notShown); this file only words them.
 */
import type { DropKind, NotShownSlot, RestoreOutcome } from '../../api/types'
import { leftOutName } from '../../shared/deviceNames'
import { slotName } from '../../shared/slotNames'
import { briefHref } from '../inspectors/reach'
import { picturesPath } from '../../shared/paths'

/**
 * The names the studio gives the layers of some slots when it draws them: the one-photograph layer is "Hero", which the screen says as "Flat picture" (layerName.ts), the two pictures of a split product "Backdrop" and "Product", and the logo "Logo lockup". A
 * slot that is not shown is listed by the name its row would have, the one the layers list uses, not by a second name for the same thing.
 */
const ROW_NAMES: Readonly<Record<string, string>> = {
  hero: 'Flat picture',
  backdrop: 'Backdrop',
  product: 'Product',
  logo: 'Logo lockup'
}

/**
 * The name a layer of this slot has in the layers list, for the "Not shown" rows and what is said about them. [reason] is the layout's sentence about the slot: a
 * decoration's slot alone does not say what it is, and where the sentence names its kind ("the seam's band was left out") the row says that, as the review's "Left out" line does.
 */
export function notShownName(slot: string, reason?: string): string {
  return ROW_NAMES[slot] ?? leftOutName(slot, reason, slotName)
}

/** One or two words for why a slot is not shown. */
export const KIND_WORD: Readonly<Record<DropKind, string>> = {
  deleted: 'Deleted',
  noRoom: 'No room',
  notInLayout: 'Not in this design',
  noHero: 'No picture yet',
  tooLong: 'Too long'
}

/** What a row offers: Restore (the studio brings the layer back), the design cards, or another screen. */
export type NotShownAction =
  | { kind: 'restore'; label: string }
  | { kind: 'layouts'; label: string }
  | { kind: 'link'; label: string; href: string }

export interface NotShownWhere {
  campaignId: string
  productId: string
  locale: string
}

export function actionOf(row: NotShownSlot, where: NotShownWhere): NotShownAction {
  switch (row.kind) {
    case 'deleted':
      return { kind: 'restore', label: 'Restore' }
    case 'noRoom':
    case 'notInLayout':
      return { kind: 'layouts', label: 'Try designs' }
    case 'noHero':
      return { kind: 'link', label: 'Choose picture', href: picturesPath(where.campaignId, where.productId) }
    case 'tooLong':
      return { kind: 'link', label: 'Edit text', href: briefHref(where.campaignId, row.slot, where.locale) }
  }
}

export interface RestoreReport {
  shown: boolean
  message: string
}

/** What a Restore achieved, in the studio's own words: success only when the layer is there now. */
export function restoreReport(slot: string, outcome: RestoreOutcome | undefined): RestoreReport {
  const name = notShownName(slot)
  if (outcome?.shown) return { shown: true, message: name + ' is back.' }
  // No answer for the slot is not an answer that the campaign has no text: no reason is given, because none is known.
  if (!outcome) return { shown: false, message: name + ' is still not shown.' }
  const why = outcome.kind ? KIND_WORD[outcome.kind].toLowerCase() : 'there is no text for it'
  return { shown: false, message: name + ' is still not shown: ' + why + '.' }
}
