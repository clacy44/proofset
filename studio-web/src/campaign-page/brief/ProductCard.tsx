import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import type { Asset, ProductMedia } from '../../api/types'
import { AssetPicker } from '../../assets/AssetPicker'
import { AssetThumb } from '../../assets/AssetThumb'
import { PRODUCT_IMAGE_KINDS } from '../../assets/kinds'
import { uploadWithProgress } from '../../assets/upload'
import { rememberAsset, useAssetsById } from '../../assets/useAssets'
import { errorText } from '../../shared/errors'
import { Button, Field, Icon, MenuButton, MoreMenu, TextArea, type MenuItem } from '../../ui'
import type { ProductDraft } from './brief'
import { productFieldId } from './briefFocus'
import { productKey } from './problems'
import { picturesPath } from '../../shared/paths'

export interface ProductCardProps {
  product: ProductDraft
  index: number
  media: ProductMedia | undefined
  brandId: string
  /** Set once the campaign exists: the pictures can then be made on the Product pictures screen. */
  campaignId?: string
  /** The product cannot be saved until it has a name. */
  needsName: boolean
  /** The server holds this product (its identifier is fixed), so a hero can be made for it. */
  saved: boolean
  /** A product just added takes the focus in its name field. */
  autoFocus?: boolean
  /** The problems to show, by field key (productKey). */
  problems: Record<string, string[]>
  onChange: (next: ProductDraft) => void
  onMedia: (next: ProductMedia) => void
  /** The person chose "Remove product" from the card's menu. */
  onRemove: () => void
  /** A field was left: its problem may now be shown. */
  onTouch: (fieldKey: string) => void
}

