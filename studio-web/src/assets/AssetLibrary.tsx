import { useEffect, useMemo, useRef, useState } from 'react'
import { deleteAsset, getAssetUsage } from '../api/assets'
import { isApiError } from '../api/http'
import type { Asset, AssetSort, AssetStatus, BrandView, Campaign, Dependent } from '../api/types'
import { errorText } from '../shared/errors'
import { formatBytes } from '../shared/text'
import {
  Button,
  ConfirmSheet,
  cx,
  EmptyState,
  FilterPill,
  Icon,
  MenuButton,
  PageHeader,
  Panel,
  SegmentedControl,
  Spinner,
  useToast
} from '../ui'
import { useLoad } from '../shared/useLoad'
import { AssetDetail } from './AssetDetail'
import { AssetThumb } from './AssetThumb'
import { BulkPanel } from './BulkPanel'
import { isStandIn, KIND_LABELS } from './kinds'
import {
  filterAssets,
  followingAsset,
  kindCounts,
  nameList,
  NO_ASSET_FILTER,
  partitionRemoval,
  pruneSelection,
  tagCounts,
  usedInSummary,
  type LibraryFilter
} from './library'
import { UploadBar } from './UploadBar'
import { forgetAsset, loadAllAssets } from './useAssets'
import './assets.css'

export interface AssetLibraryProps {
  brandId: string
  brands: BrandView[]
  onBrand: (id: string) => void
  /** Set when the library was opened from a campaign: the detail panel can then make an asset a product's hero. */
  campaign?: Campaign
  onCampaignChanged?: () => void
}

const STATUS_OPTIONS: { value: AssetStatus; label: string }[] = [
  { value: 'active', label: 'Library' },
  { value: 'candidate', label: 'Candidates' },
  { value: 'rejected', label: 'Rejected' }
]

function useDebounced<T>(value: T, ms: number): T {
  const [v, setV] = useState(value)
  useEffect(() => {
    const t = window.setTimeout(() => setV(value), ms)
    return () => window.clearTimeout(t)
  }, [value, ms])
  return v
}

interface Removal {
  assets: Asset[]
  /** Dependents by asset id; undefined while they are being looked up. A picture whose lookup failed is in it with undefined: nobody knows. */
  usage: Map<string, Dependent[] | undefined> | undefined
}

