import { useEffect, useRef } from 'react'
import { Link, useNavigate } from 'react-router'
import type { ProviderInfo } from '../api/types'
import { buttonClass, ConfirmSheet, cx, GroupedList, Icon, ListRow, Notice } from '../ui'
import { designLine, type DesignLine } from '../design/designModel'
import { LAYOUT_WORDS } from '../design/layoutModel'
import { jobTitle, providerName, type Refusal } from '../pictures/generateModel'
import { produceOutcomes, type Outcome } from '../pictures/heroModel'
import { JobProgress } from './JobProgress'
import { picturesPath, reviewPath } from '../shared/paths'
import type { Production } from './useProduction'

// The production's state lives in useProduction.ts; what the screens import from here keeps working.
export { refusedOnlyForStandIns, useProduction } from './useProduction'
export type { Production, StartPlan } from './useProduction'

/**
 * The products the sheet asks about after a refusal: those the studio named, without the ones whose chosen picture is a stand-in
 * (the person has decided for those) whenever that leaves at least one. The sheet words them "have no picture", which is false for a stand-in.
 */
export function sheetProductIds(refused: readonly string[], standIns: readonly string[]): string[] {
  const rest = refused.filter((id) => !standIns.includes(id))
  return rest.length > 0 ? rest : [...refused]
}

export interface ProductionCardProps {
  production: Production
  campaignId: string
  /** The names of the products whose hero is a stand-in now, and their ids in the same order. */
  standIns: readonly { id: string; name: string }[]
  /**
   * How many creatives exist now, once the campaign has been read again after the production ended; undefined until then. After a
   * cancel the card says what that left behind, from this number and nothing else.
   */
  kept?: number
  /**
   * The campaign has been read again since the production ended, so `standIns` says what the studio now says. Until then
   * the card does not word the result: a stand-in named before the studio reports it would be a guess. Default true.
   */
  ready?: boolean
  /** The card's heading takes focus when the card appears: this production was asked for from another screen. */
  focusOnStart?: boolean
}

function OutcomeRow({
  outcome,
  campaignId,
  standIns
}: { outcome: Outcome } & Pick<ProductionCardProps, 'campaignId' | 'standIns'>) {
  const action =
    outcome.kind === 'blocked' ? (
      standIns.length > 0 ? (
        <Link
          className={buttonClass({ variant: 'secondary', size: 'sm' })}
          to={picturesPath(campaignId, standIns.length === 1 ? standIns[0]?.id : undefined)}
        >
          Replace picture
        </Link>
      ) : (
        <Link className={buttonClass({ variant: 'secondary', size: 'sm' })} to={reviewPath(campaignId)}>
          Open review
        </Link>
      )
    ) : null
  return (
    <li className={cx('jp-out', 'jp-out-' + outcome.kind)} data-outcome={outcome.kind}>
      <span className="jp-out-text">
        <b>{outcome.count}</b> {outcome.text}
      </span>
      {action}
    </li>
  )
}

/**
 * What the production did about the design, when the model designs the campaign: the design it used with who made it, or the studio's own sentence
 * (a warning, not a failure: the creatives were made) when it could not make one and used a standard design.
 */
function DesignRow({ line }: { line: DesignLine }) {
  return line.kind === 'made' ? (
    <p className="jp-design" data-design="made">
      <span className="jp-design-mark" aria-hidden="true">
        <Icon name="spark" size={14} strokeWidth={2} />
      </span>
      <b>{line.name}</b>
      {line.by ? <small>{LAYOUT_WORDS.designedBy + ' ' + line.by}</small> : null}
    </p>
  ) : (
    <p className="jp-design jp-design-warn" data-design="fallback" role="note">
      <span className="jp-design-mark" aria-hidden="true">
        <Icon name="warn" size={14} />
      </span>
      <span>{line.message}</span>
    </p>
  )
}

/** What a cancelled production left: the creatives that exist once the campaign was read again. Nothing is said before that is known. */
export function keptLine(kept: number | undefined): string | undefined {
  if (kept === undefined) return undefined
  if (kept === 0) return 'None of them were kept.'
  return kept === 1 ? '1 creative was kept.' : kept + ' creatives were kept.'
}

