import { useRef, useState } from 'react'
import type { FontsApi } from '../api/fonts'
import type { AddedFont } from '../api/types'
import { forgetFace } from '../brand/fontFaces'
import { errorText } from '../shared/errors'
import { fontsChanged } from '../shared/fontsVersion'
import type { Loaded } from '../shared/useLoad'
import { ConfirmSheet } from '../ui'
import { AddedFontsView } from './AddedFontsView'
import {
  addAnswered,
  addedSentence,
  canSend,
  choseFile,
  FONT_WORDS,
  fileProblem,
  fontTitle,
  inOrder,
  NO_DRAFT,
  removeSentence,
  rowAfterRemoval,
  type AddDraft
} from './fontsModel'

/** What a person is told after an add is tried: a toast on the kit page, a line in the Settings dialog. */
export interface FontNotice {
  tone: 'success' | 'error'
  message: string
}

export interface AddedFontsProps {
  api: FontsApi
  /** The fonts read from the studio; the part that asked for them knows their count. */
  fonts: Loaded<AddedFont[]>
  /** The brand kit these fonts belong to; absent for the studio's. */
  brandId?: string
  /** What the last add came to; nothing once the list has changed some other way (a font was removed), so no line outlives what it says. */
  onNotice: (notice: FontNotice | undefined) => void
  /** An add is running, or has ended: the kit page counts it as a change on its way. */
  onBusyChange?: (busy: boolean) => void
}

/** The fonts added to the studio or to one brand kit: the list, the way to add a font once the rights are confirmed, and the sheet that asks before one is removed. */
export function AddedFonts({ api, fonts, brandId, onNotice, onBusyChange }: AddedFontsProps) {
  const kit = brandId !== undefined
  const [draft, setDraft] = useState<AddDraft>(NO_DRAFT)
  const [adding, setAdding] = useState(false)
  const [removing, setRemoving] = useState<AddedFont>()
  const [removeError, setRemoveError] = useState<string>()
  const [removeBusy, setRemoveBusy] = useState(false)

  const root = useRef<HTMLDivElement>(null)
  const focusIn = (selector: string) =>
    requestAnimationFrame(() => root.current?.querySelector<HTMLElement>(selector)?.focus())

  const choose = (chosen: File) => {
    const problem = fileProblem(chosen)
    if (problem) {
      onNotice({ tone: 'error', message: chosen.name + ': ' + problem })
      return
    }
    setDraft(choseFile(chosen))
    focusIn('.fonts-rights input')
  }
  const add = async () => {
    // Nothing is sent until a file is chosen and the license is confirmed.
    const file = draft.file
    if (!file || !canSend(draft, adding)) return
    setAdding(true)
    onBusyChange?.(true)
    try {
      const added = await api.add(file)
      fontsChanged()
      fonts.reload()
      setDraft(addAnswered(draft, true))
      onNotice({ tone: 'success', message: addedSentence(added, kit, added.changed) })
      focusIn('[data-add]')
    } catch (e) {
      setDraft(addAnswered(draft, false))
      onNotice({ tone: 'error', message: file.name + ': ' + errorText(e) })
      focusIn('.fonts-rights input')
    } finally {
      setAdding(false)
      onBusyChange?.(false)
    }
  }
  const remove = async () => {
    if (!removing) return
    setRemoveBusy(true)
    setRemoveError(undefined)
    try {
      await api.remove(removing.id)
      forgetFace(removing.family, removing.weight, brandId)
      fontsChanged()
      fonts.reload()
      onNotice(undefined)
      const next = rowAfterRemoval(inOrder(fonts.data ?? []), removing.id)
      setRemoving(undefined)
      focusIn(next ? '[data-font="' + next + '"]' : '[data-add]')
    } catch (e) {
      // The font may be gone already (removed elsewhere): the list is read again so it shows what is there.
      fonts.reload()
      setRemoveError(errorText(e))
    } finally {
      setRemoveBusy(false)
    }
  }
  const closeSheet = () => {
    setRemoving(undefined)
    setRemoveError(undefined)
  }

  return (
    <div ref={root}>
      <AddedFontsView
        fonts={fonts}
        {...(brandId ? { brandId } : {})}
        onRetry={fonts.reload}
        {...(draft.file ? { file: draft.file } : {})}
        confirmed={draft.confirmed}
        adding={adding}
        onChoose={choose}
        onConfirm={(confirmed) => setDraft({ ...draft, confirmed })}
        onAdd={() => void add()}
        onCancel={() => {
          setDraft(NO_DRAFT)
          focusIn('[data-add]')
        }}
        onRemove={setRemoving}
      />
      <ConfirmSheet
        open={removing !== undefined}
        title={removing ? 'Remove ' + fontTitle(removing) + '?' : 'Remove font?'}
        safe={{ label: FONT_WORDS.cancel, onClick: closeSheet }}
        danger={{ label: FONT_WORDS.remove, busy: removeBusy, onClick: () => void remove() }}
        busy={removeBusy}
        error={removeError}
      >
        <p>{removeSentence(kit)}</p>
      </ConfirmSheet>
    </div>
  )
}
