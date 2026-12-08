import { Link } from 'react-router'
import { whenMissing } from '../../shared/whenMissing'
import { listExports } from '../../api/exports'
import { listJobs } from '../../api/jobs'
import { urls } from '../../api/http'
import type { BrandView, CampaignView, JobSummary } from '../../api/types'
import { errorText } from '../../shared/errors'
import { dayAndTime, plural } from '../../shared/text'
import { useCampaignFrame } from '../../app/CampaignFrame'
import {
  CREATIVE_STATE_ORDER,
  CREATIVE_STATES,
  creativeStateOfCell,
  type CreativeStateKey
} from '../../shared/creativeState'
import { buttonClass, Panel, Spinner, StatusBadge } from '../../ui'
import { useLoad } from '../../shared/useLoad'
import { jobBadge, jobLabel } from './jobLabels'
import { jobStatusLabel } from '../../pictures/generateModel'
import { annotateCells, type ReviewedCell } from '../creatives/matrixModel'
import { picturesPath, reviewPath } from '../../shared/paths'

export interface CampaignFileProps {
  view: CampaignView
  brand: BrandView | undefined
}

/** How many creatives are in each state, by the same mapping the creatives pane and the matrix use. A creative that does not exist is in no state and is not counted. */
export function creativeStateTally(cells: readonly ReviewedCell[]): Record<CreativeStateKey, number> {
  const tally = Object.fromEntries(CREATIVE_STATE_ORDER.map((k) => [k, 0])) as Record<CreativeStateKey, number>
  for (const c of cells) {
    const key = creativeStateOfCell(c)
    if (key) tally[key] += 1
  }
  return tally
}

/** Everything about a campaign that is not a creative: its brand kit, how it was made, how far review is, and what was delivered. */
export function CampaignFile({ view, brand }: CampaignFileProps) {
  const c = view.campaign
  const id = c.id
  const jobs = useLoad((signal) => whenMissing(listJobs(id, { signal }), []), [id, c.updatedAt])
  const exports = useLoad((signal) => whenMissing(listExports(id, { signal }), []), [id, c.updatedAt])
  const n = view.counts
  const { matrix, reviewOf } = useCampaignFrame()
  const cells = matrix ? annotateCells(matrix.cells, reviewOf) : undefined
  const tally = cells ? creativeStateTally(cells) : undefined
  const products = c.brief.products
  // A job is named by jobLabel for every kind; a product is named by what the person called it, and by nothing when it has no name.
  const productName = (productId: string) => products.find((p) => p.id === productId)?.name.trim() ?? ''
  const hasProblems = view.briefProblems.length > 0
  const history = [...(jobs.data ?? [])].sort((a, b) => b.createdAt.localeCompare(a.createdAt)).slice(0, 8)

  return (
    <div className="cf">
      <Panel title="Brand kit">
        <div className="cf-stack">
          {brand ? (
            <>
              <p className="cf-brand">
                <span className="bf-sw" aria-hidden="true">
                  {[brand.tokens.surface, brand.tokens.primary, brand.tokens.accent].filter(Boolean).map((col, i) => (
                    <i key={i} style={{ background: col }} />
                  ))}
                </span>
                <b>{brand.brand.name}</b>
              </p>
              <p>{brand.meta.voice || 'No voice is described in the brand kit.'}</p>
              <p>
                <Link className="linkbtn" to={'/brands/' + encodeURIComponent(brand.id)}>
                  Open the brand kit
                </Link>
              </p>
            </>
          ) : (
            <p className="dim">The brand kit is not available.</p>
          )}
        </div>
      </Panel>

      <Panel title="Review">
        <div className="cf-stack">
          {n.documents === 0 ? (
            <p>Nothing to review yet</p>
          ) : (
            <dl className="cf-facts">
              <div>
                <dt>Creatives</dt>
                <dd>
                  {n.documents} of {n.expected}
                </dd>
              </div>
              {tally ? (
                CREATIVE_STATE_ORDER.filter((k) => tally[k] > 0).map((k) => (
                  <div key={k}>
                    <dt>{CREATIVE_STATES[k].label}</dt>
                    <dd>{tally[k]}</dd>
                  </div>
                ))
              ) : (
                <>
                  <div>
                    <dt>{CREATIVE_STATES.approved.label}</dt>
                    <dd>{n.approved}</dd>
                  </div>
                  {n.documents - n.reviewed > 0 ? (
                    <div>
                      <dt>{CREATIVE_STATES.needsReview.label}</dt>
                      <dd>{n.documents - n.reviewed}</dd>
                    </div>
                  ) : null}
                </>
              )}
            </dl>
          )}
          {n.documents > 0 ? (
            <p>
              <Link className="linkbtn" to={reviewPath(id)}>
                Open the review
              </Link>
            </p>
          ) : null}
        </div>
      </Panel>

      <Panel title="History" className="cf-wide">
        <div className="cf-stack">
          {jobs.loading && !jobs.data ? (
            <Spinner size={16} label="Loading" />
          ) : jobs.error ? (
            <p className="hint hint-error">{errorText(jobs.error)}</p>
          ) : history.length === 0 ? (
            <p>Nothing generated yet</p>
          ) : (
            <ul className="cf-list">
              {history.map((j: JobSummary) => (
                <li key={j.id} data-job={j.id} data-status={j.status}>
                  <b>{jobLabel(j, productName)}</b>
                  <small>{dayAndTime(j.finishedAt ?? j.createdAt)}</small>
                  <StatusBadge className="cf-st" status={jobBadge(j.status)} label={jobStatusLabel(j.status)} />
                </li>
              ))}
            </ul>
          )}
          <p>
            <Link className="linkbtn" to={picturesPath(id)}>
              Open product pictures
            </Link>
          </p>
        </div>
      </Panel>

      <Panel title="Deliverables" className="cf-wide">
        <div className="cf-stack">
          {exports.loading && !exports.data ? (
            <Spinner size={16} label="Loading" />
          ) : exports.error ? (
            <p className="hint hint-error">{errorText(exports.error)}</p>
          ) : (exports.data ?? []).length === 0 ? (
            <p>No exports yet</p>
          ) : (
            <ul className="cf-list">
              {(exports.data ?? []).map((e) => (
                <li key={e.id}>
                  <b>
                    {plural(e.items.length, 'creative')} as {e.format === 'png' ? 'PNG' : 'JPEG'}
                  </b>
                  <small>{dayAndTime(e.createdAt)}</small>
                  <a
                    className={buttonClass({ variant: 'secondary', size: 'sm' })}
                    href={urls.exportZip(id, e.id)}
                    download
                  >
                    Download ZIP
                  </a>
                </li>
              ))}
            </ul>
          )}
        </div>
      </Panel>

      <details className="cf-wide cf-tech">
        <summary>Technical details</summary>
        <div className="row-gap">
          {hasProblems ? (
            <button
              type="button"
              className={buttonClass({ variant: 'secondary', size: 'sm' })}
              disabled
              title="The brief has problems. Fix them before taking the file out."
            >
              Download the brief file
            </button>
          ) : (
            <a
              className={buttonClass({ variant: 'secondary', size: 'sm' })}
              href={urls.briefJson(id)}
              download={id + '-brief.json'}
            >
              Download the brief file
            </a>
          )}
          <a
            className={buttonClass({ variant: 'secondary', size: 'sm' })}
            href={urls.campaignJson(id)}
            download={id + '-campaign.json'}
          >
            Download the campaign file
          </a>
        </div>
        {hasProblems ? (
          <p className="hint hint-error">The brief file is not available: {view.briefProblems[0]}</p>
        ) : null}
      </details>
    </div>
  )
}
