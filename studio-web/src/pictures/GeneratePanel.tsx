import { useEffect, useId, useMemo, useRef, useState, type ReactNode } from 'react'
import { acceptAsset, rejectAsset } from '../api/assets'
import { generateHero, getPrompt, listJobs } from '../api/jobs'
import { listProviders } from '../api/catalogues'
import { urls } from '../api/http'
import type { Asset, Job, JobEvent, ProviderInfo } from '../api/types'
import { errorText } from '../shared/errors'
import { Button, ConfirmSheet, cx, Disclosure, EmptyState, GroupedList, ListRow, MenuButton, MoreMenu, Notice, SegmentedControl, Spinner, StatusBadge, Stepper, TextArea, useKeepFocus, useToast } from '../ui'
import { whenMissing } from '../shared/whenMissing'
import { useKeysVersion } from '../shared/keysVersion'
import { useLoad } from '../shared/useLoad'
import { AssetPicker } from '../assets/AssetPicker'
import { AssetThumb } from '../assets/AssetThumb'
import { loadAllAssets, rememberAsset, useAssetsById } from '../assets/useAssets'
import '../assets/assets.css'
import {
  MAX_COUNT,
  MIN_COUNT,
  SHAPES,
  cancelSentence,
  candidateLine,
  cannotMake,
  countRule,
  defaultProvider,
  earlierPicture,
  fixedPart,
  generationRequest,
  jobHasPurpose,
  matchesPurpose,
  offersCurrentPicture,
  orderCandidates,
  PURPOSE_NOUNS,
  providerChoices,
  providerCalls,
  providerName,
  resultAssetIds,
  roleOfPurpose,
  savedCandidateIds,
  shapeLabel,
  takesReference,
  usableProviders,
  type Purpose,
  type Shape,
} from './generateModel'
import { reviewAgainLine } from './heroModel'
import { findActiveJob } from '../jobs/jobView'
import { JobProgress } from '../jobs/JobProgress'
import { useHeroChoice } from './useHeroChoice'
import { plural } from '../shared/text'
import './generate-panel.css'

export interface GeneratePanelProps {
  campaignId: string
  brandId: string
  productId: string
  productName: string
  /** The product's hero picture now, so "Use earlier picture" can name it. */
  heroAssetId?: string
  /** The product's reference photo, when the campaign has chosen one. */
  referenceAssetId?: string
  /** wide: the form beside the pictures; narrow: one column, for the editor's dialog and side panels. */
  layout?: 'wide' | 'narrow'
  /** The shape the form starts on. */
  initialShape?: Shape
  /** The prompt the form starts with (from the picture being replaced); the person can still change it. */
  initialPrompt?: string
  /**
   * What the pictures are for. A hero picture (the default) is made from the prompt and may start from a reference photo; so may the
   * product alone (the studio cuts it out of what is made); a backdrop is made from the description alone.
   */
  purpose?: Purpose
  /** The picture that fills the role of this purpose in the product now (the product alone, or the backdrop): what "Use earlier picture" goes back to. The hero picture when absent. */
  roleAssetId?: string
  /** What a candidate's action says when it is used for every format. Default "Use for every format" beside "Use in this creative", else "Use as the flat picture". */
  everyLabel?: string
  /** The picture the layer being edited shows now: it stands first beside the candidates, labelled "Current", and can be sent as the reference photo. */
  currentAssetId?: string
  /** What a candidate's action says when it is used in this creative only. Default "Use in this creative". */
  hereLabel?: string
  /**
   * An image layer is being edited: "Use in this creative" shows, and this is called once the studio has accepted the
   * picture, to set the layer's image.
   */
  onUseHere?: (asset: Asset) => void
  /** Offers the picture as the product's hero in every format. False for a layer that is not the product's hero picture. Default true. */
  everyFormat?: boolean
  /** Awaited before a picture is accepted: the editor saves what is pending first. */
  beforeAccept?: () => Promise<void>
  /** Called after a picture became the product's hero picture in every format; the count is the server's own. */
  onUsedEverywhere?: (asset: Asset, creatives: number | undefined) => void
  /** Called after any change the rest of the screen should read again (a new hero picture). */
  onChanged?: () => void
  /** Called when a generation has ended, however it ended. */
  onJobEnded?: (job: Job) => void
  /** Where a person goes when no provider is set up: the Library tab of the sheet this panel sits in. */
  onChooseLibrary?: () => void
  /** What the outcome notice offers after "Use for every format" when the caller has more to do (the editor reloads its creative). */
  afterEveryFormat?: ReactNode
  className?: string
}

