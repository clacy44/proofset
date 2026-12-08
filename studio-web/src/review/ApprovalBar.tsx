import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { approveDocument, revokeApproval } from '../api/reviews'
import { type CreativeRef } from '../api/http'
import type { ApprovalSummary, ReviewResult, StaleReason } from '../api/types'
import { errorText } from '../shared/errors'
import { dayAndTime } from '../shared/text'
import { Button, buttonClass, Field, useToast } from '../ui'
import { refusalOf, type Refusal } from './approvals'
import { approvedBeforeLine, footerKind, needsReviewSentence } from './reviewModel'
import { blockingCauses, checkName, type Cause } from './outcomeWords'

/** The note of an approval is at most this long (the studio refuses more); the count appears only when it is near. */
const NOTE_MAX = 200
const NOTE_SHOW_FROM = 160

/** Where each thing that blocks an approval can be put right, as this screen offers it. */
export interface FixActions {
  /** The name of a layer of the creative, when it is known. */
  layerName: (layerId: string) => string | undefined
  /** Goes to a layer of the creative. Absent: the screen cannot (the editor is already on it). */
  onLayer?: (layerId: string) => void
  /** Where "Replace picture" goes: the hero pictures of the product. */
  pictureHref?: string
  /** Opens the creative in the editor, for what blocks without naming a layer. Absent in the editor itself. */
  editorHref?: string
}

export interface ApprovalBarProps {
  creative: CreativeRef
  /** The review the person is looking at: null = the studio has none, undefined = not known yet. */
  result: ReviewResult | null | undefined
  /** The revision of the creative now, when known. The approval is for the reviewed revision. */
  revision: number | undefined
  approved: boolean
  /** An approval exists but no longer counts. */
  approvalStale: boolean
  /** The studio's reason the review stopped counting, when it did. */
  staleReason?: StaleReason
  /** The approval that counts: when it was given and the note. */
  approval?: ApprovalSummary
  /** Runs this creative's review (the remedy for a review that does not count). */
  onReview: () => Promise<void>
  /** An approval was recorded or removed: the screen reads the studio again. */
  onChanged: () => void
  /** A reason nothing can be done yet (the editor has unsaved changes); said instead of the buttons, unless the creative stands approved. */
  hold?: string
  /** What to offer when the creative is blocked. */
  fix: FixActions
  /** Present when another creative waits for a person after this one: "Approve and next" moves to it. */
  onNext?: () => void
  /** The first button takes the keyboard focus when the footer appears (a person who pressed "Approve and next" goes on from the keyboard). */
  autoFocus?: boolean
}

/**
 * The foot of one creative's panel. What it offers follows the creative's state, and it never offers what the studio
 * would refuse: a creative that cannot be approved gets the reason and the action that helps; one that can gets the note
 * and Approve; an approved one says so once and offers to take it back; one that needs a review gets Review now.
 */
