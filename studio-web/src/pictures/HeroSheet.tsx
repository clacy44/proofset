import { useEffect, useId, useMemo, useRef } from 'react'
import type { Asset, Campaign } from '../api/types'
import { Button, Notice, StatusBadge, Tabs } from '../ui'
import { useCampaignFrame } from '../app/CampaignFrame'
import { useAssetsById } from '../assets/useAssets'
import { isStandIn } from '../assets/kinds'
import { SHAPES, type Shape } from './generateModel'
import { GeneratePanel } from './GeneratePanel'
import { HeroLibrary } from './HeroLibrary'
import { PicturePreviewProvider } from './preview/PreviewContext'
import { campaignSetup } from './preview/previewModel'
import { picturesPath } from '../shared/paths'
import { useHeroResume } from './useHeroResume'
import {
  BACKDROP_FIRST,
  sheetTitle,
  wellAssetId,
  wellOpen,
  wellPurpose,
  WELL_NAMES,
  type HeroTab,
  type Well
} from './heroModel'
import './hero-sheet.css'

export interface HeroSheetProps {
  open: boolean
  campaign: Campaign
  productId: string
  productName: string
  /** The picture the sheet is for: the product alone, or the backdrop. */
  well: Well
  tab: HeroTab
  onTab: (tab: HeroTab) => void
  /** The sheet of the other picture (a backdrop waits for the product picture). */
  onWell: (well: Well) => void
  onClose: () => void
  /** Called after the picture of the well changed, so the screen behind reads the campaign again. */
  onChanged: () => void
  /** Called when a generation has ended, however it ended. */
  onJobEnded: () => void
}

/** The shape a new picture starts on: the square, unless the picture in the well was made in another. */
const startingShape = (current: Asset | null | undefined): Shape =>
  SHAPES.find((s) => s.value === current?.provenance.shape)?.value ?? '1:1'

/**
 * One of a product's two pictures, in a sheet over the Product pictures screen: the product alone, or the backdrop behind it, with two parts.
 * Generate makes new pictures (the shared panel, for this picture's purpose); Library chooses or uploads one that exists. Built on the browser's
 * modal dialog, so the focus stays inside, the page behind cannot be clicked, and Escape or a click outside closes it.
 */
export function HeroSheet({
  open,
  campaign,
  productId,
  productName,
  well,
  tab,
  onTab,
  onWell,
  onClose,
  onChanged,
  onJobEnded
}: HeroSheetProps) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  // A notice or a row of the activity list brings the person back to the pictures of this well: the panel follows that job.
  const resumeJobId = useHeroResume(well)
  const firstWell = useRef(true)
  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (open && !el.open) el.showModal()
    if (!open && el.open) el.close()
  }, [open])
  // When the sheet switches to the other picture the button that was pressed goes away: the focus moves to the title, which names the new picture.
  useEffect(() => {
    if (firstWell.current) {
      firstWell.current = false
      return
    }
    if (open) document.getElementById(titleId)?.focus()
  }, [well])
  const media = campaign.media[productId]
  const currentId = wellAssetId(media, well)
  const current = useAssetsById([currentId]).get(currentId ?? '')
  // A backdrop goes behind a product picture: until the product has one, the studio does not take a backdrop.
  const waiting = !wellOpen(well, media)
  // The pictures can be seen in the campaign's own layout, in the first of its usual sizes and, larger, in two more.
  const { matrix } = useCampaignFrame()
  const setup = useMemo(
    () =>
      campaignSetup({
        campaignId: campaign.id,
        revision: campaign.revision,
        productId,
        role: well === 'product' ? 'product' : 'backdrop',
        matrix,
        current: currentId,
        media
      }),
    [campaign.id, campaign.revision, productId, well, matrix, currentId, media]
  )
  return (
    <dialog
      ref={ref}
      className="dlg"
      aria-labelledby={titleId}
      onCancel={(e) => {
        e.preventDefault()
        onClose()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      {open ? (
        <div className="dlg-box hs" data-product={productId} data-well={well} data-tab={tab}>
          <header className="hs-head">
            <div className="hs-title">
              <h3 id={titleId} tabIndex={-1}>
                {sheetTitle(productName, well)}
              </h3>
              {current && isStandIn(current) ? <StatusBadge status="warning" label="Stand-in" /> : null}
            </div>
            <Button variant="secondary" size="sm" onClick={onClose}>
              Close
            </Button>
            {waiting ? null : (
              <Tabs
                className="hs-tabs"
                label={WELL_NAMES[well]}
                value={tab}
                onChange={onTab}
                options={[
                  { value: 'generate', label: 'Generate' },
                  { value: 'library', label: 'Library' }
                ]}
              />
            )}
          </header>
          <div
            className="hs-body"
            {...(waiting ? {} : { role: 'tabpanel', 'aria-label': tab === 'library' ? 'Library' : 'Generate' })}
          >
            {waiting ? (
              <Notice
                tone="note"
                icon="image"
                title="The backdrop comes second"
                action={
                  <Button size="sm" variant="secondary" onClick={() => onWell('product')}>
                    Make the product picture
                  </Button>
                }
              >
                {BACKDROP_FIRST}
              </Notice>
            ) : tab === 'library' ? (
              <HeroLibrary
                key={well}
                campaignId={campaign.id}
                brandId={campaign.brandId}
                productId={productId}
                well={well}
                currentAssetId={currentId}
                onChanged={onChanged}
              />
            ) : (
              <PicturePreviewProvider key={productId + well} setup={setup}>
                <GeneratePanel
                  key={productId + well}
                  campaignId={campaign.id}
                  brandId={campaign.brandId}
                  productId={productId}
                  productName={productName}
                  heroAssetId={media?.heroAssetId}
                  // The product alone starts from the reference photo the campaign chose, else from its flat picture; a backdrop takes no reference.
                  referenceAssetId={
                    well === 'product' ? (media?.referenceAssetId ?? media?.heroAssetId) : media?.referenceAssetId
                  }
                  roleAssetId={currentId}
                  currentAssetId={currentId}
                  purpose={wellPurpose(well)}
                  origin={{
                    surface: 'picturesSheet',
                    path: picturesPath(campaign.id, productId, 'generate', well),
                    purpose: wellPurpose(well),
                    well
                  }}
                  resumeJobId={resumeJobId}
                  initialShape={startingShape(current)}
                  everyLabel={well === 'product' ? 'Use as the product picture' : 'Use as the backdrop'}
                  onChanged={onChanged}
                  onJobEnded={onJobEnded}
                  onChooseLibrary={() => onTab('library')}
                />
              </PicturePreviewProvider>
            )}
          </div>
        </div>
      ) : null}
    </dialog>
  )
}
