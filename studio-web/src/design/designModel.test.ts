import { describe, expect, it } from 'vitest'
import type { CampaignDesignView, DesignInfo, JsonObject, ProviderInfo, TemplateInfo } from '../api/types'
import {
  bannerLine,
  byParts,
  canRevise,
  checkedValue,
  designLead,
  designLine,
  designModeOf,
  designNote,
  designWords,
  familyName,
  hasRadio,
  isBanner,
  isMade,
  listedOf,
  madeBy,
  madeFirst,
  nextReasonNote,
  nextWords,
  produceDesignOf,
  shownModeOf,
  sourceOf,
  tileLabel,
  writerNote,
  writerState
} from './designModel'

const std = (id: string): TemplateInfo => ({ id, name: id, description: '', categories: [], source: 'builtIn' })
const made = (id: string, over: Partial<TemplateInfo> = {}): TemplateInfo => ({
  id,
  name: id,
  description: '',
  categories: [],
  source: 'made',
  ...over
})

describe('what a design is', () => {
  it('is made when the studio lists it as made, and standard otherwise', () => {
    expect(isMade(made('m'))).toBe(true)
    expect(isMade(std('diagonal'))).toBe(false)
  })

  it('can be revised only when it is made (the one rule for the Revise buttons)', () => {
    expect(canRevise(made('m'))).toBe(true)
    expect(canRevise(made('m', { provider: 'gemini' }))).toBe(true)
    expect(canRevise(std('arch'))).toBe(false)
  })

  it('draws the made designs first and the standard ones second, each group in its listed order', () => {
    const list = [std('diagonal'), made('m1'), std('orbit'), made('m2')]
    expect(madeFirst(list).map((t) => t.id)).toEqual(['m1', 'm2', 'diagonal', 'orbit'])
    expect(list.map((t) => t.id)).toEqual(['diagonal', 'm1', 'orbit', 'm2'])
    expect(madeFirst([])).toEqual([])
  })
})

describe('where a design comes from', () => {
  it('is a model for a made design that names its provider, imported for one that does not, standard for the rest', () => {
    expect(sourceOf(made('m', { provider: 'gemini' }))).toBe('model')
    expect(sourceOf(made('m'))).toBe('imported')
    expect(sourceOf(std('diagonal'))).toBe('standard')
  })

  it('says "Gemini · model" when the studio names the model, "Gemini" alone when it does not', () => {
    expect(byParts(made('m', { provider: 'gemini', model: 'gemini-3.8-flash' }))).toEqual({
      who: 'Gemini',
      model: 'gemini-3.8-flash'
    })
    expect(byParts(made('m', { provider: 'gemini' }))).toEqual({ who: 'Gemini' })
  })

  it('says "Imported" for a design brought in from a file and "Standard design" for the ones that come with the studio', () => {
    expect(byParts(made('m'))).toEqual({ who: 'Imported' })
    expect(byParts(std('diagonal'))).toEqual({ who: 'Standard design' })
  })

  it('says on the spark who made it: "Made by Gemini" or "Imported"', () => {
    expect(madeBy(made('m', { provider: 'gemini', model: 'x' }))).toBe('Made by Gemini')
    expect(madeBy(made('m'))).toBe('Imported')
  })
})

describe("the maker's name in the brief", () => {
  it('is "New designs" when the design the campaign has saved is a made one, "Design now" otherwise', () => {
    expect(tileLabel(made('m'))).toBe('New designs')
    expect(tileLabel(std('diagonal'))).toBe('Design now')
    expect(tileLabel(undefined)).toBe('Design now')
  })
})

const gem = (over: Partial<ProviderInfo> = {}): ProviderInfo => ({
  id: 'gemini',
  available: true,
  usesReference: true,
  isPlaceholder: false,
  note: '',
  ...over
})
const NOTE = 'Not available: set GEMINI_API_KEY in the .env file and restart the studio.'

