import { useState } from 'react'
import type { ImageFit, ImageLayer, Shadow, Stroke } from '../../api/types'
import { AssetPicker } from '../../assets/AssetPicker'
import { AssetThumb } from '../../assets/AssetThumb'
import { KIND_ORDER, heroBadge, providerLine } from '../../assets/kinds'
import { useAssetsById } from '../../assets/useAssets'
import { Button, SegmentedControl, type Choice } from '../../ui'
import { useEditorEnv } from '../context'
import { DEFAULT_CROP, enterCrop, useCrop } from '../canvas/crop/crop'
import { GenerateSlot } from '../panel/fromOtherScreens'
import { NumberInput, Row, Section, Slider } from './controls'
import { ShadowField } from './EffectsSection'
import { PictureParts } from './PictureParts'
import { ReachLine } from './ReachLine'
import { maskChoice, maskFor, maxRadius, type MaskChoice } from './shapeModel'
import { StrokeField } from './StrokeField'
import type { InspectorProps } from './types'

const FITS: readonly Choice<ImageFit>[] = [
  { value: 'cover', label: 'Fill the box' },
  { value: 'contain', label: 'Whole picture' }
]

const MASKS: readonly Choice<MaskChoice>[] = [
  { value: 'none', label: 'None' },
  { value: 'rounded', label: 'Rounded' },
  { value: 'ellipse', label: 'Ellipse' },
  { value: 'arch', label: 'Arch' }
]

/** What a picture can be taken from in the editor: everything in the library except finished creatives. */
const PICKABLE = KIND_ORDER.filter((k) => k !== 'export')

/** The picture, how it fills its box, its crop, its mask and its outline. */
export function ImageInspector({ layer, commit }: InspectorProps<ImageLayer>) {
  const { campaign, session } = useEditorEnv()
  const asset = useAssetsById([layer.asset]).get(layer.asset)
  const [picking, setPicking] = useState(false)
  const crop = useCrop()
  const cropping = crop.active && crop.layerId === layer.id
  const choice = maskChoice(layer.mask)
  const masks = choice === 'custom' ? [...MASKS, { value: 'custom' as const, label: 'Custom' }] : MASKS

  return (
    <>
      <Section title="Picture">
        <div className="ed-asset">
          <span className="ed-asset-thumb">
            {asset ? <AssetThumb asset={asset} decorative /> : <span className="ed-asset-none" aria-hidden="true" />}
          </span>
          <span className="ed-asset-text">
            <b title={asset?.name}>
              {asset ? asset.name : asset === null ? 'Not in the library' : 'Loading the picture'}
            </b>
            <small>
              {asset
                ? heroBadge(asset)
                : asset === null
                  ? 'This picture was removed from the library. Choose another.'
                  : '\u00a0'}
            </small>
            {asset ? (
              <small className="mono">
                {asset.file.width} {'\u00d7'} {asset.file.height} px
                {asset.provenance.origin === 'generated' ? ' \u00b7 ' + providerLine(asset) : ''}
              </small>
            ) : null}
          </span>
        </div>
        <Button size="sm" variant="secondary" icon="replace" disabled={cropping} onClick={() => setPicking(true)}>
          Change picture
        </Button>
        <AssetPicker
          open={picking}
          title="Choose a picture"
          brandId={campaign.campaign.brandId}
          kinds={PICKABLE}
          uploadKind={layer.link === 'hero' ? 'hero' : 'decor'}
          campaignId={campaign.campaign.id}
          currentId={layer.asset}
          onClose={() => setPicking(false)}
          onPick={(a) => {
            setPicking(false)
            if (a.id !== layer.asset) commit({ asset: a.id, crop: { ...DEFAULT_CROP } })
          }}
        />
        <GenerateSlot layer={layer} commit={commit} />
        <PictureParts layer={layer} commit={commit} asset={asset} />
        <ReachLine layer={layer} />
      </Section>

      <Section title="Fit">
        <SegmentedControl
          label="How the picture fills its box"
          size="sm"
          fill
          options={FITS}
          value={layer.fit}
          onChange={(fit) => !cropping && commit({ fit })}
        />
      </Section>

      <Section title="Crop">
        {layer.fit === 'cover' ? (
          cropping ? (
            <p className="ed-hint">Cropping on the canvas</p>
          ) : (
            <div className="ed-btnrow">
              <Button size="sm" variant="secondary" icon="crop" onClick={() => enterCrop(session)}>
                Crop
              </Button>
            </div>
          )
        ) : (
          <p className="ed-hint">Crop needs "Fill the box"</p>
        )}
      </Section>

      <Section title="Mask">
        <SegmentedControl
          label="Mask"
          size="sm"
          fill
          options={masks}
          value={choice}
          onChange={(m) => {
            if (m !== choice && !cropping) commit({ mask: maskFor(m, layer.width, layer.height, layer.mask) })
          }}
        />
        {layer.mask?.shape === 'rect' ? (
          <Row label="Corner radius">
            <div className="ed-radius">
              <Slider
                label="Mask corner radius"
                value={Math.min(layer.mask.cornerRadius, maxRadius(layer.width, layer.height))}
                min={0}
                max={maxRadius(layer.width, layer.height)}
                step={1}
                onChange={(v) =>
                  commit(
                    { mask: { ...(layer.mask as NonNullable<typeof layer.mask>), cornerRadius: v } },
                    { coalesce: 'mask' }
                  )
                }
                onDone={() => session.endCoalesce()}
              />
              <NumberInput
                label="Mask corner radius in pixels"
                value={layer.mask.cornerRadius}
                min={0}
                max={Math.max(maxRadius(layer.width, layer.height), Math.ceil(layer.mask.cornerRadius))}
                unit="px"
                digits={0}
                onChange={(v, co) =>
                  commit(
                    { mask: { ...(layer.mask as NonNullable<typeof layer.mask>), cornerRadius: v } },
                    co ? { coalesce: 'mask' } : undefined
                  )
                }
              />
            </div>
          </Row>
        ) : null}
      </Section>

      <Section title="Outline">
        <StrokeField
          label="Outline"
          value={layer.stroke}
          onChange={(stroke: Stroke | undefined, co) => commit({ stroke }, co ? { coalesce: 'stroke' } : undefined)}
        />
      </Section>

      <Section title="Shadow">
        <ShadowField
          value={layer.shadow}
          onChange={(shadow: Shadow | undefined, co) => commit({ shadow }, co ? { coalesce: 'shadow' } : undefined)}
        />
      </Section>
    </>
  )
}
