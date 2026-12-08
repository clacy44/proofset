import { useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { listBrands } from '../api/brands'
import type { Campaign } from '../api/types'
import { CampaignFrame, useCampaignFrame } from '../app/CampaignFrame'
import { errorText } from '../shared/errors'
import { libraryTopBar } from '../app/libraryTopBar'
import { AppShell } from '../app/Shell'
import { Button, EmptyState, Spinner } from '../ui'
import { useLoad } from '../shared/useLoad'
import { AssetLibrary } from './AssetLibrary'

interface LibraryProps {
  /** The campaign the library was opened from: it fixes the brand and enables "use as hero". */
  campaign?: Campaign
  onCampaignChanged?: () => void
}

/** The brand kit the library last showed, kept between visits. */
const BRAND_KEY = 'studio.assets.brand'

function remembered(): string | undefined {
  try {
    return window.localStorage.getItem(BRAND_KEY) ?? undefined
  } catch {
    return undefined
  }
}

function Library({ campaign, onCampaignChanged }: LibraryProps) {
  const navigate = useNavigate()
  const brands = useLoad((signal) => listBrands({ signal }), [])
  const [chosen, setChosen] = useState<string | undefined>(remembered)
  const list = brands.data ?? []
  // A remembered kit that is gone is not an error: the first kit is shown instead.
  const brandId = campaign?.brandId ?? (list.some((b) => b.id === chosen) ? chosen : undefined) ?? list[0]?.id
  const chooseBrand = (id: string) => {
    setChosen(id)
    try {
      window.localStorage.setItem(BRAND_KEY, id)
    } catch {
      // storage is off: the choice lasts for this visit only
    }
  }

  if (brands.error && !brands.data) {
    return (
      <div className="al-fail">
        <EmptyState
          eyebrow="Not available"
          title="The asset library could not be loaded"
          action={
            <Button variant="primary" onClick={brands.reload}>
              Try again
            </Button>
          }
        >
          {errorText(brands.error)}
        </EmptyState>
      </div>
    )
  }
  if (!brandId) {
    // The kits have loaded and there is none (a kit can be deleted): the screen says so, as the Brand kits page does.
    if (brands.data) {
      // the same width and margins as the Brand kits page gives its empty state
      return (
        <div className="al-empty">
          <EmptyState
            eyebrow="Nothing here yet"
            title="No brand kits"
            action={
              <Button variant="primary" onClick={() => navigate('/brands')}>
                Open Brand kits
              </Button>
            }
          />
        </div>
      )
    }
    return (
      <div className="frame-wait">
        <Spinner size={22} label="Loading the library" />
      </div>
    )
  }
  return (
    <AssetLibrary
      brandId={brandId}
      brands={campaign ? list.filter((b) => b.id === brandId) : list}
      onBrand={chooseBrand}
      campaign={campaign}
      onCampaignChanged={onCampaignChanged}
    />
  )
}

function CampaignLibrary() {
  const { view, reload } = useCampaignFrame()
  return <Library campaign={view.campaign} onCampaignChanged={reload} />
}

/** The asset library, as a screen of its own (/assets) or as the Assets step of a campaign. */
export function AssetsRoute() {
  const { campaignId } = useParams()
  const navigate = useNavigate()
  if (campaignId) {
    return (
      <CampaignFrame campaignId={campaignId} active="assets">
        <CampaignLibrary />
      </CampaignFrame>
    )
  }
  return (
    <AppShell topBar={libraryTopBar('assets', navigate)}>
      <Library />
    </AppShell>
  )
}