describe('who designs', () => {
  it('reads the model as ready, none, loading or unknown from the providers the studio listed', () => {
    expect(writerState({ providers: [gem()], failed: false })).toBe('ready')
    expect(writerState({ providers: [gem({ available: false, note: NOTE })], failed: false })).toBe('none')
    expect(writerState({ providers: [], failed: false })).toBe('none')
    expect(writerState({ providers: undefined, failed: false })).toBe('loading')
    expect(writerState({ providers: undefined, failed: true })).toBe('unknown')
  })
  it('reads the provider that writes layouts when the studio names one, not always Gemini', () => {
    const openai = (over: Partial<ProviderInfo> = {}): ProviderInfo =>
      gem({ id: 'openai', writesLayouts: true, ...over })
    expect(writerState({ providers: [gem(), openai()], failed: false })).toBe('ready')
    expect(writerState({ providers: [gem(), openai({ available: false, note: 'No key.' })], failed: false })).toBe(
      'none'
    )
    expect(writerNote({ providers: [gem(), openai({ available: false, note: 'No key.' })], failed: false })).toBe(
      'No key.'
    )
  })

  it("says the studio's own sentence for why the model cannot be used, and nothing when it can", () => {
    expect(writerNote({ providers: [gem({ available: false, note: NOTE })], failed: false })).toBe(NOTE)
    expect(writerNote({ providers: [gem()], failed: false })).toBeUndefined()
    expect(writerNote({ providers: [gem({ available: false, note: ' ' })], failed: false })).toBeUndefined()
    expect(writerNote({ providers: undefined, failed: false })).toBeUndefined()
  })

  it('gives a new campaign the model while it can be used and a standard design in every other state; a mode that is set wins', () => {
    const ready = { providers: [gem()], failed: false }
    expect(designModeOf({}, ready)).toBe('ai')
    expect(designModeOf({}, { providers: [gem({ available: false })], failed: false })).toBe('standard')
    expect(designModeOf({}, { providers: undefined, failed: false })).toBe('standard')
    expect(designModeOf({}, { providers: undefined, failed: true })).toBe('standard')
    expect(designModeOf({ designMode: 'standard' }, ready)).toBe('standard')
    expect(designModeOf({ designMode: 'ai' }, { providers: [gem({ available: false })], failed: false })).toBe('ai')
  })

  it('shows a campaign set to the model as a standard one only when the model cannot be used', () => {
    expect(shownModeOf('ai', 'none')).toBe('standard')
    // a made design is kept with no key, so the campaign keeps showing it; a standard one or none at all is shown as standard
    expect(shownModeOf('ai', 'none', made('m'))).toBe('ai')
    expect(shownModeOf('ai', 'none', std('diagonal'))).toBe('standard')
    expect(shownModeOf('ai', 'none', undefined)).toBe('standard')
    expect(shownModeOf('ai', 'ready')).toBe('ai')
    expect(shownModeOf('ai', 'loading')).toBe('ai')
    expect(shownModeOf('ai', 'unknown')).toBe('ai')
    expect(shownModeOf('standard', 'ready')).toBe('standard')
  })

  it('checks no standard card while the model designs (the saved id is only what a fallback would use), and the saved one otherwise', () => {
    const list = [made('m1', { provider: 'gemini' }), std('diagonal')]
    expect(checkedValue('ai', 'diagonal', list)).toBe('')
    expect(checkedValue('ai', 'm1', list)).toBe('m1')
    expect(checkedValue('standard', 'diagonal', list)).toBe('diagonal')
  })

  it('counts a card to stop on: a made design always, a standard one only when they are drawn', () => {
    expect(hasRadio([std('diagonal')], false)).toBe(false)
    expect(hasRadio([std('diagonal')], true)).toBe(true)
    expect(hasRadio([std('diagonal'), made('m')], false)).toBe(true)
    expect(hasRadio([], true)).toBe(false)
  })

  it("words the closed row: the design's name, or who will design while the model has no design of its own", () => {
    expect(designWords('standard', std('diagonal'))).toBe('diagonal')
    expect(designWords('ai', made('m', { name: 'Harbor', provider: 'gemini' }))).toBe('Harbor')
    expect(designWords('ai', std('diagonal'))).toBe('Gemini will design')
    expect(designWords('ai', undefined)).toBe('Gemini will design')
    expect(designWords('ai', std('diagonal'), 'OpenAI')).toBe('OpenAI will design')
    expect(designWords('ai', made('m', { name: 'Harbor', provider: 'openai' }), 'OpenAI')).toBe('Harbor')
  })
})

