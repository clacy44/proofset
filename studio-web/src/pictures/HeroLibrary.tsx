import { useEffect, useMemo, useRef, useState } from 'react'
import { cutOutAsset } from '../api/assets'
import { isApiError } from '../api/http'
import type { Asset } from '../api/types'
import { errorText } from '../shared/errors'
import { Button, ConfirmSheet, EmptyState, GroupedList, ListRow, Notice, Spinner, StatusBadge } from '../ui'
import { useLoad } from '../shared/useLoad'
import { AssetThumb } from '../assets/AssetThumb'
import { isStandIn } from '../assets/kinds'
import { uploadWithProgress } from '../assets/upload'
import { loadAllAssets, rememberAsset } from '../assets/useAssets'
import {
  CUT_OUT_NOTE,
  isCutOut,
  libraryKindLabel,
  reviewAgainLine,
  wellChangedTitle,
  wellLibrary,
  wellRole,
  WELL_NAMES,
  type Well
} from './heroModel'
import { PhotoroomCutOutButton, PhotoroomCutOutLine } from './PhotoroomCutOut'
import { useHeroChoice } from './useHeroChoice'
import { usePhotoroomCutOut } from './usePhotoroomCutOut'
import './hero-library.css'

export interface HeroLibraryProps {
  campaignId: string
  brandId: string
  productId: string
  /** The picture the sheet is for: the product alone, or the backdrop. */
  well: Well
  /** The picture that fills the well now. */
  currentAssetId: string | undefined
  /** Called after the picture of the well changed, so the screen behind reads the campaign again. */
  onChanged: () => void
}

/**
 * The Library part of a well's sheet: the brand's pictures that can fill the well, and an upload. A picture chosen (or uploaded) is used in
 * the well in every format. For the product, a photograph is first cut out by the studio, which says why when it cannot; then nothing changes.
 */
