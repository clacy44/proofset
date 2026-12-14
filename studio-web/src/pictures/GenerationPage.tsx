import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router'
import { listJobs } from '../api/jobs'
import { urls } from '../api/http'
import type { Asset, Job, JobSummary, ProductMedia } from '../api/types'
import { CampaignFrame, stepPath, useCampaignFrame } from '../app/CampaignFrame'
import { dayAndTime, plural } from '../shared/text'
import { whenMissing } from '../shared/whenMissing'
import {
  Button,
  buttonClass,
  cx,
  Disclosure,
  EmptyState,
  GroupedList,
  ListRow,
  Notice,
  PageHeader,
  StatusBadge
} from '../ui'
import { useLoad } from '../shared/useLoad'
import { isStandIn } from '../assets/kinds'
import { loadAllAssets, useAssetsById } from '../assets/useAssets'
import { jobBadge, jobLabel } from '../campaign-page/file/jobLabels'
import { CANNOT_SEPARATE } from '../editor/inspectors/pictureModel'
import { jobDuration, jobHasPurpose, jobOutcome, jobStatusLabel } from './generateModel'
import {
  changeWellLabel,
  emptyWellLine,
  FLAT_NOTE,
  FLAT_TITLE,
  isPlainBackdrop,
  layersLine,
  pictureJobTitle,
  pictureSetOf,
  reviewAgainLine,
  SPLIT_DONE_TITLE,
  SPLIT_FAILED_TITLE,
  sheetOf,
  wellAssetId,
  wellFacts,
  wellOfCandidate,
  wellOpen,
  wellPurpose,
  type HeroTab,
  type SheetTarget,
  type Well
} from './heroModel'
import { HeroSheet } from './HeroSheet'
import { JobProgress } from '../jobs/JobProgress'
import { PhotoroomAgain } from './PhotoroomAgain'
import { PhotoroomSeparateButton, PhotoroomSeparateLine } from './PhotoroomSeparate'
import { ProductPieces } from './ProductPieces'
import { cutOutAgainOffered, PHOTOROOM_WORDS, separateStartable, separationTitles } from './photoroomModel'
import { usePhotoroom, type PhotoroomReadiness } from './usePhotoroom'
import { separatedNotice, separating, usePhotoroomSeparation, type PhotoroomSeparation } from './usePhotoroomSeparation'
import { useSplit, type SplitResult } from './useSplit'
import './generation.css'

/** The newest jobs show; the rest are one row away, so a long history does not push everything down. */
const HISTORY_SHOWN = 8

/** What sits under each well: its name, and how its picture came to be. */
const WELL_CAPTION: Record<Well, string> = { product: 'Product, cut out', backdrop: 'Backdrop' }

/** The key a well is found by when the keyboard focus comes back to it. */
const wellKey = (productId: string, well: Well): string => productId + ':' + well

interface WellProps {
  well: Well
  productId: string
  name: string
  media: ProductMedia | undefined
  asset: Asset | null | undefined
  /** The picture the studio made behind the product when there was no backdrop. */
  plain: boolean
  /** The reference photo the product follows (the Product well only). */
  reference: Asset | null | undefined
  /** Pictures of this well waiting to be looked at, and whether some are being made. */
  waiting: number
  working: boolean
  onOpen: (well: Well, tab?: HeroTab) => void
}

/** The line that says what is waiting in a well, or that pictures are being made; nothing otherwise. */
function waitingNote(waiting: number, working: boolean): string | undefined {
  if (working) return 'Making pictures'
  return waiting > 0 ? plural(waiting, 'new picture') + ' to look at' : undefined
}

/** A picture in its well. The product is shown whole on a quiet ground with a soft shadow that follows its outline; the backdrop fills its well. */
function WellPicture({ well, asset }: { well: Well; asset: Asset }) {
  return (
    <span className={cx('pw-art', 'pw-art-' + well)}>
      <img src={urls.assetOriginal(asset.id)} alt="" decoding="async" />
    </span>
  )
}

