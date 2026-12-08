import { useNavigate } from 'react-router'
import { getMatrix } from '../api/documents'
import { listExports } from '../api/exports'
import { getCampaign } from '../api/campaigns'
import type { BrandView, CampaignSummary } from '../api/types'
import { relativeDay } from '../shared/text'
import { languageName } from '../shared/languages'
import { EMPTY_MATRIX, whenMissing } from '../shared/whenMissing'
import { nextStep } from '../app/nextStep'
import { computeSteps, type CampaignFacts } from '../app/steps'
import { Button, cx, Icon, StatusBadge, type BadgeStatus } from '../ui'
import { useLoad } from '../shared/useLoad'
import { pickCoverCells, statusFor, type StatusKind } from './list'
import { fitWithin, pickScale, renderSrc } from '../campaign-page/creatives/render'
import { campaignPath } from '../shared/paths'

/** The shared badge each status of the list shows as: a colour, an icon and a word. */
const BADGE: Record<StatusKind, BadgeStatus> = {
  draft: 'draft',
  ready: 'ready',
  review: 'inReview',
  approved: 'approved',
  archived: 'archived',
  blocked: 'blocked'
}

const COVER_H = 116
const COVER_MAX_W = 150

function Stage({ summary, facts }: { summary: CampaignSummary; facts: CampaignFacts | undefined }) {
  const cells = pickCoverCells(facts?.matrix)
  if (!facts) return <div className="lg-stage lg-stage-ghost" aria-busy="true" />
  if (cells.length === 0) {
    return (
      <div className="lg-stage lg-stage-ghost">
        <div className="lg-ghost">
          <b>No creatives yet</b>
        </div>
      </div>
    )
  }
  const formats = new Map((facts.matrix?.formats ?? []).map((f) => [f.id, f]))
  return (
    <div className={cx('lg-stage', summary.archived && 'lg-stage-arch')}>
      {cells.map((c) => {
        const f = formats.get(c.formatId)
        const box = fitWithin(f ? f.width / f.height : 1, COVER_MAX_W, COVER_H)
        return (
          <span key={c.key} className="lg-sheet" style={{ width: box.width + 10, height: box.height + 10 }}>
            <img
              alt=""
              loading="lazy"
              width={box.width}
              height={box.height}
              src={renderSrc(
                { campaignId: summary.id, productId: c.productId, formatId: c.formatId, locale: c.locale },
                pickScale(f?.width ?? 400, box.width, 2),
                c.revision
              )}
            />
          </span>
        )
      })}
    </div>
  )
}

function Path({ facts, archived }: { facts: CampaignFacts | undefined; archived: boolean }) {
  const steps = facts ? computeSteps(facts) : undefined
  const firstOpen = steps?.findIndex((s) => !s.done)
  return (
    <ol className="lg-path" aria-label="Progress">
      {(
        steps ?? [
          { key: 'brief', label: 'Brief' },
          { key: 'assets', label: 'Assets' },
          { key: 'design', label: 'Design' },
          { key: 'review', label: 'Review' },
          { key: 'export', label: 'Export' }
        ]
      ).map((s, i) => {
        const done = 'done' in s && s.done
        const hot = 'attention' in s && s.attention
        const state = archived ? 'ar' : done ? 'dn' : i === firstOpen ? (hot ? 'cur hot' : 'cur') : ''
        return (
          <li key={s.key} className={state}>
            <i />
            <span>{s.label}</span>
          </li>
        )
      })}
    </ol>
  )
}

function Note({ summary, facts }: { summary: CampaignSummary; facts: CampaignFacts | undefined }) {
  if (summary.archived) {
    return (
      <span className="lg-note-in">
        <Icon name="archive" />
        Archived: kept for reference
      </span>
    )
  }
  if (!facts) return <span className="lg-note-in">&nbsp;</span>
  const next = nextStep(facts)
  if (!next) return <span className="lg-note-in">&nbsp;</span>
  if (next.done) {
    return (
      <span className="lg-note-in">
        <Icon name="check" />
        {next.title}
      </span>
    )
  }
  const warn = next.step <= 2
  return (
    <span className={cx('lg-note-in', warn && 'warn', next.step === 4 && summary.counts.blocking > 0 && 'hot')}>
      <Icon name={warn ? 'warn' : 'arrow'} />
      {warn ? next.title : 'Next: ' + next.title.charAt(0).toLowerCase() + next.title.slice(1)}
    </span>
  )
}

