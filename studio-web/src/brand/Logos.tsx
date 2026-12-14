import { useRef, useState } from 'react'
import type { LogoVariant } from '../api/types'
import { errorText } from '../shared/errors'
import { Button, cx, useToast } from '../ui'
import { AssetThumb } from '../assets/AssetThumb'
import { uploadWithProgress } from '../assets/upload'
import { rememberAsset, useAssetsById } from '../assets/useAssets'
import { type BrandDraft } from './model/draft'
import { LOGO_VARIANTS } from './model/colors'

/** The five versions of the brand's logo: each a picture from the library, the primary one required. */
export function Logos({
  draft,
  brandId,
  problem,
  onChange,
  onBusyChange
}: {
  draft: BrandDraft
  brandId: string
  problem?: string
  onChange: (d: BrandDraft) => void
  onBusyChange?: (busy: boolean) => void
}) {
  const toast = useToast()
  const files = useRef<Partial<Record<LogoVariant, HTMLInputElement | null>>>({})
  const [busy, setBusy] = useState<LogoVariant>()
  /** Uploads that have started and not ended: another version can be chosen while one is still going, and the editor is told when the last one has ended. */
  const running = useRef(0)
  const ids = LOGO_VARIANTS.map((v) => draft.meta.logoAssets[v.variant])
  const assets = useAssetsById(ids)

  const set = (variant: LogoVariant, id: string | undefined) => {
    const logoAssets = { ...draft.meta.logoAssets } as Record<string, string | undefined>
    if (id) logoAssets[variant] = id
    else delete logoAssets[variant]
    onChange({ ...draft, meta: { ...draft.meta, logoAssets: logoAssets as BrandDraft['meta']['logoAssets'] } })
  }
  const upload = async (variant: LogoVariant, file: File) => {
    setBusy(variant)
    running.current++
    onBusyChange?.(true)
    try {
      const asset = await uploadWithProgress(file, { brandId, kind: 'logo' })
      rememberAsset(asset)
      set(variant, asset.id)
      toast.show({
        tone: 'success',
        message:
          asset.name +
          ' is the ' +
          LOGO_VARIANTS.find((v) => v.variant === variant)!.label.toLowerCase() +
          '. Save the brand kit to keep it.'
      })
    } catch (e) {
      toast.show({ tone: 'error', message: file.name + ': ' + errorText(e) })
    } finally {
      setBusy(undefined)
      if (--running.current === 0) onBusyChange?.(false)
    }
  }

  return (
    <>
      <div className="bk-logos">
        {LOGO_VARIANTS.map((v) => {
          const id = draft.meta.logoAssets[v.variant]
          const asset = id ? assets.get(id) : undefined
          return (
            <div key={v.variant} className="bk-logo">
              <div className={cx('bk-logo-img', asset && v.onDark && 'bk-logo-img-dark')}>
                {asset ? (
                  <AssetThumb asset={asset} fit="contain" decorative clear />
                ) : (
                  <span>{id ? 'Missing' : 'None'}</span>
                )}
              </div>
              <b>{v.label}</b>
              <small>{v.help ?? '\u00a0'}</small>
              <div className="bk-logo-a">
                <Button size="sm" loading={busy === v.variant} onClick={() => files.current[v.variant]?.click()}>
                  {id ? 'Replace' : 'Add'}
                </Button>
                {id && !v.required ? (
                  <Button size="sm" variant="quiet" onClick={() => set(v.variant, undefined)}>
                    Remove
                  </Button>
                ) : null}
                <input
                  ref={(el) => {
                    files.current[v.variant] = el
                  }}
                  type="file"
                  accept="image/png,image/jpeg"
                  hidden
                  aria-label={'Choose the ' + v.label.toLowerCase()}
                  onChange={(e) => {
                    const f = e.target.files?.[0]
                    e.target.value = ''
                    if (f) void upload(v.variant, f)
                  }}
                />
              </div>
            </div>
          )
        })}
      </div>
      {problem ? (
        <p className="hint hint-error" role="alert">
          {problem}
        </p>
      ) : null}
    </>
  )
}
