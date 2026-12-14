import type { Asset } from '../api/types'

/** The label of the button that keeps the largest thing of a cut-out. */
export const KEEP_LARGEST = 'Keep only the largest'

/** The title of the notice when the largest thing could not be kept. */
export const KEEP_LARGEST_FAILED = 'The largest thing was not kept'

/** How many separate things a picture holds: the number its cut-out facts record, and one for any picture that has none. */
export const piecesHeld = (asset: Pick<Asset, 'cutout'> | null | undefined): number => asset?.cutout?.pieces ?? 1

/** Whether the picture holds more than one thing, which is when "Keep only the largest" is offered. */
export const holdsSeveral = (asset: Pick<Asset, 'cutout'> | null | undefined): boolean => piecesHeld(asset) > 1

/** The title of the notice when the cut-out of the largest thing was saved but the product picture was not changed. */
export const KEEP_NOT_SET_TITLE = 'The product picture was not changed'

/** What the notice says first when the cut-out of the largest thing was made and kept in the library but could not be set as the product picture. */
export const SAVED_NOT_SET =
  'The cut-out with only the largest thing is saved in the library, but it could not be set as the product picture.'

/** The notice's sentence for a cut-out that is saved but not set: what is saved, then why it was not set, in the server's own words. */
export const savedNotSetLine = (why: string): string => SAVED_NOT_SET + ' ' + why

/** The name of the button for a person who cannot see the picture: it says whose picture the largest thing is kept in. */
export const keepName = (productName: string): string => 'Keep only the largest thing in the picture of ' + productName

/**
 * Whether the button is at work: a request is on its way, or the click was made for a cut-out ([clickedFor], an asset id) that is still the
 * product's picture, which is so until the campaign has been read again with the change, or the read has ended without it. A second click
 * in that window would make a second cut-out.
 */
export const keepBusy = (requesting: boolean, clickedFor: string | undefined, productId: string | undefined): boolean =>
  requesting || (clickedFor !== undefined && clickedFor === productId)

/**
 * Whether the read of the campaign that followed a successful change is over, however it ended. [changedAt] is how many reads had ended when
 * the change succeeded (undefined when no change is waiting to be read back) and [settled] how many have ended now.
 */
export const readBack = (changedAt: number | undefined, settled: number): boolean =>
  changedAt !== undefined && settled > changedAt

/** The quiet line under the product picture that holds several things: "Holds 3 separate things." */
export const piecesLine = (pieces: number): string => 'Holds ' + pieces + ' separate things.'
