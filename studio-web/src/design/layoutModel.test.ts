import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/http'
import type { Format, Job, JobEvent, ProviderInfo } from '../api/types'
import {
  actionWords,
  makerDialogTitle,
  newDesignsTip,
  rowNewDesignsTip,
  reviseOff,
  revisionAfterNew,
  revisionName,
  campaignSheet,
  campaignUsedNotice,
  countFromEvents,
  countOf,
  creativeFirst,
  designerWords,
  generateBody,
  LAYOUT_WORDS,
  layoutIdsOf,
  layoutPreviewUrl,
  layoutWriterName,
  makerAvailability,
  outcomeOf,
  previewFormats,
  previewLayout,
  previewScale,
  refusalOf,
  requestedOf,
  slotsFromEvents,
  slotWords,
  sourceWords,
  squarestFormat,
  writerFromEvents,
  writerLine
} from './layoutModel'

// ---------------------------------------------------------------- data shaped as the studio sends it

const fmt = (id: string, width: number, height: number): Format => ({
  id,
  name: id,
  group: 'social',
  width,
  height,
  inDefaultSet: true
})
/** The sizes of Golden Mornings (GET /api/formats, the ones its campaign chooses). */
const SEEDED: Format[] = [
  fmt('social-square', 1080, 1080),
  fmt('social-portrait', 1080, 1350),
  fmt('story', 1080, 1920),
  fmt('social-landscape', 1200, 628),
  fmt('widescreen', 1920, 1080),
  fmt('medium-rectangle', 300, 250),
  fmt('large-rectangle', 336, 280),
  fmt('leaderboard', 728, 90),
  fmt('large-leaderboard', 970, 90),
  fmt('billboard', 970, 250),
  fmt('half-page', 300, 600),
  fmt('wide-skyscraper', 160, 600),
  fmt('skyscraper', 120, 600),
  fmt('mobile-banner', 320, 50),
  fmt('large-mobile-banner', 320, 100)
]

let seq = 0
const ev = (type: string, message: string, data?: JobEvent['data'], stage?: string): JobEvent => ({
  seq: ++seq,
  at: '2026-12-05T22:01:21.257Z',
  type,
  message,
  ...(stage ? { stage } : {}),
  ...(data ? { data } : {})
})
const start = (count = 3): JobEvent[] => {
  seq = 0
  return [
    ev('queued', 'The job is waiting for its turn.'),
    ev('started', 'The job started.'),
    ev(
      'stageStarted',
      'Asking Gemini for ' + count + ' layouts.',
      { count, provider: 'gemini', model: 'gemini-3.8-flash', promptVersion: 1 },
      'ask'
    )
  ]
}
const called = (index: number, attempt: number, ok = true, error?: string) =>
  ev(
    'providerCall',
    ok ? 'Gemini returned a layout in 0.2 s.' : 'Gemini did not return a layout after 0.0 s: ' + error,
    {
      provider: 'gemini',
      model: 'gemini-3.8-flash',
      purpose: 'layout',
      index,
      attempt,
      ms: 213,
      ok,
      ...(error ? { error } : {})
    }
  )
const proving = (index: number) =>
  ev('stageStarted', 'Checking layout ' + index + ' on 17 sizes.', { index, sizes: 17 }, 'prove')
const refused = (index: number, attempt: number, final: boolean, problems: string[]) =>
  ev(
    'layoutRefused',
    'Layout ' + index + ' was refused: ' + problems[0],
    { index, attempt, final, stage: 'rules', problems },
    'ask'
  )
const saved = (index: number, layoutId: string, name: string, attempts = 1) =>
  ev('layoutSaved', 'Layout ' + index + ' is ready: ' + name + '.', { layoutId, index, name, attempts }, 'ask')

const job = (status: Job['status'], rest: Partial<Job> = {}): Job => ({
  id: 'job_abcdefghijkl',
  kind: 'designLayout',
  campaignId: 'migasol-golden-mornings',
  status,
  request: { count: 3 },
  createdAt: '2026-12-05T22:01:20.000Z',
  events: [],
  ...rest
})

const gemini = (rest: Partial<ProviderInfo> = {}): ProviderInfo => ({
  id: 'gemini',
  available: true,
  usesReference: true,
  model: 'gemini-nano-banana-2.1',
  isPlaceholder: false,
  note: 'Ready',
  layoutModel: 'gemini-3.8-flash',
  ...rest
})
const NO_KEY = 'Not available: set GEMINI_API_KEY in the .env file and restart the studio.'
const placeholder: ProviderInfo = {
  id: 'placeholder',
  available: true,
  usesReference: false,
  isPlaceholder: true,
  note: 'Draws a flat stand-in picture.'
}

// ---------------------------------------------------------------- the three previews

