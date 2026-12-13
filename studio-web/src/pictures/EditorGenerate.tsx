import { useEffect, useRef, useState } from 'react'
import type { Asset, ImageLayer } from '../api/types'
import { Button, Notice, SegmentedControl, useToast } from '../ui'
import { useAssetsById } from '../assets/useAssets'
import { addImage } from '../editor/session/commands'
import { useEditorEnv, useSessionState } from '../editor/context'
import { DEFAULT_CROP } from '../editor/canvas/crop/crop'
import type { Commit } from '../editor/inspectors/types'
import { BACKDROP_BEHIND_WORDS, isMostlyCovered } from '../editor/tools/backdrop'
import { patchLayers } from '../editor/layers/ops/basics'
import { ONE_PHOTOGRAPH, backdropRoute } from '../editor/inspectors/pictureModel'
import { editorPath } from '../shared/paths'
import { GenerateDialog } from './GenerateDialog'
import { GeneratePanel } from './GeneratePanel'
import { EditorPreview } from './preview/EditorPreview'
import { ReplaceSheet } from './ReplaceSheet'
import { ProductAloneSheet, SeparateControls } from './SeparateControls'
import { useReplaceResume, type ReplaceResume } from './replaceResume'
import { useEditorProduct } from './useEditorProduct'
import {
  addedWords,
  generateButtonLabel,
  generatedLayerName,
  hereWords,
  offersEveryFormat,
  purposeForLayer,
  roleOfPurpose,
  shapeForBox,
  startShape,
  type Purpose
} from './generateModel'
import './editor-generate.css'

export { ProductAloneSheet, SeparateControls } from './SeparateControls'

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
  /** Add mode only: a job a notice or a row of the activity list took the person back to; the panel follows it, running or ended. */
  resumeJobId?: string
}

/**
 * The editor's picture generation, in one sheet with two uses.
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
      resumeJobId={props.resumeJobId}
    />
  )
}

function ReplaceGenerate({ layer, commit }: { layer: ImageLayer; commit: Commit<ImageLayer> }) {
  const toast = useToast()
  const [open, setOpen] = useState(false)
  // A notice or a row of the activity list brought the person back to a job of this layer: the sheet opens on it.
  const [resume, setResume] = useState<ReplaceResume>()
  const trigger = useRef<HTMLElement | null>(null)
  const current = useAssetsById([layer.asset]).get(layer.asset)
  // What the layer makes follows its link: the Backdrop makes backdrops and the Product makes the product alone. Any other layer is read from its picture.
  const purpose = purposeForLayer(layer, current ?? undefined)

  useReplaceResume(layer.id, (r) => {
    setResume(r)
    setOpen(true)
  })
  const close = () => {
    setOpen(false)
    setResume(undefined)
  }
  // The product alone is asked for from the hero photograph, which makes the photograph's own sheet a different one.
  const alone = resume !== undefined && resume.purpose === 'product' && purpose !== 'product'

  const useHere = (asset: Asset) => {
    commit({ asset: asset.id, crop: { ...DEFAULT_CROP } })
    close()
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
        open={open && !alone}
        onClose={close}
        returnFocusTo={() => trigger.current}
        layer={layer}
        purpose={purpose}
        onUseHere={useHere}
        everyFormat={offersEveryFormat(layer.link, purpose)}
        resumeJobId={alone ? undefined : resume?.jobId}
      />
      {alone ? (
        <ProductAloneSheet
          layer={layer}
          open={open}
          onClose={close}
          opener={trigger.current}
          resumeJobId={resume?.jobId}
        />
      ) : null}
    </>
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
  opener,
  resumeJobId
}: {
  purpose: Purpose
  open: boolean
  onClose: () => void
  opener: HTMLElement | null | undefined
  resumeJobId: string | undefined
}) {
  const { session, ref } = useEditorEnv()
  const { campaign, productId, productName, media } = useEditorProduct()
  const toast = useToast()
  const [purpose, setPurpose] = useState<Purpose>(first)
  // The job a notice took the person back to is followed by the first panel only; the panel has taken it in this commit.
  const [resume, setResume] = useState(resumeJobId)
  useEffect(() => setResume(undefined), [])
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
        <EditorPreview
          enabled={route.kind === 'replace'}
          layerId={route.kind === 'replace' ? route.layer.id : ''}
          role={roleOfPurpose(purpose)}
          current={undefined}
          hereOffered
          everyOffered={false}
        >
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
            origin={{ surface: 'editorAdd', path: editorPath(campaign.campaign.id, ref), purpose }}
            resumeJobId={resume}
            initialShape={
              route.kind === 'replace' ? shapeForBox(route.layer.width, route.layer.height) : startShape(purpose, art)
            }
            everyFormat={false}
            hereLabel={route.kind === 'replace' ? 'Use as the backdrop' : 'Add to this creative'}
            beforeAccept={() => session.flush()}
            onUseHere={route.kind === 'replace' ? replace : add}
          />
        </EditorPreview>
      )}
    </GenerateDialog>
  )
}