export interface CampaignCardProps {
  summary: CampaignSummary
  brand: BrandView | undefined
  onDuplicate: (c: CampaignSummary) => void
  onArchive: (c: CampaignSummary) => void
  onDelete: (c: CampaignSummary) => void
}

/** The languages a campaign is made in, in words: "English only", "English and Spanish (Mexico)". Never a locale code. */
export function languagesLine(locales: readonly string[]): string {
  const names = locales.map(languageName)
  if (names.length === 0) return ''
  if (names.length === 1) return names[0] + ' only'
  return names.slice(0, -1).join(', ') + ' and ' + names[names.length - 1]
}

/** One campaign in the list: its status, a few previews, counts, progress and the four things you can do with it. */
export function CampaignCard({ summary, brand, onDuplicate, onArchive, onDelete }: CampaignCardProps) {
  const navigate = useNavigate()
  const status = statusFor(summary)
  const key = JSON.stringify([summary.updatedAt, summary.counts])
  const detail = useLoad<CampaignFacts>(
    async (signal) => {
      const [view, matrix, exports] = await Promise.all([
        getCampaign(summary.id, { signal }),
        whenMissing(getMatrix(summary.id, { signal }), EMPTY_MATRIX),
        whenMissing(listExports(summary.id, { signal }), [])
      ])
      return { view, matrix, exportCount: exports.length }
    },
    [summary.id, key]
  )
  const facts = detail.data
  const open = () => navigate(campaignPath(summary.id))
  const tokens = brand?.tokens
  const swatches = tokens ? [tokens.surface, tokens.accent, tokens.primary].filter((c): c is string => Boolean(c)) : []
  const view = facts?.view
  const languages = view ? languagesLine(view.locales) : ''
  const market = view?.campaign.brief.market.region
  const formatsPer = view?.campaign.formatIds.length
  return (
    <article className={cx('lg-row', summary.archived && 'is-archived')} aria-label={summary.name}>
      <Stage summary={summary} facts={facts} />
      <div className="lg-info">
        <div className="lg-title">
          <h2>
            <a
              href={campaignPath(summary.id)}
              onClick={(e) => {
                e.preventDefault()
                open()
              }}
            >
              {summary.name}
            </a>
          </h2>
          <StatusBadge status={BADGE[status]} label={summary.status === 'ready' ? 'Ready to create' : undefined} />
        </div>
        <div className="lg-meta">
          {swatches.length ? (
            <span className="lg-dots" aria-hidden="true">
              {swatches.map((c, i) => (
                <i key={i} style={{ background: c }} />
              ))}
            </span>
          ) : null}
          <span>
            <b>{summary.brandName}</b>
            {market ? ' \u00b7 ' + market : ''}
            {languages ? ' \u00b7 ' + languages : ''}
            {summary.seeded ? ' \u00b7 Demo content' : ''}
          </span>
        </div>
        <dl className="lg-nums">
          <div>
            <dt>Products</dt>
            <dd>{view ? view.campaign.brief.products.length : '\u2013'}</dd>
          </div>
          <div>
            <dt>Creatives</dt>
            <dd>{summary.counts.documents}</dd>
          </div>
          <div>
            <dt>Sizes per product</dt>
            <dd>{formatsPer ?? '\u2013'}</dd>
          </div>
          <div>
            <dt>Updated</dt>
            <dd className="lg-upd">{relativeDay(summary.updatedAt)}</dd>
          </div>
        </dl>
        <Path facts={facts} archived={summary.archived} />
        <p className="lg-note">
          <Note summary={summary} facts={facts} />
        </p>
      </div>
      <div className="lg-acts">
        <Button variant="primary" size="sm" iconAfter="arrow" onClick={open}>
          Open
        </Button>
        <div className="lg-more">
          <button
            type="button"
            className="lg-ico"
            title="Duplicate"
            aria-label={'Duplicate ' + summary.name}
            onClick={() => onDuplicate(summary)}
          >
            <Icon name="copy" size={16} />
          </button>
          <button
            type="button"
            className="lg-ico"
            title={summary.archived ? 'Restore' : 'Archive'}
            aria-label={(summary.archived ? 'Restore ' : 'Archive ') + summary.name}
            onClick={() => onArchive(summary)}
          >
            <Icon name="archive" size={16} />
          </button>
          <button
            type="button"
            className="lg-ico danger"
            title="Delete"
            aria-label={'Delete ' + summary.name}
            onClick={() => onDelete(summary)}
          >
            <Icon name="trash" size={16} />
          </button>
        </div>
      </div>
    </article>
  )
}
