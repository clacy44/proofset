import { createContext, useCallback, useContext, useSyncExternalStore } from 'react'
import type { CreativeRef } from '../api/http'
import type { BrandView, CampaignView, FontFamilyInfo, Format, Matrix } from '../api/types'
import type { PointerStatus } from './canvas/PointerStatus'
import type { EditorSession, SessionState } from './session/session'
import type { SpriteSlot, SpriteStore } from './canvas/sprites/sprites'

/** What every part of the editor needs to know about the creative that is open. */
export interface EditorEnv {
  ref: CreativeRef
  session: EditorSession
  sprites: SpriteStore
  campaign: CampaignView
  brand: BrandView | undefined
  fonts: FontFamilyInfo[]
  matrix: Matrix | undefined
  format: Format | undefined
  pointer: PointerStatus
}

const EnvContext = createContext<EditorEnv | null>(null)

export const EditorEnvProvider = EnvContext.Provider

export function useEditorEnv(): EditorEnv {
  const env = useContext(EnvContext)
  if (!env) throw new Error('useEditorEnv needs the editor workspace above it')
  return env
}

/** Reads a part of the session state; the component re-renders only when that part changes. */
export function useSessionState<T>(selector: (s: SessionState) => T): T {
  const { session } = useEditorEnv()
  return useSyncExternalStore(session.subscribe, () => selector(session.getState()))
}

/** The sprite slot of one layer. */
export function useSprite(id: string): SpriteSlot {
  const { sprites } = useEditorEnv()
  return useSyncExternalStore(
    (fn) => sprites.subscribe(id, fn),
    () => sprites.slot(id),
  )
}

/** True when every layer in the list has its sprite on show or has failed. */
export function useSpritesSettled(ids: readonly string[]): boolean {
  const { sprites } = useEditorEnv()
  const subscribe = useCallback((fn: () => void) => sprites.subscribeAll(fn), [sprites])
  return useSyncExternalStore(subscribe, () => sprites.settled(ids))
}