/** One product of the brief: its picture, its name and description, and its optional reference photo. */
export function ProductCard({
  product,
  index,
  media,
  brandId,
  campaignId,
  needsName,
  saved,
  autoFocus,
  problems,
  onChange,
  onMedia,
  onRemove,
  onTouch
}: ProductCardProps) {
  const navigate = useNavigate()
  const [picking, setPicking] = useState<'hero' | 'reference' | null>(null)
  const [progress, setProgress] = useState<number>()
  const [uploadError, setUploadError] = useState<string>()
  const file = useRef<HTMLInputElement>(null)
  const pic = useRef<HTMLDivElement>(null)
  // The pointer press that opens the menu closes an open one first (a press outside it), so the click that follows must not open it again.
  const menuWasOpen = useRef(false)
  const assets = useAssetsById([media?.heroAssetId, media?.referenceAssetId])
  const hero = media?.heroAssetId ? assets.get(media.heroAssetId) : undefined
  const reference = media?.referenceAssetId ? assets.get(media.referenceAssetId) : undefined
  const err = (part: 'name' | 'description') => problems[productKey(product.key, part)]?.[0]
  const label = product.name.trim() || 'this product'
  const uploading = progress !== undefined

  const pick = (a: Asset) => {
    onMedia({ ...media, [picking === 'hero' ? 'heroAssetId' : 'referenceAssetId']: a.id })
    setPicking(null)
  }

  const upload = async (f: File) => {
    setUploadError(undefined)
    setProgress(0)
    try {
      const asset = await uploadWithProgress(
        f,
        { brandId, kind: 'packshot', campaignId, productId: saved ? product.id : undefined },
        { onProgress: setProgress }
      )
      rememberAsset(asset)
      onMedia({ ...media, heroAssetId: asset.id })
    } catch (e) {
      setUploadError(f.name + ': ' + errorText(e))
    } finally {
      setProgress(undefined)
    }
  }

  // A product just added opens with its name selected: typing replaces the name it starts with.
  useEffect(() => {
    if (autoFocus) (document.getElementById(productFieldId(product.key, 'name')) as HTMLInputElement | null)?.select()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const noBrand = brandId === ''
  const generate: MenuItem = {
    label: 'Generate',
    icon: 'spark',
    onSelect: () => navigate(picturesPath(campaignId ?? '', product.id)),
    ...(!campaignId
      ? { disabled: true, reason: 'Create the campaign first.' }
      : !saved
        ? { disabled: true, reason: needsName ? 'Name this product first.' : 'Not saved yet.' }
        : {})
  }
  const items: MenuItem[] = [
    {
      label: 'From library',
      icon: 'image',
      onSelect: () => setPicking('hero'),
      ...(noBrand ? { disabled: true, reason: 'Choose a brand kit first.' } : {})
    },
    {
      label: 'Upload',
      icon: 'upload',
      onSelect: () => file.current?.click(),
      ...(noBrand ? { disabled: true, reason: 'Choose a brand kit first.' } : {})
    },
    generate,
    ...(media?.heroAssetId
      ? [
          {
            label: 'Remove picture',
            tone: 'danger' as const,
            onSelect: () => onMedia({ ...media, heroAssetId: undefined })
          }
        ]
      : [])
  ]

  return (
    <article className="bf-product" aria-label={'Product ' + (index + 1)}>
      <div className="bf-pcard">
        <div className="bf-pic" ref={pic}>
          <div className="bf-tilewrap">
            {/* The tile opens the same menu as the button beside it. The button stays the one control for the keyboard and for screen readers. */}
            <button
              type="button"
              tabIndex={-1}
              aria-hidden="true"
              className="bf-tile-btn"
              onPointerDown={() => {
                menuWasOpen.current = pic.current?.querySelector('.mm-btn')?.getAttribute('aria-expanded') === 'true'
              }}
              onClick={() => {
                if (menuWasOpen.current) menuWasOpen.current = false
                else pic.current?.querySelector<HTMLButtonElement>('.mm-btn')?.click()
              }}
            >
              <span className="bf-tile">
                {hero ? (
                  <AssetThumb asset={hero} fit="contain" decorative />
                ) : (
                  <span className="bf-notile" aria-hidden="true">
                    <Icon name="image" size={22} strokeWidth={1.2} />
                  </span>
                )}
              </span>
            </button>
            {uploading ? <progress className="bf-up" max={1} value={progress} aria-label="Upload progress" /> : null}
          </div>
          <MenuButton
            trigger="button"
            label={(media?.heroAssetId ? 'Change' : 'Add') + ' picture for ' + label}
            items={items}
            disabled={uploading}
          >
            {media?.heroAssetId ? 'Change' : 'Add'}
          </MenuButton>
          <input
            ref={file}
            type="file"
            accept="image/png,image/jpeg"
            hidden
            aria-label={'Choose a picture for ' + label}
            onChange={(e) => {
              const f = e.target.files?.[0]
              e.target.value = ''
              if (f) void upload(f)
            }}
          />
          {media?.heroAssetId && assets.get(media.heroAssetId) === null ? (
            <p className="hint dim bf-gone">No longer in the library.</p>
          ) : null}
        </div>

        <div className="bf-pfields">
          <div className="bf-pname">
            <Field
              id={productFieldId(product.key, 'name')}
              label="Product name"
              title={product.name}
              value={product.name}
              onChange={(e) => onChange({ ...product, name: e.target.value })}
              onBlur={() => onTouch(productKey(product.key, 'name'))}
              error={err('name')}
              help={needsName ? 'Name it to save it.' : undefined}
              placeholder="Oat milk"
              autoFocus={autoFocus}
            />
            <MoreMenu
              label={'More for ' + label}
              items={[{ label: 'Remove product', tone: 'danger', onSelect: onRemove }]}
            />
          </div>
          <TextArea
            id={productFieldId(product.key, 'description')}
            label="Description"
            rows={2}
            value={product.description}
            onChange={(e) => onChange({ ...product, description: e.target.value })}
            onBlur={() => onTouch(productKey(product.key, 'description'))}
            error={err('description')}
            placeholder="Barista oat milk, 1 liter"
          />
          {uploadError ? (
            <p className="hint hint-error" role="alert">
              {uploadError}
            </p>
          ) : null}
        </div>

        <div className="bf-ref">
          <span className="bf-ref-l">Reference</span>
          {reference ? (
            <span className="bf-ref-v">
              <AssetThumb asset={reference} decorative />
              <b title={reference.name}>{reference.name}</b>
            </span>
          ) : media?.referenceAssetId ? (
            <span className="bf-ref-v dim">{reference === null ? 'No longer in the library.' : 'Loading'}</span>
          ) : (
            <span className="bf-ref-v" />
          )}
          {media?.referenceAssetId ? (
            <Button size="sm" variant="quiet" onClick={() => onMedia({ ...media, referenceAssetId: undefined })}>
              Remove
            </Button>
          ) : (
            <Button size="sm" variant="quiet" onClick={() => setPicking('reference')} disabled={noBrand}>
              Add photo
            </Button>
          )}
        </div>
      </div>

      <AssetPicker
        open={picking !== null}
        title={picking === 'reference' ? 'Choose a reference photo' : 'Choose a picture'}
        brandId={brandId}
        kinds={picking === 'reference' ? ['reference', 'lifestyle', 'packshot', 'hero'] : PRODUCT_IMAGE_KINDS}
        uploadKind={picking === 'reference' ? 'reference' : 'packshot'}
        campaignId={campaignId}
        productId={saved ? product.id : undefined}
        currentId={picking === 'reference' ? media?.referenceAssetId : media?.heroAssetId}
        onPick={pick}
        onClose={() => setPicking(null)}
      />
    </article>
  )
}
