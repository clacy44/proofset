import { useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { buildDocuments } from '../../api/documents'
import { urls } from '../../api/http'
import type { CampaignView, Format, Matrix, Product } from '../../api/types'
import { useCampaignFrame, useOffersCreate } from '../../app/CampaignFrame'
import { creativeStateOfCell } from '../../shared/creativeState'
import { errorText } from '../../shared/errors'
import type { SaveResult } from '../../app/leaveGuard'
import { languageName } from '../../shared/languages'
import { downloadFile } from '../../shared/ServerFile'
import { StateBadge } from '../../shared/StateBadge'
import { plural } from '../../shared/text'
import {
  Button,
  buttonClass,
  EmptyState,
  FRAME_PAD,
  MenuButton,
  Notice,
  ProofFrame,
  SegmentedControl,
  Spinner,
  StatusBadge,
  Tabs,
  useToast
} from '../../ui'
import { createDoes, finishBriefFirst } from '../../jobs/createFlow'
import { NoPictureSheet, ProductionCard, ProductionRefusal } from '../../jobs/Production'
import { MatrixDesign } from '../../design/MatrixDesign'
import {
  cellsBySize,
  cellsThatDoNotFit,
  cellsToCreate,
  createSummary,
  downloadStem,
  languageControl,
  madeCount,
  shownLocale,
  shownProduct
} from './creativesPaneModel'
import type { ReviewedCell } from './matrixModel'
import { fitWithin, pickScale, renderSrc } from './render'
import { useCreateProduction } from './useCreateProduction'
import { editorPath, picturesPath, reviewPath } from '../../shared/paths'
import './creatives-pane.css'

const BOX_W = 300
const BOX_H = 230

const TILE_MIN = 176

/** What is under a preview that has no creative: nothing to be in a state yet, so it says what is missing. */
function MissingMark({ cell }: { cell: ReviewedCell | undefined }) {
  return cell?.failure ? (
    <StatusBadge status="blocked" label="Does not fit" />
  ) : (
    <StatusBadge status="draft" label="Not created" />
  )
}

type PaneMatrix = Omit<Matrix, 'cells'> & { cells: ReviewedCell[] }

export interface CreativesPaneProps {
  view: CampaignView
  matrix: PaneMatrix | undefined
  /** The creatives are being fetched. */
  loading: boolean
  /**
   * Called when "Create creatives" is pressed, before anything starts: the production reads the brief the studio holds, so the page saves a
   * pending edit first. Resolves how that went (see saveOutcome); when it did not work nothing starts and nothing new is said, because the
   * brief form shows its own problem.
   */
  onBeforeCreate?: () => Promise<SaveResult>
}

/** The creatives that do not fit their size, each with the studio's reason. */
function DoNotFit({
  cells,
  formats,
  products
}: {
  cells: ReviewedCell[]
  formats: Map<string, Format>
  products: Product[]
}) {
  const name = (id: string) => products.find((p) => p.id === id)?.name ?? id
  return (
    <Notice
      tone="hold"
      title={plural(cells.length, 'creative') + (cells.length === 1 ? ' does' : ' do') + ' not fit its size'}
    >
      The design could not lay these out. Each shows the reason the studio gave.
      <details className="mx-failures" open={cells.length <= 8}>
        <summary>Show the reasons</summary>
        <ul>
          {cells.map((c) => (
            <li key={c.key}>
              <span className="mx-fkey">
                {name(c.productId)}, {formats.get(c.formatId)?.name ?? c.formatId}, {languageName(c.locale)}
              </span>{' '}
              {c.failure?.reason}
            </li>
          ))}
        </ul>
      </details>
    </Notice>
  )
}

/** The creatives of one product, in one language, as the server renders them: a wall of every size, where they are seen and created. */
export function CreativesPane({ view, matrix, loading, onBeforeCreate }: CreativesPaneProps) {
  const { reload } = useCampaignFrame()
  const toast = useToast()
  const navigate = useNavigate()
  const campaignId = view.campaign.id
  const products = view.campaign.brief.products
  const [productPick, setProductPick] = useState('')
  const [localePick, setLocalePick] = useState('')
  const [building, setBuilding] = useState(false)
  const [problem, setProblem] = useState<string>()
  const create = useCreateProduction({ view, reload, ready: matrix !== undefined, beforeStart: onBeforeCreate })
  const { production } = create

  const made = madeCount(matrix)
  const problems = view.briefProblems.length
  const noHero = products.filter((p) => view.heroes[p.id] === 'none')
  const noPictures = noHero.length === products.length
  const toCreate = cellsToCreate(matrix?.cells ?? [])
  const doNotFit = cellsThatDoNotFit(matrix?.cells ?? [])

  // "Create creatives" is one flow, run here: the pane's button, or the step band's from another page, starts it (ruling G1).
  const startsHere = createDoes({ at: 'pane', campaignId, documents: made, problems, noPictures })
  // While this pane offers a button for it, the band above does not show a second one.
  useOffersCreate(products.length > 0 && (startsHere.does !== 'hide' || (made > 0 && toCreate.length > 0)))

  const productId = shownProduct(
    products.map((p) => p.id),
    productPick
  )
  const locale = shownLocale(matrix?.locales ?? [], localePick)
  const bySize = useMemo(() => cellsBySize(matrix?.cells ?? [], productId, locale), [matrix, productId, locale])
  const sizes = (matrix?.formats ?? []).filter((f) => view.campaign.formatIds.includes(f.id))

  const createMissing = async () => {
    setBuilding(true)
    setProblem(undefined)
    try {
      const out = await buildDocuments(campaignId, { mode: 'missing' })
      toast.show({
        tone: out.failed.length > 0 ? 'error' : 'success',
        message:
          plural(out.built.length, 'creative') +
          ' created' +
          (out.failed.length > 0
            ? '; ' + out.failed.length + ' could not be laid out. The reason is shown on each one.'
            : '.')
      })
    } catch (e) {
      setProblem(errorText(e)) // the studio's sentence, beside the button that was pressed
    } finally {
      setBuilding(false)
      reload()
    }
  }

  if (loading && !matrix) {
    return (
      <div className="frame-wait">
        <Spinner size={22} label="Loading the creatives" />
      </div>
    )
  }

  if (products.length === 0 || !matrix) {
    return (
      <EmptyState title="Nothing to show yet" action={undefined}>
        Add at least two products and one size in the brief.
      </EmptyState>
    )
  }

  const formats = new Map(matrix.formats.map((f) => [f.id, f]))
  const noPicture = noHero.length > 0
  const design = (
    <MatrixDesign
      campaign={view.campaign}
      briefOpen={problems > 0}
      formats={matrix.formats}
      productId={productId}
      locale={locale || (view.locales[0] ?? '')}
      production={production}
      onlyWithNote={made === 0}
    />
  )
  const card = (
    <>
      <ProductionCard
        production={production}
        campaignId={campaignId}
        standIns={create.standIns}
        ready={create.heroesRead}
        kept={view.counts.documents}
        focusOnStart={create.arrivedToStart}
      />
      {production.refusal && production.refusal.productIds === undefined ? (
        <ProductionRefusal refusal={production.refusal} focusOnStart={create.arrivedToStart} />
      ) : null}
      <NoPictureSheet
        open={create.asking}
        campaignId={campaignId}
        products={create.sheetProducts}
        busy={production.starting}
        providers={create.providers}
        onGenerate={create.generateNow}
        onStandIn={create.useStandIn}
        onCancel={create.cancelSheet}
      />
    </>
  )

  if (made === 0) {
    return (
      <div className="cr">
        {design}
        {card}
        {production.running ? null : create.waiting ? (
          <div className="frame-wait">
            <Spinner size={22} label="Loading the creatives" />
          </div>
        ) : (
          <EmptyState
            title="No creatives yet"
            action={
              startsHere.does === 'blocked' ? (
                <Button variant="primary" disabled title={startsHere.reason} onClick={() => undefined}>
                  Create creatives
                </Button>
              ) : noPictures ? (
                <Link className={buttonClass({ variant: 'primary' })} to={picturesPath(campaignId)}>
                  Add pictures
                </Link>
              ) : (
                <Button variant="primary" loading={create.starting} onClick={create.press}>
                  Create creatives
                </Button>
              )
            }
          >
            {problems > 0
              ? finishBriefFirst(problems)
              : noPictures
                ? 'Add a picture for each product first.'
                : noPicture
                  ? plural(noHero.length, 'product') + (noHero.length === 1 ? ' has' : ' have') + ' no picture yet.'
                  : createSummary(
                      view.counts.expected,
                      products.length,
                      view.campaign.formatIds.length,
                      view.locales.length
                    )}
          </EmptyState>
        )}
        {doNotFit.length > 0 ? <DoNotFit cells={doNotFit} formats={formats} products={matrix.products} /> : null}
      </div>
    )
  }

  const dpr = typeof window === 'undefined' ? 1 : window.devicePixelRatio || 1
  const control = languageControl(matrix.locales.length)
  const languages = matrix.locales.map((l) => ({ value: l, label: languageName(l) }))

  return (
    <div className="cr">
      {design}
      {card}
      {doNotFit.length > 0 ? <DoNotFit cells={doNotFit} formats={formats} products={matrix.products} /> : null}
      {toCreate.length > 0 ? (
        <Notice
          tone="note"
          title={plural(toCreate.length, 'creative') + (toCreate.length === 1 ? ' is' : ' are') + ' not created yet'}
          action={
            <Button
              size="sm"
              variant="primary"
              loading={building}
              disabled={problems > 0}
              onClick={() => void createMissing()}
            >
              Create missing
            </Button>
          }
        >
          {problems > 0 ? 'Finish the brief first.' : undefined}
        </Notice>
      ) : null}
      {problem ? (
        <p className="inline-problem" role="alert">
          {problem}
        </p>
      ) : null}
      <div className="cr-bar">
        <Tabs
          label="Product"
          tone="ui"
          value={productId}
          options={products.map((p, i) => ({ value: p.id, label: p.name.trim() || 'Product ' + (i + 1) }))}
          onChange={setProductPick}
        />
        {control === 'segments' ? (
          <SegmentedControl label="Language" size="sm" value={locale} options={languages} onChange={setLocalePick} />
        ) : null}
        {control === 'menu' ? (
          <MenuButton
            label={languageName(locale) + ', choose the language'}
            trigger="button"
            align="end"
            items={languages.map((l) => ({
              label: l.label,
              checked: l.value === locale,
              onSelect: () => setLocalePick(l.value)
            }))}
          >
            {languageName(locale)}
          </MenuButton>
        ) : null}
      </div>
      <p className="cr-lead">
        {plural([...bySize.values()].filter((c) => c.exists).length, 'creative')} in {languageName(locale)}
      </p>
      <div className="cr-wall">
        {sizes.map((f) => {
          const c = bySize.get(f.id)
          const box = fitWithin(f.width / f.height, BOX_W, BOX_H)
          const state = c ? creativeStateOfCell(c) : undefined
          const ref = c ? { campaignId, productId: c.productId, formatId: c.formatId, locale: c.locale } : undefined
          const frame = (
            <ProofFrame
              aspect={f.width / f.height}
              artWidth={box.width}
              ghost={!c?.exists}
              ghostLabel={c?.failure ? 'Does not fit' : 'Not created'}
              ghostAction={c?.failure ? <small className="cr-why">{c.failure.reason}</small> : undefined}
              slug={
                <span className="cr-cap">
                  <b>{f.name}</b>
                  <span>
                    <i className="mono">
                      {f.width} &times; {f.height}
                    </i>
                    {state ? <StateBadge state={state} /> : <MissingMark cell={c} />}
                  </span>
                </span>
              }
            >
              {c?.exists && ref ? (
                <img
                  alt={f.name + ' creative'}
                  loading="lazy"
                  src={renderSrc(ref, pickScale(f.width, box.width, dpr), c.revision)}
                  style={{ width: '100%', height: '100%', objectFit: 'contain', display: 'block' }}
                />
              ) : null}
            </ProofFrame>
          )
          return (
            <div key={f.id} className="cr-tile" style={{ width: Math.max(box.width + 24, TILE_MIN) }}>
              {c?.exists && ref ? (
                // A creative that exists is a link to its editor; its menu is a sibling of the link, not inside it (a link holds no button).
                <div className="cr-live" style={{ width: box.width + 2 * FRAME_PAD }}>
                  <Link
                    className="cr-open"
                    to={editorPath(campaignId, c)}
                    aria-label={'Open ' + f.name + ' in the editor'}
                  >
                    {frame}
                  </Link>
                  <MenuButton
                    className="cr-menu"
                    label={'More for ' + f.name}
                    items={[
                      {
                        label: 'Open in review',
                        icon: 'eye',
                        onSelect: () => void navigate(reviewPath(campaignId, c.key))
                      },
                      {
                        label: 'Download PNG',
                        icon: 'down',
                        onSelect: () => void downloadFile(urls.download(ref, 'png'), downloadStem(c, 'png'), setProblem)
                      },
                      {
                        label: 'Download JPEG',
                        icon: 'down',
                        onSelect: () =>
                          void downloadFile(urls.download(ref, 'jpeg'), downloadStem(c, 'jpg'), setProblem)
                      }
                    ]}
                  />
                </div>
              ) : (
                frame
              )}
            </div>
          )
        })}
      </div>
    </div>
  )
}