describe('the lead of the Design part', () => {
  it("says nothing while the model's state is not known", () => {
    expect(designLead('ai', undefined, 'loading', undefined)).toBeUndefined()
    expect(designLead('standard', undefined, 'loading', undefined)).toBeUndefined()
  })

  it('says "Designed by Gemini" only of a design a model made and the studio names the maker of', () => {
    const lead = designLead('ai', made('m', { provider: 'gemini' }), 'ready', undefined)
    expect(lead).toEqual({ title: 'Designed by Gemini', line: 'From the brief and the brand kit', spark: true })
    // no made design yet: it says what will happen, never that something was made (positive control for the line above)
    expect(designLead('ai', std('diagonal'), 'ready', undefined)).toEqual({
      title: 'Gemini will design',
      line: 'From the brief and the brand kit',
      spark: false
    })
    expect(designLead('ai', undefined, 'ready', undefined)?.title).not.toContain('Designed by')
    // the provider that writes layouts is named by its display name
    expect(designLead('ai', std('diagonal'), 'ready', undefined, 'OpenAI')?.title).toBe('OpenAI will design')
    // a design imported from a file has no maker to name
    expect(designLead('ai', made('m'), 'ready', undefined)).toEqual({ title: 'Imported design', spark: false })
    // with no key the studio keeps that design: the lead names it and carries no "Not available" line
    expect(designLead('ai', made('m'), 'none', NOTE)).toEqual({ title: 'Imported design', spark: false })
  })

  it('says "Standard design" for a standard design, with the studio\'s own sentence under it when the model cannot be used', () => {
    expect(designLead('standard', std('diagonal'), 'ready', undefined)).toEqual({
      title: 'Standard design',
      spark: false
    })
    expect(designLead('standard', std('diagonal'), 'none', NOTE)).toEqual({
      title: 'Standard design',
      line: NOTE,
      spark: false
    })
    expect(designLead('standard', std('diagonal'), 'none', undefined)).toEqual({
      title: 'Standard design',
      spark: false
    })
    expect(designLead('standard', std('diagonal'), 'unknown', NOTE)?.line).toBeUndefined()
  })
})

describe('banners follow a standard design', () => {
  it('counts a size as a banner from 2.2 to 1 wide, inclusive', () => {
    expect(isBanner({ width: 2200, height: 1000 })).toBe(true)
    expect(isBanner({ width: 728, height: 90 })).toBe(true)
    expect(isBanner({ width: 2190, height: 1000 })).toBe(false)
    expect(isBanner({ width: 300, height: 1000 })).toBe(false)
    expect(isBanner({ width: 100, height: 0 })).toBe(false)
  })

  it("names the family from the studio's own name, else from the standard design of that id", () => {
    expect(familyName({ family: 'arch', familyName: 'Arch' }, [])).toBe('Arch')
    expect(familyName({ family: 'arch' }, [std('arch')])).toBe('arch')
    expect(familyName({ family: 'arch' }, [])).toBeUndefined()
    expect(familyName({}, [std('arch')])).toBeUndefined()
  })

  it('says nothing without a banner, "a standard design" before a made design with a family, and the family after', () => {
    const wide = [{ width: 728, height: 90 }]
    const square = [{ width: 1080, height: 1080 }]
    expect(bannerLine(square, undefined, [])).toBeUndefined()
    expect(bannerLine(wide, undefined, [])).toBe('Banners follow a standard design')
    expect(bannerLine(wide, std('diagonal'), [])).toBe('Banners follow a standard design')
    expect(bannerLine(wide, made('m', { family: 'arch', familyName: 'Arch' }), [])).toBe('Banners follow Arch')
    expect(bannerLine(wide, made('m'), [])).toBe('Banners follow a standard design')
  })
})