export function ApprovalBar({
  creative,
  result,
  revision,
  approved,
  approvalStale,
  staleReason,
  approval,
  onReview,
  onChanged,
  hold,
  fix,
  onNext,
  autoFocus
}: ApprovalBarProps) {
  const toast = useToast()
  const key = creative.campaignId + '/' + creative.productId + '/' + creative.formatId + '/' + creative.locale
  const [note, setNote] = useState('')
  const [working, setWorking] = useState<'approve' | 'next' | 'remove' | 'review'>()
  const [refusal, setRefusal] = useState<Refusal>()
  const refusalBox = useRef<HTMLDivElement>(null)

  useEffect(() => {
    setNote('')
    setRefusal(undefined)
  }, [key])
  // A new review of the creative answers the refusal; a change of revision alone does not (the refusal may be about it).
  useEffect(() => setRefusal(undefined), [result?.reviewedAt])

  // A refusal appears in the footer, perhaps below the fold of the panel: bring it into view.
  useEffect(() => {
    if (refusal) refusalBox.current?.scrollIntoView({ block: 'nearest' })
  }, [refusal])

  const approve = async (andNext: boolean) => {
    if (!result) return
    setWorking(andNext ? 'next' : 'approve')
    setRefusal(undefined)
    try {
      await approveDocument(
        creative,
        note.trim() ? { revision: result.revision, note: note.trim() } : { revision: result.revision }
      )
      toast.show({ tone: 'success', message: 'Approved.' })
      onChanged()
      if (andNext) onNext?.()
    } catch (e) {
      setRefusal(refusalOf(e))
      onChanged()
    } finally {
      setWorking(undefined)
    }
  }

  const remove = async () => {
    setWorking('remove')
    setRefusal(undefined)
    try {
      await revokeApproval(creative)
      toast.show({ tone: 'success', message: 'Approval removed.' })
      onChanged()
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
    } finally {
      setWorking(undefined)
    }
  }

  const review = async () => {
    setWorking('review')
    setRefusal(undefined)
    try {
      await onReview()
    } finally {
      setWorking(undefined)
    }
  }

  // Nothing is known yet: the panel above shows that it is reading, and offers nothing.
  const kind = footerKind({ approved, result, revision, hold })
  if (kind === undefined) return null

  const refusalBlock = refusal ? (
    <div className="rv-refusal" role="alert" data-kind={refusal.kind} ref={refusalBox}>
      <p>{refusal.text}</p>
      {refusal.kind === 'blocking' ? (
        <ul>
          {refusal.outcomes.map((o, i) => (
            <li key={o.check + i}>
              <b>{checkName(o.check)}</b> {o.message}
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  ) : null

  if (kind === 'approved') {
    return (
      <div className="rv-appr" data-kind={kind} data-approved="true">
        <div className="rv-appr-done">
          <p className="rv-appr-when" data-testid="approval-when">
            <b>Approved</b>
            {approval ? <span> {dayAndTime(approval.approvedAt)}</span> : null}
            {approval?.note ? <q className="rv-appr-note">{approval.note}</q> : null}
          </p>
          <Button size="sm" variant="quiet" loading={working === 'remove'} onClick={() => void remove()}>
            Remove approval
          </Button>
        </div>
        {refusalBlock}
      </div>
    )
  }

  // The editor has changes it has not saved: the studio would approve the revision it has, and the save would then undo it.
  if (kind === 'hold') {
    return (
      <div className="rv-appr" data-kind={kind} data-approved="false">
        <p className="rv-appr-line">{hold}</p>
      </div>
    )
  }

  if (kind === 'needsReview') {
    const said =
      result === null
        ? 'Not reviewed yet.'
        : needsReviewSentence(result?.stale ? staleReason : (staleReason ?? 'creativeChanged'), approvalStale)
    return (
      <div className="rv-appr" data-kind={kind} data-approved="false">
        <p className="rv-appr-line">{said}</p>
        <div className="rv-appr-row">
          <Button
            variant="primary"
            autoFocus={autoFocus}
            loading={working === 'review'}
            disabled={working !== undefined}
            onClick={() => void review()}
          >
            Review now
          </Button>
        </div>
        {refusalBlock}
      </div>
    )
  }

  if (kind === 'toFix') {
    const causes = blockingCauses(result?.outcomes ?? [])
    return (
      <div className="rv-appr" data-kind={kind} data-approved="false">
        <div className="rv-appr-why">
          <p className="rv-appr-line">Can't be approved yet</p>
        </div>
        <div className="rv-appr-fixes">
          {causes.map((c) => (
            <FixButton key={c.id} cause={c} fix={fix} />
          ))}
        </div>
        {refusalBlock}
      </div>
    )
  }

  const busy = working !== undefined
  const before = approvedBeforeLine(approvalStale)
  return (
    <div className="rv-appr" data-kind={kind} data-approved="false">
      {before ? <p className="rv-appr-line">{before}</p> : null}
      <Field
        size="small"
        label="Note"
        optional
        value={note}
        meta={note.length >= NOTE_SHOW_FROM ? note.length + '/' + NOTE_MAX : undefined}
        onChange={(e) => setNote(e.target.value.slice(0, NOTE_MAX))}
      />
      <div className="rv-appr-row">
        {onNext ? (
          <>
            <Button
              variant="primary"
              autoFocus={autoFocus}
              loading={working === 'next'}
              disabled={busy}
              onClick={() => void approve(true)}
            >
              Approve and next
            </Button>
            <Button
              variant="secondary"
              loading={working === 'approve'}
              disabled={busy}
              onClick={() => void approve(false)}
            >
              Approve
            </Button>
          </>
        ) : (
          <Button
            variant="primary"
            autoFocus={autoFocus}
            loading={working === 'approve'}
            disabled={busy}
            onClick={() => void approve(false)}
          >
            Approve
          </Button>
        )}
      </div>
      {refusalBlock}
    </div>
  )
}

/** The one action that helps with one cause: a picture is replaced, a layer is edited, the creative is opened. */
function FixButton({ cause, fix }: { cause: Cause; fix: FixActions }) {
  if (cause.kind === 'picture') {
    if (fix.pictureHref === undefined) return null
    return (
      <Link className={buttonClass({ variant: 'primary' })} to={fix.pictureHref}>
        Replace picture
      </Link>
    )
  }
  if (cause.kind === 'layer') {
    if (!fix.onLayer) return null
    const name = fix.layerName(cause.layerId)
    return (
      <Button variant="primary" onClick={() => fix.onLayer?.(cause.layerId)} title={name ? 'Edit ' + name : undefined}>
        <span className="rv-fix-name">{name ? 'Edit ' + name : 'Edit layer'}</span>
      </Button>
    )
  }
  if (!fix.editorHref) return null
  return (
    <Link className={buttonClass({ variant: 'primary' })} to={fix.editorHref}>
      Open in editor
    </Link>
  )
}
