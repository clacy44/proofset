import { useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { listBrands } from '../api/brands'
import { archiveCampaign, deleteCampaign, duplicateCampaign, listCampaigns, unarchiveCampaign } from '../api/campaigns'
import type { CampaignSummary } from '../api/types'
import { errorText } from '../shared/errors'
import { libraryTopBar } from '../app/libraryTopBar'
import { AppShell } from '../app/Shell'
import {
  Button,
  Dialog,
  EmptyState,
  Field,
  FormDialog,
  HOW_IT_WORKS_STEPS,
  Icon,
  PageHeader,
  Panel,
  Spinner,
  useToast
} from '../ui'
import { useLoad } from '../shared/useLoad'
import { plural } from '../shared/text'
import { ImportBrief } from './ImportBrief'
import { CampaignCard } from './CampaignCard'
import {
  campaignIdFor,
  copyName,
  filterCampaigns,
  isFiltered,
  NO_FILTER,
  sortCampaigns,
  STATUS_FILTERS,
  type CampaignFilter
} from './list'
import { campaignPath, NEW_CAMPAIGN_PATH } from '../shared/paths'
import './campaigns.css'

/** The campaign list: every campaign as a card, with search, filters and the four actions on each. */
export function CampaignsPage() {
  const navigate = useNavigate()
  const toast = useToast()
  const live = useLoad((signal) => listCampaigns(false, { signal }), [])
  const archived = useLoad((signal) => listCampaigns(true, { signal }), [])
  const brands = useLoad((signal) => listBrands({ signal }), [])
  const [filter, setFilter] = useState<CampaignFilter>(NO_FILTER)
  const [duplicating, setDuplicating] = useState<CampaignSummary | null>(null)
  const [copyTitle, setCopyTitle] = useState('')
  const [deleting, setDeleting] = useState<CampaignSummary | null>(null)
  const [busy, setBusy] = useState(false)
  const [duplicateError, setDuplicateError] = useState<string>()
  const [importFile, setImportFile] = useState<File | null>(null)
  const picker = useRef<HTMLInputElement>(null)

  // Each list is fetched on its own, so for a moment after an archive or restore a campaign can sit in both: the flag decides.
  const all = useMemo(() => {
    const byId = new Map<string, CampaignSummary>()
    for (const c of [...(live.data ?? []), ...(archived.data ?? [])]) {
      const seen = byId.get(c.id)
      if (!seen || c.updatedAt >= seen.updatedAt) byId.set(c.id, c)
    }
    return [...byId.values()]
  }, [live.data, archived.data])
  const shown = useMemo(() => sortCampaigns(filterCampaigns(all, filter)), [all, filter])
  const loading = (live.loading && !live.data) || (archived.loading && !archived.data)
  const failure = live.error ?? archived.error
  const archivedCount = archived.data?.length ?? 0
  const brandById = new Map((brands.data ?? []).map((b) => [b.id, b]))

  const reload = () => {
    live.reload()
    archived.reload()
  }

  const toggleArchive = async (c: CampaignSummary) => {
    try {
      if (c.archived) await unarchiveCampaign(c.id)
      else await archiveCampaign(c.id)
      toast.show({
        tone: 'success',
        message: c.archived ? c.name + ' restored.' : c.name + ' archived. It stays in the list and can be restored.'
      })
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
    }
    reload()
  }

  const startDuplicate = (c: CampaignSummary) => {
    setDuplicateError(undefined)
    setCopyTitle(
      copyName(
        c.name,
        all.map((x) => x.name)
      )
    )
    setDuplicating(c)
  }

  const confirmDuplicate = async () => {
    if (!duplicating) return
    const name = copyTitle.trim()
    const id = campaignIdFor(duplicating.brandId, name, new Set(all.map((c) => c.id)))
    setBusy(true)
    try {
      const view = await duplicateCampaign(duplicating.id, { id, name })
      setDuplicating(null)
      toast.show({
        tone: 'success',
        message:
          'Duplicated as "' + view.campaign.name + '": the same brief and creatives, with no reviews or exports.',
        actionLabel: 'Open',
        onAction: () => navigate(campaignPath(view.campaign.id))
      })
      reload()
    } catch (e) {
      setDuplicateError(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  const confirmDelete = async () => {
    if (!deleting) return
    setBusy(true)
    try {
      await deleteCampaign(deleting.id)
      toast.show({ tone: 'success', message: 'Deleted "' + deleting.name + '".' })
      setDeleting(null)
      reload()
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
      setDeleting(null)
    } finally {
      setBusy(false)
    }
  }

  const newCampaign = () => navigate(NEW_CAMPAIGN_PATH)
  const brandOptions = [
    { value: 'all', label: 'All brands' },
    ...(brands.data ?? []).map((b) => ({ value: b.id, label: b.brand.name }))
  ]

  return (
    <AppShell topBar={libraryTopBar('campaigns', navigate)}>
      <div className="lg-page">
        <PageHeader
          title="Campaigns"
          description={
            all.length === 0
              ? undefined
              : plural(live.data?.length ?? 0, 'campaign') + (archivedCount ? ', ' + archivedCount + ' archived' : '')
          }
          actions={
            <>
              <label className="lg-search">
                <Icon name="search" />
                <input
                  type="search"
                  placeholder="Search campaigns"
                  aria-label="Search campaigns"
                  autoComplete="off"
                  value={filter.q}
                  onChange={(e) => setFilter({ ...filter, q: e.target.value })}
                />
              </label>
              {brandOptions.length > 2 ? (
                <select
                  className="in sm lg-head-sel"
                  aria-label="Brand kit"
                  value={filter.brandId}
                  onChange={(e) => setFilter({ ...filter, brandId: e.target.value })}
                >
                  {brandOptions.map((o) => (
                    <option key={o.value} value={o.value}>
                      {o.label === 'All brands' ? 'All brand kits' : o.label}
                    </option>
                  ))}
                </select>
              ) : null}
              <select
                className="in sm lg-head-sel"
                aria-label="Status"
                value={filter.status}
                onChange={(e) => setFilter({ ...filter, status: e.target.value as CampaignFilter['status'] })}
              >
                {STATUS_FILTERS.map((o) => (
                  <option key={o.value} value={o.value}>
                    {o.value === 'any' ? 'All statuses' : o.label}
                  </option>
                ))}
              </select>
            </>
          }
        />

        <div className="lg-cols">
          <div className="lg-main">
            {failure && all.length === 0 ? (
              <EmptyState
                eyebrow="Not available"
                title="The campaigns could not be loaded"
                action={
                  <Button variant="primary" onClick={reload}>
                    Try again
                  </Button>
                }
              >
                {errorText(failure)}
              </EmptyState>
            ) : loading ? (
              <div className="frame-wait">
                <Spinner size={22} label="Loading the campaigns" />
              </div>
            ) : all.length === 0 ? (
              <EmptyState
                eyebrow="Nothing here yet"
                title="No campaigns yet"
                action={
                  <Button variant="primary" icon="plus" onClick={newCampaign}>
                    New campaign
                  </Button>
                }
              >
                Start with a creative brief.
              </EmptyState>
            ) : shown.length === 0 ? (
              <EmptyState
                eyebrow="No match"
                title="No campaign matches"
                action={
                  <>
                    <Button onClick={() => setFilter(NO_FILTER)}>Clear filters</Button>
                    <Button variant="primary" onClick={newCampaign}>
                      New campaign
                    </Button>
                  </>
                }
              >
                {filter.q.trim()
                  ? 'No campaign is called "' + filter.q.trim() + '" with these filters.'
                  : isFiltered(filter)
                    ? 'No campaign has this status for that brand.'
                    : 'Nothing to show.'}
              </EmptyState>
            ) : (
              <Panel padding="none" className="lg-rack">
                {shown.map((c) => (
                  <CampaignCard
                    key={c.id}
                    summary={c}
                    brand={brandById.get(c.brandId)}
                    onDuplicate={startDuplicate}
                    onArchive={(x) => void toggleArchive(x)}
                    onDelete={setDeleting}
                  />
                ))}
              </Panel>
            )}
          </div>

          <aside aria-label="Start a campaign">
            <Panel>
              <div className="lg-side">
                <h2>Start from a creative brief</h2>
                <ol className="lg-steps">
                  {HOW_IT_WORKS_STEPS.map((s) => (
                    <li key={s.label}>
                      <b>{s.label}</b>
                      <span>{s.text}</span>
                    </li>
                  ))}
                </ol>
                <Button variant="primary" icon="plus" onClick={newCampaign}>
                  New campaign
                </Button>
                <button type="button" className="lg-import" onClick={() => picker.current?.click()}>
                  <Icon name="upload" />
                  Import a brief file
                  <small>.json</small>
                </button>
                <input
                  ref={picker}
                  type="file"
                  accept=".json,application/json"
                  hidden
                  aria-label="Choose a brief file"
                  onChange={(e) => {
                    const f = e.target.files?.[0]
                    e.target.value = ''
                    if (f) setImportFile(f)
                  }}
                />
              </div>
            </Panel>
          </aside>
        </div>
      </div>

      <FormDialog
        open={duplicating !== null}
        title={'Duplicate "' + (duplicating?.name ?? '') + '"'}
        confirmLabel="Duplicate"
        busy={busy}
        confirmDisabled={copyTitle.trim() === ''}
        onConfirm={() => void confirmDuplicate()}
        onCancel={() => setDuplicating(null)}
      >
        <p>Reviews, approvals, generation history and exports are not copied.</p>
        <Field
          label="Copy name"
          value={copyTitle}
          onChange={(e) => setCopyTitle(e.target.value)}
          error={duplicateError}
          autoFocus
        />
      </FormDialog>

      <Dialog
        open={deleting !== null}
        danger
        busy={busy}
        title={'Delete "' + (deleting?.name ?? '') + '"?'}
        confirmLabel="Delete campaign"
        cancelLabel="Keep it"
        consequences={[
          { label: 'The brief and its copy', detail: 'removed' },
          { label: 'Creatives and their reviews', detail: plural(deleting?.counts.documents ?? 0, 'creative') },
          { label: 'Images in the asset library', detail: 'stay' }
        ]}
        onConfirm={() => void confirmDelete()}
        onCancel={() => setDeleting(null)}
      >
        This cannot be undone.
      </Dialog>

      <ImportBrief
        file={importFile}
        brands={brands.data ?? []}
        onClose={() => setImportFile(null)}
        onImported={() => {
          setImportFile(null)
          reload()
        }}
      />
    </AppShell>
  )
}
