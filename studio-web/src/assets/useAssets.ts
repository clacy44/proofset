import { useEffect, useState } from 'react'
import { getAsset, listAssets } from '../api/assets'
import type { Asset, AssetQuery } from '../api/types'

/** Every page of a query, followed to the end (a library is a few hundred files, not millions). */
export async function loadAllAssets(
  query: Omit<AssetQuery, 'cursor' | 'limit'>,
  signal?: AbortSignal
): Promise<Asset[]> {
  const out: Asset[] = []
  let cursor: string | undefined
  for (let page = 0; page < 40; page++) {
    const res = await listAssets({ ...query, limit: 100, cursor }, { signal })
    out.push(...res.items)
    if (!res.nextCursor) break
    cursor = res.nextCursor
  }
  return out
}

const cache = new Map<string, Asset>()
/** Ids the server said it does not have: their absence is known, so they are not asked for again. */
const absent = new Set<string>()
const listeners = new Set<() => void>()

/** Tells every component showing an asset that it changed (renamed, retagged), and remembers the new copy. */
export function rememberAsset(asset: Asset): void {
  cache.set(asset.id, asset)
  listeners.forEach((l) => l())
}

export function forgetAsset(id: string): void {
  cache.delete(id)
  listeners.forEach((l) => l())
}

/** The assets with these ids, fetched once and kept: undefined while loading, null when the server has none. */
export function useAssetsById(ids: readonly (string | undefined)[]): Map<string, Asset | null | undefined> {
  const [, tick] = useState(0)
  const key = ids.filter(Boolean).join('|')
  const got = new Map<string, Asset | null | undefined>()
  for (const id of ids) {
    if (!id) continue
    got.set(id, cache.get(id) ?? (absent.has(id) ? null : undefined))
  }
  useEffect(() => {
    const on = () => tick((n) => n + 1)
    listeners.add(on)
    return () => void listeners.delete(on)
  }, [])
  useEffect(() => {
    let live = true
    for (const id of key ? key.split('|') : []) {
      if (cache.has(id) || absent.has(id)) continue
      getAsset(id)
        .then((a) => live && rememberAsset(a))
        .catch(() => {
          absent.add(id)
          if (live) tick((n) => n + 1)
        })
    }
    return () => {
      live = false
    }
  }, [key])
  return got
}
