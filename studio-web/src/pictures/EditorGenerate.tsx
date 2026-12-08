import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import type { Asset, ImageLayer } from '../api/types'
import { Button, Notice, SegmentedControl, useToast } from '../ui'
import { useAssetsById } from '../assets/useAssets'
import { addImage } from '../editor/session/commands'
import { useEditorEnv, useSessionState } from '../editor/context'
import { DEFAULT_CROP } from '../editor/canvas/crop/crop'
import type { Commit } from '../editor/inspectors/types'
import { BACKDROP_BEHIND_WORDS, isMostlyCovered } from '../editor/tools/backdrop'
import { patchLayers } from '../editor/layers/ops/basics'
import { CANNOT_SEPARATE, ONE_PHOTOGRAPH, backdropRoute } from '../editor/inspectors/pictureModel'
import { useSeparate } from '../editor/inspectors/useSeparate'
import { GeneratePanel } from './GeneratePanel'
import {
  SHAPES,
  addedWords,
  generateButtonLabel,
  generatedLayerName,
  generateSheetTitle,
  hereWords,
  offersEveryFormat,
  purposeForLayer,
  shapeForBox,
  startShape,
  type Purpose,
  type Shape
} from './generateModel'
import './editor-generate.css'

/**
 * What the sheet is for. "replace": the picture of one image layer is replaced (the inspector's control). "add": a new picture is
 * made and added to the creative as a layer of its own; `purpose` is the part the sheet opens on ("hero" is the Picture part).
 */
export type GenerateMode =
  { kind: 'replace'; layer: ImageLayer; commit: Commit<ImageLayer> } | { kind: 'add'; purpose: Purpose }

export interface EditorGenerateProps {
  mode: GenerateMode
  /** Add mode only: whether the sheet is open (the editor owns it, because several controls open it). */
  open?: boolean
  /** Add mode only: asked when the person closes the sheet. */
  onClose?: () => void
  /** Add mode only: the control that opened the sheet; the keyboard focus goes back to it when the sheet closes. */
  opener?: HTMLElement | null
}