/** A well with a picture: one control that opens its sheet. */
function FilledWell({
  well,
  productId,
  name,
  asset,
  plain,
  reference,
  waiting,
  working,
  onOpen
}: WellProps & { asset: Asset }) {
  const note = waitingNote(waiting, working)
  const facts = wellFacts(asset, plain)
  return (
    <button
      type="button"
      className={cx('pw', 'pw-' + well)}
      data-well={well}
      data-well-focus={wellKey(productId, well)}
      aria-label={changeWellLabel(well, name)}
      onClick={() => onOpen(well)}
    >
      <WellPicture well={well} asset={asset} />
      <span className="pw-cap">
        <span className="pw-line">
          <span className="pw-what">
            <b>{WELL_CAPTION[well]}</b>
            {facts ? <span className="pw-facts">{facts}</span> : null}
            {isStandIn(asset) ? <StatusBadge status="warning" label="Stand-in" /> : null}
          </span>
          <span className="pw-change" aria-hidden="true">
            Change
          </span>
        </span>
        {well === 'product' && reference ? (
          <span className="pw-ref">
            <img src={urls.assetThumbnail(reference.id)} alt="" />
            Follows the reference photo
          </span>
        ) : null}
        {note ? <span className="pw-note">{note}</span> : null}
      </span>
    </button>
  )
}

/** A well with no picture: a dashed frame, one sentence and the ways to fill it. A backdrop waits for the product picture, and says so. */
function EmptyWell({ well, productId, media, reference, waiting, working, onOpen }: WellProps) {
  const note = waitingNote(waiting, working)
  return (
    <div className={cx('pw', 'pw-empty', 'pw-' + well)} data-well={well} data-empty="">
      <div className="pw-frame">
        <p className="pw-sentence">{emptyWellLine(well, media)}</p>
        {wellOpen(well, media) ? (
          <div className="pw-actions">
            <Button
              variant="primary"
              size="sm"
              icon="spark"
              data-well-focus={wellKey(productId, well)}
              onClick={() => onOpen(well)}
            >
              Generate
            </Button>
            <Button size="sm" variant="secondary" icon="upload" onClick={() => onOpen(well, 'library')}>
              Upload
            </Button>
            <Button size="sm" variant="secondary" onClick={() => onOpen(well, 'library')}>
              Choose from library
            </Button>
          </div>
        ) : (
          <div className="pw-actions">
            <Button
              size="sm"
              variant="secondary"
              data-well-focus={wellKey(productId, well)}
              onClick={() => onOpen('product')}
            >
              Make the product picture
            </Button>
          </div>
        )}
      </div>
      <span className="pw-cap">
        <span className="pw-line">
          <b>{WELL_CAPTION[well]}</b>
        </span>
        {well === 'product' && reference ? (
          <span className="pw-ref">
            <img src={urls.assetThumbnail(reference.id)} alt="" />
            Follows the reference photo
          </span>
        ) : null}
        {note ? <span className="pw-note">{note}</span> : null}
      </span>
    </div>
  )
}

/** A well whose picture is still being read: it holds its place, so the block does not show "no picture" for a moment. */
function PendingWell({ well }: { well: Well }) {
  return (
    <div className={cx('pw', 'pw-' + well)} data-well={well} aria-busy="true">
      <span className="pw-art pw-art-pending" />
      <span className="pw-cap">
        <span className="pw-line">
          <b>{WELL_CAPTION[well]}</b>
        </span>
      </span>
    </div>
  )
}

interface ProductBlockProps {
  campaignId: string
  productId: string
  name: string
  media: ProductMedia | undefined
  waiting: ReadonlyMap<string, number>
  making: ReadonlySet<string>
  onOpen: (productId: string, well: Well, tab?: HeroTab) => void
  /** Called after the product picture was replaced from the card, so the screen reads the campaign again. */
  onChanged: () => void
  /** How many reads of the campaign have ended, with an answer or a failure. */
  settled: number
  /** The product whose flat picture is being split now, what came of the last split, and the way to ask for one. */
  splitting: string | undefined
  split: SplitResult | undefined
  onSplit: (productId: string) => void
  /** Whether a photograph can be sent to Photoroom, and the separations of this campaign's products with it. */
  photoroom: PhotoroomReadiness
  /** How many things the campaign's brief still needs, which the line under the Photoroom button says a backdrop needs none of. */
  briefProblems: number
  separation: PhotoroomSeparation
  onSeparated: (productId: string, job: Job) => void
}

