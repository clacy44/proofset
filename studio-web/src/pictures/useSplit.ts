import { useState } from 'react'
import { getAssetUsage, separateProduct } from '../api/assets'
import { rememberAsset } from '../assets/useAssets'
import { separateRefusal } from '../editor/inspectors/pictureModel'
import { documentCount } from './generateModel'

/** What came of splitting one product's flat picture: the studio refused it (the product does not stand whole on a plain ground), something else stopped it, or it worked. */
export type SplitResult =
  | { kind: 'refused'; productId: string; message: string }
  | { kind: 'failed'; productId: string; message: string }
  | { kind: 'done'; productId: string; creatives: number | undefined; line?: string; title?: string }

/**
 * Splitting a product's flat picture into a product picture and a backdrop, the call the editor makes. One split runs at a time, so a second press
 * of the button while it runs does nothing. The result stays after the screen has read the campaign again, so the block that now shows two wells can say what changed.
 */
export function useSplit(campaignId: string, onChanged: () => void) {
  const [busy, setBusy] = useState<string>()
  const [result, setResult] = useState<SplitResult>()

  const split = async (productId: string) => {
    if (busy) return
    setBusy(productId)
    setResult(undefined)
    try {
      const made = await separateProduct(campaignId, productId)
      rememberAsset(made.product)
      rememberAsset(made.backdrop)
      const creatives = await getAssetUsage(made.product.id).then(
        (u) => documentCount(u),
        () => undefined
      )
      setResult({ kind: 'done', productId, creatives })
      onChanged()
    } catch (e) {
      const out = separateRefusal(e)
      if (out.kind === 'already') {
        setResult(undefined)
        onChanged()
      } else setResult({ kind: out.kind, productId, message: out.message })
    } finally {
      setBusy(undefined)
    }
  }

  return {
    busy,
    result,
    split: (productId: string) => void split(productId),
    /** Shows a result the caller made (a separation by a job), as the notice of a split. */
    show: setResult,
    clear: () => setResult(undefined)
  }
}
