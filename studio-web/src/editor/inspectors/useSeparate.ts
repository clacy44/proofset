import { useState } from 'react'
import { separateProduct } from '../../api/assets'
import { useEditorEnv } from '../context'
import { landingOn, separateRefusal } from './pictureModel'

/** Why a separation did not happen: the studio could not cut the product out of the photograph, or something else stopped it. */
export type SeparateWhy = { kind: 'refused'; message: string } | { kind: 'failed'; message: string; stale: boolean }

/**
 * Separating the product from its backdrop for every size of the product. What is unsaved in this creative is saved first, so that no edit is lost
 * when the sizes are built again; then the studio separates, and this creative opens again by itself on the Product layer, so the two layers are in
 * front of the person without a second button.
 */
export function useSeparate() {
  const { campaign, ref, session } = useEditorEnv()
  const [busy, setBusy] = useState(false)
  const [why, setWhy] = useState<SeparateWhy>()

  const separate = async () => {
    setBusy(true)
    setWhy(undefined)
    try {
      await session.flush()
      const save = session.getState().save
      if (save.status === 'failed') {
        setWhy({
          kind: 'failed',
          stale: false,
          message:
            'Nothing was separated, because your last change could not be saved' +
            (save.reason ? ': ' + save.reason : '.')
        })
        return
      }
      if (session.hasUnsaved) {
        setWhy({
          kind: 'failed',
          stale: false,
          message: 'Nothing was separated, because your last change is not saved yet. Finish it, then try again.'
        })
        return
      }
      await separateProduct(campaign.campaign.id, ref.productId)
      window.location.assign(landingOn(window.location.href, 'product'))
    } catch (e) {
      const out = separateRefusal(e)
      setWhy(
        out.kind === 'refused'
          ? { kind: 'refused', message: out.message }
          : { kind: 'failed', message: out.message, stale: out.kind === 'already' }
      )
    } finally {
      setBusy(false)
    }
  }

  return { busy, why, separate: () => void separate() }
}
