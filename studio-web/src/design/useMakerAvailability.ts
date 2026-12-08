import { useMemo } from 'react'
import { listProviders } from '../api/catalogues'
import { useKeysVersion } from '../shared/keysVersion'
import { useLoad } from '../shared/useLoad'
import type { Writer } from './designModel'
import { makerAvailability, type MakerAvailability } from './layoutModel'

/** Whether the model can be used for designs: the studio's list of providers, read again after a key is saved or removed, and whether that read failed. */
export function useWriter(): Writer {
  const keys = useKeysVersion()
  const providers = useLoad((signal) => listProviders({ signal }), [keys])
  return useMemo(() => ({ providers: providers.data, failed: providers.error !== undefined }), [providers.data, providers.error])
}

/**
 * Whether a design can be asked for now, and if not the one reason to show: the brief's "Design now" tile and the editor's button
 * both ask here, so the same conditions decide both (a campaign that exists, a Gemini key, a finished brief) with the same words. A key saved or removed in Settings makes both read the list again.
 * A screen that has read the providers already (the brief) passes them in, so the list is not read twice.
 */
export function useMakerAvailability(i: { hasCampaign: boolean; briefOpen: boolean; writer?: Writer }): MakerAvailability {
  const keys = useKeysVersion()
  const own = useLoad(async (signal) => (i.writer ? undefined : listProviders({ signal })), [i.writer === undefined, keys])
  const writer: Writer = i.writer ?? { providers: own.data, failed: own.error !== undefined }
  return makerAvailability({ hasCampaign: i.hasCampaign, providers: writer.providers, providersFailed: writer.failed, briefOpen: i.briefOpen })
}
