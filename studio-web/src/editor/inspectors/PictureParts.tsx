import { useState } from 'react'
import { cutOutAsset } from '../../api/assets'
import { isApiError } from '../../api/http'
import type { Asset, ImageLayer } from '../../api/types'
import { errorText } from '../../shared/errors'
import { Button, Notice, useToast } from '../../ui'
import { rememberAsset } from '../../assets/useAssets'
import { SeparateControls } from '../../pictures/EditorGenerate'
import { PhotoroomCutOutButton, PhotoroomCutOutLine } from '../../pictures/PhotoroomCutOut'
import { usePhotoroomCutOut } from '../../pictures/usePhotoroomCutOut'
import { BACKGROUND_REMOVED, ONE_PHOTOGRAPH, removeBackgroundPatch } from './pictureModel'
import type { Commit } from './types'

export interface PartsProps {
  layer: ImageLayer
  commit: Commit<ImageLayer>
  /** The picture the layer shows: undefined while it loads, null when it is not in the library. */
  asset: Asset | null | undefined
}

/**
 * What the picture section offers to turn a picture into parts. A one-photograph creative says so on its Hero and offers to separate the
 * product from its backdrop; the Backdrop and the Product say what they are; any other picture offers to remove its background.
 */
export function PictureParts({ layer, commit, asset }: PartsProps) {
  if (layer.link === 'hero')
    return <SeparateControls layer={layer} lead={<p className="ed-hint">{ONE_PHOTOGRAPH}</p>} />
  if (layer.link === 'backdrop') return <p className="ed-hint">The picture behind the product.</p>
  if (layer.link === 'product') return <p className="ed-hint">The product on its own, above the backdrop.</p>
  if (asset && !asset.cutout) return <RemoveBackground layer={layer} commit={commit} />
  return null
}

/**
 * "Remove background" on any other picture: the studio cuts the product out of it into a new picture, and this layer shows that picture instead,
 * in this size only, where the product stood. The original stays in the library, untouched.
 */
function RemoveBackground({ layer, commit }: { layer: ImageLayer; commit: Commit<ImageLayer> }) {
  const toast = useToast()
  const photoroom = usePhotoroomCutOut()
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState<string>()
  /** The studio could not cut the product out of this picture itself, which is when Photoroom is offered. */
  const [refused, setRefused] = useState(false)

  const remove = async () => {
    setBusy(true)
    setProblem(undefined)
    setRefused(false)
    photoroom.clear()
    try {
      const made = await cutOutAsset(layer.asset)
      rememberAsset(made)
      commit(removeBackgroundPatch(layer, made))
      toast.show({ tone: 'success', message: BACKGROUND_REMOVED })
    } catch (e) {
      setProblem(errorText(e))
      setRefused(isApiError(e) && e.code === 'cannot_cut_out')
    } finally {
      setBusy(false)
    }
  }

  const removeWithPhotoroom = async () => {
    const made = await photoroom.run(layer.asset)
    if (!made) return
    setProblem(undefined)
    setRefused(false)
    commit(removeBackgroundPatch(layer, made))
    const note = photoroom.lastWarning()
    toast.show({ tone: 'success', message: note ? BACKGROUND_REMOVED + ' ' + note : BACKGROUND_REMOVED })
  }

  return (
    <>
      <div className="ed-btnrow">
        <Button
          size="sm"
          variant="secondary"
          icon="wand"
          loading={busy}
          disabled={photoroom.busy}
          onClick={() => void remove()}
        >
          Remove background
        </Button>
      </div>
      {problem ? (
        <Notice
          tone="hold"
          action={
            refused ? (
              <PhotoroomCutOutButton
                state={photoroom.readiness.state}
                busy={photoroom.busy}
                disabled={busy}
                onClick={() => void removeWithPhotoroom()}
              />
            ) : undefined
          }
        >
          {photoroom.error ?? problem}
        </Notice>
      ) : null}
      {problem && refused ? <PhotoroomCutOutLine state={photoroom.readiness.state} className="ed-hint" /> : null}
    </>
  )
}
