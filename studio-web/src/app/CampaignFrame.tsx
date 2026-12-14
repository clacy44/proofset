import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode
} from 'react'
import { useLocation, useNavigate } from 'react-router'
import { createDoes } from '../jobs/createFlow'
import { EMPTY_MATRIX, whenMissing } from '../shared/whenMissing'
import { buildDocuments, getMatrix } from '../api/documents'
import { getReviews } from '../api/reviews'
import { listExports } from '../api/exports'
import { getCampaign } from '../api/campaigns'
import type { CampaignView, Matrix, ReviewResult } from '../api/types'
import type { ReviewLookup } from '../review/reviewModel'
import { errorText, isNotFound } from '../shared/errors'
import { saveOutcome, type SaveResult } from './leaveGuard'
import { AppShell } from './Shell'
import { buildRows, tallyStates } from '../review/reviewModel'
import { CREATIVE_STATES, needReviewWords } from '../shared/creativeState'
import { nextStep } from './nextStep'
import { computeSteps, designAddress, STEP_ORDER, stepAddress, type StepKey } from './steps'
import { tallyOf } from './tally'
import { plural } from '../shared/text'
import { Button, EmptyState, Spinner, useToast, type GuideBandProps, type StepInfo } from '../ui'
import { useLoad } from '../shared/useLoad'
import { setPageTitle } from '../activity/pageTitle'
import { useReloadOnProduction } from './useReloadOnProduction'
import { assetsPath, campaignPath, CAMPAIGNS_PATH, exportPath, reviewPath } from '../shared/paths'

/**
 * Where each screen of the path lives: the asset library of the campaign for 'assets' (where a picture is uploaded), the
 * campaign page (its creatives pane) for 'design', and so on. The Assets STEP of the step bar is the Hero pictures screen, not the library: the bar uses `stepAddress` from steps.ts, which is the one place that says so.
 */
export function stepPath(campaignId: string, key: StepKey): string {
  switch (key) {
    case 'brief':
      return campaignPath(campaignId)
    case 'assets':
      return assetsPath(campaignId)
    case 'design':
      return campaignPath(campaignId)
    case 'review':
      return reviewPath(campaignId)
    case 'export':
      return exportPath(campaignId)
  }
}

export interface CampaignFrameData {
  view: CampaignView
  matrix: Matrix | undefined
  exportCount: number
  /**
   * Every stored review of the campaign (the studio's GET .../reviews: no check is run to read them), each with its
   * stale reason and, when it counts, its approval. Undefined until read, and always undefined when the frame was
   * told not to read them (the editor reads its own creative's review).
   */
  reviews: readonly ReviewResult[] | undefined
  /** One creative's stored review: undefined while the reviews are not known, null when the creative has none. */
  reviewOf: (key: string) => ReviewLookup
  /** Fetches the campaign, its matrix, its reviews and its exports again. */
  reload: () => void
  /** How many reads of the campaign itself have ended, with an answer or a failure; a screen that asked for a reload sees it over when this grows. */
  campaignSettled: number
  /** Takes an answer the caller already holds (a saved campaign) and refreshes what depends on it. */
  adopt: (view: CampaignView) => void
}

const FrameContext = createContext<CampaignFrameData | null>(null)

/** The campaign the frame has loaded; only valid under a CampaignFrame. */
export function useCampaignFrame(): CampaignFrameData {
  const data = useContext(FrameContext)
  if (!data) throw new Error('useCampaignFrame needs a CampaignFrame above it')
  return data
}

/**
 * Lets a screen under the frame say that it offers "Create creatives" itself, so the band does not show a second button for
 * the same thing (the creatives pane of the brief page). The mark goes away when the screen does.
 */
const OffersCreateContext = createContext<((offers: boolean) => void) | null>(null)

/** Call with true while this screen has its own "Create creatives" button. Does nothing outside a CampaignFrame. */
export function useOffersCreate(offers: boolean): void {
  const set = useContext(OffersCreateContext)
  useLayoutEffect(() => {
    if (!set || !offers) return
    set(true)
    return () => set(false)
  }, [set, offers])
}

/**
 * Lets the brief page hand the frame its own save, so the band's "Create creatives" sends a pending brief edit before it starts
 * a production (which reads the saved brief, not the screen). The pane does the same for its own button; the band needs this
 * where the pane is not mounted (the Campaign file tab). The registration goes away when the screen does.
 */
const BeforeCreateContext = createContext<((fn: (() => Promise<SaveResult>) | null) => void) | null>(null)

/** Register the save to await before the band starts a production. Does nothing outside a CampaignFrame. */
export function useBeforeCreate(fn: () => Promise<SaveResult>): void {
  const set = useContext(BeforeCreateContext)
  const latest = useRef(fn)
  latest.current = fn
  useLayoutEffect(() => {
    if (!set) return
    set(() => latest.current())
    return () => set(null)
  }, [set])
}

const MIDDOT = ' \u00b7 '

/** How long a pressed "Create creatives" ignores another press: past the move itself, short enough to answer a held move. */
export const LEAVE_HOLD_MS = 1500