describe('previewFormats', () => {
  it('takes the tallest, the squarest and the widest size that is not a banner, in that order', () => {
    expect(previewFormats(SEEDED).map((f) => f.id)).toEqual(['half-page', 'social-square', 'social-landscape'])
  })
  it('never repeats a size', () => {
    expect(previewFormats([fmt('story', 1080, 1920), fmt('social-portrait', 1080, 1350)]).map((f) => f.id)).toEqual([
      'story',
      'social-portrait'
    ])
    expect(previewFormats([fmt('social-square', 1080, 1080)]).map((f) => f.id)).toEqual(['social-square'])
  })
  it('leaves banners out, and draws nothing for a campaign that has only banners', () => {
    expect(
      previewFormats([fmt('leaderboard', 728, 90), fmt('skyscraper', 120, 600), fmt('billboard', 970, 250)])
    ).toEqual([])
    expect(previewFormats([])).toEqual([])
  })
  it('prefers the larger of two sizes of the same shape', () => {
    expect(previewFormats([fmt('a-small', 300, 300), fmt('b-big', 1080, 1080)]).map((f) => f.id)).toEqual(['b-big'])
  })
  it('names the squarest size for a card in the picker', () => {
    expect(squarestFormat(SEEDED)?.id).toBe('social-square')
    expect(squarestFormat([fmt('leaderboard', 728, 90)])).toBeUndefined()
  })
  it('sits three previews as one collage whose columns make them the same height, fewer in a row', () => {
    const three = previewFormats(SEEDED)
    expect(previewLayout(three)).toEqual({ kind: 'collage', columns: '0.762fr 1fr' })
    expect(previewLayout(three.slice(0, 2))).toEqual({ kind: 'row' })
    expect(previewLayout([])).toEqual({ kind: 'row' })
  })
  it('asks the studio for a scale that is sharp enough and no larger', () => {
    expect(previewScale(fmt('story', 1080, 1920), 360)).toBe(0.25)
    expect(previewScale(fmt('half-page', 300, 600), 360)).toBe(1)
    expect(previewScale(fmt('tiny', 100, 100), 360)).toBe(2)
    expect(
      layoutPreviewUrl(
        { campaignId: 'migasol-golden-mornings', productId: 'hot-cake-mix', locale: 'en' },
        fmt('social-square', 1080, 1080),
        'made-v8co4768'
      )
    ).toBe(
      '/api/campaigns/migasol-golden-mornings/preview.png?productId=hot-cake-mix&formatId=social-square&locale=en&templateId=made-v8co4768&scale=0.5'
    )
    expect(
      layoutPreviewUrl(
        { campaignId: 'c', productId: 'p', locale: 'en' },
        fmt('social-square', 1080, 1080),
        'made-v8co4768',
        240
      )
    ).toContain('scale=0.25')
  })
})

// ---------------------------------------------------------------- the events of a job, as slots

