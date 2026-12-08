import { useRef, useState } from 'react'
import type { Asset, AssetKind } from '../api/types'
import { errorText } from '../shared/errors'
import { Button, EmptyState, FormDialog, Icon, Spinner, cx } from '../ui'
import { useLoad } from '../shared/useLoad'
import { AssetThumb } from './AssetThumb'
import { isStandIn, KIND_LABELS } from './kinds'
import { elsewhereLine, pickerList } from './library'
import { uploadWithProgress } from './upload'
import { loadAllAssets, rememberAsset } from './useAssets'
import './assets.css'

export interface AssetPickerProps {
  open: boolean
  title: string
  brandId: string
  /** Kinds to offer; the others are left out of the list. */
  kinds: readonly AssetKind[]
  /** What an upload from this dialog is filed as. */
  uploadKind: AssetKind
  campaignId?: string
  productId?: string
  /** The picture in use now. It comes first, marked "Current"; choosing it just closes the picker. */
  currentId?: string
  onPick: (asset: Asset) => void
  onClose: () => void
}

/** A dialog to choose a picture from the brand's library, or to upload a new one and choose that. */
export function AssetPicker({
  open,
  title,
  brandId,
  kinds,
  uploadKind,
  campaignId,
  productId,
  currentId,
  onPick,
  onClose
}: AssetPickerProps) {
  const [q, setQ] = useState('')
  const [busy, setBusy] = useState(false)
  const [progress, setProgress] = useState<number>()
  const [error, setError] = useState<string>()
  const input = useRef<HTMLInputElement>(null)
  const list = useLoad(
    (signal) =>
      open
        ? loadAllAssets({ brandId, q: q.trim() || undefined, sort: 'newest' }, signal)
        : Promise.resolve([] as Asset[]),
    [open, brandId, q]
  )
  const word = q.trim()
  const { shown, elsewhere } = pickerList(list.data ?? [], kinds, word, currentId)

  const upload = async (file: File) => {
    setBusy(true)
    setError(undefined)
    setProgress(0)
    try {
      const asset = await uploadWithProgress(
        file,
        { brandId, kind: uploadKind, campaignId, productId },
        { onProgress: setProgress }
      )
      rememberAsset(asset)
      onPick(asset)
    } catch (e) {
      setError(file.name + ': ' + errorText(e))
    } finally {
      setBusy(false)
      setProgress(undefined)
    }
  }

  return (
    <FormDialog
      open={open}
      title={title}
      confirmLabel=""
      hideConfirm
      cancelLabel="Close"
      busy={busy}
      onConfirm={() => undefined}
      onCancel={onClose}
      className="picker-box"
    >
      <div className="picker-tools">
        <input
          className="in sm"
          type="search"
          placeholder="Search files and tags"
          aria-label="Search the library"
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
        <Button icon="upload" onClick={() => input.current?.click()} loading={busy}>
          Upload a picture
        </Button>
        <input
          ref={input}
          type="file"
          accept="image/png,image/jpeg"
          hidden
          aria-label="Choose a picture to upload"
          onChange={(e) => {
            const f = e.target.files?.[0]
            e.target.value = ''
            if (f) void upload(f)
          }}
        />
      </div>
      {progress !== undefined ? (
        <progress className="picker-progress" max={1} value={progress} aria-label="Upload progress" />
      ) : null}
      {error ? (
        <p className="hint hint-error" role="alert">
          {error}
        </p>
      ) : null}
      <div className="picker" role="listbox" aria-label="Library pictures">
        {list.loading && (!list.data || shown.length === 0) ? (
          <Spinner size={20} label="Loading the library" />
        ) : list.error ? (
          <p className="hint hint-error">{errorText(list.error)}</p>
        ) : shown.length === 0 ? (
          <div className="picker-empty">
            <EmptyState frame="plain" title={word ? 'No match for "' + word + '"' : 'No pictures here yet'}>
              {word
                ? elsewhere.length > 0
                  ? elsewhereLine(elsewhere)
                  : 'Try another word, or upload the picture.'
                : 'Upload the first picture with the button above.'}
            </EmptyState>
          </div>
        ) : (
          shown.map((a) => (
            <button
              key={a.id}
              type="button"
              role="option"
              aria-selected={a.id === currentId}
              className={cx('pick', a.id === currentId && 'pick-current')}
              onClick={() => (a.id === currentId ? onClose() : onPick(a))}
            >
              <AssetThumb asset={a} decorative />
              {a.id === currentId ? (
                <em className="pick-now">
                  <Icon name="check" size={12} strokeWidth={2.4} />
                  Current
                </em>
              ) : null}
              <b title={a.name}>{a.name}</b>
              <small>
                {KIND_LABELS[a.kind]} &middot; {a.file.width} {'\u00d7'} {a.file.height}
                {isStandIn(a) ? ' \u00b7 Stand-in' : ''}
              </small>
            </button>
          ))
        )}
      </div>
    </FormDialog>
  )
}