const block = (over: JsonObject = {}): JsonObject => ({
  outcome: 'fallback',
  templateId: 'arch',
  name: 'Arch',
  source: 'standard',
  candidates: [],
  reason: 'unavailable',
  message:
    'The model did not design these creatives because Gemini is not set up for designs. The creatives use the standard design Arch.',
  ...over
})

describe('what a production did about the design', () => {
  it('reads result.design as the studio writes it, and nothing from a shape it does not know', () => {
    expect(produceDesignOf({ design: block() })).toMatchObject({
      outcome: 'fallback',
      templateId: 'arch',
      name: 'Arch',
      source: 'standard',
      reason: 'unavailable'
    })
    expect(
      produceDesignOf({
        design: block({
          outcome: 'made',
          source: 'model',
          index: 2,
          candidates: ['made-a', 'made-b'],
          reason: null,
          message: null,
          name: 'Harbor',
          templateId: 'made-b'
        })
      })
    ).toEqual({
      outcome: 'made',
      templateId: 'made-b',
      name: 'Harbor',
      source: 'model',
      candidates: ['made-a', 'made-b'],
      index: 2
    })
    expect(produceDesignOf(undefined)).toBeUndefined()
    expect(produceDesignOf({})).toBeUndefined()
    expect(produceDesignOf({ design: 'x' })).toBeUndefined()
    expect(produceDesignOf({ design: [] })).toBeUndefined()
    expect(produceDesignOf({ design: block({ outcome: 'designed' }) })).toBeUndefined()
    expect(produceDesignOf({ design: block({ name: '' }) })).toBeUndefined()
    expect(produceDesignOf({ design: block({ templateId: 3 }) })).toBeUndefined()
  })

  const view = (over: Partial<CampaignDesignView> = {}): CampaignDesignView => ({
    campaignId: 'c',
    mode: 'ai',
    writerAvailable: false,
    legalRequired: false,
    next: 'fallback',
    current: { templateId: 'arch', source: 'standard', name: 'Arch', idea: '' },
    ...over
  })

  it("keeps the studio's sentence only while the campaign is still the model's and still has the design that production used (positive control first)", () => {
    const produced = produceDesignOf({ design: block() })
    expect(designNote(view(), produced)).toContain('The creatives use the standard design Arch.')
    expect(designNote(view({ mode: 'standard' }), produced)).toBeUndefined()
    expect(
      designNote(view({ current: { templateId: 'orbit', source: 'standard', name: 'Orbit', idea: '' } }), produced)
    ).toBeUndefined()
    expect(designNote(view(), produceDesignOf({ design: block({ outcome: 'kept' }) }))).toBeUndefined()
    expect(designNote(view(), produceDesignOf({ design: block({ outcome: 'made' }) }))).toBeUndefined()
    expect(designNote(view(), undefined)).toBeUndefined()
    expect(designNote(undefined, produced)).toBeUndefined()
  })

  it("takes the note from the studio's last production when the newest ended job has no design block (a cancelled or failed one)", () => {
    const lastProduction = { jobId: 'j1', design: produceDesignOf({ design: block() })! }
    const v = view({ lastProduction })
    const noteFor = (jobResult: JsonObject | undefined) =>
      designNote(v, produceDesignOf(jobResult) ?? v.lastProduction?.design)
    expect(noteFor(undefined)).toContain('The creatives use the standard design Arch.')
    expect(noteFor({})).toContain('The creatives use the standard design Arch.')
    // a newer job that has its own block wins over the studio's last production
    expect(noteFor({ design: block({ outcome: 'made' }) })).toBeUndefined()
    // the guards still apply: a standard campaign shows nothing
    expect(designNote(view({ mode: 'standard', lastProduction }), lastProduction.design)).toBeUndefined()
  })

  it('never shows the code: with no sentence there is no note', () => {
    expect(designNote(view(), produceDesignOf({ design: block({ message: null }) }))).toBeUndefined()
  })

  it('tells the card what to say: a made design with its maker when the studio names it, the sentence for a fallback, nothing for a kept design', () => {
    const finish = (data: JsonObject) => [
      {
        seq: 5,
        at: '',
        type: 'stageFinished',
        stage: 'design',
        message: 'The creatives use Harbor, the one design by Gemini that passed the checks.',
        data
      }
    ]
    const madeJob = {
      result: {
        design: block({
          outcome: 'made',
          source: 'model',
          name: 'Harbor',
          templateId: 'made-b',
          reason: null,
          message: null
        })
      },
      events: finish({ outcome: 'made', provider: 'gemini', model: 'gemini-3.8-flash' })
    }
    expect(designLine(madeJob)).toEqual({ kind: 'made', name: 'Harbor', by: 'Gemini' })
    expect(designLine({ ...madeJob, events: finish({ outcome: 'made' }) })).toEqual({ kind: 'made', name: 'Harbor' })
    expect(designLine({ ...madeJob, events: [] })).toEqual({ kind: 'made', name: 'Harbor' })
    expect(designLine({ result: { design: block() }, events: [] })).toEqual({
      kind: 'fallback',
      message: expect.stringContaining('The creatives use the standard design Arch.')
    })
    expect(designLine({ result: { design: block({ outcome: 'kept' }) }, events: [] })).toBeUndefined()
    expect(designLine({ result: { runId: 'r', built: 3, failed: 0, blocked: 0 }, events: [] })).toBeUndefined()
  })
})