describe('slotsFromEvents', () => {
  it('shows every slot waiting before the job starts, then asking', () => {
    seq = 0
    const queued = [ev('queued', 'The job is waiting for its turn.')]
    expect(slotsFromEvents(queued).map((s) => slotWords(s.state))).toEqual([
      'Waiting\u2026',
      'Waiting\u2026',
      'Waiting\u2026'
    ])
    expect(slotsFromEvents(start()).map((s) => slotWords(s.state))).toEqual([
      'Asking\u2026',
      'Asking\u2026',
      'Asking\u2026'
    ])
  })

  it('tells the layouts apart by their index while their events interleave: asking, checking, 2nd try', () => {
    const events = [
      ...start(),
      called(1, 1),
      proving(1),
      called(2, 1),
      proving(2),
      refused(2, 1, false, [
        'square: the text sits on the picture; move it, or put an opaque panel over the picture behind it.'
      ])
    ]
    const slots = slotsFromEvents(events)
    expect(slots.map((s) => [s.index, slotWords(s.state)])).toEqual([
      [1, 'Checking\u2026'],
      [2, '2nd try\u2026'],
      [3, 'Asking\u2026']
    ])
    // the second call comes back, and its proof begins
    const later = [
      ...events,
      ev('warning', 'Layout 2: asking again with the reasons.', { index: 2 }, 'ask'),
      called(2, 2),
      proving(2)
    ]
    expect(slotsFromEvents(later)[1]?.state).toBe('checking')
  })

  it('ends a slot with its layout, with its refusal and its reasons, or with the failed call', () => {
    const reasons = [
      'Not valid layout data: the top level has the key "layout", which is not one of: name, idea, type, layouts, headlineAccent.',
      'second reason'
    ]
    const events = [
      ...start(),
      called(1, 1),
      proving(1),
      saved(1, 'made-v8co4768', 'Split Window'),
      called(2, 1),
      refused(2, 1, true, reasons),
      called(3, 1, false, 'Gemini returned HTTP 429: Resource has been exhausted.')
    ]
    const [one, two, three] = slotsFromEvents(events)
    expect(one).toMatchObject({ state: 'ready', layoutId: 'made-v8co4768', name: 'Split Window' })
    expect(two).toMatchObject({ state: 'refused', reasons })
    expect(three).toMatchObject({ state: 'notMade', error: 'Gemini returned HTTP 429: Resource has been exhausted.' })
  })

  it('stops every layout the job did not finish when it is cancelled (recorded: cancelled while layout 2 was being checked)', () => {
    const events = [
      ...start(3),
      called(1, 1),
      proving(1),
      saved(1, 'made-aaaaaaaa', 'Split Window'),
      called(2, 1),
      proving(2),
      ev('cancelled', 'The job was cancelled.')
    ]
    const slots = slotsFromEvents(events)
    expect(slots.map((s) => s.state)).toEqual(['ready', 'stopped', 'stopped'])
    expect(slots[0]).toMatchObject({ layoutId: 'made-aaaaaaaa', name: 'Split Window' })
    expect(slotWords('stopped')).toBe('Stopped')
  })

  it('stops a layout that was still being asked for when the job failed, and keeps the ones that ended', () => {
    const events = [
      ...start(3),
      called(1, 1),
      proving(1),
      refused(1, 1, true, ['first']),
      called(2, 1, false, 'Gemini returned status failed'),
      ev('failed', 'Gemini returned status failed')
    ]
    const slots = slotsFromEvents(events)
    expect(slots.map((s) => s.state)).toEqual(['refused', 'notMade', 'stopped'])
  })

  it('stops a slot that is still retrying when the job finishes, and does not wake it again', () => {
    const events = [
      ...start(1),
      called(1, 1),
      proving(1),
      refused(1, 1, false, ['x']),
      ev('finished', 'The job finished.')
    ]
    expect(slotsFromEvents(events)[0]?.state).toBe('stopped')
    expect(slotsFromEvents([...events, called(1, 2)])[0]?.state).toBe('stopped')
  })

  it('takes the number of slots from the first stage, and from the request until that stage has begun', () => {
    seq = 0
    expect(slotsFromEvents([], 2)).toHaveLength(2)
    expect(slotsFromEvents(start(1))).toHaveLength(1)
    expect(countFromEvents(start(3), 1)).toBe(3)
    expect(countFromEvents([], 3)).toBe(3)
  })

  it('reads the events in order of their sequence numbers, whatever order they arrived in', () => {
    const events = [...start(), called(1, 1), saved(1, 'made-aaaaaaaa', 'One')]
    expect(slotsFromEvents([...events].reverse())[0]?.state).toBe('ready')
  })

  it('names who was asked, from the first stage', () => {
    expect(writerFromEvents(start())).toEqual({ provider: 'gemini', model: 'gemini-3.8-flash' })
    expect(writerFromEvents([])).toBeUndefined()
    expect(writerLine('gemini', 'gemini-3.8-flash')).toBe('Gemini \u00b7 gemini-3.8-flash')
    expect(writerLine('gemini', undefined)).toBe('Gemini')
  })
})

// ---------------------------------------------------------------- how a job ended

