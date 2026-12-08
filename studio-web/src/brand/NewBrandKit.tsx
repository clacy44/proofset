import { useEffect, useId, useMemo, useRef, useState } from 'react'
import { createBrand, listBrands } from '../api/brands'
import { deleteAsset, listAssets } from '../api/assets'
import { listTemplates } from '../api/catalogues'
import type { Asset, AssetStatus, BrandView } from '../api/types'
import { errorText } from '../shared/errors'
import { Button, Field, FormDialog, Icon } from '../ui'
import { uploadWithProgress } from '../assets/upload'
import { rememberAsset } from '../assets/useAssets'
import {
  firstTemplateId,
  freeKitId,
  kitNameProblem,
  logoFileProblem,
  logoLeftMessage,
  LOGO_TYPES,
  newKitNeeds,
  newKitRequest
} from './model/newKit'

/** Every status an asset can have: the studio's listing answers for one status at a time (active by default). */
const STATUSES = Object.keys({ active: 0, candidate: 0, rejected: 0 } satisfies Record<AssetStatus, 0>) as AssetStatus[]

/**
 * The sheet that makes a brand kit from two things, a name and a logo. Nothing is sent until "Create brand kit" is pressed, so
 * closing the sheet leaves nothing behind. Creating is three steps in this order: the logo is uploaded as an asset of the new
 * kit's id, then the kit is made with that logo as its primary one. The id is one no kit has and no asset still carries (a deleted
 * kit leaves its pictures behind), so a new kit never starts with another kit's pictures. When the kit is refused the logo is deleted again and the
 * sheet stays open with the studio's own words; when that clean-up fails as well, the words say the uploaded logo could not be removed.
 */
export function NewBrandKit({
  open,
  kits,
  onClose,
  onCreated
}: {
  open: boolean
  kits: readonly BrandView[]
  onClose: () => void
  onCreated: (view: BrandView) => void
}) {
  const [name, setName] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [fileProblem, setFileProblem] = useState<string>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const input = useRef<HTMLInputElement>(null)
  const logoLabel = useId()

  // Each opening starts empty: a sheet that was closed leaves nothing in it.
  useEffect(() => {
    if (open) return
    setName('')
    setFile(null)
    setFileProblem(undefined)
    setError(undefined)
    setBusy(false)
  }, [open])

  const picture = useMemo(() => (file ? URL.createObjectURL(file) : undefined), [file])
  useEffect(() => () => (picture ? URL.revokeObjectURL(picture) : undefined), [picture])

  // A refusal keeps the sheet open: the keyboard focus goes back to the button that was pressed, which the busy state had taken it from.
  useEffect(() => {
    if (error && !busy)
      input.current?.closest('form')?.querySelector<HTMLButtonElement>('button[type="submit"]')?.focus()
  }, [error, busy])

  const nameProblem = kitNameProblem(
    name,
    kits.map((k) => k.brand.name)
  )
  const needs = newKitNeeds(name, file !== null)
  const choose = (f: File | undefined) => {
    if (!f) return
    const problem = logoFileProblem(f)
    setFileProblem(problem)
    if (problem) return
    setFile(f)
    setError(undefined)
  }

  const create = async () => {
    if (!file || busy) return
    setBusy(true)
    setError(undefined)
    let logo: Asset | undefined
    try {
      // What the studio says now decides the id and the template, before anything is uploaded.
      const [now, templates] = await Promise.all([listBrands(), listTemplates()])
      const id = await freeKitId(name, new Set(now.map((k) => k.id)), async (c) =>
        (await Promise.all(STATUSES.map((s) => listAssets({ brandId: c, status: s, limit: 1 })))).some(
          (p) => p.items.length > 0
        )
      )
      logo = await uploadWithProgress(file, { brandId: id, kind: 'logo' })
      const view = await createBrand(
        newKitRequest({ id, name, logoAssetId: logo.id, template: firstTemplateId(templates) })
      )
      rememberAsset(logo)
      onCreated(view)
    } catch (e) {
      let message = errorText(e)
      if (logo) {
        try {
          await deleteAsset(logo.id)
        } catch {
          message = logoLeftMessage(message)
        }
      }
      setError(message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <FormDialog
      open={open}
      title="New brand kit"
      confirmLabel="Create brand kit"
      confirmDisabled={needs !== '' || nameProblem !== undefined}
      busy={busy}
      onConfirm={() => void create()}
      onCancel={onClose}
      className="nk"
    >
      <Field
        label="Name"
        value={name}
        error={nameProblem}
        onChange={(e) => {
          setName(e.target.value)
          setFileProblem(undefined)
        }}
        autoComplete="off"
        autoFocus
        readOnly={busy}
      />
      <div className="field nk-logo" role="group" aria-labelledby={logoLabel}>
        <span className="lbl" id={logoLabel}>
          Logo
        </span>
        <div className="nk-pick">
          <span className={'nk-thumb' + (picture ? '' : ' nk-thumb-empty')}>
            {picture ? <img src={picture} alt="" /> : <Icon name="image" size={20} />}
          </span>
          <span className="nk-file">{file ? file.name : 'No picture yet'}</span>
          <Button size="sm" onClick={() => input.current?.click()} disabled={busy}>
            {file ? 'Change' : 'Choose picture'}
          </Button>
          <input
            ref={input}
            type="file"
            accept={LOGO_TYPES.join(',')}
            hidden
            aria-label="Choose the logo"
            onChange={(e) => {
              const f = e.target.files?.[0]
              e.target.value = ''
              choose(f)
            }}
          />
        </div>
        {fileProblem ? (
          <p className="hint hint-error" role="alert">
            {fileProblem}
          </p>
        ) : null}
      </div>
      {error ? (
        <p className="hint hint-error nk-note" role="alert">
          {error}
        </p>
      ) : (
        <p className="hint nk-note">{needs && !busy ? needs : ''}</p>
      )}
    </FormDialog>
  )
}
