/*
 * The words and the rules of the controls that send a photograph to Photoroom, as pure functions. Photoroom is an outside service: a
 * photograph goes there only on a click, and each control says so before it is pressed. Every sentence of those controls is here, so
 * that each can be tested and none is scattered over the screens.
 */
import type { SeparationResult } from '../api/photoroom'
import type { KeySettingsView } from '../api/keys'
import type { JobSummary, JsonObject, ProviderInfo } from '../api/types'
import { isFinishedStatus } from '../jobs/jobView'
import { defaultProvider, providerName } from './generateModel'

/**
 * Where the Photoroom key stands: usable, not set, saved but unusable, or not known because the settings could not be read (the studio
 * still refuses a request with no key before anything is sent).
 */
export type PhotoroomState = 'ready' | 'notSetUp' | 'unusable' | 'unknown'

export const PHOTOROOM_WORDS = {
  separate: 'Separate with Photoroom',
  cutOut: 'Cut out with Photoroom',
  notSetUp: 'Not set up: add a Photoroom key in Settings.',
  keysNotRead: 'Proofset has not read your keys yet, so it cannot say where this photograph would go.',
  keysNotReadable: 'Proofset could not read your keys, so it cannot say where this photograph would go.',
  tryAgain: 'Try again',
  unusable: 'Not available: the saved Photoroom key cannot be used. Replace it in Settings.',
  standIn: 'A stand-in is not sent to Photoroom.',
  cutOutLine:
    'Only this click sends the photograph to Photoroom, which removes its background and uses one image of the Photoroom account.',
  notSeparated: 'Not separated',
  separatingPrefix: 'Separating ',
  separated: 'Separated'
} as const

const STUDIO_FIRST =
  'Proofset first tries to cut the product out itself. Only if it cannot is this photograph sent to Photoroom'

/**
 * Whether everything that decides where a photograph goes is read: the state of the keys and the list of providers. While it is not,
 * the page cannot name the provider that would draw the backdrop after Photoroom.
 */
export type DestinationsRead = 'reading' | 'failed' | 'known'

/** What a read of the studio stands at: its answer if there is one, the error of the last try, and whether a try is running. */
export interface ReadProgress {
  data: unknown
  error: Error | undefined
  loading: boolean
}

/** Whether both reads are done: still reading while either runs or has no answer, failed when the last try of either failed. */
export function destinationsRead(keys: ReadProgress, providers: ReadProgress): DestinationsRead {
  const reads = [keys, providers]
  if (reads.some((r) => r.loading)) return 'reading'
  if (reads.some((r) => r.error)) return 'failed'
  return reads.every((r) => r.data !== undefined) ? 'known' : 'reading'
}

/** The state of the Photoroom key from what the studio reports about its keys; unknown while they are not read. */
export function photoroomState(view: KeySettingsView | undefined): PhotoroomState {
  if (!view) return 'unknown'
  const key = view.keys.find((k) => k.provider === 'photoroom')
  if (!key || !key.configured) return 'notSetUp'
  return key.usable ? 'ready' : 'unusable'
}

/** A photograph can be sent when the key is usable, or when the settings could not be read and the studio is left to refuse. */
export const photoroomUsable = (state: PhotoroomState): boolean => state === 'ready' || state === 'unknown'

/**
 * "Separate with Photoroom" can be pressed: the key can be used, the picture is a photograph, and the line beside the button can name
 * every place the photograph may go.
 */
export const separateStartable = (state: PhotoroomState, standIn: boolean, read: DestinationsRead): boolean =>
  state === 'ready' && read === 'known' && !standIn

/**
 * The name of the provider that would draw the backdrop, when one would: the default picture provider of the studio, if it is a real one
 * and takes a photograph. Undefined when none would, so the backdrop is a plain color.
 */
export function backdropDrawer(list: readonly ProviderInfo[] | undefined): string | undefined {
  const provider = list ? defaultProvider(list) : undefined
  return provider && !provider.isPlaceholder && provider.usesReference ? providerName(provider) : undefined
}

/**
 * The line under "Separate with Photoroom": where the photograph goes, or why the control cannot be used. A backdrop is drawn only
 * when a prompt can be written for it, so while the campaign's brief still needs something ("briefProblems" is how many things) the
 * backdrop is a plain color whatever provider is set up.
 */
export function separateLine(
  state: PhotoroomState,
  backdropBy: string | undefined,
  standIn: boolean,
  read: DestinationsRead,
  briefProblems = 0
): string {
  if (state === 'notSetUp') return PHOTOROOM_WORDS.notSetUp
  if (state === 'unusable') return PHOTOROOM_WORDS.unusable
  if (standIn) return PHOTOROOM_WORDS.standIn
  if (read === 'failed') return PHOTOROOM_WORDS.keysNotReadable
  if (read === 'reading') return PHOTOROOM_WORDS.keysNotRead
  if (backdropBy && briefProblems > 0)
    return STUDIO_FIRST + '; the backdrop is then a plain color, because the creative brief is not complete yet.'
  if (backdropBy) return STUDIO_FIRST + ', and then to ' + backdropBy + ' to draw the backdrop without the product.'
  return STUDIO_FIRST + '; the backdrop is then a plain color.'
}

/** The line under "Cut out with Photoroom": where the photograph goes, or why the control cannot be used. */
export function cutOutLine(state: PhotoroomState): string {
  if (state === 'notSetUp') return PHOTOROOM_WORDS.notSetUp
  if (state === 'unusable') return PHOTOROOM_WORDS.unusable
  return PHOTOROOM_WORDS.cutOutLine
}

const isString = (v: unknown): v is string => typeof v === 'string' && v.length > 0

/** What a finished separation job reports, read from its result; undefined when the result is not that. */
export function separationResultOf(result: JsonObject | undefined): SeparationResult | undefined {
  if (!result) return undefined
  const { productAssetId, backdropAssetId, cutBy, backdrop, backdropBy } = result
  if (!isString(productAssetId) || !isString(backdropAssetId)) return undefined
  if (cutBy !== 'studio' && cutBy !== 'photoroom') return undefined
  if (backdrop !== 'photo' && backdrop !== 'generated' && backdrop !== 'plain') return undefined
  return { productAssetId, backdropAssetId, cutBy, backdrop, ...(isString(backdropBy) ? { backdropBy } : {}) }
}

/** What a finished separation says about who cut the product out and where the backdrop came from. */
export function separationLine(result: SeparationResult): string {
  const cut =
    result.cutBy === 'studio' ? 'Proofset cut it out itself; nothing was sent to Photoroom.' : 'Cut out by Photoroom.'
  const backdrop =
    result.backdrop === 'generated'
      ? (result.backdropBy ? providerName(result.backdropBy) : 'A picture provider') + ' drew the backdrop.'
      : result.backdrop === 'plain'
        ? 'The backdrop is a plain color for now.'
        : "The backdrop is the photograph's own ground."
  return cut + ' ' + backdrop
}

/** The separation job of each product that is still queued or running, as the studio lists the campaign's jobs. */
export function runningSeparations(jobs: readonly JobSummary[] | undefined): { productId: string; jobId: string }[] {
  const found: { productId: string; jobId: string }[] = []
  for (const j of jobs ?? []) {
    const productId = j.request?.productId
    if (j.kind === 'separate' && !isFinishedStatus(j.status) && isString(productId))
      found.push({ productId, jobId: j.id })
  }
  return found
}