describe('outcomeOf', () => {
  it('is still working while the job is queued or running, and before the job is known', () => {
    expect(outcomeOf(undefined, [])).toEqual({ kind: 'working' })
    expect(outcomeOf(job('queued'), [])).toEqual({ kind: 'working' })
    expect(outcomeOf(job('running'), [])).toEqual({ kind: 'working' })
  })

  it('counts what a job that succeeded made and refused, from its result', () => {
    const result = { layoutIds: ['made-aaaaaaaa', 'made-bbbbbbbb'], refused: 1 }
    expect(outcomeOf(job('succeeded', { result }), [])).toEqual({ kind: 'made', saved: 2, refused: 1 })
    expect(outcomeOf(job('succeeded', { result: { layoutIds: ['made-aaaaaaaa'], refused: 0 } }), [])).toEqual({
      kind: 'made',
      saved: 1,
      refused: 0
    })
    expect(layoutIdsOf(result)).toEqual(['made-aaaaaaaa', 'made-bbbbbbbb'])
    expect(layoutIdsOf(undefined)).toEqual([])
  })

  it('is cancelled for a cancelled job, which keeps what it saved', () => {
    expect(outcomeOf(job('cancelled', { result: { layoutIds: ['made-aaaaaaaa'], refused: 0 } }), [])).toEqual({
      kind: 'cancelled'
    })
  })

  it('is "none passed" when answers came and were refused for good (recorded: two refused answers)', () => {
    const events = [
      ...start(1),
      called(1, 1),
      proving(1),
      refused(1, 1, false, ['first']),
      ev('warning', 'Layout 1: asking again with the reasons.', { index: 1 }, 'ask'),
      called(1, 2),
      proving(1),
      refused(1, 2, true, ['second']),
      ev('failed', 'No layout passed the checks.')
    ]
    expect(outcomeOf(job('failed', { error: 'No layout passed the checks.' }), events)).toEqual({ kind: 'nonePassed' })
  })

  it("is a failure with the studio's own sentence when every call failed (recorded: a reply with status failed)", () => {
    const events = [
      ...start(1),
      called(1, 1, false, 'Gemini returned status failed'),
      ev('warning', 'Layout 1 was not made: Gemini returned status failed', { index: 1 }, 'ask'),
      ev('failed', 'Gemini returned status failed')
    ]
    expect(outcomeOf(job('failed', { error: 'Gemini returned status failed' }), events)).toEqual({
      kind: 'failed',
      message: 'Gemini returned status failed'
    })
    expect(slotsFromEvents(events)[0]).toMatchObject({ state: 'notMade', error: 'Gemini returned status failed' })
  })

  it('invents nothing the job did not send: no count of refused layouts and no sentence are made up', () => {
    expect(outcomeOf(job('succeeded', { result: { layoutIds: ['made-aaaaaaaa'] } }), [])).toEqual({
      kind: 'made',
      saved: 1,
      refused: undefined
    })
    expect(outcomeOf(job('failed'), [ev('failed', 'x')])).toEqual({ kind: 'failed', message: undefined })
  })

  it('is a failure for the store being full, which no answer refused', () => {
    const sentence =
      '200 made layouts are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read. Choose other layouts for those campaigns, or wait for those jobs to finish.'
    const events = [
      ...start(1),
      called(1, 1),
      proving(1),
      ev(
        'warning',
        'Layout 1 passed, but the most made layouts are stored and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read.',
        { index: 1 },
        'ask'
      ),
      ev('failed', sentence)
    ]
    expect(outcomeOf(job('failed', { error: sentence }), events)).toEqual({ kind: 'failed', message: sentence })
  })

  it('says "Try again" only where asking again can succeed', () => {
    expect(actionWords(undefined)).toBe('Make 3 designs')
    expect(actionWords({ kind: 'made', saved: 2, refused: 1 })).toBe('Make 3 designs')
    expect(actionWords({ kind: 'cancelled' })).toBe('Make 3 designs')
    expect(actionWords({ kind: 'nonePassed' })).toBe('Try again')
    expect(actionWords({ kind: 'failed', message: 'x' })).toBe('Try again')
    expect(actionWords(refusalOf(new ApiError({ status: 429, code: 'busy', message: 'x' })))).toBe('Try again')
    expect(actionWords(refusalOf(new ApiError({ status: 422, code: 'legal_required', message: 'x' })))).toBe(
      'Make 3 designs'
    )
  })
})

// ---------------------------------------------------------------- a refusal before any job

describe('refusalOf: every code the studio answers generate with, to its state', () => {
  const e = (status: number, code: string, message: string) => new ApiError({ status, code: code as never, message })
  const cases: [string, ApiError, string, boolean][] = [
    ['no key', e(409, 'provider_unavailable', NO_KEY), 'unavailable', false],
    [
      'a model name that cannot be sent',
      e(
        409,
        'provider_unavailable',
        'The setting GEMINI_LAYOUT_MODEL is not a model name: use lower-case letters, digits, dots and hyphens, 64 characters at most.'
      ),
      'unavailable',
      false
    ],
    [
      'the brief is not complete',
      e(422, 'invalid', 'The creative brief is not complete, so no layout can be made yet.'),
      'briefIncomplete',
      false
    ],
    [
      'the legal line is required',
      e(
        422,
        'legal_required',
        'Layouts cannot be made while the legal line is marked required. Mark it as not required in the brief, or choose one of the standard designs that come with the studio.'
      ),
      'legalRequired',
      false
    ],
    [
      'another job is running for the campaign',
      e(409, 'conflict', 'Layouts are already being made for this campaign.'),
      'running',
      true
    ],
    [
      'the store is full',
      e(
        409,
        'layout_limit',
        '200 made layouts are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read. Choose other layouts for those campaigns, or wait for those jobs to finish.'
      ),
      'full',
      false
    ],
    [
      'the studio is busy',
      e(429, 'busy', 'The studio already has 4 jobs queued or running. Wait for one to finish, or cancel one.'),
      'studioBusy',
      true
    ],
    [
      'a direction the studio refuses',
      e(400, 'bad_request', 'The "direction" must be at most 200 characters, but has 201.'),
      'invalidRequest',
      false
    ],
    ['an unknown campaign', e(404, 'not_found', 'There is no campaign gone.'), 'gone', false],
    [
      'the studio cannot be reached',
      new ApiError({
        status: 0,
        code: 'network',
        message: 'The studio server could not be reached. Check that it is running, then try again.'
      }),
      'offline',
      true
    ],
    ['an error of the studio itself', e(500, 'internal', 'Something broke.'), 'failed', true]
  ]
  for (const [name, error, kind, retry] of cases) {
    it(name + ' is "' + kind + '" and keeps the studio\'s sentence', () => {
      expect(refusalOf(error)).toEqual({ kind, message: error.message, retry })
    })
  }
  it('is a failure that can be tried again for anything that is not an answer of the studio', () => {
    expect(refusalOf(new TypeError('boom'))).toEqual({ kind: 'failed', message: 'boom', retry: true })
    expect(refusalOf('x')).toMatchObject({ kind: 'failed', retry: true })
  })
})