type Decision = 'here' | 'every' | 'reject'

const cap = (word: string): string => word.charAt(0).toUpperCase() + word.slice(1)

/** The title of the notice after a picture was used in every format: what changed for the product. */
const changedTitle = (purpose: Purpose): string => (purpose === 'background' ? 'Backdrop changed' : purpose === 'product' ? 'Product changed' : 'Flat picture changed')

function Candidate({
  asset,
  fresh,
  busy,
  locked,
  everyLabel,
  hereLabel,
  onHere,
  onEvery,
  onReject,
  onAgain,
}: {
  asset: Asset
  fresh: boolean
  busy: Decision | undefined
  /** Another candidate is being accepted: this one waits, so one press makes one change. */
  locked: boolean
  everyLabel: string
  hereLabel: string
  onHere?: () => void
  onEvery?: () => void
  onReject: () => void
  onAgain: () => void
}) {
  const p = asset.provenance
  const stand = p.placeholder
  const made = candidateLine(asset)
  return (
    <article className={cx('gp-cand', fresh && 'fresh')} data-asset={asset.id} data-placeholder={stand || undefined} aria-busy={busy !== undefined || undefined}>
      <div className="gp-cand-img">
        <AssetThumb asset={asset} fit="contain" />
        {fresh ? <span className="gp-new">New</span> : null}
        <a className="gp-full" href={urls.assetOriginal(asset.id)} target="_blank" rel="noreferrer" aria-label={'Open ' + asset.name + ' at full size'}>
          Full size
        </a>
      </div>
      <div className="gp-cand-meta">
        <b>
          {shapeLabel(p.shape)}
          {p.shape ? ' ' : ''}
          <span className="mono">{asset.file.width + ' \u00d7 ' + asset.file.height}</span>
        </b>
        {made ? <small>{made}</small> : null}
        {stand ? <StatusBadge status="warning" label="Stand-in" /> : null}
      </div>
      <div className={cx('gp-cand-act', onHere && !onEvery && 'gp-cand-act-one')}>
        {onHere ? (
          <Button size="sm" variant={onEvery ? 'secondary' : 'primary'} loading={busy === 'here'} disabled={busy !== undefined || locked} onClick={onHere}>
            {hereLabel}
          </Button>
        ) : null}
        {onEvery ? (
          <Button size="sm" variant={onHere ? 'secondary' : 'primary'} loading={busy === 'every'} disabled={busy !== undefined || locked} onClick={onEvery}>
            {everyLabel}
          </Button>
        ) : null}
        <MoreMenu
          label={'More for this picture'}
          className="gp-cand-more"
          disabled={busy !== undefined || locked}
          items={[
            { label: 'Start from this', icon: 'regen', onSelect: onAgain },
            { label: 'Reject', tone: 'danger', onSelect: onReject },
          ]}
        />
      </div>
    </article>
  )
}

/** The picture the layer shows now, first among the candidates: a label and its size, and nothing to press. */
function CurrentTile({ asset }: { asset: Asset }) {
  return (
    <article className="gp-current" data-current={asset.id}>
      <div className="gp-cand-img">
        <AssetThumb asset={asset} fit="contain" />
      </div>
      <div className="gp-cand-meta">
        <b>
          Current <span className="mono">{asset.file.width + ' \u00d7 ' + asset.file.height}</span>
        </b>
      </div>
    </article>
  )
}

/**
 * Makes hero pictures for one product (contract H.1) and lets the person choose among them: the prompt, the shape, who
 * makes them (and a reference photo when that one can use it), the pictures side by side with the earlier ones that were
 * never used, and one card for the job while it runs. Used by the Hero pictures sheet and by the editor.
 */
