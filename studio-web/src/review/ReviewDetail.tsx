import { useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { getDocument } from '../api/documents'
import { reviewDocument } from '../api/reviews'
import type { Format, Product } from '../api/types'
import { errorText } from '../shared/errors'
import { dayAndTime } from '../shared/text'
import { languageName } from '../shared/languages'
import { whenMissing } from '../shared/whenMissing'
import { StateBadge } from '../shared/StateBadge'
import { buttonClass, Spinner } from '../ui'
import { useLoad } from '../shared/useLoad'
import { layerLabel } from '../editor/layers/layerName'
import { renderSrc } from '../campaign-page/creatives/render'
import { ApprovalBar, type FixActions } from './ApprovalBar'
import { Outcomes } from './Outcomes'
import { stateKeyOf, type ReviewLookup, type ReviewRow } from './reviewModel'
import { editorPath, picturesPath } from '../shared/paths'
import { Dot, InlineProblem } from './ReviewParts'

interface DetailProps {
  row: ReviewRow
  /** The creative's stored review from the frame: undefined while the reviews are being read, null when there is none. */
  result: ReviewLookup
  format: Format | undefined
  product: Product | undefined
  campaignId: string
  /** The creative a person approves after this one, when there is one: "Approve and next" goes to it. */
  next: ReviewRow | undefined
  /** Approve and next was just pressed: the new panel's first button takes the keyboard focus. */
  arrived: boolean
  onNext: (key: string) => void
  onChanged: () => void
}

/** One creative: its picture and state, its checks by severity, and at the foot what can be done about it now. */
export function Detail({ row, result, format, product, campaignId, next, arrived, onNext, onChanged }: DetailProps) {
  const { cell } = row
  const navigate = useNavigate()
  const [problem, setProblem] = useState<string>()
  const ref = useMemo(
    () => ({ campaignId, productId: cell.productId, formatId: cell.formatId, locale: cell.locale }),
    [campaignId, cell.productId, cell.formatId, cell.locale]
  )
  const doc = useLoad(
    (signal) => whenMissing(getDocument(ref, { signal }), null),
    [campaignId, cell.key, cell.revision]
  )
  const layers = useMemo(
    () =>
      doc.data === undefined
        ? undefined
        : new Map((doc.data?.document.layers ?? []).map((l, _i, all) => [l.id, layerLabel(l, all)] as const)),
    [doc.data]
  )
  const state = stateKeyOf(row.state)

  const reviewNow = async () => {
    setProblem(undefined)
    try {
      await reviewDocument(ref)
    } catch (e) {
      setProblem(errorText(e)) // shown beside the button that was pressed
    }
    onChanged()
  }
  const openLayer = (layerId: string) =>
    navigate(editorPath(campaignId, cell) + '?layer=' + encodeURIComponent(layerId))
  const [busy, setBusy] = useState(false)
  const run = async () => {
    setBusy(true)
    try {
      await reviewNow()
    } finally {
      setBusy(false)
    }
  }
  const fix: FixActions = {
    layerName: (id) => layers?.get(id),
    onLayer: openLayer,
    pictureHref: picturesPath(campaignId, cell.productId),
    editorHref: editorPath(campaignId, cell)
  }

  const stale = result?.stale === true
  return (
    <aside className="rv-detail" aria-label="Selected creative" data-key={cell.key} data-state={row.state}>
      <div className="rv-detail-body scroll-thin">
        <div className="rv-prev">
          <img
            src={renderSrc(ref, 1, cell.revision)}
            alt={'Preview of ' + (product?.name ?? cell.productId) + ', ' + (format?.name ?? cell.formatId)}
          />
        </div>
        <div className="rv-detail-title">
          <div className="rv-detail-name">
            <h2>{product?.name || cell.productId}</h2>
            <Link className={buttonClass({ variant: 'secondary', size: 'sm' })} to={editorPath(campaignId, cell)}>
              Open in editor
            </Link>
          </div>
          <p>
            {state ? <StateBadge state={state} /> : null}
            <span>
              {format?.name ?? cell.formatId}
              <Dot />
              {languageName(cell.locale)}
              {format ? (
                <>
                  <Dot />
                  <span className="mono rv-dims">
                    {format.width} &times; {format.height}
                  </span>
                </>
              ) : null}
            </span>
          </p>
        </div>

        {result === undefined ? (
          <div className="frame-wait">
            <Spinner size={18} label="Reading the review" />
          </div>
        ) : result === null ? (
          <p className="rv-quiet">No checks yet.</p>
        ) : (
          <>
            <p className="rv-when">
              {stale ? 'Earlier review, ' + dayAndTime(result.reviewedAt) : 'Reviewed ' + dayAndTime(result.reviewedAt)}
              {stale ? null : (
                <>
                  <Dot />
                  <button type="button" className="linkbtn" onClick={() => void run()} disabled={busy}>
                    Review again
                  </button>
                </>
              )}
            </p>
            <Outcomes
              outcomes={result.outcomes}
              layers={layers}
              layerAction="Go to layer"
              onLayer={openLayer}
              earlier={stale}
              actOnBlocking={false}
            />
          </>
        )}
      </div>

      {problem ? <InlineProblem text={problem} /> : null}
      <ApprovalBar
        creative={ref}
        result={result}
        revision={cell.revision}
        approved={cell.approved}
        approvalStale={cell.approvalStale}
        staleReason={result?.staleReason}
        approval={result?.approval}
        onReview={reviewNow}
        onChanged={onChanged}
        fix={fix}
        onNext={next ? () => onNext(next.cell.key) : undefined}
        autoFocus={arrived}
      />
      {busy ? (
        <span className="sr-only" role="status">
          Reviewing
        </span>
      ) : null}
      {arrived ? (
        <span className="sr-only" role="status">
          {(product?.name || cell.productId) +
            ', ' +
            (format?.name ?? cell.formatId) +
            ', ' +
            languageName(cell.locale)}
        </span>
      ) : null}
    </aside>
  )
}