// ---------------------------------------------------------------- the tile

describe('makerAvailability', () => {
  it('needs a campaign that exists first', () => {
    expect(makerAvailability({ hasCampaign: false, providers: [gemini()], briefOpen: false })).toEqual({
      ready: false,
      reason: LAYOUT_WORDS.saveFirst
    })
    expect(LAYOUT_WORDS.saveFirst).toBe('Create the campaign first')
  })
  it('names the missing key before the missing campaign: with no key nothing else helps', () => {
    expect(
      makerAvailability({
        hasCampaign: false,
        providers: [gemini({ available: false, layoutModel: undefined, note: NO_KEY }), placeholder],
        briefOpen: false
      })
    ).toEqual({ ready: false, reason: 'Needs a Gemini key', note: NO_KEY })
    expect(makerAvailability({ hasCampaign: false, providers: [placeholder], briefOpen: true })).toMatchObject({
      ready: false,
      reason: LAYOUT_WORDS.needsKey
    })
  })
  it('asks for the campaign while the key is not known yet or could not be read', () => {
    expect(makerAvailability({ hasCampaign: false, providers: undefined, briefOpen: false })).toEqual({
      ready: false,
      reason: LAYOUT_WORDS.saveFirst
    })
    expect(
      makerAvailability({ hasCampaign: false, providers: undefined, providersFailed: true, briefOpen: false })
    ).toEqual({ ready: false, reason: LAYOUT_WORDS.saveFirst })
  })
  it("needs a Gemini key, and carries the studio's own note about it", () => {
    expect(
      makerAvailability({
        hasCampaign: true,
        providers: [gemini({ available: false, layoutModel: undefined, note: NO_KEY }), placeholder],
        briefOpen: false
      })
    ).toEqual({ ready: false, reason: 'Needs a Gemini key', note: NO_KEY })
    expect(makerAvailability({ hasCampaign: true, providers: [placeholder], briefOpen: false })).toMatchObject({
      ready: false,
      reason: 'Needs a Gemini key'
    })
  })
  it('asks the person to finish the brief while the studio still names problems in it', () => {
    expect(makerAvailability({ hasCampaign: true, providers: [gemini()], briefOpen: true })).toEqual({
      ready: false,
      reason: 'Finish the brief first'
    })
  })
  it('is ready with the model the studio names, or with none when it names none', () => {
    expect(makerAvailability({ hasCampaign: true, providers: [gemini()], briefOpen: false })).toEqual({
      ready: true,
      model: 'gemini-3.8-flash',
      provider: 'gemini'
    })
    expect(
      makerAvailability({ hasCampaign: true, providers: [gemini({ layoutModel: undefined })], briefOpen: false })
    ).toEqual({ ready: true, model: undefined, provider: 'gemini' })
  })
  it("names the provider the studio says writes layouts, and its model, and asks for that provider's key", () => {
    const openai = (rest: Partial<ProviderInfo> = {}): ProviderInfo => ({
      id: 'openai',
      available: true,
      usesReference: false,
      model: 'gpt-image-2.5-sunburst',
      isPlaceholder: false,
      note: 'Ready',
      layoutModel: 'gpt-6.2-sol',
      writesLayouts: true,
      ...rest
    })
    const quiet = gemini({ layoutModel: undefined, writesLayouts: false })
    expect(makerAvailability({ hasCampaign: true, providers: [quiet, openai()], briefOpen: false })).toEqual({
      ready: true,
      model: 'gpt-6.2-sol',
      provider: 'openai'
    })
    const NO_OPENAI_KEY = 'Not available: set OPENAI_API_KEY in the .env file and restart the studio.'
    expect(
      makerAvailability({
        hasCampaign: true,
        providers: [quiet, openai({ available: false, layoutModel: undefined, note: NO_OPENAI_KEY })],
        briefOpen: false
      })
    ).toEqual({ ready: false, reason: 'Needs an OpenAI key', note: NO_OPENAI_KEY })
    expect(writerLine('openai', 'gpt-6.2-sol')).toBe('OpenAI \u00b7 gpt-6.2-sol')
  })
  it('waits quietly for the provider list, and leaves it to the studio when the list cannot be read', () => {
    expect(makerAvailability({ hasCampaign: true, providers: undefined, briefOpen: false })).toEqual({
      ready: false,
      reason: ''
    })
    expect(
      makerAvailability({ hasCampaign: true, providers: undefined, providersFailed: true, briefOpen: false })
    ).toMatchObject({ ready: true })
  })
})

