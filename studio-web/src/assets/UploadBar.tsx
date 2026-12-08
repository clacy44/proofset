import { useEffect, useRef, useState, type MutableRefObject } from 'react'
import type { Asset, AssetKind } from '../api/types'
import { errorText } from '../shared/errors'
import { Icon, cx } from '../ui'
import { KIND_LABELS, UPLOAD_KINDS } from './kinds'
import { percent } from './library'
import { uploadWithProgress } from './upload'
import { rememberAsset } from './useAssets'

interface Job {
  id: number
  name: string
  progress: number
  state: 'sending' | 'done' | 'failed'
  message?: string
}

export interface UploadBarProps {
  /** Filled with a function that opens the browser's file picker, so a button elsewhere can start an upload. */
  openRef?: MutableRefObject<(() => void) | null>
  brandId: string
  campaignId?: string
  /** Called with each asset that arrives. */
  onUploaded: (asset: Asset) => void
}

let nextJob = 1

/**
 * The drop zone and its queue. Files can be dropped on the bar or chosen with the browser's picker; each one shows its
 * own progress, and a refusal shows the server's own reason against that file.
 */
export function UploadBar({ openRef, brandId, campaignId, onUploaded }: UploadBarProps) {
  const [jobs, setJobs] = useState<Job[]>([])
  const [over, setOver] = useState(false)
  const [kind, setKind] = useState<AssetKind>('packshot')
  const input = useRef<HTMLInputElement>(null)

  useEffect(() => {
    if (!openRef) return
    openRef.current = () => input.current?.click()
    return () => {
      openRef.current = null
    }
  }, [openRef])

  const update = (id: number, patch: Partial<Job>) =>
    setJobs((all) => all.map((j) => (j.id === id ? { ...j, ...patch } : j)))

  const send = async (files: File[]) => {
    const started = files.map((f) => ({ id: nextJob++, file: f }))
    setJobs((all) => [
      ...all,
      ...started.map((s) => ({ id: s.id, name: s.file.name, progress: 0, state: 'sending' as const }))
    ])
    for (const { id, file } of started) {
      try {
        const asset = await uploadWithProgress(
          file,
          { brandId, kind, campaignId },
          { onProgress: (f) => update(id, { progress: f }) }
        )
        rememberAsset(asset)
        update(id, { state: 'done', progress: 1 })
        onUploaded(asset)
        window.setTimeout(() => setJobs((all) => all.filter((j) => j.id !== id)), 4000)
      } catch (e) {
        update(id, { state: 'failed', message: errorText(e) })
      }
    }
  }

  const take = (list: FileList | null) => {
    const files = list ? Array.from(list) : []
    if (files.length) void send(files)
  }

  return (
    <div className="ub">
      <div
        className={cx('ub-drop', over && 'over')}
        role="button"
        tabIndex={0}
        aria-label="Upload pictures: drop files here or browse"
        onClick={() => input.current?.click()}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault()
            input.current?.click()
          }
        }}
        onDragEnter={(e) => {
          e.preventDefault()
          setOver(true)
        }}
        onDragOver={(e) => {
          e.preventDefault()
          setOver(true)
        }}
        onDragLeave={(e) => {
          e.preventDefault()
          setOver(false)
        }}
        onDrop={(e) => {
          e.preventDefault()
          setOver(false)
          take(e.dataTransfer.files)
        }}
      >
        <Icon name="upload" size={22} />
        <span>
          <b>Drop pictures here</b> or <u>browse your computer</u>
        </span>
        <small>PNG or JPEG &middot; up to 25 MB</small>
        <input
          ref={input}
          type="file"
          accept="image/png,image/jpeg"
          multiple
          hidden
          aria-label="Choose pictures to upload"
          onChange={(e) => {
            take(e.target.files)
            e.target.value = ''
          }}
        />
      </div>
      <label className="ub-kind">
        <span>Add as</span>
        <select className="in sm" value={kind} onChange={(e) => setKind(e.target.value as AssetKind)}>
          {UPLOAD_KINDS.map((k) => (
            <option key={k} value={k}>
              {KIND_LABELS[k]}
            </option>
          ))}
        </select>
      </label>
      {jobs.length > 0 ? (
        <ul className="ub-jobs" aria-label="Uploads">
          {jobs.map((j) => (
            <li key={j.id} className={cx('ub-job', j.state)}>
              <b title={j.name}>{j.name}</b>
              {j.state === 'sending' ? (
                <>
                  <progress max={1} value={j.progress} aria-label={'Uploading ' + j.name} />
                  <small>{percent(j.progress)}%</small>
                </>
              ) : j.state === 'done' ? (
                <small>Added</small>
              ) : (
                <>
                  <small className="ub-err" role="alert">
                    {j.message}
                  </small>
                  <button
                    type="button"
                    className="linkbtn"
                    onClick={() => setJobs((all) => all.filter((x) => x.id !== j.id))}
                  >
                    Dismiss
                  </button>
                </>
              )}
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  )
}