/** The asset library: every picture of a brand, with search, filters, selection and a detail panel. */
export function AssetLibrary({ brandId, brands, onBrand, campaign, onCampaignChanged }: AssetLibraryProps) {
  const toast = useToast()
  const [q, setQ] = useState('')
  const query = useDebounced(q.trim(), 250)
  const [status, setStatus] = useState<AssetStatus>('active')
  const [sort, setSort] = useState<AssetSort>('newest')
  const [view, setView] = useState<'grid' | 'list'>('grid')
  const [filter, setFilter] = useState<LibraryFilter>(NO_ASSET_FILTER)
  const [selected, setSelected] = useState<string[]>([])
  const [removal, setRemoval] = useState<Removal | null>(null)
  const [removing, setRemoving] = useState(false)
  const openPicker = useRef<(() => void) | null>(null)
  const pane = useRef<HTMLElement>(null)
  const anchor = useRef<string | undefined>(undefined)
  /** Set when a decision or a delete is about to take the focused button away: the selection that follows takes the focus on. */
  const refocus = useRef(false)
  /** Pictures that have just arrived from an upload and are not in the loaded list yet: the selection keeps them until they are. */
  const arrivals = useRef<string[]>([])

  const brand = brands.find((b) => b.id === brandId)
  const list = useLoad(
    (signal) => loadAllAssets({ brandId, status, q: query || undefined, sort }, signal),
    [brandId, status, query, sort]
  )
  const items = useMemo(() => list.data ?? [], [list.data])
  const shown = useMemo(() => filterAssets(items, filter), [items, filter])
  const kinds = useMemo(() => kindCounts(items), [items])
  const tags = useMemo(() => tagCounts(items), [items])

  // The selection is only ever what is shown: a filter, a search or a reload that takes a picture off the page takes it
  // out of the selection too, so no action (Delete least of all) reaches a picture that cannot be seen.
  useEffect(() => {
    arrivals.current = arrivals.current.filter((id) => !items.some((a) => a.id === id))
    setSelected((s) => pruneSelection(s, shown, arrivals.current))
    if (anchor.current && !shown.some((a) => a.id === anchor.current)) anchor.current = undefined
  }, [shown, items])
  useEffect(() => {
    setSelected([])
    setFilter(NO_ASSET_FILTER)
    anchor.current = undefined
  }, [brandId, status])

  // A different picture opens at the top of its details, not where the last one was scrolled to.
  const selectionKey = selected.join('|')
  useEffect(() => {
    pane.current?.scrollTo({ top: 0 })
    if (!refocus.current) return
    refocus.current = false
    // After the new pane has been drawn: the decision for the next picture (its first button, when it can be used now), else its name; with nothing selected, the list.
    requestAnimationFrame(() => {
      const first = pane.current?.querySelector<HTMLButtonElement>('.ad-decide button')
      const target =
        first && !first.disabled
          ? first
          : (pane.current?.querySelector<HTMLElement>('.ad-name h2') ??
            document.querySelector<HTMLElement>('.al-body .al-thumb, .al-body .al-rowbtn, .al-body button'))
      target?.focus()
    })
  }, [selectionKey])

  const byId = new Map(shown.map((a) => [a.id, a]))
  const chosen = selected.map((id) => byId.get(id)).filter((a): a is Asset => a !== undefined)
  const replaceAsset = (next: Asset) => {
    if (next.status !== status) {
      // It left this tab (decided, or restored): the grid drops it and the pane moves on to the picture that took its place.
      if (selected.includes(next.id)) refocus.current = true
      const follow = followingAsset(shown, next.id)
      list.set(items.filter((a) => a.id !== next.id))
      setSelected((s) => (s.includes(next.id) ? (follow ? [follow.id] : []) : s))
      anchor.current = follow?.id
      return
    }
    list.set(items.map((a) => (a.id === next.id ? next : a)))
  }

  const choose = (a: Asset, e: { shiftKey: boolean; ctrlKey: boolean; metaKey: boolean }) => {
    if (e.shiftKey && anchor.current) {
      const from = shown.findIndex((x) => x.id === anchor.current)
      const to = shown.findIndex((x) => x.id === a.id)
      if (from >= 0 && to >= 0) {
        const [lo, hi] = from < to ? [from, to] : [to, from]
        setSelected(shown.slice(lo, hi + 1).map((x) => x.id))
        return
      }
    }
    anchor.current = a.id
    if (e.ctrlKey || e.metaKey) setSelected((s) => (s.includes(a.id) ? s.filter((x) => x !== a.id) : [...s, a.id]))
    else setSelected([a.id])
  }
  const toggle = (a: Asset) => {
    anchor.current = a.id
    setSelected((s) => (s.includes(a.id) ? s.filter((x) => x !== a.id) : [...s, a.id]))
  }

  const arrived = (a: Asset) => {
    toast.show({
      tone: 'success',
      message:
        a.name + ' added: ' + a.file.width + ' \u00d7 ' + a.file.height + ' px, ' + formatBytes(a.file.bytes) + '.'
    })
    arrivals.current = [...arrivals.current, a.id]
    if (status !== 'active') setStatus('active')
    setFilter(NO_ASSET_FILTER)
    setQ('')
    list.reload()
    setSelected([a.id])
  }

  const askDelete = (assets: Asset[], known?: Dependent[]) => {
    if (known && assets.length === 1) {
      setRemoval({ assets, usage: new Map([[assets[0]!.id, known]]) })
      return
    }
    setRemoval({ assets, usage: undefined })
    void Promise.all(
      assets.map((a) =>
        getAssetUsage(a.id)
          .then((d) => [a.id, d] as const)
          .catch(() => [a.id, undefined] as const)
      )
    ).then((pairs) => setRemoval((r) => (r && r.assets === assets ? { assets, usage: new Map(pairs) } : r)))
  }

  const inUse = (a: Asset): Dependent[] => removal?.usage?.get(a.id) ?? []
  // A picture whose usage could not be read is neither free nor in use: it is never deleted, and the sheet says so.
  const { deletable, staying, unknown } = removal?.usage
    ? partitionRemoval(removal.assets, removal.usage)
    : { deletable: [], staying: [], unknown: [] }
  const kept = staying.length + unknown.length

  const confirmDelete = async () => {
    if (!removal?.usage) return
    setRemoving(true)
    const stuck: string[] = []
    const goneIds: string[] = []
    for (const a of deletable) {
      try {
        await deleteAsset(a.id)
        forgetAsset(a.id)
        goneIds.push(a.id)
      } catch (e) {
        if (isApiError(e) && e.code === 'asset_in_use')
          stuck.push(
            a.name + ' is in use (' + usedInSummary(e.details?.dependents ?? []).toLowerCase() + ') and stays.'
          )
        else toast.show({ tone: 'error', message: a.name + ': ' + errorText(e) })
      }
    }
    setRemoving(false)
    setRemoval(null)
    const gone = goneIds.length
    if (gone > 0) toast.show({ tone: 'success', message: gone === 1 ? 'Deleted.' : 'Deleted ' + gone + ' assets.' })
    if (stuck.length > 0) toast.show({ tone: 'error', message: stuck.join(' ') })
    // The deleted pictures leave the grid now, so the focus below does not land on one that is about to go.
    list.set(items.filter((a) => !goneIds.includes(a.id)))
    list.reload()
    refocus.current = true
    setSelected([])
  }

  const total = items.length
  const single = chosen.length === 1 ? chosen[0] : undefined
  const brandName = brand?.brand.name ?? ''
  const counted =
    list.loading && !list.data
      ? undefined
      : query
        ? shown.length + (shown.length === 1 ? ' result' : ' results')
        : shown.length !== total
          ? shown.length + ' of ' + total + ' assets'
          : total + (total === 1 ? ' asset' : ' assets')

  const names = (list: Asset[]) => nameList(list.map((a) => a.name))
  const stayingSentence =
    staying.length > 0
      ? names(staying) +
        (staying.length === 1 ? ' is' : ' are') +
        ' in use and ' +
        (staying.length === 1 ? 'stays' : 'stay') +
        '.'
      : ''
  const unknownSentence =
    unknown.length > 0
      ? names(unknown) + ' could not be checked and ' + (unknown.length === 1 ? 'stays' : 'stay') + '.'
      : ''
  const sheetTitle = !removal
    ? ''
    : removal.assets.length === 1
      ? deletable.length === 1 || !removal.usage
        ? 'Delete "' + removal.assets[0]!.name + '"?'
        : '"' + removal.assets[0]!.name + (unknown.length > 0 ? '" could not be checked' : '" is in use')
      : !removal.usage || kept === 0
        ? 'Delete ' + removal.assets.length + ' assets?'
        : deletable.length === 0
          ? 'Nothing to delete'
          : 'Delete ' + deletable.length + ' of ' + removal.assets.length + '?'

  return (
    <div className="al">
      <div className="al-main">
        <PageHeader
          title="Asset library"
          description={counted !== undefined ? <span className="al-count">{counted}</span> : undefined}
          status={
            <span className="al-lead">
              {brands.length > 1 ? (
                <MenuButton
                  label={brandName + ', switch brand kit'}
                  trigger="button"
                  className="al-brand"
                  items={brands.map((b) => ({
                    label: b.brand.name,
                    checked: b.id === brandId,
                    onSelect: () => onBrand(b.id)
                  }))}
                >
                  {brandName}
                </MenuButton>
              ) : brandName ? (
                <span className="al-brand-name">{brandName}</span>
              ) : null}
            </span>
          }
          actions={
            <SegmentedControl
              label="View"
              value={view}
              options={[
                { value: 'grid', label: 'Grid' },
                { value: 'list', label: 'List' }
              ]}
              onChange={setView}
            />
          }
        />

        <UploadBar openRef={openPicker} brandId={brandId} onUploaded={arrived} />

        <div className="al-filters">
          <div className="al-bar">
            <label className="al-search">
              <Icon name="search" />
              <input
                type="search"
                placeholder="Search"
                aria-label="Search assets"
                autoComplete="off"
                value={q}
                onChange={(e) => setQ(e.target.value)}
              />
            </label>
            <span className="al-sp" />
            <SegmentedControl size="sm" label="Show" value={status} options={STATUS_OPTIONS} onChange={setStatus} />
            <label className="al-sort">
              <span className="sr-only">Sort</span>
              <select className="in sm" value={sort} onChange={(e) => setSort(e.target.value as AssetSort)}>
                <option value="newest">Newest first</option>
                <option value="name">By name</option>
              </select>
            </label>
          </div>
          {total > 0 ? (
            <div className="al-pills" role="group" aria-label="Filter by type">
              <FilterPill
                pressed={filter.kind === 'all'}
                count={total}
                onChange={() => setFilter({ ...filter, kind: 'all' })}
              >
                All
              </FilterPill>
              {kinds.map(({ kind, count }) => (
                <FilterPill
                  key={kind}
                  pressed={filter.kind === kind}
                  count={count}
                  onChange={(p) => setFilter({ ...filter, kind: p ? kind : 'all' })}
                >
                  {KIND_LABELS[kind]}
                </FilterPill>
              ))}
            </div>
          ) : null}
          {tags.length > 0 ? (
            <div className="al-tags" role="group" aria-label="Filter by tag">
              <span className="al-tags-l">Tags</span>
              {tags.slice(0, 14).map(({ tag, count }) => (
                <button
                  key={tag}
                  type="button"
                  className="al-tag"
                  aria-pressed={filter.tag === tag}
                  onClick={() => setFilter({ ...filter, tag: filter.tag === tag ? '' : tag })}
                >
                  #{tag} <i>{count}</i>
                </button>
              ))}
            </div>
          ) : null}
        </div>

        <div className="al-body">
          {list.loading && !list.data ? (
            <div className="frame-wait">
              <Spinner size={22} label="Loading the library" />
            </div>
          ) : list.error && !list.data ? (
            <EmptyState
              eyebrow="Not available"
              title="The library could not be loaded"
              action={
                <Button variant="primary" onClick={list.reload}>
                  Try again
                </Button>
              }
            >
              {errorText(list.error)}
            </EmptyState>
          ) : shown.length === 0 ? (
            <EmptyState
              title={
                total === 0
                  ? query
                    ? 'No results for "' + query + '"'
                    : status === 'active'
                      ? 'No pictures in this library yet'
                      : status === 'candidate'
                        ? 'Nothing to review'
                        : 'Nothing rejected'
                  : 'No asset matches the filters'
              }
              action={
                total > 0 || query ? (
                  <Button
                    onClick={() => {
                      setFilter(NO_ASSET_FILTER)
                      setQ('')
                    }}
                  >
                    {total === 0 ? 'Clear search' : 'Clear filters'}
                  </Button>
                ) : undefined
              }
            >
              {total === 0 && !query && status === 'active' ? 'Drop files on the bar above.' : undefined}
            </EmptyState>
          ) : view === 'grid' ? (
            <div className="al-grid">
              {shown.map((a) => (
                <div
                  key={a.id}
                  className={cx('al-tile', selected.includes(a.id) && 'on', selected.length > 0 && 'multi')}
                >
                  <button
                    type="button"
                    className="al-thumb"
                    aria-label={'Select ' + a.name}
                    aria-pressed={selected.includes(a.id)}
                    onClick={(e) => choose(a, e)}
                  >
                    <AssetThumb asset={a} decorative fit="cover" />
                    {isStandIn(a) ? (
                      <em className="al-flag al-flag-standin">Stand-in</em>
                    ) : a.provenance.origin === 'generated' ? (
                      <em className="al-flag">Generated</em>
                    ) : null}
                  </button>
                  <button
                    type="button"
                    className="al-check"
                    role="checkbox"
                    aria-checked={selected.includes(a.id)}
                    aria-label={'Mark ' + a.name}
                    onClick={(e) => (e.shiftKey || e.ctrlKey || e.metaKey ? choose(a, e) : toggle(a))}
                  >
                    <Icon name="check" size={12} strokeWidth={2.4} />
                  </button>
                  {/* The name selects the picture as the thumbnail does; the thumbnail is the keyboard's stop, so the name is not a second one. */}
                  <span className="al-cap" onClick={(e) => choose(a, e)}>
                    <b title={a.name}>{a.name}</b>
                    <span>
                      {KIND_LABELS[a.kind]}
                      <i className="mono">
                        {a.file.width} {'\u00d7'} {a.file.height}
                      </i>
                    </span>
                  </span>
                </div>
              ))}
            </div>
          ) : (
            <Panel padding="none">
              <div className="al-list" role="table" aria-label="Assets">
                {shown.map((a) => (
                  <div key={a.id} className={cx('al-row', selected.includes(a.id) && 'on')} role="row">
                    <button
                      type="button"
                      className="al-check al-check-row"
                      role="checkbox"
                      aria-checked={selected.includes(a.id)}
                      aria-label={'Mark ' + a.name}
                      onClick={() => toggle(a)}
                    >
                      <Icon name="check" size={12} strokeWidth={2.4} />
                    </button>
                    <button
                      type="button"
                      className="al-rowbtn"
                      onClick={(e) => choose(a, e)}
                      aria-pressed={selected.includes(a.id)}
                    >
                      <AssetThumb asset={a} decorative />
                      <span>
                        <b>{a.name}</b>
                        <small>{isStandIn(a) ? ['Stand-in picture', ...a.tags].join(', ') : a.tags.join(', ')}</small>
                      </span>
                      <span>{KIND_LABELS[a.kind]}</span>
                      <span className="mono">
                        {a.file.width} {'\u00d7'} {a.file.height}
                      </span>
                      <span className="mono">{formatBytes(a.file.bytes)}</span>
                    </button>
                  </div>
                ))}
              </div>
            </Panel>
          )}
        </div>
      </div>

      <aside ref={pane} className="al-detail scroll-thin" aria-label="Asset details">
        <div className="al-detail-in">
          {single ? (
            <AssetDetail
              key={single.id}
              asset={single}
              campaign={campaign}
              onChanged={replaceAsset}
              onDelete={(a, dep) => askDelete([a], dep)}
              onSelectOther={(id) => {
                if (byId.has(id)) setSelected([id])
                else
                  toast.show({
                    tone: 'info',
                    message: 'That picture is not in this list. Clear the filters or open the other status.'
                  })
              }}
              onCampaignChanged={() => onCampaignChanged?.()}
            />
          ) : chosen.length > 1 ? (
            <BulkPanel
              assets={chosen}
              onPatched={(changed) => list.set(items.map((a) => changed.find((c) => c.id === a.id) ?? a))}
              onDelete={(a) => askDelete(a)}
              onClear={() => setSelected([])}
            />
          ) : (
            <div className="al-none">
              <Icon name="image" size={30} strokeWidth={1.1} />
              <p>Choose a picture to see it here.</p>
            </div>
          )}
        </div>
      </aside>

      <ConfirmSheet
        open={removal !== null}
        title={sheetTitle}
        safe={{
          label:
            removal?.usage && deletable.length === 0
              ? 'Close'
              : removal && removal.assets.length > 1
                ? 'Keep them'
                : 'Keep it',
          onClick: () => setRemoval(null)
        }}
        danger={
          removal && (!removal.usage || deletable.length > 0)
            ? {
                label: removal.assets.length > 1 && kept > 0 ? 'Delete ' + deletable.length : 'Delete',
                onClick: () => void confirmDelete(),
                busy: removing,
                disabled: !removal.usage
              }
            : undefined
        }
        consequences={
          removal?.usage && removal.assets.length > 1 && kept > 0 && deletable.length > 0
            ? [
                { label: 'Deleted for good', detail: String(deletable.length) },
                unknown.length > 0
                  ? { label: 'Not deleted', detail: String(kept) }
                  : { label: 'In use, so they stay', detail: String(staying.length) }
              ]
            : undefined
        }
        busy={removing}
      >
        {!removal?.usage ? (
          <Spinner size={16} label="Checking where it is used" />
        ) : removal.assets.length === 1 ? (
          deletable.length === 1 ? (
            <p>This cannot be undone.</p>
          ) : unknown.length > 0 ? (
            <p>{unknownSentence}</p>
          ) : (
            <p>{usedInSummary(inUse(removal.assets[0]!))}, so it stays.</p>
          )
        ) : deletable.length === 0 ? (
          <p>
            {unknown.length === 0
              ? 'All ' + removal.assets.length + ' are in use and stay.'
              : [stayingSentence, unknownSentence].filter(Boolean).join(' ')}
          </p>
        ) : kept === 0 ? (
          <p>This cannot be undone.</p>
        ) : (
          <p>{[names(deletable) + ' will be deleted.', stayingSentence, unknownSentence].filter(Boolean).join(' ')}</p>
        )}
      </ConfirmSheet>
    </div>
  )
}