describe('the words that name who designs', () => {
  const entry = (id: string, writesLayouts?: boolean): ProviderInfo => ({
    id,
    available: true,
    usesReference: false,
    isPlaceholder: false,
    note: 'Ready',
    ...(writesLayouts === undefined ? {} : { writesLayouts })
  })
  it("names Gemini when the list is not loaded or says nothing, today's words", () => {
    expect(layoutWriterName(undefined)).toBe('Gemini')
    expect(layoutWriterName([])).toBe('Gemini')
    expect(layoutWriterName([entry('gemini'), entry('openai')])).toBe('Gemini')
    expect(designerWords()).toEqual({
      willDesign: 'Gemini will design',
      letModel: 'Let Gemini design',
      nextDesign: 'Gemini designs next'
    })
  })
  it('names Gemini when the studio marks Gemini as the one that writes layouts', () => {
    expect(designerWords(layoutWriterName([entry('gemini', true), entry('openai', false)]))).toEqual(designerWords())
  })
  it('names OpenAI, by its display name, when the studio marks it as the one that writes layouts', () => {
    const name = layoutWriterName([entry('gemini', false), entry('openai', true)])
    expect(name).toBe('OpenAI')
    expect(designerWords(name)).toEqual({
      willDesign: 'OpenAI will design',
      letModel: 'Let OpenAI design',
      nextDesign: 'OpenAI designs next'
    })
  })
})

describe('a candidate', () => {
  it('says where it came from in a word', () => {
    expect(sourceWords({ source: 'file' })).toBe('Imported')
    expect(sourceWords({ source: 'model', provider: 'gemini' })).toBe('Gemini')
  })
})

// ---------------------------------------------------------------- revising a layout

describe('what one press asks for', () => {
  it('asks for three layouts, with the direction only when one was written', () => {
    expect(generateBody('')).toEqual({ count: 3 })
    expect(generateBody('   ')).toEqual({ count: 3 })
    expect(generateBody('  Big headline  ')).toEqual({ count: 3, direction: 'Big headline' })
  })

  it('asks for one layout from one layout, always with its line (the studio says when the line is blank)', () => {
    const revising = { layoutId: 'made-1', name: 'Harbor' }
    expect(generateBody('Bigger headline', revising)).toEqual({
      count: 1,
      fromLayoutId: 'made-1',
      direction: 'Bigger headline'
    })
    expect(generateBody('', revising)).toEqual({ count: 1, fromLayoutId: 'made-1', direction: '' })
  })

  it('names the provider a person picked, for a new request and for a revision, and leaves it out otherwise', () => {
    const revising = { layoutId: 'made-1', name: 'Harbor' }
    expect(generateBody('', undefined, {}, 'openai')).toEqual({ count: 3, provider: 'openai' })
    expect(generateBody('Big', undefined, { style: 'bold' }, 'gemini')).toEqual({
      count: 3,
      provider: 'gemini',
      direction: 'Big',
      style: 'bold'
    })
    expect(generateBody('Bigger', revising, {}, 'openai')).toEqual({
      count: 1,
      fromLayoutId: 'made-1',
      direction: 'Bigger',
      provider: 'openai'
    })
    expect(generateBody('', undefined, {}, undefined)).toEqual({ count: 3 })
    expect(JSON.stringify(generateBody('Big'))).toBe('{"count":3,"direction":"Big"}')
  })

  it('counts what a request asked for', () => {
    expect(countOf(undefined)).toBe(3)
    expect(countOf({ layoutId: 'made-1', name: 'Harbor' })).toBe(1)
  })

  it('reads how many a running job was asked for from its own request', () => {
    expect(requestedOf({ request: { count: 1, fromLayoutId: 'made-1', direction: 'x' } })).toBe(1)
    expect(requestedOf({ request: { count: 2 } })).toBe(2)
    expect(requestedOf({ request: {} })).toBe(3)
    expect(requestedOf({ request: { count: 0 } })).toBe(3)
    expect(requestedOf({ request: { count: 'three' } })).toBe(3)
  })

  it('says "Revise" on the button of a revision, and "Try again" only where asking again can succeed', () => {
    const revising = { layoutId: 'made-1', name: 'Harbor' }
    expect(actionWords(undefined, revising)).toBe('Revise')
    expect(actionWords({ kind: 'made', saved: 1, refused: 0 }, revising)).toBe('Revise')
    expect(actionWords({ kind: 'nonePassed' }, revising)).toBe('Try again')
    expect(actionWords({ kind: 'failed', message: 'x' }, revising)).toBe('Try again')
    expect(
      actionWords(refusalOf(new ApiError({ status: 409, code: 'provider_unavailable', message: 'x' })), revising)
    ).toBe('Revise')
  })

  it('shows the one slot of a revision', () => {
    const slots = slotsFromEvents([], 1)
    expect(slots).toHaveLength(1)
    expect(slots[0]?.state).toBe('waiting')
  })
})

