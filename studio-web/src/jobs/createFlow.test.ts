import { describe, expect, it } from 'vitest'
import {
  createDoes,
  finishBriefFirst,
  onArrival,
  START_KEY,
  startRequest,
  startRequested,
  type ArrivalFacts,
  type CreateFacts
} from './createFlow'

const facts = (over: Partial<CreateFacts> = {}): CreateFacts => ({
  at: 'band',
  campaignId: 'golden',
  documents: 0,
  problems: 0,
  ...over
})

describe('createDoes: what "Create creatives" does for a campaign on a page', () => {
  it('goes to the campaign page and starts the production there, from the band on any other page', () => {
    expect(createDoes(facts())).toEqual({ does: 'start', to: '/campaigns/golden', state: { [START_KEY]: true } })
  })

  it('does the same from the creatives pane of the brief page', () => {
    expect(createDoes(facts({ at: 'pane' }))).toEqual({
      does: 'start',
      to: '/campaigns/golden',
      state: { startProduction: true }
    })
  })

  it("addresses the campaign page by the campaign's own identifier, escaped, and puts nothing about the request in the address", () => {
    const d = createDoes(facts({ campaignId: 'a b/c' }))
    expect(d).toMatchObject({ does: 'start', to: '/campaigns/a%20b%2Fc' })
    if (d.does === 'start') expect(d.to).not.toMatch(/[?#]|start/i)
  })

  it('shows the band no second button where the pane offers one', () => {
    expect(createDoes(facts({ paneOffers: true }))).toEqual({ does: 'hide' })
    expect(createDoes(facts({ paneOffers: false }))).toMatchObject({ does: 'start' })
  })

  it('shows the band no button on a screen that has its own', () => {
    expect(createDoes(facts({ onMatrix: true }))).toEqual({ does: 'hide' })
  })

  it('starts nothing while the brief has problems: the pane shows the button disabled with its reason, the band none', () => {
    expect(createDoes(facts({ at: 'pane', problems: 2 }))).toEqual({
      does: 'blocked',
      reason: 'Finish the brief first.'
    })
    expect(createDoes(facts({ at: 'band', problems: 2 }))).toEqual({ does: 'hide' })
  })

  it('leaves the pane to offer "Add pictures" when no product has a picture', () => {
    expect(createDoes(facts({ at: 'pane', noPictures: true }))).toEqual({ does: 'hide' })
    // the band only reaches this button once every product has a picture; a product without one is asked about when the production starts
    expect(createDoes(facts({ at: 'band', noPictures: true }))).toMatchObject({ does: 'start' })
  })

  it('keeps "Create missing" the plain build of the missing ones, in the band, wherever the pane does not show its own', () => {
    expect(createDoes(facts({ documents: 5 }))).toEqual({ does: 'build' })
    expect(createDoes(facts({ documents: 5, paneOffers: false }))).toEqual({ does: 'build' })
    // the pane of the campaign page shows "Create missing" itself: the band shows no second one
    expect(createDoes(facts({ documents: 5, paneOffers: true }))).toEqual({ does: 'hide' })
    expect(createDoes(facts({ documents: 5, problems: 1 }))).toEqual({ does: 'build' })
    expect(createDoes(facts({ documents: 5, onMatrix: true }))).toEqual({ does: 'hide' })
    expect(createDoes(facts({ documents: 5, at: 'pane' }))).toEqual({ does: 'hide' })
  })
})

describe("finishBriefFirst: the pane's line for a quiet draft (ruling G6)", () => {
  it('counts what is left, and never says "to fix" or that problems are shown beside the fields', () => {
    expect(finishBriefFirst(1)).toBe('Finish the brief first: 1 thing left.')
    expect(finishBriefFirst(3)).toBe('Finish the brief first: 3 things left.')
    for (const n of [1, 2, 5]) expect(finishBriefFirst(n)).not.toMatch(/to fix|beside the fields/i)
  })
})

describe('the request to start', () => {
  it('is read from the router state only when it is exactly true', () => {
    expect(startRequested(startRequest())).toBe(true)
    expect(startRequested({ startProduction: true })).toBe(true)
    for (const s of [
      null,
      undefined,
      {},
      { startProduction: false },
      { startProduction: 'true' },
      { startProduction: 1 },
      'startProduction',
      7,
      { sheet: true }
    ])
      expect(startRequested(s)).toBe(false)
  })
})

describe('onArrival: the campaign page opens', () => {
  const arrival = (over: Partial<ArrivalFacts> = {}): ArrivalFacts => ({
    requested: true,
    ready: true,
    documents: 0,
    problems: 0,
    busy: false,
    ...over
  })

  it('starts the production once it was asked for and nothing stands in the way', () => {
    expect(onArrival(arrival())).toBe('start')
  })

  it('does nothing when it was not asked for (a visit, a reload, Back or Forward carry no request)', () => {
    expect(onArrival(arrival({ requested: false }))).toBe('none')
    expect(onArrival(arrival({ requested: false, ready: false }))).toBe('none')
  })

  it('waits, without taking the request, until the campaign and the running jobs have been read', () => {
    expect(onArrival(arrival({ ready: false }))).toBe('wait')
  })

  it('takes the request away and starts nothing when a production is already running, starting or still on screen', () => {
    expect(onArrival(arrival({ busy: true }))).toBe('drop')
  })

  it('takes the request away and starts nothing when creatives exist by now', () => {
    expect(onArrival(arrival({ documents: 1 }))).toBe('drop')
  })

  it('takes the request away and starts nothing when the brief has problems', () => {
    expect(onArrival(arrival({ problems: 3 }))).toBe('drop')
  })
})
