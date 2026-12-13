import { useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { listProviders } from '../../api/catalogs'
import type { CampaignView, ProviderInfo } from '../../api/types'
import { useResumeIntent } from '../../activity/useResumeIntent'
import { saveOutcome, type SaveResult } from '../../app/leaveGuard'
import { onArrival, startRequested } from '../../jobs/createFlow'
import { productsWith } from '../../pictures/heroModel'
import { useKeysVersion } from '../../shared/keysVersion'
import { useLoad } from '../../shared/useLoad'
import { sheetProductIds, useProduction, type Production, type StartPlan } from '../../jobs/Production'

export interface CreateProductionOptions {
  view: CampaignView
  /** The campaign and its creatives are read again after a production ends. */
  reload: () => void
  /** The creatives have been read: a request to start is decided only then. */
  ready: boolean
  /** Called before a production the person asked for with the pane's own button: the production reads the saved brief, so a pending edit is saved first. */
  beforeStart?: () => Promise<SaveResult>
}

export interface CreateProduction {
  production: Production
  /** The pane's own "Create creatives": saves a pending brief edit, then starts (or asks about a product with no picture). */
  press: () => void
  /** A press is waiting for the brief to be saved, or the studio is starting the production. */
  starting: boolean
  /** The sheet that asks about a product with no picture is open. */
  asking: boolean
  /** The products that have no picture, or that the studio refused for: what the sheet names. */
  sheetProducts: { id: string; name: string }[]
  /** The products whose chosen picture is a stand-in. */
  standIns: { id: string; name: string }[]
  /** The campaign has been read again since the production ended: the card words its result from what the studio says then. */
  heroesRead: boolean
  /** A request to start arrived from another screen and has not been decided yet. */
  waiting: boolean
  /** The production was asked for from another screen, or by the pane's own button, which goes away with the empty pane: the card (or the studio's reason) takes the keyboard focus. */
  arrivedToStart: boolean
  /** "Use stand-in" in the sheet. */
  useStandIn: () => void
  /** The studio's providers, once it has answered (the sheet offers "Generate it now" from them). */
  providers: ProviderInfo[] | undefined
  /** "Generate it now" in the sheet: starts with no provider named and no stand-in, so the studio makes the missing pictures. */
  generateNow: () => void
  /** "Cancel" in the sheet. */
  cancelSheet: () => void
}

const named = (view: CampaignView, ids: readonly string[]) => ids.map((id) => ({ id, name: view.campaign.brief.products.find((p) => p.id === id)?.name ?? '' }))

/** What "Generate it now" starts: no provider named (the studio picks its own) and no stand-in, so a missing picture is made. */
export const startGenerating = (start: Production['start'], plan: StartPlan) => start(undefined, plan)

/**
 * Creating the creatives of a campaign where the creatives are shown. A product with no picture is asked about first; a request that
 * arrives from another screen (the step band's "Create the N creatives", pressed on a page that has no pane) is taken once from the
 * router's state, cleared at once with a replace navigation so that a reload, Back or Forward never starts a production, and decided
 * when the pane can tell (createFlow.onArrival).
 */
export function useCreateProduction({ view, reload, ready, beforeStart }: CreateProductionOptions): CreateProduction {
  const navigate = useNavigate()
  const location = useLocation()
  const campaignId = view.campaign.id
  const production = useProduction(campaignId, reload)
  const keys = useKeysVersion()
  const providers = useLoad((signal) => listProviders({ signal }), [keys])
  const [asking, setAsking] = useState(false)
  const [settling, setSettling] = useState(false)
  // True once the campaign has been read again after a production ended: the card words its result from what the studio says then.
  const [heroesRead, setHeroesRead] = useState(false)
  const productIds = useMemo(() => view.campaign.brief.products.map((p) => p.id), [view.campaign.brief.products])
  const standIns = useMemo(() => named(view, productsWith(view.heroes, productIds, 'standIn')), [view, productIds])
  const noPicture = useMemo(() => named(view, productsWith(view.heroes, productIds, 'none')), [view, productIds])
  const pressing = useRef(false)

  // What the production is started with: the number of creatives the band shows, and the products whose chosen picture is a stand-in
  // (a person who chose "Use anyway" has decided: the studio's refusal for those alone is answered by starting with stand-ins, with no sheet).
  const plan = { total: view.counts.expected > 0 ? view.counts.expected : undefined, standIns: standIns.map((s) => s.id) }
  const begin = () => {
    setHeroesRead(false)
    if (noPicture.length > 0) setAsking(true)
    else void production.start(undefined, plan)
  }
  // The production ended and the campaign was read again: the heroes are the studio's own answer now. This runs when the heroes
  // change and on nothing else, so the reading that follows the end of the production is the one that counts.
  useEffect(() => {
    if (production.finished) setHeroesRead(true)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [view.heroes])

  // The request is taken the moment this screen sees it: the state is cleared with a replace navigation at once. It is then decided when
  // the pane can tell: when the flow cannot start (one is running, creatives exist by now, the brief has problems) nothing is started.
  const [pending, setPending] = useState(() => startRequested(location.state))
  const decided = useRef(false)
  // Pressed elsewhere, the keyboard focus was on a button of a screen that is gone: once the production starts, focus goes to its
  // card (or, when the studio refused it, to the reason). When a sheet asks about a missing picture it takes focus itself.
  const [arrivedToStart, setArrivedToStart] = useState(false)
  useEffect(() => {
    if (!startRequested(location.state)) return
    decided.current = false
    setPending(true)
    navigate({ pathname: location.pathname, search: location.search, hash: location.hash }, { replace: true, state: null })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [location.key])
  const arrival = onArrival({
    requested: pending,
    ready: ready && production.checked,
    documents: view.counts.documents,
    problems: view.briefProblems.length,
    busy: production.running || production.starting || production.finished !== undefined,
  })
  useEffect(() => {
    if ((arrival !== 'start' && arrival !== 'drop') || decided.current) return
    decided.current = true
    setPending(false)
    if (arrival === 'start') {
      begin()
      if (noPicture.length === 0) setArrivedToStart(true)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [arrival])
  // The request is over once what it started (the card, or the refusal) is put away, so that a later "Create missing", which leaves its
  // button where it is, keeps the focus on the button.
  // A notice or a row of the activity list took the person back to a production: its card shows, running or ended, and takes the focus.
  const resume = useResumeIntent(['campaignCreatives'])
  useEffect(() => {
    if (!resume) return
    production.attach(resume.jobId)
    setArrivedToStart(true)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [resume])
  const startShown = useRef(false)
  useEffect(() => {
    if (production.jobId || production.refusal) startShown.current = true
    else if (startShown.current && !production.starting) {
      startShown.current = false
      setArrivedToStart(false)
    }
  }, [production.jobId, production.refusal, production.starting])

  const sheetProducts = noPicture.length > 0 ? noPicture : named(view, sheetProductIds(production.refusal?.productIds ?? [], standIns.map((s) => s.id)))

  return {
    production,
    press: () => {
      // A second press before the first has been settled would start the production twice.
      if (pressing.current) return
      pressing.current = true
      setSettling(true)
      void (async () => {
        try {
          // An edit the autosave has not sent yet is sent now: the production reads the saved brief, not the screen.
          const saved = beforeStart ? await beforeStart().catch(() => false as const) : true
          if (saveOutcome(saved) === 'proceed') {
            begin()
            // The pane's own button goes away once the production shows (the empty pane is put away), so the keyboard focus would be left
            // on the page: it goes to the card, as it does for a request from another screen. A sheet that asks about a picture takes it itself.
            if (noPicture.length === 0) setArrivedToStart(true)
          }
        } finally {
          pressing.current = false
          setSettling(false)
        }
      })()
    },
    starting: settling || production.starting,
    asking: asking || (production.refusal?.productIds !== undefined && !production.running),
    sheetProducts,
    standIns,
    heroesRead,
    waiting: arrival === 'wait',
    arrivedToStart,
    useStandIn: () => {
      setAsking(false)
      setHeroesRead(false)
      void production.start('placeholder', plan)
    },
    providers: providers.data,
    generateNow: () => {
      setAsking(false)
      setHeroesRead(false)
      void startGenerating(production.start, plan)
    },
    cancelSheet: () => {
      setAsking(false)
      production.clearRefusal()
      production.dismiss()
    },
  }
}