// ---------------------------------------------------------------- in the editor

describe('creativeFirst: the sizes a candidate is drawn at in the editor', () => {
  const ids = (list: readonly { id: string }[]) => list.map((f) => f.id)

  it("draws this creative's own size first, then the other sizes the brief draws", () => {
    expect(
      ids(
        creativeFirst(
          SEEDED,
          SEEDED.find((f) => f.id === 'social-square')
        )
      )
    ).toEqual(['social-square', 'half-page', 'social-landscape'])
  })

  it("draws three at most, with a size the brief does not draw (a banner) still first when it is the creative's own", () => {
    const banner = fmt('leaderboard', 728, 90)
    expect(ids(creativeFirst([...SEEDED, banner], banner))).toEqual(['leaderboard', 'half-page', 'social-square'])
  })

  it("keeps the creative first even when its size is not among the campaign's sizes any more", () => {
    expect(ids(creativeFirst(SEEDED, fmt('story', 1080, 1920)))).toEqual(['story', 'half-page', 'social-square'])
  })

  it("falls back to the brief's own three sizes when the creative's size is not known", () => {
    expect(ids(creativeFirst(SEEDED, undefined))).toEqual(ids(previewFormats(SEEDED)))
  })

  it("draws only the creative's own size for a campaign without sizes, and nothing when that is not known either", () => {
    expect(ids(creativeFirst([], fmt('story', 1080, 1920)))).toEqual(['story'])
    expect(creativeFirst([], undefined)).toEqual([])
  })
})

describe("campaignSheet: what a person is told before a layout becomes the campaign's", () => {
  it("names the layout and gives only the studio's own counts", () => {
    const sheet = campaignSheet('Harbor', { documents: 12, approved: 5 })
    expect(sheet.title).toBe('Use Harbor for the campaign?')
    expect(sheet.consequences).toEqual([
      { label: 'Creatives', detail: '12' },
      { label: 'Approved now', detail: '5' }
    ])
    expect(sheet.body).toMatch(/laid out again/)
  })

  it('says nothing is laid out again when no creative is made yet, and lists no number', () => {
    const sheet = campaignSheet('Harbor', { documents: 0, approved: 0 })
    expect(sheet.consequences).toEqual([])
    expect(sheet.body).toBe('No creative is made yet, so nothing is laid out again.')
  })
})

describe('the words of the layout actions', () => {
  it('has the words the screens quote', () => {
    expect(LAYOUT_WORDS.revise).toBe('Revise')
    expect(LAYOUT_WORDS.whatShouldChange).toBe('What should change?')
    expect(LAYOUT_WORDS.remove).toBe('Remove')
    expect(LAYOUT_WORDS.removeTitle).toBe('Remove design?')
    expect(LAYOUT_WORDS.removeConfirm).toBe('Remove design')
    expect(LAYOUT_WORDS.keepIt).toBe('Keep it')
    expect(LAYOUT_WORDS.current).toBe('Current')
    expect(LAYOUT_WORDS.useHere).toBe('Use here')
    expect(LAYOUT_WORDS.useForCampaign).toBe('Use for campaign')
    expect(LAYOUT_WORDS.layoutChanged).toBe('Design changed. Undo history cleared.')
  })

  it('names the maker and the section in design words', () => {
    expect(LAYOUT_WORDS.tile).toBe('New designs')
    expect(LAYOUT_WORDS.designNow).toBe('Design now')
    expect(LAYOUT_WORDS.newDesignsTitle).toBe('Ask for 3 new designs.')
    expect(LAYOUT_WORDS.reviseThis).toBe('Revise this design')
    expect(LAYOUT_WORDS.reviseThisTitle).toBe('Ask for one change to this design.')
    expect(LAYOUT_WORDS.followTitle).toBe('Designs are being made. Open to follow them.')
    expect(LAYOUT_WORDS.beingMade).toBe('Designs are being made. Wait until they are ready.')
    expect(LAYOUT_WORDS.make).toBe('Make 3 designs')
    expect(LAYOUT_WORDS.added).toBe('Design added.')
    expect(LAYOUT_WORDS.rejected).toBe('Design rejected.')
    expect(LAYOUT_WORDS.removed).toBe('Design removed.')
    expect(LAYOUT_WORDS.section).toBe('Design')
    expect(LAYOUT_WORDS.designs).toBe('Designs')
    expect(LAYOUT_WORDS.standardDesigns).toBe('Standard designs')
    expect(LAYOUT_WORDS.standard).toBe('Standard design')
    expect(LAYOUT_WORDS.thisCreativeOnly).toBe('This creative only')
  })

  it('says "Use for campaign" in design words when creatives exist', () => {
    expect(campaignSheet('Harbor', { documents: 4, approved: 1 }).body).toBe(
      'Every creative that follows the campaign\u2019s design is laid out again, and its approval is asked for again where the creative changes.'
    )
    expect(campaignSheet('Harbor', { documents: 4, approved: 1 }).title).toBe('Use Harbor for the campaign?')
  })
})

