import { useMemo, useState, type KeyboardEvent } from 'react'
import { Link, useParams, useSearchParams } from 'react-router'
import { reviewCampaign } from '../api/reviews'
import { CampaignFrame, stepPath, useCampaignFrame } from '../app/CampaignFrame'
import { CREATIVE_STATES, type CreativeStateKey } from '../shared/creativeState'
import { errorText } from '../shared/errors'
import { plural } from '../shared/text'
import { languageName } from '../shared/languages'
import {
  Button,
  buttonClass,
  ConfirmSheet,
  EmptyState,
  MenuButton,
  Notice,
  PageHeader,
  Panel,
  SegmentedControl,
  Spinner,
  useToast,
  type Choice
} from '../ui'
import { approveOneByOne, type BulkApproveResult } from './approvals'
import {
  applyFilter,
  approvable,
  buildRows,
  countBy,
  FILTER_STATES,
  nextToApprove,
  reviewButton,
  tallyStates,
  type ReviewFilter
} from './reviewModel'
import { groupByProduct, groupCounts, missingNote, sharedReasons, shortReason, tallyResults } from './outcomeWords'
import { Detail } from './ReviewDetail'
import { InlineProblem } from './ReviewParts'
import { Row } from './ReviewRow'
import './review.css'

type Busy = 'all' | 'again' | undefined
type Segment = 'all' | CreativeStateKey

/** What the empty list says, by what was asked for. */
function nothingHere(filter: ReviewFilter): string {
  switch (filter.state) {
    case 'toFix':
      return 'Nothing to fix.'
    case 'toLookAt':
      return 'Nothing to look at.'
    case 'ready':
      return 'None are ready.'
    case 'approved':
      return 'None approved yet.'
    default:
      return 'No creative matches.'
  }
}