export interface CampaignFrameProps {
  campaignId: string
  /** The step this screen belongs to; it takes the "current" mark in the path. */
  active: StepKey
  children: ReactNode
  /** Read the campaign's stored reviews with the rest (default). The editor turns it off: a save would re-read all of them. */
  reviews?: boolean
}

/**
 * The frame of every screen inside a campaign: the top bar with the five-step path and its counters, the "next
 * step" band, and the campaign's data for the screen beneath. Both are computed from the server's answers.
 */
export function CampaignFrame({ campaignId, active, children, reviews: withReviews = true }: CampaignFrameProps) {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const toast = useToast()
  const [building, setBuilding] = useState(false)
  const [paneOffers, setPaneOffers] = useState(false)
  // A second press of "Create creatives" before the first move has landed would push a second entry that starts a production.
  const leaving = useRef(false)
  const beforeCreate = useRef<(() => Promise<SaveResult>) | null>(null)
  const setBeforeCreate = useCallback((fn: (() => Promise<SaveResult>) | null) => {
    beforeCreate.current = fn
  }, [])
  const campaign = useLoad((signal) => getCampaign(campaignId, { signal }), [campaignId])
  const matrix = useLoad((signal) => whenMissing(getMatrix(campaignId, { signal }), EMPTY_MATRIX), [campaignId])
  const exports = useLoad((signal) => whenMissing(listExports(campaignId, { signal }), []), [campaignId])
  const reviewList = useLoad(
    (signal) =>
      withReviews
        ? whenMissing(getReviews(campaignId, { signal }), { results: [] as ReviewResult[] }).then((r) => r.results)
        : Promise.resolve(undefined),
    [campaignId, withReviews]
  )

  const reload = useCallback(() => {
    campaign.reload()
    matrix.reload()
    exports.reload()
    reviewList.reload()
  }, [campaign, matrix, exports, reviewList])

  // A production of this campaign that ends while the screen is open (started anywhere) changes its creatives: read the campaign again.
  useReloadOnProduction(campaignId, reload)

  // An answer the caller already holds (a saved brief) can change which creatives exist and which reviews count, so the matrix AND
  // the stored reviews are read again: the band and the top bar's tally are worked out from both, and one that is not read again
  // keeps saying what was true before the save.
  const adopt = useCallback(
    (v: CampaignView) => {
      campaign.set(v)
      matrix.reload()
      reviewList.reload()
    },
    [campaign, matrix, reviewList]
  )

  const view = campaign.data
  useEffect(() => {
    setPageTitle(view ? view.campaign.name + ' \u00b7 Proofset' : 'Proofset')
  }, [view])

  const reviews = reviewList.data
  const reviewMap = useMemo(() => (reviews ? new Map(reviews.map((r) => [r.key, r] as const)) : undefined), [reviews])
  const reviewOf = useCallback(
    (key: string): ReviewLookup => (reviewMap ? (reviewMap.get(key) ?? null) : undefined),
    [reviewMap]
  )
  const facts = useMemo(
    () => (view ? { view, matrix: matrix.data, exportCount: exports.data?.length ?? 0, reviews } : undefined),
    [view, matrix.data, exports.data, reviews]
  )

  if (!view || !facts) {
    const missing = isNotFound(campaign.error)
    return (
      <AppShell
        topBar={{
          crumb: {
            title: campaign.error ? (missing ? 'Campaign not found' : 'Campaign not available') : 'Opening the campaign'
          }
        }}
      >
        <div className="stub">
          <div className="stub-card">
            {missing ? (
              // A campaign that does not exist: nothing to try again, and the address is not repeated. The same words as a brand kit that does not exist.
              <EmptyState
                eyebrow="Not found"
                title="This campaign does not exist"
                action={
                  <Button variant="primary" onClick={() => navigate(CAMPAIGNS_PATH)}>
                    All campaigns
                  </Button>
                }
              >
                It may have been deleted.
              </EmptyState>
            ) : campaign.error ? (
              <EmptyState
                eyebrow="Not available"
                title="This campaign could not be opened"
                action={
                  <>
                    <Button variant="secondary" onClick={() => navigate(CAMPAIGNS_PATH)}>
                      All campaigns
                    </Button>
                    <Button variant="primary" onClick={reload}>
                      Try again
                    </Button>
                  </>
                }
              >
                {errorText(campaign.error)}
              </EmptyState>
            ) : (
              <div className="frame-wait">
                <Spinner size={22} label="Opening the campaign" />
              </div>
            )}
          </div>
        </div>
      </AppShell>
    )
  }

  const steps = computeSteps(facts, active)
  const next = nextStep(facts)
  const stepInfos: StepInfo[] = steps.map((s) => ({
    key: s.key,
    label: s.label,
    state: s.state,
    text: s.text,
    detail: s.detail,
    done: s.done,
    next: next ? !next.done && STEP_ORDER[next.step - 1] === s.key : false,
    attention: s.attention,
    warn: s.warn,
    reason: s.lockedReason
  }))
  const counts = view.counts
  // The review screen's own states over the same matrix and reviews. Until both are read the tally says only how many there are.
  const reviewsRead = !withReviews || reviews !== undefined
  const tally = tallyOf(
    counts,
    matrix.data && reviewsRead ? tallyStates(buildRows(matrix.data.cells, reviewOf)) : undefined,
    reviews?.length
  )

  const draw = async () => {
    setBuilding(true)
    try {
      const out = await buildDocuments(campaignId, { mode: 'missing' })
      toast.show({
        tone: out.failed.length ? 'error' : 'success',
        message:
          plural(out.built.length, 'creative') +
          ' created' +
          (out.failed.length ? ', ' + out.failed.length + ' could not be laid out.' : '.')
      })
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
    } finally {
      setBuilding(false)
      reload()
    }
  }

  // On the screen the next step belongs to, the band shows where the work stands and no button: the screen has the
  // controls. An action that does something there (opening the field to fix on the brief) keeps its button.
  const onPage = !!next && !next.done && pathname === next.page
  // "Create creatives" and "Create missing": what the button does, for this campaign on this page, is decided in one place.
  const create =
    next?.action?.run === 'create'
      ? createDoes({
          at: 'band',
          campaignId,
          documents: counts.documents,
          problems: view.briefProblems.length,
          paneOffers
        })
      : undefined
  // The creatives pane of the campaign page offers "Create creatives" and "Create missing" itself while it is on screen (paneOffers); on the
  // page's other tab the band offers them.
  const action =
    next?.action && (next.action.run === 'create' ? create?.does !== 'hide' : !onPage || next.action.here)
      ? next.action
      : undefined
  const guide: GuideBandProps | undefined = next
    ? {
        step: 'Step ' + next.step + ' of 5',
        title: next.title,
        why: next.why,
        done: next.done,
        kicker: onPage ? 'Now' : undefined,
        action: action
          ? {
              label: building ? 'Creating' : onPage && action.hereLabel ? action.hereLabel : action.label,
              disabled: building,
              onClick: () => {
                // On the brief page itself "Show me" only moves focus: it adds no history entry, so Back still leaves the page.
                if (action.to) navigate(action.to, { replace: onPage && action.here === true })
                else if (create?.does === 'start') {
                  if (leaving.current) return
                  const { to, state } = create
                  leaving.current = true
                  void (async () => {
                    // An edit the brief has not sent yet is sent now: the production reads the saved brief, not the screen.
                    const r = beforeCreate.current ? await beforeCreate.current().catch(() => false as const) : true
                    if (saveOutcome(r) !== 'proceed') {
                      leaving.current = false
                      return
                    }
                    // A move that was held (and so never leaves this screen) frees the button again.
                    window.setTimeout(() => (leaving.current = false), LEAVE_HOLD_MS)
                    navigate(to, { state })
                  })()
                } else if (create?.does === 'build') void draw()
              }
            }
          : undefined
      }
    : undefined

  return (
    <FrameContext.Provider
      value={{
        view,
        matrix: matrix.data,
        exportCount: facts.exportCount,
        reviews,
        reviewOf,
        reload,
        campaignSettled: campaign.settled,
        adopt
      }}
    >
      <AppShell
        topBar={{
          campaign: { name: view.campaign.name },
          section: 'campaigns',
          onNavigate: (to) => navigate(to),
          steps: stepInfos,
          // A locked step does not answer a click: the step bar says why on hover and focus.
          onStep: (key) => {
            if (steps.find((x) => x.key === key)?.locked) return
            // Design is the editor on the first creative that exists; with none, the campaign page, whose pane offers "Create creatives".
            navigate(
              key === 'design' ? designAddress(campaignId, matrix.data) : stepAddress(campaignId, key as StepKey)
            )
          },
          tally: (
            <>
              <b>{tally.creatives}</b> {tally.creatives === 1 ? 'creative' : 'creatives'}
              {tally.review === 'notReviewed' ? (
                <>
                  {MIDDOT}
                  <span>Not reviewed</span>
                </>
              ) : null}
              {tally.states.map((s) => (
                <span key={s.key}>
                  {MIDDOT}
                  <span className={'tl' + (s.count > 0 ? ' tl-' + CREATIVE_STATES[s.key].tone : '')} data-state={s.key}>
                    {CREATIVE_STATES[s.key].label} <b>{s.count}</b>
                  </span>
                </span>
              ))}
              {tally.needReview > 0 ? (
                <>
                  {MIDDOT}
                  <span data-state="needsReview">{needReviewWords(tally.needReview)}</span>
                </>
              ) : null}
            </>
          ),
          exportAction: {
            disabled: counts.documents === 0,
            reason: 'Nothing to export until the creatives are created.',
            onClick: () => navigate(stepPath(campaignId, 'export'))
          }
        }}
        guide={guide}
      >
        <OffersCreateContext.Provider value={setPaneOffers}>
          <BeforeCreateContext.Provider value={setBeforeCreate}>{children}</BeforeCreateContext.Provider>
        </OffersCreateContext.Provider>
      </AppShell>
    </FrameContext.Provider>
  )
}