describe('campaignUsedNotice: what the editor says once the campaign has the layout', () => {
  it('says the layout changed when this creative follows the campaign', () => {
    expect(campaignUsedNotice('Harbor', true)).toBe('Design changed. Undo history cleared.')
  })

  it("says this creative stays as it was when it has a layout of its own, and names the campaign's layout", () => {
    expect(campaignUsedNotice('Harbor', false)).toBe(
      'The campaign uses Harbor now. This creative has a design of its own, so it stays as it was.'
    )
  })
})

describe('what the maker dialog is called', () => {
  it('is "New designs", or "Revise <name>" for the design being revised, and the brief\'s own word when it has one', () => {
    expect(makerDialogTitle(undefined)).toBe('New designs')
    expect(makerDialogTitle('Charcoal and Copper')).toBe('Revise Charcoal and Copper')
    expect(makerDialogTitle(undefined, LAYOUT_WORDS.designNow)).toBe('Design now')
  })

  it('comes from the job while one runs, and from the mode the maker is in when none does', () => {
    expect(revisionName(true, 'Orbit', undefined)).toBe('Orbit')
    expect(revisionName(true, undefined, 'Orbit')).toBeUndefined()
    expect(revisionName(false, 'Orbit', undefined)).toBeUndefined()
    expect(revisionName(false, 'Orbit', 'Arch')).toBe('Arch')
  })

  it('drops a revision left from before when new designs are asked for, unless a job runs', () => {
    const revising = { layoutId: 'made-1', name: 'Orbit' }
    expect(revisionAfterNew(revising, false)).toBeUndefined()
    expect(revisionAfterNew(revising, true)).toBe(revising)
    expect(revisionAfterNew(undefined, false)).toBeUndefined()
  })
})

describe('when a design can be revised, and what the button for new designs says', () => {
  const ready = { ready: true as const }
  const off = { ready: false as const, reason: 'Needs a Gemini key', note: 'Add a key.' }

  it('cannot be revised while designs are being made, and says why', () => {
    expect(reviseOff(ready, false)).toBeUndefined()
    expect(reviseOff(ready, true)).toEqual({ reason: 'Designs are being made. Wait until they are ready.' })
  })

  it("keeps the studio's reason when it is off for another reason too", () => {
    expect(reviseOff(off, false)).toEqual({ reason: 'Needs a Gemini key', note: 'Add a key.' })
    expect(reviseOff(off, true)).toEqual({ reason: 'Needs a Gemini key', note: 'Add a key.' })
  })

  it("says what it asks for, how to follow designs being made, or the studio's note when it is off", () => {
    expect(newDesignsTip(ready, false, false)).toBe('Ask for 3 new designs.')
    expect(newDesignsTip(ready, true, false)).toBe('Designs are being made. Open to follow them.')
    expect(newDesignsTip(ready, true, true)).toBe('Ask for 3 new designs.')
    expect(newDesignsTip(off, false, false)).toBe('Add a key.')
  })

  it('says in the creatives row why it is off, even where the studio gave no note', () => {
    const open = { ready: false as const, reason: 'Finish the brief first' }
    expect(rowNewDesignsTip(open, false, false)).toBe('Finish the brief first')
    expect(rowNewDesignsTip(off, false, false)).toBe('Needs a Gemini key')
    expect(rowNewDesignsTip({ ready: false, reason: '' }, false, false)).toBeUndefined()
    expect(rowNewDesignsTip(ready, false, false)).toBe('Ask for 3 new designs.')
    expect(rowNewDesignsTip(open, true, false)).toBe('Designs are being made. Open to follow them.')
  })
})
