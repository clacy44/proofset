import { getAsset, keepLargestOfAsset } from '../api/assets'
import { isApiError } from '../api/http'
import type { Asset } from '../api/types'

/** What making the cut-out of the largest thing remembers between presses of the button. */
export interface Keeper {
  /**
   * Turns the picture chosen into the cut-out that is accepted: made once per picture for as long as the keeper lives, then the same one.
   * A refusal is thrown as it came.
   */
  prepare: (asset: Asset) => Promise<Asset>
}

/**
 * The keeper of one product card. The first press for a picture makes the cut-out in the library (one request) and remembers it by the
 * picture's id; any later press for the same picture (after setting it failed, or after the earlier picture was put back) reuses it, so only
 * the setting is repeated and the library does not fill with copies. A remembered cut-out that is no longer in the library is dropped, and a
 * new one is made; any other failure of that look is thrown as the press's failure. [remember] is told of every asset made, and [ready] of
 * the cut-out each press has to set.
 */
export function createKeeper(remember: (asset: Asset) => void, ready: (asset: Asset) => void): Keeper {
  const made = new Map<string, Asset>()
  return {
    prepare: async (asset) => {
      const earlier = made.get(asset.id)

      if (earlier) {
        try {
          await getAsset(earlier.id)
          ready(earlier)
          return earlier
        } catch (e) {
          if (!isApiError(e) || e.code !== 'not_found') throw e
          made.delete(asset.id)
        }
      }

      const fresh = await keepLargestOfAsset(asset.id)
      remember(fresh)
      made.set(asset.id, fresh)
      ready(fresh)
      return fresh
    }
  }
}