export function GeneratePanel(props: GeneratePanelProps) {
  const { campaignId, brandId, productId, productName, heroAssetId, currentAssetId, layout = 'wide', onUseHere, onChanged, beforeAccept } = props
  const everyFormat = props.everyFormat ?? true
  const purpose: Purpose = props.purpose ?? 'hero'
  const noun = PURPOSE_NOUNS[purpose]
  const hereLabel = props.hereLabel ?? 'Use in this creative'
  const toast = useToast()
  const ids = useId()

  const keys = useKeysVersion()
  const providers = useLoad((signal) => listProviders({ signal }), [keys])
  const [providerId, setProviderId] = useState<string>()
  const [shape, setShape] = useState<Shape>(props.initialShape ?? '1:1')
  const [wanted, setWanted] = useState(2)
  const [edited, setEdited] = useState<string | null>(props.initialPrompt ?? null)
  const [reference, setReference] = useState<string | undefined>(props.referenceAssetId)
  const [picking, setPicking] = useState(false)
  /** The reference photo a person had before they ticked "Use the current picture", so unticking puts it back. */
  const beforeCurrent = useRef<string | undefined>(undefined)

  const all: ProviderInfo[] = providers.data ?? []
  const usable = usableProviders(all)
  const provider = usable.find((p) => p.id === providerId) ?? defaultProvider(all)
  const rule = countRule(provider, wanted)
  const useReference = takesReference(purpose) && provider?.usesReference === true && reference !== undefined
  const currentOffered = offersCurrentPicture(provider, purpose, currentAssetId)
  const currentChecked = currentOffered && reference === currentAssetId

  const prompt = useLoad(
    (signal) => getPrompt(campaignId, { productId, shape, withReference: useReference, purpose: purpose === 'hero' ? undefined : purpose, provider: provider?.id }, { signal }),
    [campaignId, productId, shape, useReference, purpose, provider?.id],
  )
  const currentAsset = useAssetsById([currentAssetId]).get(currentAssetId ?? '')
  const referenceAsset = useAssetsById([reference]).get(reference ?? '')
  const text = edited ?? prompt.data?.creativePrompt ?? ''
  const always = prompt.data ? fixedPart(prompt.data) : undefined

  // The job, its events, and what ended it.
  const [jobId, setJobId] = useState<string>()
  const [events, setEvents] = useState<readonly JobEvent[]>([])
  const [finished, setFinished] = useState<Job>()
  const [starting, setStarting] = useState(false)
  const [refusal, setRefusal] = useState<string>()
  const running = jobId !== undefined && finished === undefined
  // Generate is disabled while a job starts and runs, which would drop the focus onto the page behind the sheet (where the editor's own keys act):
  // it is kept inside the panel, and put back on Generate when a start was refused.
  const root = useRef<HTMLDivElement>(null)
  useKeepFocus(root, starting || running)

  // The candidates: what is waiting on the server, plus what this job has just saved.
  const listed = useLoad((signal) => loadAllAssets({ brandId, campaignId, productId, status: 'candidate' }, signal), [brandId, campaignId, productId])
  const freshIds = useMemo(() => savedCandidateIds(events), [events])
  const freshAssets = useAssetsById(freshIds)
  const [hidden, setHidden] = useState<ReadonlySet<string>>(new Set())
  const [busyHere, setBusyHere] = useState<{ id: string; what: Decision }>()
  const [here, setHere] = useState<Asset>()
  const hero = useHeroChoice({ campaignId, productId, heroAssetId: earlierPicture(purpose, heroAssetId, props.roleAssetId), role: roleOfPurpose(purpose), beforeAccept, onUsed: props.onUsedEverywhere, onChanged })
  const [problem, setProblem] = useState<string>()
  const busy = busyHere ?? (hero.busy ? { id: hero.busy, what: 'every' as Decision } : undefined)
  const [standIn, setStandIn] = useState<{ asset: Asset; what: Decision }>()
  /** Set from the press to the answer: a second press on another candidate must not add a second picture. */
  const deciding = useRef(false)

  const assets = useMemo(() => {
    const byId = new Map<string, Asset>((listed.data ?? []).map((a) => [a.id, a]))
    for (const a of freshAssets.values()) if (a && !byId.has(a.id)) byId.set(a.id, a)
    return [...byId.values()].filter((a) => (a.productId === productId || freshIds.includes(a.id)) && matchesPurpose(a, purpose))
  }, [listed.data, freshAssets, freshIds, productId, purpose])
  const { fresh, earlier } = useMemo(() => orderCandidates(freshIds, assets, hidden), [freshIds, assets, hidden])

  // A reload while this product's pictures are being made: follow the job again.
  const attached = useRef(false)
  useEffect(() => {
    if (attached.current) return
    attached.current = true
    let alive = true
    whenMissing(listJobs(campaignId), []).then(
      (jobs) => {
        const active = findActiveJob(jobs, 'generateHero')
        if (alive && active && active.request?.productId === productId && jobHasPurpose(active.request, purpose)) setJobId(active.id)
      },
      () => undefined,
    )
    return () => {
      alive = false
    }
  }, [campaignId, productId, purpose])

  const start = async () => {
    if (!provider) return
    setStarting(true)
    setRefusal(undefined)
    setProblem(undefined)
    setHere(undefined)
    hero.clear()
    setFinished(undefined)
    setEvents([])
    try {
      const out = await generateHero(campaignId, generationRequest({ productId, shape, count: wanted, provider, edited, suggestion: prompt.data, referenceAssetId: reference, purpose }))
      setJobId(out.jobId)
    } catch (e) {
      setJobId(undefined)
      setRefusal(errorText(e))
    } finally {
      setStarting(false)
    }
  }

  const onFinished = (job: Job) => {
    setFinished(job)
    listed.reload()
    props.onJobEnded?.(job)
  }

  const hide = (id: string) => setHidden((h) => new Set(h).add(id))

  const decide = async (asset: Asset, what: Decision) => {
    const accepting = what !== 'reject'
    if (accepting) {
      if (deciding.current) return
      deciding.current = true
    }
    setHere(undefined)
    setProblem(undefined)
    try {
      if (what === 'every') {
        hero.clear()
        if (await hero.use(asset)) hide(asset.id)
        return
      }
      setBusyHere({ id: asset.id, what })
      try {
        if (what === 'reject') {
          rememberAsset(await rejectAsset(asset.id))
          hide(asset.id)
          toast.show({ tone: 'success', message: 'Rejected. The picture is kept in the library as rejected.' })
          return
        }
        await beforeAccept?.()
        const done = await acceptAsset(asset.id, { campaignId })
        rememberAsset(done)
        hide(asset.id)
        setHere(done)
        onUseHere?.(done)
        onChanged?.()
      } catch (e) {
        setProblem(errorText(e))
      } finally {
        setBusyHere(undefined)
      }
    } finally {
      if (accepting) deciding.current = false
    }
  }

  /** A stand-in is asked about first: creatives that use one cannot be approved. */
  const choose = (asset: Asset, what: Decision) => {
    if (busy !== undefined) return
    if (what !== 'reject' && asset.provenance.placeholder === true) setStandIn({ asset, what })
    else void decide(asset, what)
  }

  const again = (a: Asset) => {
    const p = a.provenance
    if (p.creativePrompt) setEdited(p.creativePrompt)
    if (p.shape && SHAPES.some((s) => s.value === p.shape)) setShape(p.shape as Shape)
    document.getElementById(ids + '-prompt')?.focus()
  }

  const failedCalls = providerCalls(events).filter((c) => !c.ok)
  const cancelled = finished ? cancelSentence(finished) : undefined
  const choices = providerChoices(all)
  const cannot = cannotMake(provider, purpose)
  const canStart = !!provider && cannot === undefined && !running && !starting && text.trim().length > 0 && !prompt.error
  const everyLabel = props.everyLabel ?? (onUseHere ? 'Use for every format' : 'Use as the flat picture')

  /** Ticking sends the layer's own picture as the reference photo; unticking puts back the one that was chosen before. */
  const useCurrent = (on: boolean) => {
    if (on) {
      beforeCurrent.current = reference
      setReference(currentAssetId)
    } else {
      setReference(beforeCurrent.current)
      beforeCurrent.current = undefined
    }
  }

  const maker = providers.loading && !providers.data ? (
    <Spinner size={16} label="Reading the providers" />
  ) : providers.error ? (
    <span className="gp-note" role="alert">
      {errorText(providers.error)}
    </span>
  ) : provider ? (
    <MenuButton
      label={'Made with ' + providerName(provider)}
      trigger="button"
      align="end"
      disabled={running}
      items={choices.map((p) => ({
        label: providerName(p),
        checked: p.id === provider.id,
        disabled: !p.available,
        reason: p.available ? undefined : 'Not set up',
        onSelect: () => setProviderId(p.id),
      }))}
    >
      {providerName(provider)}
    </MenuButton>
  ) : (
    <span className="gp-none">None set up</span>
  )

  const form = (
    <div className="gp-form">
      <div className="gp-prompt">
        <TextArea
          id={ids + '-prompt'}
          label="Prompt"
          rows={6}
          value={text}
          readOnly={prompt.loading && !prompt.data && edited === null}
          onChange={(e) => setEdited(e.target.value)}
          error={prompt.error ? errorText(prompt.error) : undefined}
        />
        {edited !== null && prompt.data && edited.trim() !== prompt.data.creativePrompt.trim() ? (
          <Button size="sm" variant="quiet" onClick={() => setEdited(null)}>
            Use suggestion
          </Button>
        ) : null}
        {always ? (
          <Disclosure variant="plain" title="Studio adds" className="gp-adds">
            <p>{always}</p>
          </Disclosure>
        ) : null}
      </div>

      <div className="field gp-shape">
        <span className="lbl">
          <span>Shape</span>
        </span>
        <SegmentedControl label="Shape of the picture" size="sm" fill value={shape} options={SHAPES.map((s) => ({ value: s.value, label: s.label }))} onChange={setShape} />
      </div>

      <GroupedList label="Picture settings" className="gp-rows">
        <ListRow title="Made with" secondary={provider?.isPlaceholder ? 'Makes stand-ins' : undefined} trailing={maker} />
        {provider?.usesReference && takesReference(purpose) ? (
          <ListRow
            title="Reference photo"
            secondary={reference ? (referenceAsset ? referenceAsset.name : 'Loading the photo') : 'None'}
            thumb={referenceAsset ? <AssetThumb asset={referenceAsset} decorative /> : undefined}
            trailing={
              <>
                <Button size="sm" variant="secondary" onClick={() => setPicking(true)}>
                  {reference ? 'Change' : 'Choose'}
                </Button>
                {reference ? (
                  <Button size="sm" variant="quiet" aria-label="Remove the reference photo" onClick={() => setReference(undefined)}>
                    Remove
                  </Button>
                ) : null}
              </>
            }
          />
        ) : null}
        {currentOffered ? (
          <ListRow
            className="gp-current-row"
            title={<label htmlFor={ids + '-current'}>Use the current picture</label>}
            trailing={<input id={ids + '-current'} className="gp-check" type="checkbox" checked={currentChecked} disabled={running} onChange={(e) => useCurrent(e.target.checked)} />}
          />
        ) : null}
        {rule.fixed ? null : (
          <ListRow title={cap(noun.many)} trailing={<Stepper className="gp-stepper" label={cap(noun.many)} value={rule.count} min={MIN_COUNT} max={MAX_COUNT} disabled={running} onChange={setWanted} />} />
        )}
      </GroupedList>
      <AssetPicker
        open={picking}
        title="Choose a reference photo"
        brandId={brandId}
        kinds={['reference', 'packshot', 'hero', 'lifestyle', 'background', 'cutout']}
        uploadKind="reference"
        campaignId={campaignId}
        productId={productId}
        currentId={reference}
        onClose={() => setPicking(false)}
        onPick={(a) => {
          setPicking(false)
          setReference(a.id)
        }}
      />

      {providers.data && usable.length === 0 ? (
        <Notice tone="note" icon="image" title="Nothing set up" action={props.onChooseLibrary ? <Button size="sm" variant="secondary" onClick={props.onChooseLibrary}>Open Library</Button> : undefined} />
      ) : null}

      {cannot ? (
        <Notice tone="note" icon="image" className="gp-cannot">
          {cannot}
        </Notice>
      ) : null}
      <div className="gp-go">
        <Button variant="primary" icon="spark" loading={starting} disabled={!canStart} onClick={() => void start()}>
          Generate
        </Button>
      </div>
      {refusal ? (
        <Notice tone="hold" title="It did not start">
          {refusal}
        </Notice>
      ) : null}
    </div>
  )

  const pictures = fresh.length + earlier.length
  // Beside the Current tile "No pictures yet" would be false: the layer has one. Nothing new is what is missing.
  const emptyTitle = listed.loading && !listed.data ? 'Looking for earlier ' + noun.many : running ? 'Making ' + noun.many : currentAsset ? 'Nothing new yet' : 'No ' + noun.many + ' yet'

  const results = (
    <div className="gp-results">
      {jobId ? (
        <JobProgress
          key={jobId}
          jobId={jobId}
          title={purpose === 'background' ? 'Backdrops for ' + productName : purpose === 'product' ? productName + ' on its own' : 'Pictures of ' + productName}
          focusOnStart
          onFinished={onFinished}
          onEvents={setEvents}
          outcome={(job) => <p className="jp-sentence">{plural(resultAssetIds(job.result).length, noun.one)} made</p>}
        />
      ) : null}
      {failedCalls.length > 0 ? (
        <ul className="gp-calls" aria-label="Problems">
          {failedCalls.map((c) => (
            <li key={c.seq}>
              {providerName(c.provider)} failed{c.error ? ': ' + c.error : ''}
            </li>
          ))}
        </ul>
      ) : null}
      {cancelled ? (
        <Notice tone="note" icon="warn">
          {cancelled}
        </Notice>
      ) : null}
      {problem ?? hero.problem ? (
        <Notice tone="hold" title="That did not work">
          {problem ?? hero.problem}
        </Notice>
      ) : null}
      {here ? (
        <Notice tone="note" icon="check" title="Used in this creative">
          Other formats are unchanged.
        </Notice>
      ) : null}
      {hero.outcome ? (
        <Notice tone="note" icon="check" title={hero.outcome.back ? 'Earlier picture is back' : changedTitle(purpose)}>
          {reviewAgainLine(hero.outcome.creatives)}
          {hero.outcome.back ? null : props.afterEveryFormat}
          {!hero.outcome.back && hero.outcome.previous ? (
            <span className="gp-actions">
              <Button size="sm" variant="secondary" loading={hero.busy !== undefined} onClick={() => void hero.putBack(hero.outcome?.previous as string)}>
                Use earlier picture
              </Button>
            </span>
          ) : null}
        </Notice>
      ) : null}

      <section aria-label={cap(noun.many)} className="gp-group">
        <h4>
          {cap(noun.many)}
          {pictures > 0 ? <span className="mono">{pictures}</span> : null}
        </h4>
        {currentAsset || pictures > 0 ? (
          <div className="gp-grid">
            {currentAsset ? <CurrentTile asset={currentAsset} /> : null}
            {[...fresh.map((a) => [a, true] as const), ...earlier.map((a) => [a, false] as const)].map(([a, isFresh]) => (
              <Candidate
                key={a.id}
                asset={a}
                fresh={isFresh}
                busy={busy?.id === a.id ? busy.what : undefined}
                locked={busy !== undefined}
                everyLabel={everyLabel}
                hereLabel={hereLabel}
                onHere={onUseHere ? () => choose(a, 'here') : undefined}
                onEvery={everyFormat ? () => choose(a, 'every') : undefined}
                onReject={() => void decide(a, 'reject')}
                onAgain={() => again(a)}
              />
            ))}
          </div>
        ) : null}
        {pictures === 0 ? <EmptyState frame="plain" className={currentAsset ? 'gp-empty-beside' : undefined} title={emptyTitle} /> : null}
      </section>
    </div>
  )

  return (
    <div ref={root} className={cx('gp', 'gp-' + layout, props.className)} data-product={productId} data-busy={running || undefined}>
      {form}
      {results}
      <ConfirmSheet
        open={standIn !== undefined}
        title="Use a stand-in?"
        consequences={[{ label: "Creatives using it can't be approved" }]}
        safe={{ label: 'Cancel', onClick: () => setStandIn(undefined) }}
        primary={{
          label: 'Use anyway',
          onClick: () => {
            const pending = standIn
            setStandIn(undefined)
            if (pending) void decide(pending.asset, pending.what)
          },
        }}
      />
    </div>
  )
}
