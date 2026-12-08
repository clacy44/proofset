import { useRef, useState } from 'react'
import { acceptAsset, getAssetUsage, patchAsset, rejectAsset } from '../api/assets'
import { getCampaign } from '../api/campaigns'
import { urls } from '../api/http'
import type { Asset, AssetKind, Campaign, Dependent } from '../api/types'
import { errorText } from '../shared/errors'
import { dayAndTime, formatBytes } from '../shared/text'
import { Button, Chip, Disclosure, Field, GroupedList, ListRow, Panel, TextArea, TokenField, useToast } from '../ui'
import { useLoad } from '../shared/useLoad'
import { AssetThumb } from './AssetThumb'
import { isStandIn, KIND_LABELS, sourceJoin, sourceLine, UPLOAD_KINDS } from './kinds'
import { normalizeTags, splitExtension, usedInSummary } from './library'
import { useSaved } from './Saved'
import { rememberAsset, useAssetsById } from './useAssets'
import { UsageSection } from './UsageSection'

export interface AssetDetailProps {
  asset: Asset
  /** The campaign the library was opened from, for "use as hero". */
  campaign?: Campaign
  /** The asset changed. When its status changed the library takes it out of the tab it was in and selects the next one. */
  onChanged: (asset: Asset) => void
  onDelete: (asset: Asset, dependents: Dependent[]) => void
  onSelectOther: (id: string) => void
  /** Called when the campaign's hero changed, so the frame can refresh its path. */
  onCampaignChanged: () => void
}

/** Saves the original file under its own name. A programmatic click on a download link, because a router link would try to open the address as a screen. */
function download(asset: Asset): void {
  const a = document.createElement('a')
  a.href = urls.assetOriginal(asset.id)
  a.download = asset.file.name
  document.body.append(a)
  a.click()
  a.remove()
}

/**
 * The panel beside the library, in the order a person reads it: the picture, its name, what can be decided or done, the
 * facts, where it is used, then its tags and notes. Everything on it saves as soon as it is changed.
 */