/** A modal sheet wide enough for the panel, with its Close button always in view. Closing gives the keyboard focus back to what opened it. */
function GenerateDialog({
  open,
  title,
  onClose,
  returnFocusTo,
  children
}: {
  open: boolean
  title: string
  onClose: () => void
  returnFocusTo: () => HTMLElement | null | undefined
  children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  const back = useRef(returnFocusTo)
  back.current = returnFocusTo
  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (open && !el.open) el.showModal()
    if (!open && el.open) {
      el.close()
      back.current()?.focus()
    }
  }, [open])
  return (
    <dialog
      ref={ref}
      className="dlg"
      aria-labelledby={titleId}
      onCancel={(e) => {
        e.stopPropagation()
        e.preventDefault()
        onClose()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      {open ? (
        <div className="dlg-box gen-dialog">
          <header className="gen-dialog-head">
            <h3 id={titleId}>{title}</h3>
            <Button variant="secondary" size="sm" onClick={onClose}>
              Close
            </Button>
          </header>
          {children}
        </div>
      ) : null}
    </dialog>
  )
}

/**
 * The editor's picture generation (contract H.1), in one sheet with two uses.
 *
 * Replace: a button in the picture section of a selected image layer's inspector. What it makes follows the layer's link: the
 * Backdrop makes backdrops, the Product makes the product alone, any other layer makes a picture (or what its picture is). "Use in
 * this creative" sets this layer's picture, for this format only, as one undo step; "Use for every format" changes the campaign's
 * hero picture, product or backdrop, and the server then changes every linked layer, so this creative reloads to show it.
 *
 * Add: opened from the editor's tool rail and its Add menu. It starts on Picture or on Backdrop (the person can change
 * that), and "Add to this creative" accepts the chosen picture and adds it as one new image layer in one undo step. A
 * backdrop covers the whole artboard and sits directly above the background layer; in a creative that has a Backdrop layer it
 * replaces that layer's picture ("Use as the backdrop"), and in a creative whose product is inside one photograph it is not added
 * (the photograph would hide it): the sheet says so and offers to separate them.
 */
export function EditorGenerate(props: EditorGenerateProps) {
  return props.mode.kind === 'replace' ? (
    <ReplaceGenerate layer={props.mode.layer} commit={props.mode.commit} />
  ) : (
    <AddGenerate
      purpose={props.mode.purpose}
      open={props.open ?? false}
      onClose={props.onClose ?? (() => undefined)}
      opener={props.opener}
    />
  )
}

function useProduct() {
  const { campaign, ref } = useEditorEnv()
  const productId = ref.productId
  const product = campaign.campaign.brief.products.find((p) => p.id === productId)
  return { campaign, productId, productName: product?.name ?? productId, media: campaign.campaign.media[productId] }
}

interface ReplaceSheetProps {
  open: boolean
  /** Asked when the person closes the sheet (after the reload, when a picture was used for every format). */
  onClose: () => void
  returnFocusTo: () => HTMLElement | null | undefined
  layer: ImageLayer
  purpose: Purpose
  /** Offers "Use in this creative". Absent: the pictures can only be used for every format. */
  onUseHere?: (asset: Asset) => void
  everyFormat: boolean
  everyLabel?: string
}

/**
 * The sheet that makes pictures for one image layer: the same panel for a picture, a backdrop and the product alone. What is
 * used for every format changes the campaign, and this creative then has to reload to show it.
 */
function ReplaceSheet({
  open,
  onClose,
  returnFocusTo,
  layer,
  purpose,
  onUseHere,
  everyFormat,
  everyLabel
}: ReplaceSheetProps) {
  const { session } = useEditorEnv()
  const { campaign, productId, productName, media } = useProduct()
  const [stale, setStale] = useState(false)
  const current = useAssetsById([layer.asset]).get(layer.asset)
  // The layer's own picture is the "current" one only for a sheet that makes what the layer shows: asking for the product alone from the hero
  // does not start from the photograph's prompt, and the photograph is not a candidate to put beside the products.
  const sameRole = purposeForLayer(layer, current ?? undefined) === purpose

  const fromAsset = sameRole ? current?.provenance.shape : undefined
  const shape: Shape = SHAPES.some((s) => s.value === fromAsset)
    ? (fromAsset as Shape)
    : purpose === 'product'
      ? '1:1'
      : shapeForBox(layer.width, layer.height)
  const prompt = sameRole && current?.provenance.origin === 'generated' ? current.provenance.creativePrompt : undefined
  // The product alone starts from the picture the studio shows the product with: the chosen reference photo, else the hero photograph.
  const reference = purpose === 'product' ? (media?.referenceAssetId ?? media?.heroAssetId) : media?.referenceAssetId
  const roleAsset =
    purpose === 'product' ? media?.productAssetId : purpose === 'background' ? media?.backdropAssetId : undefined

  const reload = () => window.location.reload()
  const close = () => (stale ? reload() : onClose())

  return (
    <GenerateDialog
      open={open}
      title={generateSheetTitle(purpose, productName)}
      onClose={close}
      returnFocusTo={returnFocusTo}
    >
      <GeneratePanel
        key={purpose}
        campaignId={campaign.campaign.id}
        brandId={campaign.campaign.brandId}
        productId={productId}
        productName={productName}
        heroAssetId={media?.heroAssetId}
        referenceAssetId={reference}
        roleAssetId={roleAsset}
        currentAssetId={sameRole ? layer.asset : undefined}
        purpose={purpose}
        layout="wide"
        initialShape={shape}
        initialPrompt={prompt}
        everyFormat={everyFormat}
        everyLabel={everyLabel}
        beforeAccept={() => session.flush()}
        onUseHere={onUseHere}
        onUsedEverywhere={() => setStale(true)}
        afterEveryFormat={
          <>
            {' '}
            This creative has to reload to show it, and its undo history starts again.
            <span className="gp-actions">
              <Button size="sm" variant="primary" onClick={reload}>
                Reload this creative
              </Button>
            </span>
          </>
        }
      />
    </GenerateDialog>
  )
}

function ReplaceGenerate({ layer, commit }: { layer: ImageLayer; commit: Commit<ImageLayer> }) {
  const toast = useToast()
  const [open, setOpen] = useState(false)
  const trigger = useRef<HTMLElement | null>(null)
  const current = useAssetsById([layer.asset]).get(layer.asset)
  // What the layer makes follows its link: the Backdrop makes backdrops and the Product makes the product alone. Any other layer is read from its picture.
  const purpose = purposeForLayer(layer, current ?? undefined)

  const useHere = (asset: Asset) => {
    commit({ asset: asset.id, crop: { ...DEFAULT_CROP } })
    setOpen(false)
    toast.show({ tone: 'success', message: hereWords(purpose) })
  }

  return (
    <>
      <Button
        size="sm"
        variant="secondary"
        icon="spark"
        onClick={(e) => {
          trigger.current = e.currentTarget
          setOpen(true)
        }}
      >
        {generateButtonLabel(layer.link)}
      </Button>
      <ReplaceSheet
        open={open}
        onClose={() => setOpen(false)}
        returnFocusTo={() => trigger.current}
        layer={layer}
        purpose={purpose}
        onUseHere={useHere}
        everyFormat={offersEveryFormat(layer.link, purpose)}
      />
    </>
  )
}

/**
 * "Separate product and backdrop" with what can come of it, for a Hero that is one photograph. A photograph the studio cannot cut the product out
 * of says why in the studio's own sentence and offers the way that works, the product made alone; any other reason is shown as the studio said it.
 * "lead" is what stands above the button.
 */
export function SeparateControls({ layer, lead }: { layer: ImageLayer; lead: ReactNode }) {
  const { busy, why, separate } = useSeparate()
  const [sheet, setSheet] = useState(false)
  const alone = useRef<HTMLElement | null>(null)
  return (
    <>
      {lead}
      <div className="ed-btnrow">
        <Button size="sm" variant="secondary" icon="layers" loading={busy} onClick={separate}>
          Separate product and backdrop
        </Button>
      </div>
      {why?.kind === 'refused' ? (
        <>
          <Notice tone="hold" title={CANNOT_SEPARATE}>
            {why.message}
          </Notice>
          <div className="ed-btnrow">
            <Button
              size="sm"
              variant="secondary"
              icon="spark"
              onClick={(e) => {
                alone.current = e.currentTarget
                setSheet(true)
              }}
            >
              Generate the product alone
            </Button>
          </div>
          <ProductAloneSheet layer={layer} open={sheet} onClose={() => setSheet(false)} opener={alone.current} />
        </>
      ) : null}
      {why?.kind === 'failed' ? (
        <>
          <Notice tone="hold" title="Not separated">
            {why.message}
          </Notice>
          {why.stale ? (
            <div className="ed-btnrow">
              <Button size="sm" variant="secondary" onClick={() => window.location.reload()}>
                Reload this creative
              </Button>
            </div>
          ) : null}
        </>
      ) : null}
    </>
  )
}

/**
 * The sheet of the product alone, opened from the photograph's notice when the photograph cannot be separated (it stands in a scene, not on
 * one plain colour). Its pictures can only be used for every format: the photograph is not replaced in this size alone, as that would
 * put a product with no backdrop in its place.
 */
export function ProductAloneSheet({
  layer,
  open,
  onClose,
  opener
}: {
  layer: ImageLayer
  open: boolean
  onClose: () => void
  opener: HTMLElement | null | undefined
}) {
  return (
    <ReplaceSheet
      open={open}
      onClose={onClose}
      returnFocusTo={() => opener}
      layer={layer}
      purpose="product"
      everyFormat
      everyLabel="Use for every format"
    />
  )
}

const PARTS = [
  { value: 'hero', label: 'Picture' },
  { value: 'background', label: 'Backdrop' }
] as const

function AddGenerate({
  purpose: first,
  open,
  onClose,
  opener
}: {
  purpose: Purpose
  open: boolean
  onClose: () => void
  opener: HTMLElement | null | undefined
}) {
  const { session } = useEditorEnv()
  const { campaign, productId, productName, media } = useProduct()
  const toast = useToast()
  const [purpose, setPurpose] = useState<Purpose>(first)
  const layers = useSessionState((s) => s.doc.layers)
  const art = session.doc.artboard
  // A backdrop goes where this creative can show it: in place of the Backdrop's picture when the creative has one, nowhere when the product and
  // its backdrop are one photograph (a layer under that photograph would be hidden by it), and as a layer of its own when the creative has neither.
  const route = purpose === 'background' ? backdropRoute(layers) : ({ kind: 'add' } as const)

  // The pictures of a creative's own words: one image layer, in one undo step. A backdrop fills the artboard.
  const add = (asset: Asset) => {
    const whole = purpose === 'background' ? { rect: { x: 0, y: 0, width: art.width, height: art.height } } : undefined
    const id = addImage(session, { id: asset.id, name: generatedLayerName(purpose), file: asset.file }, whole)
    onClose()
    // A backdrop goes directly above the background: when the layers above cover most of it, the notice says where it went.
    const behind = purpose === 'background' && id !== null && isMostlyCovered(session.doc, id)
    toast.show({ tone: 'success', message: behind ? BACKDROP_BEHIND_WORDS : addedWords(purpose) })
  }

  // The Backdrop layer shows the new picture, in this size only, as one undo step: the product stays on top of it.
  const replace = (asset: Asset) => {
    if (route.kind !== 'replace') return
    const id = route.layer.id
    session.apply((d) => patchLayers(d, [id], () => ({ asset: asset.id, crop: { ...DEFAULT_CROP } })))
    onClose()
    toast.show({ tone: 'success', message: 'Backdrop changed in this size.' })
  }

  return (
    <GenerateDialog open={open} title="Generate a picture" onClose={onClose} returnFocusTo={() => opener}>
      <div className="gen-part">
        <SegmentedControl label="What to add" value={purpose} options={PARTS} onChange={setPurpose} fill />
      </div>
      {route.kind === 'separate' ? (
        <div className="gen-separate">
          <SeparateControls
            layer={route.hero}
            lead={
              <Notice tone="note" icon="image">
                {ONE_PHOTOGRAPH}
              </Notice>
            }
          />
        </div>
      ) : (
        <GeneratePanel
          key={purpose}
          campaignId={campaign.campaign.id}
          brandId={campaign.campaign.brandId}
          productId={productId}
          productName={productName}
          heroAssetId={media?.heroAssetId}
          referenceAssetId={media?.referenceAssetId}
          layout="wide"
          purpose={purpose}
          initialShape={
            route.kind === 'replace' ? shapeForBox(route.layer.width, route.layer.height) : startShape(purpose, art)
          }
          everyFormat={false}
          hereLabel={route.kind === 'replace' ? 'Use as the backdrop' : 'Add to this creative'}
          beforeAccept={() => session.flush()}
          onUseHere={route.kind === 'replace' ? replace : add}
        />
      )}
    </GenerateDialog>
  )
}
