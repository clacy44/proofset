import { getKeySettings } from '../api/keys'
import { listProviders } from '../api/catalogs'
import { useKeysVersion } from '../shared/keysVersion'
import { useLoad } from '../shared/useLoad'
import { backdropDrawer, photoroomState, type PhotoroomState } from './photoroomModel'

/** Whether a photograph can be sent to Photoroom now, and which provider would draw a backdrop after it. */
export interface PhotoroomReadiness {
  state: PhotoroomState
  /** The name of the provider that would draw the backdrop; undefined when none would. */
  backdropBy?: string
}

/**
 * Reads the keys and the providers the studio reports, and reads them again after a key is saved or removed in Settings, so that every
 * Photoroom control of a screen follows the key without a reload. Call it once per screen and hand the answer down.
 */
export function usePhotoroom(): PhotoroomReadiness {
  const keys = useKeysVersion()
  const settings = useLoad((signal) => getKeySettings({ signal }), [keys])
  const providers = useLoad((signal) => listProviders({ signal }), [keys])
  return { state: photoroomState(settings.data), backdropBy: backdropDrawer(providers.data) }
}
