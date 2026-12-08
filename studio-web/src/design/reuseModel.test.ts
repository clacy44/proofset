import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/http'
import type { MadeLayoutView, ReusableLayout } from '../api/types'
import {
  belongsLine,
  failedOutcome,
  madeForLine,
  removalSentence,
  REUSE_WORDS,
  takeHere,
  takenOutcome,
  writtenBy
} from './reuseModel'

const REMOVED = 'The oldest unused made design, Old Ribbon, was removed to make room for a new one.'
const listed = (over: Partial<ReusableLayout> = {}): ReusableLayout => ({
  id: 'made-k3j9x0ab',
  name: 'Split Window',
  idea: 'A colour panel carrying the words.',
  brandName: 'MigaSol',
  createdAt: '2026-12-07T21:00:00Z',
  provider: 'gemini',
  model: 'gemini-3-pro',
  ...over
})
const view = (notes: string[] = []): MadeLayoutView => ({
  id: 'made-z5t2c7dn',
  name: 'Split Window',
  idea: 'A colour panel carrying the words.',
  status: 'accepted',
  source: 'file',
  provider: 'gemini',
  model: 'gemini-3-pro',
  campaignId: 'summer-refresh',
  createdAt: '2026-12-07T22:10:00Z',
  attempts: 0,
  proof: { sizes: 8, notes }
})
const error = (status: number, code: ApiError['code'], message: string, problems?: string[]) =>
  new ApiError({ status, code, message, ...(problems ? { details: { problems } } : {}) })

describe('what a row of the list of other brands says', () => {
  it('says whose it was made for, as the studio named the brand', () => {
    expect(madeForLine(listed())).toBe('Made for MigaSol')
    expect(madeForLine(listed({ brandName: 'northwind-supply' }))).toBe('Made for northwind-supply')
  })

  it('says who wrote it only when the studio does: the provider and the model, the provider alone, nothing for an imported plan', () => {
    expect(writtenBy(listed())).toBe('Gemini \u00b7 gemini-3-pro')
    expect(writtenBy(listed({ model: undefined }))).toBe('Gemini')
    const imported = listed()
    delete imported.provider
    delete imported.model
    expect(writtenBy(imported)).toBeUndefined()
  })

  it('has the words the page was asked to say', () => {
    expect(REUSE_WORDS.open).toBe('From other brands')
    expect(REUSE_WORDS.empty).toBe('No design from another brand has been accepted yet.')
    expect(REUSE_WORDS.use).toBe('Use here')
    expect(REUSE_WORDS.checking).toBe('Checking it against this campaign\u2026')
    expect(REUSE_WORDS.doesNotFit).toBe('This design does not fit this campaign:')
    expect(belongsLine('Split Window')).toBe('Split Window now belongs to this brand too.')
  })
})

describe("the studio's sentence about the design it removed to make room", () => {
  it("is found in the proof's notes, as given, wherever the proof's own notes end", () => {
    expect(removalSentence(['a note', REMOVED])).toBe(REMOVED)
    expect(removalSentence([REMOVED])).toBe(REMOVED)
  })

  it('is not made up: no such note, no sentence; a note that only looks like it is not one', () => {
    expect(removalSentence([])).toBeUndefined()
    expect(removalSentence(['The legal line is left out of the story size.'])).toBeUndefined()
    expect(removalSentence(['The oldest unused made design, Old Ribbon, was kept.'])).toBeUndefined()
  })

  it('names a design whose name has a comma, and one cut at 80 characters', () => {
    expect(
      removalSentence(['The oldest unused made design, Red, white, and blue, was removed to make room for a new one.'])
    ).toBeDefined()
    expect(
      removalSentence([
        'The oldest unused made design, ' + 'x'.repeat(80) + ', was removed to make room for a new one.'
      ])
    ).toBeDefined()
  })
})

describe('what an answer of the studio is to the page', () => {
  it('is a taken design only for a design the studio returned (201): its name in the line, and the removal sentence when it came', async () => {
    const out = takenOutcome(view(['a note', REMOVED]))
    expect(out).toMatchObject({ kind: 'taken', line: 'Split Window now belongs to this brand too.', removal: REMOVED })
    expect(takenOutcome(view(['a note']))).not.toHaveProperty('removal')
    const take = vi.fn(async () => view())
    const taken = await takeHere('summer-refresh', listed(), take)
    expect(take).toHaveBeenCalledWith('summer-refresh', 'made-k3j9x0ab')
    expect(taken).toMatchObject({ kind: 'taken', layout: { id: 'made-z5t2c7dn', status: 'accepted' } })
  })

  it("is a refusal with the studio's sentences, as given and in order, for a 422 layout_refused", async () => {
    const problems = [
      'Custom 250 x 250 does not leave room for the headline.',
      'The font Gloock is not one this brand can use.'
    ]
    const out = await takeHere('c', listed(), async () => {
      throw error(422, 'layout_refused', 'This layout was refused.', problems)
    })
    expect(out).toEqual({ kind: 'refused', lead: 'This design does not fit this campaign:', problems })
  })

  it("is the studio's sentence, as given, for a 409 or a 404 (nothing was taken)", async () => {
    expect(failedOutcome(error(409, 'conflict', 'This design is already available to this brand.'))).toEqual({
      kind: 'said',
      message: 'This design is already available to this brand.'
    })
    expect(
      failedOutcome(
        error(409, 'layout_limit', 'The only made design that could be removed to make room is the one being taken.')
      )
    ).toEqual({
      kind: 'said',
      message: 'The only made design that could be removed to make room is the one being taken.'
    })
    expect(failedOutcome(error(404, 'not_found', 'There is no such design.'))).toEqual({
      kind: 'said',
      message: 'There is no such design.'
    })
    expect(failedOutcome(error(404, 'not_found', 'There is no campaign summer-refresh.'))).toEqual({
      kind: 'said',
      message: 'There is no campaign summer-refresh.'
    })
    expect(failedOutcome(error(400, 'bad_request', 'The "layoutId" parameter is not valid.'))).toEqual({
      kind: 'said',
      message: 'The "layoutId" parameter is not valid.'
    })
  })

  it("is the studio's sentence when a 422 carries no sentences of a refusal (there is nothing to list)", () => {
    expect(failedOutcome(error(422, 'layout_refused', 'This layout was refused.'))).toEqual({
      kind: 'said',
      message: 'This layout was refused.'
    })
    expect(failedOutcome(error(422, 'invalid', 'Nope.', ['one']))).toEqual({ kind: 'said', message: 'Nope.' })
  })

  it("says so in the page's usual words when the studio could not be reached, and never reports a success", async () => {
    const out = await takeHere('c', listed(), async () => {
      throw error(0, 'network', 'The studio server could not be reached. Check that it is running, then try again.')
    })
    expect(out).toEqual({
      kind: 'said',
      message: 'The studio server could not be reached. Check that it is running, then try again.'
    })
    expect((await takeHere('c', listed(), async () => Promise.reject(new Error('boom')))).kind).toBe('said')
  })
})
