import { useEffect, useState } from 'react'
import { getStorage } from '../api/storage'
import type { StorageInfo } from '../api/types'
import { parseStorage } from './storage'

/** The studio's answer is read once for the whole window: where it saves does not change while it runs. */
let asked: Promise<StorageInfo | undefined> | undefined

/** Where the studio saves everything; undefined until it answers, and for good when it does not (an older server has no such route). */
export function useStorage(): StorageInfo | undefined {
  const [info, setInfo] = useState<StorageInfo>()
  useEffect(() => {
    let live = true
    asked ??= getStorage().then(parseStorage, () => undefined)
    void asked.then((i) => live && setInfo(i))
    return () => {
      live = false
    }
  }, [])
  return info
}
