import { useMemo, useRef, useState } from 'react'
import { cutOutWithPhotoroom } from '../api/photoroom'
import type { Asset } from '../api/types'
import { rememberAsset } from '../assets/useAssets'
import { errorText } from '../shared/errors'
import { usePhotoroom, type PhotoroomReadiness } from './usePhotoroom'

/** What a cut-out tells the screen as it goes. */
export interface CutOutSink {
  busy: (busy: boolean) => void
  /** The studio's sentence of a refusal; undefined clears it. */
  error: (message: string | undefined) => void
  /** The sentence to show beside the new picture, when the studio gave one; undefined clears it. */
  warning: (message: string | undefined) => void
}

/**
 * Sends one picture to Photoroom and answers the cut-out the studio saved from it; undefined when it was refused (the sentence went to the
 * sink). One request runs at a time: a second call while one is on its way sends nothing.
 */
export function photoroomCutOutRunner(sink: CutOutSink): (assetId: string) => Promise<Asset | undefined> {
  let pending = false
  return async (assetId) => {
    if (pending) return undefined
    pending = true
    sink.busy(true)
    sink.error(undefined)
    sink.warning(undefined)
    try {
      const made = await cutOutWithPhotoroom(assetId)
      rememberAsset(made.asset)
      sink.warning(made.warning)
      return made.asset
    } catch (e) {
      sink.error(errorText(e))
      return undefined
    } finally {
      pending = false
      sink.busy(false)
    }
  }
}

export interface PhotoroomCutOut {
  /** Whether a photograph can be sent to Photoroom now. */
  readiness: PhotoroomReadiness
  busy: boolean
  error: string | undefined
  warning: string | undefined
  /** Sends the picture to Photoroom; answers the cut-out, or undefined when it was refused. */
  run: (assetId: string) => Promise<Asset | undefined>
  /** The warning of the last request as it stands now, for a caller that has to say it before the screen draws again. */
  lastWarning: () => string | undefined
  /** Forgets the last sentence, error or warning. */
  clear: () => void
}

/** "Cut out with Photoroom" beside a refusal of the studio's own cut-out: the readiness of the key, the request and what came of it. */
export function usePhotoroomCutOut(): PhotoroomCutOut {
  const readiness = usePhotoroom()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const [warning, setWarning] = useState<string>()
  const latest = useRef<string | undefined>(undefined)
  const run = useMemo(
    () =>
      photoroomCutOutRunner({
        busy: setBusy,
        error: setError,
        warning: (message) => {
          latest.current = message
          setWarning(message)
        }
      }),
    []
  )
  const clear = () => {
    setError(undefined)
    setWarning(undefined)
  }
  return { readiness, busy, error, warning, run, lastWarning: () => latest.current, clear }
}
