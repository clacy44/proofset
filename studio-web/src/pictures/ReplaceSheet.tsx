import { useState } from 'react'
import type { Asset, ImageLayer } from '../api/types'
import { Button } from '../ui'
import { useAssetsById } from '../assets/useAssets'
import { useEditorEnv } from '../editor/context'
import { editorPath } from '../shared/paths'
import { GenerateDialog } from './GenerateDialog'
import { GeneratePanel } from './GeneratePanel'
import { EditorPreview } from './preview/EditorPreview'
import {
  SHAPES,
  generateSheetTitle,
  purposeForLayer,
  roleOfPurpose,
  shapeForBox,
  type Purpose,
  type Shape
} from './generateModel'
import { useEditorProduct } from './useEditorProduct'

export interface ReplaceSheetProps {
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
  /** A job a notice or a row of the activity list took the person back to: the panel follows it, running or ended. */
  resumeJobId?: string
}

/**
 * The sheet that makes pictures for one image layer: the same panel for a picture, a backdrop and the product alone. What is
 * used for every format changes the campaign, and this creative then has to reload to show it.
 */
export function ReplaceSheet({
  open,
  onClose,
  returnFocusTo,
  layer,
  purpose,
  onUseHere,
  everyFormat,
  everyLabel,
  resumeJobId
}: ReplaceSheetProps) {
  const { session, ref } = useEditorEnv()
  const { campaign, productId, productName, media } = useEditorProduct()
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
      <EditorPreview
        layerId={layer.id}
        role={roleOfPurpose(purpose)}
        current={sameRole ? layer.asset : undefined}
        hereOffered={onUseHere !== undefined}
        everyOffered={everyFormat}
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
          origin={{
            surface: 'editorReplace',
            path: editorPath(campaign.campaign.id, ref) + '?layer=' + encodeURIComponent(layer.id),
            layerId: layer.id,
            purpose
          }}
          resumeJobId={resumeJobId}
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
      </EditorPreview>
    </GenerateDialog>
  )
}
