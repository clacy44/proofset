/*
 * "Create creatives" is one flow (ruling G1): a product with no picture is asked about first, then the hero pictures, the
 * creatives and their review, all as the studio's one production, which the creatives pane of the campaign page runs and shows
 * (useProduction, in Production.tsx). Wherever else the words are offered for a campaign with no creative yet, the button goes to the
 * campaign page and asks the pane to start that flow. The request travels in the router's state, never in the address, and the pane
 * takes it exactly once, so a reload, Back or Forward never starts a production.
 *
 * Pure functions: nothing here fetches, navigates or renders. They answer two questions, so the screens do not each decide:
 *   - createDoes: what does this button do, for this campaign, on this page?
 *   - onArrival: the campaign page has been opened with (or without) a request: does the production start now?
 */
import { stepAddress } from '../app/steps'
import { plural } from '../shared/text'

/** The router-state key that carries the request to start. */
export const START_KEY = 'startProduction'

/** The router state that asks the creatives pane to start the production. */
export interface StartRequest {
  [START_KEY]: true
}

export const startRequest = (): StartRequest => ({ [START_KEY]: true })

/** Did the navigation that opened this screen ask for the production to start? Anything but exactly `true` is no. */
export function startRequested(state: unknown): boolean {
  return typeof state === 'object' && state !== null && (state as Record<string, unknown>)[START_KEY] === true
}

/** Where the button is: the "next step" band of the campaign frame, or the creatives pane of the brief page. */
export type CreateAt = 'band' | 'pane'

export interface CreateFacts {
  at: CreateAt
  campaignId: string
  /** How many creatives exist: none means the button reads "Create creatives", some means "Create missing". */
  documents: number
  /** The brief's open problems: the flow does not start with any. */
  problems: number
  /** Every product has no hero picture: the pane then offers "Add pictures" instead (starting would only ask). */
  noPictures?: boolean
  /** The person is on a screen that has its own button for this (the band then shows none). */
  onMatrix?: boolean
  /** The creatives pane is on screen and offers "Create creatives" itself: the band does not offer a second one. */
  paneOffers?: boolean
}

export type CreateDoes =
  /** Go to the campaign page and start the production there: navigate(to, { state }). */
  | { does: 'start'; to: string; state: StartRequest }
  /** Build the creatives that do not exist yet, where the person is ("Create missing"). */
  | { does: 'build' }
  /** The button is not shown here. */
  | { does: 'hide' }
  /** The button is shown and cannot be pressed yet, with the reason. */
  | { does: 'blocked'; reason: string }

/** What a "Create ..." button does for a campaign on a page. */
export function createDoes(f: CreateFacts): CreateDoes {
  if (f.documents > 0) {
    // "Create missing" is the plain build of the missing ones, in the band; where the pane shows its own (the campaign page) the band does not.
    return f.at === 'band' && !f.onMatrix && !f.paneOffers ? { does: 'build' } : { does: 'hide' }
  }
  if (f.problems > 0) return f.at === 'pane' ? { does: 'blocked', reason: 'Finish the brief first.' } : { does: 'hide' }
  if (f.at === 'band' && (f.onMatrix || f.paneOffers)) return { does: 'hide' }
  if (f.at === 'pane' && f.noPictures) return { does: 'hide' }
  return { does: 'start', to: stepAddress(f.campaignId, 'design'), state: startRequest() }
}

/**
 * What the creatives pane says while the brief has problems and nothing is created yet (ruling G6): a draft is not told it has
 * things "to fix", and nothing here says that problems are shown beside the fields while nothing is shown.
 */
export function finishBriefFirst(problems: number): string {
  return 'Finish the brief first: ' + plural(problems, 'thing') + ' left.'
}

export interface ArrivalFacts {
  /** The navigation that opened the campaign page carried the request (see startRequested). */
  requested: boolean
  /** Everything the decision needs has been read: the campaign, its creatives, and whether a production is already running. */
  ready: boolean
  /** Creatives exist by now. */
  documents: number
  problems: number
  /** A production is running, is starting, or its card is still on the screen. */
  busy: boolean
}

/**
 * The campaign page has opened. 'none': nothing was asked. 'wait': it was asked and the screen cannot tell yet. 'start': start the
 * production, and take the request away. 'drop': take the request away and start nothing, because the flow cannot start
 * (one is already running, creatives exist by now, or the brief has problems): the pane then shows what it shows to a
 * person who opened the page by hand.
 */
export function onArrival(f: ArrivalFacts): 'none' | 'wait' | 'start' | 'drop' {
  if (!f.requested) return 'none'
  if (!f.ready) return 'wait'
  return f.busy || f.documents > 0 || f.problems > 0 ? 'drop' : 'start'
}
