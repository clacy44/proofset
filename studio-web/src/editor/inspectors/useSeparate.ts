import { useState } from 'react'
import { separateProduct } from '../../api/assets'
import type { Job } from '../../api/types'
import { useEditorEnv } from '../context'
import { landingOn } from './pictureModel'
import { separateWhy, startPhotoroomSeparation, unsavedWhy, type SeparateWhy } from './separateFlow'

export type { SeparateWhy }

/**
 * Separating the product from its backdrop for every size of the product. What is unsaved in this creative is saved first, so that no edit is lost
 * when the sizes are built again; then the studio separates, and this creative opens again by itself on the Product layer, so the two layers are in
 * front of the person without a second button. The same goes for the separation with Photoroom, which runs as a job: its id is held until
 * the job ends, and a card follows it.
 */
export function useSeparate() {
  const { campaign, ref, session } = useEditorEnv()
  const [busy, setBusy] = useState(false)
  const [why, setWhy] = useState<SeparateWhy>()
  const [job, setJob] = useState<{ id: string; ended: boolean }>()

  const separate = async () => {
    setBusy(true)
    setWhy(undefined)
    try {
      const unsaved = await unsavedWhy(session)
      if (unsaved) {
        setWhy(unsaved)
        return
      }
      await separateProduct(campaign.campaign.id, ref.productId)
      window.location.assign(landingOn(window.location.href, 'product'))
    } catch (e) {
      setWhy(separateWhy(e))
    } finally {
      setBusy(false)
    }
  }

  const separateWithPhotoroom = async () => {
    setBusy(true)
    setWhy(undefined)
    try {
      const started = await startPhotoroomSeparation(session, campaign.campaign.id, ref.productId)
      if ('why' in started) setWhy(started.why)
      else setJob({ id: started.jobId, ended: false })
    } finally {
      setBusy(false)
    }
  }

  /** The job ended: a success opens this creative on the Product layer, as a separation does; any other end stays on the card. */
  const finished = (ended: Job) => {
    setJob((held) => (held ? { ...held, ended: true } : held))
    if (ended.status === 'succeeded') window.location.assign(landingOn(window.location.href, 'product'))
  }

  return {
    busy: busy || (job !== undefined && !job.ended),
    why,
    jobId: job?.id,
    separate: () => void separate(),
    separateWithPhotoroom: () => void separateWithPhotoroom(),
    finished,
    dismiss: () => setJob(undefined)
  }
}
