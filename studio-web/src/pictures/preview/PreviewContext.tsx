import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { browserStore } from '../../ui/browserStore'
import { createPreviewStore, type PreviewStore } from './previewLoad'
import { effectiveView, readView, writeView, type PreviewSetup, type PreviewView } from './previewModel'

/** What the pictures of a sheet need to be shown in the layout: where they are drawn, the choice of view, and the previews kept so far. */
export interface PreviewContextValue extends PreviewSetup {
  /** The view now: the layout whenever it can be drawn and the person has not chosen the picture alone. */
  view: PreviewView
  setView: (view: PreviewView) => void
  store: PreviewStore
}

const Context = createContext<PreviewContextValue | null>(null)

/** The preview of the sheet this is under; null where a sheet does not offer one (a picture is then shown alone). */
export const usePreview = (): PreviewContextValue | null => useContext(Context)

export interface PicturePreviewProviderProps {
  setup: PreviewSetup
  /** The previews to start from (the tests'); a sheet makes its own. */
  store?: PreviewStore
  children: ReactNode
}

/**
 * Lets the pictures of one sheet be shown in the real layout: the switch, the tiles and the focus view read it. The choice of view is
 * kept in the browser, one choice for the whole grid; the previews drawn are kept while the sheet is open and let go when it closes.
 */
export function PicturePreviewProvider({ setup, store: given, children }: PicturePreviewProviderProps) {
  const [own] = useState(createPreviewStore)
  const store = given ?? own
  const [chosen, setChosen] = useState<PreviewView | undefined>(() => readView(browserStore()))
  useEffect(() => () => store.cache.clear(), [store])
  const value = useMemo<PreviewContextValue>(
    () => ({
      ...setup,
      view: effectiveView(chosen, setup.noLayout),
      setView: (view) => {
        setChosen(view)
        writeView(browserStore(), view)
      },
      store
    }),
    [setup, chosen, store]
  )
  return <Context.Provider value={value}>{children}</Context.Provider>
}