describe("the matrix's Design row", () => {
  const info = (over: Partial<DesignInfo> = {}): DesignInfo => ({
    templateId: 'arch',
    source: 'standard',
    name: 'Arch',
    idea: '',
    ...over
  })

  it("draws a design the way the cards do: a model's design names its maker and model, a file's is imported, a standard one is standard", () => {
    expect(
      byParts(listedOf(info({ source: 'model', provider: 'gemini', model: 'gemini-3.8-flash', templateId: 'made-a' })))
    ).toEqual({ who: 'Gemini', model: 'gemini-3.8-flash' })
    expect(byParts(listedOf(info({ source: 'file', templateId: 'made-a' })))).toEqual({ who: 'Imported' })
    expect(byParts(listedOf(info()))).toEqual({ who: 'Standard design' })
    expect(canRevise(listedOf(info({ source: 'model', provider: 'gemini' })))).toBe(true)
    expect(canRevise(listedOf(info()))).toBe(false)
  })

  it("says what the next production does in a few words, and the studio's sentence only for the one reason it gives", () => {
    const own = { source: 'standard' as const }
    const model = { source: 'model' as const }
    expect(nextWords({ next: 'design', current: own })).toBe('Gemini designs next')
    expect(nextWords({ next: 'design', current: own }, 'OpenAI')).toBe('OpenAI designs next')
    expect(nextWords({ next: 'fallback', current: model })).toBe('Standard design next')
    expect(nextWords({ next: 'fallback', current: own })).toBeUndefined() // a standard design again: nothing new
    expect(nextWords({ next: 'keep', current: model })).toBeUndefined()
    expect(nextWords({ next: 'standard', current: own })).toBeUndefined()
    expect(nextReasonNote({ next: 'fallback', nextReason: 'unavailable', unavailableNote: NOTE })).toBe(NOTE)
    expect(nextReasonNote({ next: 'fallback', nextReason: 'legalRequired', unavailableNote: NOTE })).toBeUndefined()
    expect(nextReasonNote({ next: 'design', nextReason: 'unavailable', unavailableNote: NOTE })).toBeUndefined()
    expect(nextReasonNote({ next: 'fallback', nextReason: 'unavailable' })).toBeUndefined()
  })
})
