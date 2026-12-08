/*
 * The review of the creative that is open in the editor (contract I.4, "Review in the editor"): its outcomes grouped by
 * severity, a click on one that names a layer selects that layer, and Approve / Remove approval with the studio's own
 * refusals. It reads the review when the creative opens and after a save has settled, never on every keystroke.
 */
import { useEffect, useMemo, useRef, useState } from 'react'
import { getReview, reviewDocument } from '../api/reviews'
import type { ReviewResult } from '../api/types'
import { useCampaignFrame } from '../app/CampaignFrame'
import { errorText } from '../shared/errors'
import { dayAndTime } from '../shared/text'
import { whenMissing } from '../shared/whenMissing'
import { StateBadge } from '../shared/StateBadge'
import { Button, Disclosure, Spinner } from '../ui'
import { useLoad } from '../shared/useLoad'
import { useEditorEnv, useSessionState } from '../editor/context'
import { layerLabel } from '../editor/layers/layerName'
import { ApprovalBar, type FixActions } from './ApprovalBar'
import { Outcomes } from './Outcomes'
import { footerKind, needsReviewSentence, stateKeyOf, type ReviewState } from './reviewModel'
import { flagCount } from './outcomeWords'
import { picturesPath } from '../shared/paths'
import './review.css'

/** After a save the studio's answer is read once the document has been quiet this long. */
const SETTLE_MS = 500

/** What the panel knows of the review, for a label elsewhere (the editor's "Review" tab): no extra request is made for it. */
export interface ReviewFlag {
  state: ReviewState | undefined
  /** Blocking outcomes when blocked, warnings when there are warnings, else 0. */
  count: number
}

export interface EditorReviewProps {
  /** Selects a layer by id and brings it into view. */
  selectLayer: (layerId: string) => void
  /** Told whenever the state or its count changes. */
  onFlag?: (flag: ReviewFlag) => void
}

