import { useRef } from 'react'
import type { AddedFont } from '../api/types'
import { errorText } from '../shared/errors'
import { useFontFaces } from '../brand/fontFaces'
import { Button, Notice, Spinner } from '../ui'
import { FONT_WORDS, inOrder, rowNote } from './fontsModel'
import { weightWord } from '../brand/model/fonts'
import './fonts.css'

export interface AddedFontsViewProps {
  fonts: { data?: AddedFont[]; error?: unknown }
  /** The brand kit these fonts belong to; absent for the studio's. */
  brandId?: string
  onRetry: () => void
  /** The file chosen, waiting for the confirmation. */
  file?: File
  confirmed: boolean
  adding: boolean
  onChoose: (file: File) => void
  onConfirm: (confirmed: boolean) => void
  onAdd: () => void
  onCancel: () => void
  onRemove: (font: AddedFont) => void
}

/** The list of added fonts, each set in its own face, and the way to add one. It holds no state of its own: the tests and the style guide draw every state from props. */
export function AddedFontsView({
  fonts,
  brandId,
  onRetry,
  file,
  confirmed,
  adding,
  onChoose,
  onConfirm,
  onAdd,
  onCancel,
  onRemove
}: AddedFontsViewProps) {
  const input = useRef<HTMLInputElement>(null)
  const list = fonts.data ? inOrder(fonts.data) : []
  const face = useFontFaces(
    list
      .filter((f) => f.state === 'ready')
      .map((f) => ({ family: f.family, weight: f.weight, ...(brandId ? { brandId } : {}) }))
  )
  if (!fonts.data) {
    return fonts.error ? (
      <Notice
        tone="hold"
        action={
          <Button variant="secondary" size="sm" onClick={onRetry}>
            {FONT_WORDS.tryAgain}
          </Button>
        }
      >
        {FONT_WORDS.readFailed + ' ' + errorText(fonts.error)}
      </Notice>
    ) : (
      <p className="settings-reading" role="status">
        <Spinner size={14} label="" />
        {FONT_WORDS.reading}
      </p>
    )
  }
  return (
    <div className="fonts">
      {list.length === 0 ? (
        <p className="fonts-empty">{FONT_WORDS.empty}</p>
      ) : (
        <ul className="fonts-list">
          {list.map((f) => (
            <li key={f.id} className="fonts-row" data-state={f.state}>
              <span className="fonts-name" style={f.state === 'ready' ? face(f.family, f.weight, brandId) : undefined}>
                {f.family}
              </span>
              <span className="fonts-note">{rowNote(f)}</span>
              <Button
                size="sm"
                variant="quiet"
                data-font={f.id}
                aria-label={FONT_WORDS.remove + ' ' + f.family + ' ' + weightWord(f.weight)}
                onClick={() => onRemove(f)}
              >
                {FONT_WORDS.remove}
              </Button>
            </li>
          ))}
        </ul>
      )}
      {file ? (
        <div className="fonts-add">
          <p className="fonts-file">{file.name}</p>
          <label className="fonts-rights">
            <input
              type="checkbox"
              checked={confirmed}
              disabled={adding}
              onChange={(e) => onConfirm(e.target.checked)}
            />
            <span>{FONT_WORDS.rights}</span>
          </label>
          <div className="key-actions">
            <Button variant="primary" loading={adding} disabled={!confirmed} onClick={onAdd}>
              {FONT_WORDS.add}
            </Button>
            <Button variant="secondary" disabled={adding} onClick={onCancel}>
              {FONT_WORDS.cancel}
            </Button>
          </div>
        </div>
      ) : (
        <div className="key-actions">
          <Button variant="secondary" data-add="" onClick={() => input.current?.click()}>
            {FONT_WORDS.add}
          </Button>
        </div>
      )}
      <input
        ref={input}
        type="file"
        accept={FONT_WORDS.accept}
        hidden
        aria-label={FONT_WORDS.chooseFile}
        onChange={(e) => {
          const chosen = e.target.files?.[0]
          e.target.value = ''
          if (chosen) onChoose(chosen)
        }}
      />
    </div>
  )
}