export function AssetDetail({
  asset,
  campaign,
  onChanged,
  onDelete,
  onSelectOther,
  onCampaignChanged
}: AssetDetailProps) {
  const toast = useToast()
  const [renaming, setRenaming] = useState(false)
  const [stem, setStem] = useState('')
  const [tags, setTags] = useState(asset.tags)
  const [notes, setNotes] = useState(asset.description)
  const [heroFor, setHeroFor] = useState('')
  const [busy, setBusy] = useState<string>()
  const savedTags = useSaved()
  const savedNotes = useSaved()
  // Tag edits are sent one after the other, each carrying the whole list, so two quick edits cannot overtake each other.
  const queue = useRef<Promise<void>>(Promise.resolve())
  const stored = useRef(asset.tags)
  const usage = useLoad((signal) => getAssetUsage(asset.id, { signal }), [asset.id, asset.updatedAt])
  const sources = useAssetsById(asset.provenance.derivedFrom)
  const { ext } = splitExtension(asset.name)
  const f = asset.file
  const prov = asset.provenance

  // A candidate was made for a product of a campaign: name it, so the decision can say what it is for.
  const owner = useLoad(
    (signal) =>
      asset.status !== 'active' && asset.campaignId && asset.productId && asset.campaignId !== campaign?.id
        ? getCampaign(asset.campaignId, { signal })
        : Promise.resolve(undefined),
    [asset.id, asset.status]
  )
  const owning = campaign && campaign.id === asset.campaignId ? campaign : owner.data?.campaign
  const product =
    asset.status === 'candidate' ? owning?.brief.products.find((p) => p.id === asset.productId) : undefined
  const forProduct = product && product.name ? { id: product.id, name: product.name } : undefined
  // Until the campaign is known the button cannot say what it is for: it waits, disabled, instead of changing its words under the pointer.
  const naming = asset.status === 'candidate' && !!asset.campaignId && !!asset.productId && owner.loading

  const patch = async (body: Parameters<typeof patchAsset>[1], done?: string) => {
    setBusy('patch')
    try {
      const next = await patchAsset(asset.id, body)
      rememberAsset(next)
      onChanged(next)
      if (done) toast.show({ tone: 'success', message: done })
      return next
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
      return undefined
    } finally {
      setBusy(undefined)
    }
  }

  const rename = async () => {
    const name = stem.trim() + ext
    setRenaming(false)
    if (stem.trim() && name !== asset.name) await patch({ name }, 'Renamed to ' + name + '.')
  }

  const changeTags = (next: string[]) => {
    const clean = normalizeTags(next)
    setTags(clean)
    queue.current = queue.current.then(async () => {
      if (clean.join('|') === stored.current.join('|')) return
      try {
        const saved = await patchAsset(asset.id, { tags: clean })
        stored.current = saved.tags
        rememberAsset(saved)
        onChanged(saved)
        savedTags.flash()
      } catch (e) {
        toast.show({ tone: 'error', message: errorText(e) })
        setTags(stored.current)
      }
    })
  }

  const commitNotes = async () => {
    if (notes === asset.description) return
    if (await patch({ description: notes })) savedNotes.flash()
  }

  const decide = async (what: 'hero' | 'accept' | 'reject' | 'restore') => {
    setBusy(what)
    try {
      let next: Asset
      if (what === 'reject') next = await rejectAsset(asset.id)
      else if (what === 'hero' && forProduct && owning)
        next = await acceptAsset(asset.id, { campaignId: owning.id, useAsHeroFor: forProduct.id })
      else next = await acceptAsset(asset.id, { campaignId: campaign?.id })
      rememberAsset(next)
      if (what === 'hero') onCampaignChanged()
      toast.show({
        tone: 'success',
        message:
          what === 'reject'
            ? 'Rejected.'
            : what === 'hero'
              ? forProduct!.name + "'s flat picture updated."
              : what === 'restore'
                ? 'Restored.'
                : 'Accepted.'
      })
      onChanged(next)
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
    } finally {
      setBusy(undefined)
    }
  }

  const useAsHero = async () => {
    if (!campaign || !heroFor) return
    setBusy('hero')
    try {
      const next = await acceptAsset(asset.id, { campaignId: campaign.id, useAsHeroFor: heroFor })
      rememberAsset(next)
      onChanged(next)
      onCampaignChanged()
      usage.reload()
      const chosen = campaign.brief.products.find((p) => p.id === heroFor)
      toast.show({
        tone: 'success',
        message: asset.name + ' is now the flat picture of ' + (chosen?.name ?? heroFor) + '.'
      })
      setHeroFor('')
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
    } finally {
      setBusy(undefined)
    }
  }

  const dependents = usage.data ?? []
  const inUse = dependents.length > 0
  // Until the lookup has answered, or when it failed, nobody knows that nothing uses it: Delete waits, and says which of the two it is.
  const unknownUse = usage.data === undefined || usage.error !== undefined
  const format =
    f.mediaType === 'image/png'
      ? 'PNG'
      : f.mediaType === 'image/jpeg'
        ? 'JPEG'
        : f.mediaType.replace(/^image\//, '').toUpperCase()
  const derivedFrom = prov.derivedFrom.length > 0 ? prov.derivedFrom[0]! : undefined
  const original = derivedFrom ? sources.get(derivedFrom) : undefined
  const sizeLine =
    f.width +
    ' \u00d7 ' +
    f.height +
    ' \u00b7 ' +
    formatBytes(f.bytes) +
    ' \u00b7 ' +
    format +
    (f.hasAlpha ? ', transparent' : '')

  return (
    <div className="ad-panel">
      <div className="ad-prev">
        <AssetThumb asset={asset} fit="contain" />
      </div>

      <div className="ad-name">
        {renaming ? (
          <form
            onSubmit={(e) => {
              e.preventDefault()
              void rename()
            }}
          >
            <Field
              label="File name"
              size="big"
              autoFocus
              value={stem}
              onChange={(e) => setStem(e.target.value)}
              onBlur={() => void rename()}
              meta={ext || undefined}
              onKeyDown={(e) => {
                if (e.key === 'Escape') setRenaming(false)
              }}
            />
          </form>
        ) : (
          <h2 title={asset.name} tabIndex={-1}>
            {asset.name}
          </h2>
        )}
        {isStandIn(asset) || asset.status !== 'active' ? (
          <div className="ad-types">
            {asset.status !== 'active' ? (
              <Chip tone="muted">{asset.status === 'candidate' ? 'Candidate' : 'Rejected'}</Chip>
            ) : null}
            {isStandIn(asset) ? <Chip tone="accent">Stand-in picture</Chip> : null}
          </div>
        ) : null}
      </div>

      {asset.status !== 'active' ? (
        <div
          className="ad-decide"
          role="group"
          aria-label={asset.status === 'candidate' ? 'Decide on this candidate' : 'Rejected picture'}
        >
          {asset.status === 'candidate' ? (
            <>
              <Button
                variant="primary"
                loading={busy === 'hero' || busy === 'accept'}
                disabled={busy !== undefined || naming}
                onClick={() => void decide(forProduct ? 'hero' : 'accept')}
              >
                {forProduct ? 'Use for ' + forProduct.name : naming ? 'Use as flat picture' : 'Accept'}
              </Button>
              <Button loading={busy === 'reject'} disabled={busy !== undefined} onClick={() => void decide('reject')}>
                Reject
              </Button>
            </>
          ) : (
            <Button
              variant="primary"
              loading={busy === 'restore'}
              disabled={busy !== undefined}
              onClick={() => void decide('restore')}
            >
              Restore
            </Button>
          )}
        </div>
      ) : null}

      {isStandIn(asset) ? (
        <p className="ad-standin">
          A stand-in picture, a copy of one or made from one. A creative that uses it is marked To fix in review and
          cannot be approved. Choose a real picture instead.
        </p>
      ) : null}

      <GroupedList label="Actions">
        <ListRow
          icon="text"
          title="Rename"
          chevron={false}
          onClick={() => {
            setStem(splitExtension(asset.name).stem)
            setRenaming(true)
          }}
        />
        <ListRow icon="down" title="Download original" chevron={false} onClick={() => download(asset)} />
        <ListRow
          icon="trash"
          tone="danger"
          title="Delete"
          onClick={inUse || unknownUse ? () => undefined : () => onDelete(asset, dependents)}
          disabled={inUse || unknownUse}
          disabledReason={
            inUse ? usedInSummary(dependents) : usage.error ? 'Usage not known' : 'Checking where it is used'
          }
        />
      </GroupedList>

      {campaign && asset.status === 'active' && campaign.brief.products.length > 0 ? (
        <Panel title={'Flat picture for ' + campaign.name} className="ad-hero">
          <div className="row-gap">
            <select className="in sm" aria-label="Product" value={heroFor} onChange={(e) => setHeroFor(e.target.value)}>
              <option value="">Choose a product</option>
              {campaign.brief.products.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name || p.id}
                </option>
              ))}
            </select>
            <Button
              size="sm"
              variant="primary"
              disabled={!heroFor}
              loading={busy === 'hero'}
              onClick={() => void useAsHero()}
            >
              Use as flat picture
            </Button>
          </div>
        </Panel>
      ) : null}

      <GroupedList label="Facts" className="ad-facts">
        <ListRow title="Size" trailing={<span className="ad-val">{sizeLine}</span>} />
        <ListRow
          title="Source"
          trailing={
            <span className="ad-val">
              {sourceLine(asset)}
              {derivedFrom ? (
                <>
                  {' ' + sourceJoin(asset) + ' '}
                  {original === undefined ? (
                    'an earlier picture'
                  ) : (
                    <button
                      type="button"
                      className="linkbtn"
                      disabled={original === null}
                      onClick={() => onSelectOther(derivedFrom)}
                    >
                      {original ? original.name : 'a picture that is gone'}
                    </button>
                  )}
                </>
              ) : null}
            </span>
          }
        />
        <ListRow title="Added" trailing={<span className="ad-val">{dayAndTime(asset.createdAt)}</span>} />
        {prov.prompt ? (
          <Disclosure title="Prompt">
            <p className="ad-prompt">{prov.prompt}</p>
          </Disclosure>
        ) : null}
      </GroupedList>

      <UsageSection
        loading={usage.loading && !usage.data}
        error={usage.error ? errorText(usage.error) : undefined}
        dependents={dependents}
      />

      <Panel className="ad-edit">
        <TokenField label="Tags" values={tags} onChange={changeTags} placeholder="Add a tag" info={savedTags.mark} />
        <TextArea
          label="Notes"
          optional
          rows={2}
          value={notes}
          meta={savedNotes.mark}
          onChange={(e) => setNotes(e.target.value)}
          onBlur={() => void commitNotes()}
        />
        <div className="field">
          <label className="lbl" htmlFor={'kind-' + asset.id}>
            <span>Type</span>
          </label>
          <select
            id={'kind-' + asset.id}
            className="in sm"
            value={asset.kind}
            disabled={busy === 'patch'}
            onChange={(e) =>
              void patch(
                { kind: e.target.value as AssetKind },
                'Filed as ' + KIND_LABELS[e.target.value as AssetKind].toLowerCase() + '.'
              )
            }
          >
            {UPLOAD_KINDS.map((k) => (
              <option key={k} value={k}>
                {KIND_LABELS[k]}
              </option>
            ))}
            {asset.kind === 'export' ? <option value="export">{KIND_LABELS.export}</option> : null}
          </select>
        </div>
      </Panel>
    </div>
  )
}