export function HeroLibrary({ campaignId, brandId, productId, well, currentAssetId, onChanged }: HeroLibraryProps) {
  const [q, setQ] = useState('')
  const list = useLoad(
    (signal) => loadAllAssets({ brandId, q: q.trim() || undefined, sort: 'newest' }, signal),
    [brandId, q]
  )
  const [current, setCurrent] = useState(currentAssetId)
  const photoroom = usePhotoroomCutOut()
  /** The photograph the studio could not cut out itself: the one "Cut out with Photoroom" would send. */
  const [refused, setRefused] = useState<Asset>()
  // A photograph is cut out before it is the product; the cut-out is a picture of the library from then on.
  const cutOut = async (asset: Asset): Promise<Asset> => {
    if (isCutOut(asset)) return asset
    setRefused(undefined)
    try {
      const made = await cutOutAsset(asset.id)
      rememberAsset(made)
      return made
    } catch (e) {
      if (isApiError(e) && e.code === 'cannot_cut_out') setRefused(asset)
      throw e
    }
  }
  const choice = useHeroChoice({
    campaignId,
    productId,
    heroAssetId: current,
    role: wellRole(well),
    prepare: well === 'product' ? cutOut : undefined,
    onUsed: (a) => setCurrent(a.id),
    onChanged: () => {
      list.reload()
      onChanged()
    }
  })
  const [standIn, setStandIn] = useState<Asset>()
  /** The picture the person last tried: it stays in the list, marked, when the studio did not use it. */
  const [tried, setTried] = useState<string>()
  const [uploading, setUploading] = useState<number>()
  const [uploadError, setUploadError] = useState<string>()
  const input = useRef<HTMLInputElement>(null)
  const problem = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (choice.problem) problem.current?.scrollIntoView({ block: 'nearest' })
  }, [choice.problem])

  const shown = useMemo(
    () => wellLibrary(list.data ?? [], well, productId, current),
    [list.data, well, productId, current]
  )

  const use = async (asset: Asset): Promise<void> => {
    choice.clear()
    photoroom.clear()
    setRefused(undefined)
    setTried(asset.id)
    if (isStandIn(asset)) setStandIn(asset)
    else if (await choice.use(asset)) setTried(undefined)
  }

  const upload = async (file: File) => {
    setUploading(0)
    setUploadError(undefined)
    try {
      // A photograph of the product is cut out when it is used; a picture for the backdrop is a background.
      const asset = await uploadWithProgress(
        file,
        { brandId, kind: well === 'product' ? 'packshot' : 'background', campaignId, productId },
        { onProgress: setUploading }
      )
      rememberAsset(asset)
      list.reload()
      setUploading(undefined)
      await use(asset)
    } catch (e) {
      setUploadError(file.name + ': ' + errorText(e))
    } finally {
      setUploading(undefined)
    }
  }

  /** The photograph the studio refused is sent to Photoroom, and the cut-out it answers is used as the product exactly as an uploaded cut-out is. */
  const cutOutWithPhotoroom = async () => {
    if (!refused) return
    const made = await photoroom.run(refused.id)
    if (!made) return
    setRefused(undefined)
    void choice.use(made)
  }
  const offer = well === 'product' && refused !== undefined && choice.problem !== undefined

  const row = (a: Asset) => {
    const inUse = a.id === current
    const refused = a.id === tried && choice.problem !== undefined && choice.busy === undefined
    return (
      <ListRow
        key={a.id}
        className="hl-row"
        thumb={<AssetThumb asset={a} decorative />}
        title={a.name}
        secondary={libraryKindLabel(a.kind) + ' \u00b7 ' + a.file.width + ' \u00d7 ' + a.file.height}
        trailing={
          inUse || isStandIn(a) || refused ? (
            <>
              {refused ? <StatusBadge status="warning" label="Not used" /> : null}
              {isStandIn(a) ? <StatusBadge status="warning" label="Stand-in" /> : null}
              {inUse ? <StatusBadge status="approved" label="In use" /> : null}
            </>
          ) : undefined
        }
        chevron={!inUse}
        onClick={inUse || choice.busy !== undefined || uploading !== undefined ? undefined : () => void use(a)}
        disabled={(choice.busy !== undefined || uploading !== undefined) && !inUse}
      />
    )
  }

  const cutOuts = shown.filter(isCutOut)
  const others = shown.filter((a) => !isCutOut(a))
  const groups =
    well === 'product'
      ? [
          { header: 'Already cut out', items: cutOuts },
          { header: cutOuts.length > 0 ? 'Other pictures' : undefined, items: others }
        ]
      : [{ header: undefined, items: shown }]

  return (
    <div className="hl" data-well={well}>
      <div className="hl-tools">
        <input
          className="in sm"
          type="search"
          placeholder="Search the library"
          aria-label="Search the library"
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
        <Button
          icon="upload"
          loading={uploading !== undefined}
          disabled={choice.busy !== undefined}
          onClick={() => input.current?.click()}
        >
          Upload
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
      {well === 'product' ? <p className="hl-note">{CUT_OUT_NOTE}</p> : null}
      {uploadError ? (
        <p className="hint hint-error" role="alert">
          {uploadError}
        </p>
      ) : null}
      <div ref={problem}>
        {choice.problem ? (
          <Notice
            tone="hold"
            title={'Not used as the ' + WELL_NAMES[well].toLowerCase()}
            action={
              offer ? (
                <PhotoroomCutOutButton
                  state={photoroom.readiness.state}
                  busy={photoroom.busy}
                  disabled={choice.busy !== undefined}
                  onClick={() => void cutOutWithPhotoroom()}
                />
              ) : undefined
            }
          >
            {choice.problem}
          </Notice>
        ) : null}
      </div>
      {offer ? <PhotoroomCutOutLine state={photoroom.readiness.state} className="hl-note" /> : null}
      {photoroom.error ? (
        <p className="hint hint-error" role="alert">
          {photoroom.error}
        </p>
      ) : null}
      {choice.outcome ? (
        <Notice
          tone="note"
          icon="check"
          title={choice.outcome.back ? 'Earlier picture is back' : wellChangedTitle(well)}
        >
          {reviewAgainLine(choice.outcome.creatives)}
          {!choice.outcome.back && choice.outcome.previous ? (
            <span className="gp-actions">
              <Button
                size="sm"
                variant="secondary"
                loading={choice.busy !== undefined}
                onClick={() => void choice.putBack(choice.outcome?.previous as string)}
              >
                Use earlier picture
              </Button>
            </span>
          ) : null}
        </Notice>
      ) : null}
      {photoroom.warning ? <p className="hl-note">{photoroom.warning}</p> : null}

      {list.loading && !list.data ? (
        <div className="hl-wait">
          <Spinner size={20} label="Loading the library" />
        </div>
      ) : list.error ? (
        <p className="hint hint-error">{errorText(list.error)}</p>
      ) : shown.length === 0 ? (
        <EmptyState frame="plain" title={q ? 'No picture matches' : 'No pictures yet'} />
      ) : (
        groups
          .filter((g) => g.items.length > 0)
          .map((g, i) => (
            <GroupedList key={i} label={g.header ?? 'Library pictures'} header={g.header} className="hl-list">
              {g.items.map(row)}
            </GroupedList>
          ))
      )}

      <ConfirmSheet
        open={standIn !== undefined}
        title="Use a stand-in?"
        consequences={[{ label: "Creatives using it can't be approved" }]}
        safe={{
          label: 'Cancel',
          onClick: () => {
            setStandIn(undefined)
            setTried(undefined)
          }
        }}
        primary={{
          label: 'Use anyway',
          onClick: () => {
            const a = standIn
            setStandIn(undefined)
            if (a) void choice.use(a)
          }
        }}
      />
    </div>
  )
}
