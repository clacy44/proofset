import { getKeySettings } from '../api/keys'
import { listProviders } from '../api/catalogs'
import { useKeysVersion } from '../shared/keysVersion'
import { useLoad } from '../shared/useLoad'
import {
  backdropDrawer,
  destinationsRead,
  photoroomState,
  type DestinationsRead,
  type PhotoroomState
} from './photoroomModel'

/** Whether a photograph can be sent to Photoroom now, and which provider would draw a backdrop after it. */
export interface PhotoroomReadiness {
  state: PhotoroomState
  /** The name of the provider that would draw the backdrop; undefined when none would. */
  backdropBy?: string
  /** Whether the keys and the providers are read, so that every place a photograph may go can be named. */
  read: DestinationsRead
  /** Reads again what failed to be read. */
  retry: () => void
}

/**
 * Reads the keys and the providers the studio reports, and reads them again after a key is saved or removed in Settings, so that every
 * Photoroom control of a screen follows the key without a reload. Call it once per screen and hand the answer down.
 */
export function usePhotoroom(): PhotoroomReadiness {
  const keys = useKeysVersion()
  const settings = useLoad((signal) => getKeySettings({ signal }), [keys])
  const providers = useLoad((signal) => listProviders({ signal }), [keys])
  const retry = () => {
    if (settings.error) settings.reload()
    if (providers.error) providers.reload()
  }
  return {
    state: photoroomState(settings.data),
    backdropBy: backdropDrawer(providers.data),
    read: destinationsRead(settings, providers),
    retry
  }
}