/**
 * What a split that did not work says, under the flat picture: the studio's own sentence, and that nothing changed. When the studio refused to cut
 * the product out itself, the notice offers the way through Photoroom; the line that says where the photograph would go stands once, under the
 * row of buttons.
 */
function SplitWhy({ split, offer }: { split: Exclude<SplitResult, { kind: 'done' }>; offer?: ReactNode }) {
  const refused = split.kind === 'refused'
  return (
    <>
      <Notice tone="hold" title={refused ? CANNOT_SEPARATE : SPLIT_FAILED_TITLE} action={refused ? offer : undefined}>
        {split.message}
      </Notice>
    </>
  )
}

/**
 * One product and its two pictures: the product alone and the backdrop behind it, side by side, each its own layer in every creative. A product
 * that holds one flat picture shows it across both places, with the two ways to make the layers.
 */
function ProductBlock({
  campaignId,
  productId,
  name,
  media,
  waiting,
  making,
  onOpen,
  onChanged,
  settled,
  splitting,
  split,
  onSplit,
  photoroom,
  briefProblems,
  separation,
  onSeparated
}: ProductBlockProps) {
  const set = pictureSetOf(media)
  const reference = useAssetsById([media?.referenceAssetId]).get(media?.referenceAssetId ?? '')
  const assets = useAssetsById([media?.productAssetId, media?.backdropAssetId, media?.heroAssetId])
  const flat = set === 'flat' ? assets.get(media?.heroAssetId ?? '') : undefined
  const hero = assets.get(media?.heroAssetId ?? '')
  const again =
    set === 'layers' &&
    cutOutAgainOffered(media, assets.get(media?.productAssetId ?? '') ?? undefined, hero ?? undefined)
  const layers = layersLine(media)
  const mine = split?.productId === productId ? split : undefined
  const standIn = !!flat && isStandIn(flat)
  const card = separation.cards[productId]
  const startError = separation.error?.productId === productId && !card ? separation.error.message : undefined
  const starting = separation.starting === productId
  const photoroomBusy = splitting !== undefined || separation.starting !== undefined || separating(card)
  const focusedFor = useRef<SplitResult | undefined>(undefined)
  useEffect(() => {
    if (mine?.kind !== 'done' || set !== 'layers' || focusedFor.current === mine) return
    const active = document.activeElement
    if (active && active !== document.body) {
      focusedFor.current = mine
      return
    }
    const el = document.querySelector<HTMLElement>('[data-well-focus="' + wellKey(productId, 'product') + '"]')
    if (!el) return
    focusedFor.current = mine
    el.focus()
  })
  const open = (well: Well, tab?: HeroTab) => onOpen(productId, well, tab)
  const wellProps = (well: Well): WellProps => {
    const asset = assets.get(wellAssetId(media, well) ?? '')
    return {
      well,
      productId,
      name,
      media,
      asset,
      plain: well === 'backdrop' && !!asset && isPlainBackdrop(asset),
      reference: well === 'product' ? reference : undefined,
      waiting: waiting.get(wellKey(productId, well)) ?? 0,
      working: making.has(wellKey(productId, well)),
      onOpen: open
    }
  }
  return (
    <section className="pb" data-product={productId} data-set={set} aria-label={name}>
      <header className="pb-head">
        <h3 className="pb-name">{name}</h3>
        {layers ? <span className="pb-layers">{layers}</span> : null}
      </header>
      {mine?.kind === 'done' && set === 'layers' ? (
        <Notice tone="note" icon="check" title={mine.title ?? SPLIT_DONE_TITLE}>
          {[mine.line, reviewAgainLine(mine.creatives)].filter(Boolean).join(' ')}
        </Notice>
      ) : null}
      {set === 'flat' ? (
        <div className="pb-flat" data-flat="">
          <span className="pw-art pw-art-flat">
            {flat ? <img src={urls.assetOriginal(flat.id)} alt="" decoding="async" /> : null}
          </span>
          <div className="pb-flat-text">
            <span className="pw-line">
              <b>{FLAT_TITLE}</b>
              {standIn ? <StatusBadge status="warning" label="Stand-in" /> : null}
            </span>
            <p>{FLAT_NOTE}</p>
            <div className="pw-actions">
              <Button
                variant="primary"
                size="sm"
                icon="layers"
                loading={splitting === productId}
                disabled={photoroomBusy}
                onClick={() => onSplit(productId)}
              >
                Split into two layers
              </Button>
              <PhotoroomSeparateButton
                state={photoroom.state}
                read={photoroom.read}
                standIn={standIn}
                busy={starting}
                disabled={photoroomBusy}
                onClick={() => separation.start(productId)}
              />
              <Button
                variant="secondary"
                size="sm"
                data-well-focus={wellKey(productId, 'product')}
                disabled={splitting === productId || starting || separating(card)}
                onClick={() => open('product')}
              >
                Make the product picture
              </Button>
              <Button
                variant="secondary"
                size="sm"
                data-well-focus={wellKey(productId, 'backdrop')}
                disabled={splitting === productId || starting || separating(card)}
                onClick={() => open('backdrop')}
              >
                Make a backdrop
              </Button>
            </div>
            <PhotoroomSeparateLine
              state={photoroom.state}
              read={photoroom.read}
              backdropBy={photoroom.backdropBy}
              briefProblems={briefProblems}
              standIn={standIn}
              onRetry={photoroom.retry}
            />
            {card ? (
              <JobProgress
                key={card.jobId}
                jobId={card.jobId}
                {...separationTitles(card.again, name)}
                cancellable={false}
                variant="card"
                onFinished={(job) => onSeparated(productId, job)}
                onDismiss={() => separation.dismiss(productId)}
              />
            ) : null}
            {startError ? (
              <Notice tone="hold" title={PHOTOROOM_WORDS.notSeparated}>
                {startError}
              </Notice>
            ) : null}
            {mine && mine.kind !== 'done' ? (
              <SplitWhy
                split={mine}
                offer={
                  separateStartable(photoroom.state, standIn, photoroom.read) ? (
                    <PhotoroomSeparateButton
                      state={photoroom.state}
                      read={photoroom.read}
                      standIn={standIn}
                      busy={starting}
                      disabled={photoroomBusy}
                      onClick={() => separation.start(productId)}
                    />
                  ) : undefined
                }
              />
            ) : null}
          </div>
        </div>
      ) : (
        <div className="pb-wells">
          {(['product', 'backdrop'] as const).map((well) => {
            const p = wellProps(well)
            if (p.asset) return <FilledWell key={well} {...p} asset={p.asset} />
            return wellAssetId(media, well) && p.asset === undefined ? (
              <PendingWell key={well} well={well} />
            ) : (
              <EmptyWell key={well} {...p} />
            )
          })}
          <ProductPieces
            campaignId={campaignId}
            productId={productId}
            productName={name}
            product={assets.get(media?.productAssetId ?? '')}
            settled={settled}
            onChanged={onChanged}
          />
          <span className="pb-join" aria-hidden="true" />
        </div>
      )}
      {again ? (
        <PhotoroomAgain
          state={photoroom.state}
          read={photoroom.read}
          backdropBy={photoroom.backdropBy}
          briefProblems={briefProblems}
          busy={starting}
          disabled={photoroomBusy}
          onClick={() => separation.start(productId, true)}
          onRetry={photoroom.retry}
        />
      ) : null}
      {set === 'layers' && card ? (
        <JobProgress
          key={card.jobId}
          jobId={card.jobId}
          {...separationTitles(card.again, name)}
          cancellable={false}
          variant="card"
          onFinished={(job) => onSeparated(productId, job)}
          onDismiss={() => separation.dismiss(productId)}
        />
      ) : null}
      {set === 'layers' && startError ? (
        <Notice tone="hold" title={PHOTOROOM_WORDS.notCutAgain}>
          {startError}
        </Notice>
      ) : null}
    </section>
  )
}