export function EditorReview({ selectLayer, onFlag }: EditorReviewProps) {
  const { ref } = useEditorEnv()
  const frame = useCampaignFrame()
  const doc = useSessionState((s) => s.doc)
  const save = useSessionState((s) => s.save)
  const revision = doc.revision
  const key = ref.productId + '/' + ref.formatId + '/' + ref.locale

  // The review is read when the creative opens and when a save has settled: not while the person types.
  const [settled, setSettled] = useState(revision)
  useEffect(() => {
    if (save.status !== 'saved') return
    const t = setTimeout(() => setSettled(revision), SETTLE_MS)
    return () => clearTimeout(t)
  }, [save.status, revision])
  const [tick, setTick] = useState(0)
  const review = useLoad(
    (signal) => whenMissing(getReview(ref, { signal }), null as ReviewResult | null),
    [ref.campaignId, key, settled, tick]
  )
  const result = review.data

  // What the creative's counts say follows what was just saved.
  const reload = useRef(frame.reload)
  reload.current = frame.reload
  const first = useRef(true)
  useEffect(() => {
    if (first.current) {
      first.current = false
      return
    }
    reload.current()
  }, [settled])

  const layers = useMemo(() => new Map(doc.layers.map((l) => [l.id, layerLabel(l)] as const)), [doc.layers])
  const cell = frame.matrix?.cells.find((c) => c.key === key)
  const unsaved = save.status !== 'saved' || settled !== revision
  const edited = result != null && (result.stale === true || result.revision !== revision || unsaved)
  const approved = cell?.approved === true && !edited
  // A review that no longer counts: what changed and the one button come first, and the earlier results wait behind "Earlier results".
  const hold = unsaved ? 'Your changes are being saved first.' : undefined
  const approvalStale = cell?.approvalStale === true || (cell?.approved === true && edited)
  const staleReason = result?.stale ? result.staleReason : edited ? 'creativeChanged' : undefined
  const kind = footerKind({ approved, result, revision, hold })
  const outOfDate = result != null && edited
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState<string>()

  const reviewNow = async () => {
    setProblem(undefined)
    try {
      await reviewDocument(ref)
    } catch (e) {
      setProblem(errorText(e)) // the studio's sentence, beside the button that was pressed
    }
    setTick((n) => n + 1)
    reload.current()
  }
  const run = async () => {
    setBusy(true)
    try {
      await reviewNow()
    } finally {
      setBusy(false)
    }
  }
  const fix: FixActions = {
    layerName: (id) => layers.get(id),
    onLayer: selectLayer,
    pictureHref: picturesPath(ref.campaignId, ref.productId)
  }
  const changed = () => {
    setTick((n) => n + 1)
    reload.current()
  }

  let state: ReviewState | undefined
  if (result === null) state = 'notReviewed'
  else if (result)
    state = approved
      ? 'approved'
      : edited
        ? 'outOfDate'
        : result.worst === 'blocking'
          ? 'blocked'
          : result.worst === 'warning'
            ? 'warning'
            : result.worst === 'notChecked'
              ? 'notChecked'
              : 'passed'
  const badgeState = state ? stateKeyOf(state) : undefined
  const count = result ? flagCount(state, result.outcomes) : 0
  const flagTo = useRef(onFlag)
  flagTo.current = onFlag
  useEffect(() => flagTo.current?.({ state, count }), [state, count])

  return (
    <section className="rv-slot" aria-label="Review of this creative" data-state={state}>
      <header className="rv-slot-head">
        <h2>Review</h2>
        {badgeState ? <StateBadge state={badgeState} /> : null}
      </header>

      <div className="rv-slot-body scroll-thin">
        {review.loading && result === undefined ? (
          <div className="frame-wait">
            <Spinner size={18} label="Reading the review" />
          </div>
        ) : review.error ? (
          <div className="rv-state" data-kind="none">
            <p>The review could not be read: {errorText(review.error)}</p>
            <Button size="sm" onClick={review.reload}>
              Try again
            </Button>
          </div>
        ) : result === null || result === undefined ? (
          <p className="rv-quiet">No checks yet.</p>
        ) : (
          <>
            {outOfDate ? (
              <>
                <div className="rv-appr rv-stale" data-kind="needsReview" data-approved="false">
                  <p className="rv-appr-line">{needsReviewSentence(staleReason ?? 'creativeChanged', approvalStale)}</p>
                  {kind === 'needsReview' ? (
                    <div className="rv-appr-row">
                      <Button variant="primary" loading={busy} disabled={busy} onClick={() => void run()}>
                        Review now
                      </Button>
                    </div>
                  ) : null}
                </div>
                <Disclosure
                  variant="plain"
                  title="Earlier results"
                  secondary={dayAndTime(result.reviewedAt)}
                  className="rv-earlier"
                >
                  <Outcomes
                    outcomes={result.outcomes}
                    layers={layers}
                    layerAction="Go to layer"
                    onLayer={selectLayer}
                    earlier
                    actOnBlocking={false}
                  />
                </Disclosure>
              </>
            ) : (
              <>
                <p className="rv-when">
                  {'Reviewed ' + dayAndTime(result.reviewedAt)}
                  <span className="rv-dot" aria-hidden="true">
                    &middot;
                  </span>
                  <button type="button" className="linkbtn" onClick={() => void run()} disabled={busy}>
                    Review again
                  </button>
                </p>
                <Outcomes
                  outcomes={result.outcomes}
                  layers={layers}
                  layerAction="Go to layer"
                  onLayer={selectLayer}
                  actOnBlocking={false}
                />
              </>
            )}
          </>
        )}
        {problem ? (
          <span className="inline-problem" role="alert">
            {problem}
          </span>
        ) : null}
      </div>

      {outOfDate && kind === 'needsReview' ? null : (
        <ApprovalBar
          creative={ref}
          result={result}
          revision={revision}
          approved={approved}
          approvalStale={approvalStale}
          staleReason={staleReason}
          approval={result?.approval}
          hold={hold}
          fix={fix}
          onReview={reviewNow}
          onChanged={changed}
        />
      )}
    </section>
  )
}