/** One card for the production: the bar while it runs; then its outcomes, worst first, each with what to do next; the steps behind "Show steps". */
export function ProductionCard({
  production,
  campaignId,
  standIns,
  ready = true,
  kept,
  focusOnStart
}: ProductionCardProps) {
  if (!production.jobId) return null
  // The card is put away with Dismiss, in its header.
  const done = production.finished
  // The design line the card shows once the production ended and was read; a warning that says the same is left out of the card's own list.
  const shown = done && done.status === 'succeeded' && ready ? designLine(done) : undefined
  return (
    <div className="mx-production">
      <JobProgress
        key={production.jobId}
        jobId={production.jobId}
        title="Creating creatives"
        endedTitle={(job) => jobTitle(job)}
        onFinished={production.onFinished}
        onDismiss={production.dismiss}
        focusOnStart={focusOnStart}
        totalHint={production.total}
        cancelNote={ready ? keptLine(kept) : undefined}
        hideWarning={shown?.kind === 'fallback' ? (n) => n.message === shown.message : undefined}
        outcome={(job) => {
          if (!ready) return <p className="jp-sentence">Reading the result</p>
          const outs = produceOutcomes(
            job.result,
            standIns.map((s) => s.name)
          )
          const line = designLine(job)
          // Nothing to list: the card says how long it took; Dismiss is in its header.
          if (outs.length === 0 && !line) return undefined
          return (
            <>
              {line ? <DesignRow line={line} /> : null}
              {outs.length > 0 ? (
                <ul className="jp-outs" aria-label="Outcome">
                  {outs.map((o) => (
                    <OutcomeRow key={o.kind} outcome={o} campaignId={campaignId} standIns={standIns} />
                  ))}
                </ul>
              ) : null}
            </>
          )
        }}
      />
    </div>
  )
}

/** The studio's refusal of a production, in its own words, under a title that says what it was. */
export function ProductionRefusal({ refusal, focusOnStart }: { refusal: Refusal; focusOnStart?: boolean }) {
  const ref = useRef<HTMLDivElement>(null)
  // A production asked for from another screen that the studio refused: focus goes to the reason.
  useEffect(() => {
    if (focusOnStart) ref.current?.focus()
  }, [focusOnStart])
  return (
    <div ref={ref} className="mx-refusal" tabIndex={focusOnStart ? -1 : undefined}>
      <Notice tone="hold" title={refusal.title}>
        {refusal.message}
        {refusal.problems && refusal.problems.length > 0 ? (
          <ul className="mx-problems">
            {refusal.problems.map((p) => (
              <li key={p}>{p}</li>
            ))}
          </ul>
        ) : null}
      </Notice>
    </div>
  )
}

export interface NoPictureSheetProps {
  open: boolean
  campaignId: string
  /** The products that have no hero picture, by name and id. */
  products: readonly { id: string; name: string }[]
  busy: boolean
  /** The studio's list of providers; undefined until it has answered (then the row that generates is not offered: nothing is guessed). */
  providers?: readonly ProviderInfo[]
  /** "Generate it now": the production is started with no provider named and no stand-in, so the studio makes the missing pictures. */
  onGenerate?: () => void
  onStandIn: () => void
  onCancel: () => void
}

/**
 * The provider the studio uses when a production names none (StudioApp.generatorFor): the first one in its own list that is available and is
 * not the placeholder. Undefined when there is none, or before the list has been read.
 */
export function providerOfProduction(providers: readonly ProviderInfo[] | undefined): ProviderInfo | undefined {
  return providers?.find((p) => p.available && !p.isPlaceholder)
}

/** The first row of the sheet: what the studio would make the missing pictures with. Undefined when it cannot (no real provider set up, or not read yet). */
export function generateRow(
  providers: readonly ProviderInfo[] | undefined,
  products: number
): { title: string; secondary: string } | undefined {
  const maker = providerOfProduction(providers)
  if (!maker) return undefined
  return {
    title: products === 1 ? 'Generate it now' : 'Generate them now',
    secondary: 'Made with ' + providerName(maker)
  }
}

/** "1 product has no picture": generate it now (when an image provider is set up), use a stand-in and create the creatives now, or go and choose a picture. */
export function NoPictureSheet({
  open,
  campaignId,
  products,
  busy,
  providers,
  onGenerate,
  onStandIn,
  onCancel
}: NoPictureSheetProps) {
  const navigate = useNavigate()
  const first = products[0]
  const generate = onGenerate ? generateRow(providers, products.length) : undefined
  return (
    <ConfirmSheet
      open={open}
      title={products.length === 1 ? '1 product has no picture' : products.length + ' products have no picture'}
      safe={{ label: 'Cancel', onClick: onCancel }}
      busy={busy}
    >
      <p className="np-names">{products.map((p) => p.name || 'Untitled product').join(', ')}</p>
      <GroupedList label="What to do">
        {generate ? (
          <ListRow className="np-generate" title={generate.title} secondary={generate.secondary} onClick={onGenerate} />
        ) : null}
        <ListRow
          className="np-standin"
          title="Use stand-in"
          secondary="Creatives can't be approved"
          onClick={onStandIn}
        />
        <ListRow
          className="np-choose"
          title="Choose picture"
          secondary={undefined}
          onClick={() => first && navigate(picturesPath(campaignId, first.id, 'library'))}
        />
      </GroupedList>
    </ConfirmSheet>
  )
}