function ReviewScreen() {
  const { view, matrix, reload, reviewOf: lookup } = useCampaignFrame()
  const toast = useToast()
  const campaignId = view.campaign.id
  const [params, setParams] = useSearchParams()
  const [reviewProblem, setReviewProblem] = useState<{ mode: 'all' | 'again'; text: string }>()
  const rows = useMemo(() => (matrix ? buildRows(matrix.cells, lookup) : []), [matrix, lookup])
  const [filter, setFilter] = useState<ReviewFilter>({})
  const [busy, setBusy] = useState<Busy>()
  const [confirm, setConfirm] = useState(false)
  const [bulkBusy, setBulkBusy] = useState<{ done: number; total: number }>()
  const [bulk, setBulk] = useState<BulkApproveResult>()
  const [arrived, setArrived] = useState<string>()
  const selectedKey = params.get('creative') ?? undefined

  const formats = useMemo(() => new Map((matrix?.formats ?? []).map((f) => [f.id, f])), [matrix])
  const products = useMemo(() => new Map((matrix?.products ?? []).map((p) => [p.id, p])), [matrix])
  const shown = useMemo(() => applyFilter(rows, filter), [rows, filter])
  /** The creatives of the chosen product and language: the segments count these, so a segment says what choosing it shows. */
  const scoped = useMemo(() => applyFilter(rows, { ...filter, state: undefined }), [rows, filter])
  const tally = useMemo(() => tallyStates(scoped), [scoped])
  const productCounts = useMemo(
    () => countBy(applyFilter(rows, { ...filter, productId: undefined }), (r) => r.cell.productId),
    [rows, filter]
  )
  const localeCounts = useMemo(
    () => countBy(applyFilter(rows, { ...filter, locale: undefined }), (r) => r.cell.locale),
    [rows, filter]
  )
  /** What "Approve all ready" approves: the Ready creatives of what is shown, so the number on the button is the number a person sees. */
  const toApprove = useMemo(() => approvable(shown), [shown])
  const reviewAction = useMemo(() => reviewButton(rows), [rows])
  const selected = rows.find((r) => r.cell.key === selectedKey)
  const allTally = useMemo(() => tallyStates(rows), [rows])

  const select = (key: string | undefined) =>
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev)
        if (key) next.set('creative', key)
        else next.delete('creative')
        return next
      },
      { replace: true }
    )

  const review = async (mode: Exclude<Busy, undefined>) => {
    setBusy(mode)
    setReviewProblem(undefined)
    try {
      const out = await reviewCampaign(campaignId, mode === 'again' ? { keys: reviewAction.keys } : {})
      toast.show({
        tone: 'success',
        message:
          'Reviewed ' +
          plural(out.results.length, 'creative') +
          (out.results.length > 0 ? ': ' + tallyResults(out.results) + '.' : '.')
      })
    } catch (e) {
      setReviewProblem({ mode, text: errorText(e) })
    } finally {
      setBusy(undefined)
      reload()
    }
  }

  const approveAll = async () => {
    const targets = toApprove.map((r) => ({
      ref: { campaignId, productId: r.cell.productId, formatId: r.cell.formatId, locale: r.cell.locale },
      revision: r.cell.revision ?? 0
    }))
    setBulkBusy({ done: 0, total: targets.length })
    setBulk(undefined)
    const out = await approveOneByOne(targets, (done, total) => setBulkBusy({ done, total }))
    setBulkBusy(undefined)
    setConfirm(false)
    // Everything accepted is said once, in the toast; the studio's refusals stay on the page, by name, until dismissed.
    setBulk(out.refused.length > 0 ? out : undefined)
    toast.show({
      tone: out.refused.length > 0 ? 'error' : 'success',
      message:
        'Approved ' +
        out.approved.length +
        ' of ' +
        plural(targets.length, 'creative') +
        (out.refused.length > 0 ? '; the studio refused ' + out.refused.length + '.' : '.')
    })
    reload()
  }

  const onListKey = (e: KeyboardEvent<HTMLElement>) => {
    const keys = ['ArrowDown', 'ArrowUp', 'Home', 'End']
    if (!keys.includes(e.key)) return
    const buttons = [...e.currentTarget.querySelectorAll<HTMLButtonElement>('.rv-row')]
    const at = buttons.indexOf(document.activeElement as HTMLButtonElement)
    if (at < 0) return
    e.preventDefault()
    const to =
      e.key === 'Home'
        ? 0
        : e.key === 'End'
          ? buttons.length - 1
          : Math.max(0, Math.min(buttons.length - 1, at + (e.key === 'ArrowDown' ? 1 : -1)))
    buttons[to]?.focus()
  }

  if (!matrix) {
    return (
      <div className="frame-wait">
        <Spinner size={22} label="Loading the creatives" />
      </div>
    )
  }

  const created = rows.length
  const filtering = filter.state !== undefined || filter.productId !== undefined || filter.locale !== undefined
  const header = (
    <>
      <PageHeader
        title="Creative review"
        actions={
          <Button
            variant={reviewAction.primary ? 'primary' : 'secondary'}
            loading={busy === reviewAction.mode}
            disabled={created === 0 || busy !== undefined}
            onClick={() => void review(reviewAction.mode)}
          >
            {reviewAction.label}
          </Button>
        }
      />
      {reviewProblem ? <InlineProblem text={reviewProblem.text} block /> : null}
    </>
  )

  if (created === 0) {
    return (
      <div className="rv">
        {header}
        <EmptyState
          title="No creatives to review yet"
          action={
            <Link className={buttonClass({ variant: 'primary' })} to={stepPath(campaignId, 'brief')}>
              Go to the creatives
            </Link>
          }
        >
          Create the creatives first.
        </EmptyState>
      </div>
    )
  }

  const segments: Choice<Segment>[] = [
    { value: 'all', label: 'All', count: scoped.length },
    ...FILTER_STATES.map((s) => ({ value: s as Segment, label: CREATIVE_STATES[s].label, count: tally.counts[s] }))
  ]
  const productItems = [
    {
      label: 'All products (' + [...productCounts.values()].reduce((a, b) => a + b, 0) + ')',
      checked: filter.productId === undefined,
      onSelect: () => setFilter({ ...filter, productId: undefined })
    },
    ...(matrix.products ?? []).map((p) => ({
      label: (p.name || p.id) + ' (' + (productCounts.get(p.id) ?? 0) + ')',
      checked: filter.productId === p.id,
      onSelect: () => setFilter({ ...filter, productId: p.id })
    }))
  ]
  const localeItems = [
    {
      label: 'All languages (' + [...localeCounts.values()].reduce((a, b) => a + b, 0) + ')',
      checked: filter.locale === undefined,
      onSelect: () => setFilter({ ...filter, locale: undefined })
    },
    ...matrix.locales.map((l) => ({
      label: languageName(l) + ' (' + (localeCounts.get(l) ?? 0) + ')',
      checked: filter.locale === l,
      onSelect: () => setFilter({ ...filter, locale: l })
    }))
  ]
  const productWords =
    filter.productId === undefined ? 'All products' : (products.get(filter.productId)?.name ?? filter.productId)
  const localeWords = filter.locale === undefined ? 'All languages' : languageName(filter.locale)

  const note = missingNote(view.counts.expected, created)
  // The list is shown by product; "Approve and next" and the keyboard walk the creatives in the order they are drawn.
  const groups = groupByProduct(
    shown,
    (matrix.products ?? []).map((p) => p.id)
  )
  const ordered = groups.flatMap((g) => g.rows)
  const shared = sharedReasons(ordered)
  const sharedWords = new Set(shared.map((s) => s.words))
  const next = selected ? nextToApprove(ordered, selected.cell.key) : undefined
  const toLookAtLeft = tallyStates(shown).counts.toLookAt

  return (
    <div className="rv">
      <div className="rv-cols">
        <div className="rv-main">
          {header}

          <div className="rv-bar">
            <SegmentedControl<Segment>
              label="Creatives by state"
              size="sm"
              options={segments}
              value={filter.state ?? 'all'}
              onChange={(v) => setFilter({ ...filter, state: v === 'all' ? undefined : v })}
            />
            <div className="rv-menus">
              <MenuButton trigger="button" label={productWords + ', product'} items={productItems} align="end">
                <span className="rv-menu-words">{productWords}</span>
              </MenuButton>
              {matrix.locales.length > 1 ? (
                <MenuButton trigger="button" label={localeWords + ', language'} items={localeItems} align="end">
                  <span className="rv-menu-words">{localeWords}</span>
                </MenuButton>
              ) : null}
              <Button
                size="sm"
                variant="secondary"
                disabled={toApprove.length === 0 || bulkBusy !== undefined}
                title={toApprove.length === 0 ? 'No creative is Ready and waiting for approval.' : undefined}
                onClick={() => setConfirm(true)}
              >
                Approve all ready ({toApprove.length})
              </Button>
            </div>
          </div>
          {filtering ? (
            <p className="rv-note rv-showing">
              Showing {shown.length} of {created}
              <Button size="sm" variant="quiet" onClick={() => setFilter({})}>
                Show all
              </Button>
            </p>
          ) : null}
          {allTally.unknown > 0 ? (
            <p className="rv-note" aria-live="polite">
              Reading the review of {plural(allTally.unknown, 'creative')}.
            </p>
          ) : null}

          {bulk ? (
            <Notice
              tone="hold"
              icon="warn"
              title={
                'Approved ' +
                bulk.approved.length +
                ' of ' +
                plural(bulk.approved.length + bulk.refused.length, 'creative')
              }
              action={
                <Button size="sm" variant="quiet" onClick={() => setBulk(undefined)}>
                  Dismiss
                </Button>
              }
            >
              The studio refused {plural(bulk.refused.length, 'creative')}:
              <ul className="rv-refused">
                {bulk.refused.map((r) => {
                  const [productId = '', formatId = '', locale = ''] = r.key.split('/')
                  return (
                    <li key={r.key}>
                      <b>{products.get(productId)?.name ?? productId}</b> {formats.get(formatId)?.name ?? formatId},{' '}
                      {languageName(locale)}: {r.refusal.text}
                    </li>
                  )
                })}
              </ul>
            </Notice>
          ) : null}

          {shared.length > 0 ? (
            <ul className="rv-shared" aria-label="What the creatives shown have in common">
              {shared.map((s) => (
                <li key={s.words} data-state={s.state}>
                  <b>{plural(s.count, 'creative')}</b>
                  <span>{s.sentence ?? s.words}</span>
                </li>
              ))}
            </ul>
          ) : null}

          {shown.length === 0 ? (
            <Panel>
              <p className="rv-none">{nothingHere(filter)}</p>
            </Panel>
          ) : (
            <div className="rv-products" onKeyDown={onListKey}>
              {groups.map((g) => (
                <Panel
                  key={g.productId}
                  title={products.get(g.productId)?.name || g.productId}
                  padding="none"
                  action={
                    <span className="rv-product-counts">
                      {[plural(g.rows.length, 'creative'), groupCounts(g.tally)]
                        .filter((s) => s !== '')
                        .join(' \u00b7 ')}
                    </span>
                  }
                >
                  <ul className="rv-list" aria-label={products.get(g.productId)?.name || g.productId}>
                    {g.rows.map((r) => {
                      const words = shortReason(r)
                      return (
                        <Row
                          key={r.cell.key}
                          row={r}
                          format={formats.get(r.cell.formatId)}
                          campaignId={campaignId}
                          selected={r.cell.key === selectedKey}
                          reason={sharedWords.has(words) ? '' : words}
                          showLanguage={matrix.locales.length > 1}
                          onSelect={select}
                        />
                      )
                    })}
                  </ul>
                </Panel>
              ))}
            </div>
          )}
          {note ? <p className="rv-note">{note}</p> : null}
        </div>

        <div className="rv-side">
          {selected ? (
            <Detail
              key={selected.cell.key}
              row={selected}
              result={lookup(selected.cell.key)}
              format={formats.get(selected.cell.formatId)}
              product={products.get(selected.cell.productId)}
              campaignId={campaignId}
              next={next}
              arrived={arrived === selected.cell.key}
              onNext={(key) => {
                setArrived(key)
                select(key)
              }}
              onChanged={reload}
            />
          ) : (
            <Panel>
              <p className="rv-pick">Choose a creative to see its checks.</p>
            </Panel>
          )}
        </div>
      </div>

      <ConfirmSheet
        open={confirm}
        title={'Approve ' + plural(toApprove.length, 'creative') + '?'}
        busy={bulkBusy !== undefined}
        consequences={[
          { label: 'To approve', detail: String(toApprove.length) },
          ...(toLookAtLeft > 0 ? [{ label: 'Left to look at', detail: String(toLookAtLeft) }] : [])
        ]}
        safe={{ label: 'Cancel', onClick: () => setConfirm(false) }}
        primary={{
          label: 'Approve ' + plural(toApprove.length, 'creative'),
          onClick: () => void approveAll(),
          busy: bulkBusy !== undefined
        }}
      >
        <p>
          {bulkBusy ? 'Approving ' + bulkBusy.done + ' of ' + bulkBusy.total + '.' : 'Every check passed on these.'}
        </p>
      </ConfirmSheet>
    </div>
  )
}

/** The creative review of one campaign: every creative by its state, why it is in it, and the approvals. */
export function ReviewRoute() {
  const { campaignId = '' } = useParams()
  return (
    <CampaignFrame campaignId={campaignId} active="review">
      <ReviewScreen />
    </CampaignFrame>
  )
}