/** One job of the history: what it was, when and how it ended; its steps open in place. */
function HistoryRow({ job, productName }: { job: JobSummary; productName: (id: string) => string }) {
  const [open, setOpen] = useState(false)
  const duration = jobDuration(job)
  const live = job.status === 'running' || job.status === 'queued'
  const product = typeof job.request?.productId === 'string' ? job.request.productId : ''
  const title =
    job.kind === 'generateHero' ? pictureJobTitle(job.request, productName(product)) : jobLabel(job, productName)
  const secondary = [
    dayAndTime(job.startedAt ?? job.createdAt),
    duration ?? (live ? 'Still running' : undefined),
    jobOutcome(job)
  ]
    .filter(Boolean)
    .join(' \u00b7 ')
  return (
    <div className="gn-hrow" data-job={job.id} data-kind={job.kind} data-status={job.status}>
      <Disclosure
        title={title}
        secondary={secondary}
        trailing={<StatusBadge status={jobBadge(job.status)} label={jobStatusLabel(job.status)} />}
        open={open}
        onOpenChange={setOpen}
      >
        {open ? (
          <JobProgress key={job.id} jobId={job.id} title={title} variant="details" className="gn-replay" />
        ) : null}
      </Disclosure>
    </div>
  )
}

function PicturesScreen() {
  const { view, reload, campaignSettled } = useCampaignFrame()
  const campaign = view.campaign
  const campaignId = campaign.id
  const products = campaign.brief.products
  const productIds = useMemo(() => products.map((p) => p.id), [products])
  const productName = (id: string) => products.find((p) => p.id === id)?.name ?? ''

  const [params, setParams] = useSearchParams()
  const navigate = useNavigate()
  const location = useLocation()
  const sheet = sheetOf(params, productIds)
  const pushed = (location.state as { sheet?: boolean } | null)?.sheet === true

  const jobs = useLoad((signal) => whenMissing(listJobs(campaignId, { signal }), []), [campaignId])
  const [round, setRound] = useState(0)
  const changed = () => {
    reload()
    setRound((n) => n + 1)
  }
  const splitter = useSplit(campaignId, changed)
  const photoroom = usePhotoroom()
  const separation = usePhotoroomSeparation(campaignId, jobs.data, jobs.reload)
  // A separation job ended: the card keeps its sentence when it failed, and a success is told in the notice of the split.
  const separated = async (productId: string, job: Job) => {
    separation.finish(productId)
    jobs.reload()
    const done = await separatedNotice(job)
    if (!done) return
    splitter.show(done)
    separation.dismiss(productId)
    changed()
  }
  const [allJobs, setAllJobs] = useState(false)
  const waiting = useLoad(
    (signal) => loadAllAssets({ brandId: campaign.brandId, campaignId, status: 'candidate' }, signal),
    [campaign.brandId, campaignId, round]
  )
  // Pictures waiting to be looked at, by product and by the well they would fill.
  const waitingBy = useMemo(() => {
    const by = new Map<string, number>()
    for (const a of waiting.data ?? []) {
      const well = wellOfCandidate(a)
      if (a.productId && well !== 'flat')
        by.set(wellKey(a.productId, well), (by.get(wellKey(a.productId, well)) ?? 0) + 1)
    }
    return by
  }, [waiting.data])
  const making = useMemo(() => {
    const out = new Set<string>()
    for (const j of jobs.data ?? []) {
      if (j.kind !== 'generateHero' || (j.status !== 'running' && j.status !== 'queued')) continue
      for (const well of ['product', 'backdrop'] as const)
        if (jobHasPurpose(j.request, wellPurpose(well))) out.add(wellKey(String(j.request?.productId ?? ''), well))
    }
    return out
  }, [jobs.data])

  const open = (productId: string, well: Well, tab: HeroTab = 'generate') =>
    setParams({ product: productId, well, ...(tab === 'library' ? { tab } : {}) }, { state: { sheet: true } })
  const close = () => (pushed ? navigate(-1) : setParams({}, { replace: true }))
  const setTab = (tab: HeroTab) =>
    sheet &&
    setParams(
      { product: sheet.productId, well: sheet.well, ...(tab === 'library' ? { tab } : {}) },
      { replace: true, state: { sheet: true } }
    )
  const setWell = (well: Well) =>
    sheet && setParams({ product: sheet.productId, well }, { replace: true, state: { sheet: true } })

  // The sheet keeps its last product while it closes, so nothing jumps.
  const last = useRef<SheetTarget | undefined>(sheet)
  useEffect(() => {
    if (sheet) last.current = sheet
  }, [sheet])
  const shown = sheet ?? last.current
  const shownProduct = products.find((p) => p.id === shown?.productId)

  // When a sheet closes the keyboard focus goes back to the well it was opened from. The well may be a different control by then (an empty well
  // that was filled), so the focus waits for the screen to show it.
  const returnTo = useRef<string | undefined>(undefined)
  const sheetKey = sheet ? wellKey(sheet.productId, sheet.well) : undefined
  useEffect(() => {
    if (sheetKey) returnTo.current = sheetKey
  }, [sheetKey])
  useEffect(() => {
    if (sheetKey || !returnTo.current) return
    const found = Array.from(document.querySelectorAll<HTMLElement>('[data-well-focus]')).find(
      (el) => el.dataset.wellFocus === returnTo.current
    )
    if (!found) return
    returnTo.current = undefined
    found.focus()
  })

  return (
    <div className="hp">
      <PageHeader title="Product pictures" />

      {products.length === 0 ? (
        <EmptyState
          frame="plain"
          title="No products yet"
          action={
            <Link className={buttonClass({ variant: 'secondary' })} to={stepPath(campaignId, 'brief')}>
              Open the brief
            </Link>
          }
        />
      ) : (
        <div className="pb-list">
          {products.map((p) => (
            <ProductBlock
              key={p.id}
              campaignId={campaignId}
              productId={p.id}
              name={p.name || 'Untitled product'}
              media={campaign.media[p.id]}
              waiting={waitingBy}
              making={making}
              onOpen={open}
              onChanged={changed}
              settled={campaignSettled}
              splitting={splitter.busy}
              split={splitter.result}
              onSplit={splitter.split}
              photoroom={photoroom}
              briefProblems={view.briefProblems.length}
              separation={separation}
              onSeparated={(id, job) => void separated(id, job)}
            />
          ))}
        </div>
      )}

      {(jobs.data ?? []).length > 0 ? (
        <GroupedList header="History" className="hp-history">
          {(allJobs ? (jobs.data ?? []) : (jobs.data ?? []).slice(0, HISTORY_SHOWN)).map((j) => (
            <HistoryRow key={j.id} job={j} productName={productName} />
          ))}
          {!allJobs && (jobs.data ?? []).length > HISTORY_SHOWN ? (
            <ListRow
              className="hp-more"
              title={'Show all ' + (jobs.data ?? []).length}
              onClick={() => setAllJobs(true)}
            />
          ) : null}
        </GroupedList>
      ) : null}

      {shown && shownProduct ? (
        <HeroSheet
          open={sheet !== undefined}
          campaign={campaign}
          productId={shownProduct.id}
          productName={shownProduct.name || 'Untitled product'}
          well={shown.well}
          tab={shown.tab}
          onTab={setTab}
          onWell={setWell}
          onClose={close}
          onChanged={() => {
            reload()
            setRound((n) => n + 1)
          }}
          onJobEnded={() => {
            jobs.reload()
            setRound((n) => n + 1)
          }}
        />
      ) : null}
    </div>
  )
}

/** The Product pictures screen of one campaign: one block per product with its product picture and its backdrop, and a sheet to make or choose each. */
export function GenerationRoute() {
  const { campaignId = '' } = useParams()
  return (
    <CampaignFrame campaignId={campaignId} active="assets">
      <PicturesScreen />
    </CampaignFrame>
  )
}
