import { useCallback, useState } from 'react'
import { acceptAsset, getAsset, getAssetUsage } from '../api/assets'
import type { Asset } from '../api/types'
import { errorText } from '../shared/errors'
import { rememberAsset } from '../assets/useAssets'
import { documentCount, everyFormatRequest, type PictureRole } from './generateModel'

export interface HeroChoiceOptions {
  campaignId: string
  productId: string
  /** The picture that fills the role now (the hero picture, the product or the backdrop): what "Use earlier picture" goes back to. */
  heroAssetId: string | undefined
  /** What a chosen picture becomes in every format. Default "hero". */
  role?: PictureRole
  /** Awaited before a picture is accepted: the editor saves what is pending first. */
  beforeAccept?: () => Promise<void>
  /** Turns a chosen picture into the one that is accepted (the product picture is cut out of a photograph first); a refusal is shown as the problem and nothing changes. */
  prepare?: (asset: Asset) => Promise<Asset>
  /** Called after a picture became the product's hero in every format; the count is the studio's own. */
  onUsed?: (asset: Asset, creatives: number | undefined) => void
  /** Called after any change the rest of the screen should read again. */
  onChanged?: () => void
}

/** What a change of hero said: the picture, how many creatives use it now (the studio's count), and the picture it replaced. */
export interface HeroOutcome {
  asset: Asset
  creatives: number | undefined
  previous: string | undefined
  /** The earlier picture was put back. */
  back: boolean
}

/**
 * Making a picture the product's hero, product or backdrop in every format, and putting the earlier one back. The studio changes the hero of
 * every creative and counts how many use it; this hook only asks and reports what it answered.
 */
export function useHeroChoice({
  campaignId,
  productId,
  heroAssetId,
  role = 'hero',
  beforeAccept,
  prepare,
  onUsed,
  onChanged
}: HeroChoiceOptions) {
  const [busy, setBusy] = useState<string>()
  const [outcome, setOutcome] = useState<HeroOutcome>()
  const [problem, setProblem] = useState<string>()
  const clearProblem = useCallback(() => setProblem(undefined), [])

  const accept = async (assetId: string, back: boolean, previous: string | undefined): Promise<boolean> => {
    setBusy(assetId)
    setProblem(undefined)
    try {
      await beforeAccept?.()
      const done = await acceptAsset(assetId, everyFormatRequest(role, campaignId, productId))
      rememberAsset(done)
      const creatives = await getAssetUsage(done.id).then(
        (u) => documentCount(u),
        () => undefined
      )
      setOutcome({ asset: done, creatives, previous, back })
      onUsed?.(done, creatives)
      onChanged?.()
      return true
    } catch (e) {
      setProblem(errorText(e))
      return false
    } finally {
      setBusy(undefined)
    }
  }

  return {
    busy,
    outcome,
    problem,
    /** Makes this picture the product's hero (or product, or backdrop, by the role). True when the studio accepted it. */
    use: async (asset: Asset): Promise<boolean> => {
      if (!prepare) return accept(asset.id, false, heroAssetId && heroAssetId !== asset.id ? heroAssetId : undefined)
      setBusy(asset.id)
      setProblem(undefined)
      let ready: Asset
      try {
        ready = await prepare(asset)
      } catch (e) {
        setProblem(errorText(e))
        setBusy(undefined)
        return false
      }
      return accept(ready.id, false, heroAssetId && heroAssetId !== ready.id ? heroAssetId : undefined)
    },
    /** Puts the picture that was the hero before back. */
    putBack: async (previous: string) => {
      setBusy(previous)
      try {
        await beforeAccept?.()
        const back = await getAsset(previous)
        return await accept(back.id, true, undefined)
      } catch (e) {
        setProblem(errorText(e))
        return false
      } finally {
        setBusy(undefined)
      }
    },
    clear: () => {
      setOutcome(undefined)
      setProblem(undefined)
    },
    /** Forgets the problem only: what a failed change said does not hold once the picture changed another way. */
    clearProblem
  }
}
