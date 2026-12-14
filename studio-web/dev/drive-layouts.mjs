/*
 * Drives the layout maker in a real browser against a real studio server that has no provider key: the brief's "Design and
 * sizes" step, the "Design now" tile and the maker under the cards, the candidates, Use and Reject, the picker with a made
 * layout, the editor's Design section, the studio's refusals, and the states of a job that needs a provider.
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-layouts.mjs
 *
 * No provider is called and none can be: the studio has no key. A layout on screen was drawn by the studio from a plan that
 * passed its checks: the drive hands the studio plans through the import route (dev/fixtures/layouts/good.json and the others)
 * and uses the layouts that come out. What needs a provider is shown by answering the page's own requests, and each such check
 * has "(stubbed)" in its name: the list of providers (the page then offers the tile; everything it asks the studio after that is
 * the studio's real answer, including the refusals) and the job of "Make 3 designs" with its recorded events
 * (dev/fixtures/layouts/job-events.json: working, a refused card, a provider failure, none passed, cancelled). The stub answers
 * the job's own address and its list of jobs; it answers the job's event stream "not found" unless a check stubs the live stream
 * (the Revise checks do), so the polling path of the page (it asks for the job again every second and a half) and the live stream
 * are both driven. The recorded events of one job keep their sequence numbers rising from 1 (a later scenario continues an earlier
 * one), as the real stream does.
 *
 * The second half is the editor's maker and the actions on a made layout: "New designs" in the editor (disabled with the studio's
 * reason, then open), the "Current" card, "Use here" and "Use for campaign" on candidates the studio drew from imported plans, the
 * refusal of the step after an accept (stubbed), Revise (the job and the live event stream are stubbed; the studio's own refusals
 * are not), Remove for real (the studio's in_use refusal, then a removal), and the picker at 2320 wide.
 *
 * It works on copies of Golden Mornings that it makes and deletes (the seeded campaigns are only read), and it deletes every
 * layout it made, so the studio is as it was found. Pictures: layouts-*.png and s2l-*.png in SHOTS.
 */
import { readFileSync } from 'node:fs'
import {
  BASE,
  SHOTS,
  api,
  check,
  clearActivity,
  finish,
  openBrowser,
  showAllStandard,
  standardDesigns,
  stubProviders
} from './drive-lib.mjs'

const fixture = (name) => JSON.parse(readFileSync(new URL('./fixtures/layouts/' + name, import.meta.url), 'utf8'))
const GOOD = fixture('good.json')
const OUT_OF_RANGE = fixture('out-of-range.json')
const UNEXPECTED_KEY = fixture('unexpected-key.json')
const LONG_NAME = fixture('long-name.json')
const EVENTS = fixture('job-events.json').scenarios

const SEEDED_ID = 'migasol-golden-mornings'
const OTHER_BRAND_ID = 'summer-refresh'
const COPY = 'layouts-drive-copy'
const LEGAL = 'layouts-drive-legal'
const OPEN = 'layouts-drive-open'
/** A job id is job_ and 12 letters or digits; each press of the button gets its own, as the studio's would. */
const jobIdFor = (n) => 'job_layoutsdrv' + String(n).padStart(2, '0')
const NO_KEY = 'Not available: add a Gemini key in Settings.'
const ID = /made-[a-z0-9]{8}/

const { browser, page, pageErrors } = await openBrowser({ allow: [400] })
const madeCampaigns = []
const madeLayouts = new Set()

const S = (name, ok, detail = '') => check(name + ' (stubbed)', ok, detail)
const text = () => page.evaluate(() => document.body.innerText)
const settle = (ms = 500) => page.waitForTimeout(ms)
const A = (m, p, b) => api(m, BASE + p, b)
const layoutsOf = async () => (await A('GET', '/api/layouts')).json.items
const templateIds = async (query = '') => (await A('GET', '/api/templates' + query)).json.map((t) => t.id)
const part = page.locator('.bf-part-template > button.disc-head')
const active = () =>
  page.evaluate(() => ({
    id: document.activeElement?.id,
    text: document.activeElement?.textContent?.trim().slice(0, 40),
    tag: document.activeElement?.tagName,
    label: document.activeElement?.getAttribute('aria-label')
  }))

async function shot(name, { scroll = '.bf-templates', second = true, s2l = false } = {}) {
  const put = async () => {
    await settle(300)
    if (scroll) await page.evaluate((s) => document.querySelector(s)?.scrollIntoView({ block: 'start' }), scroll)
    await settle(250)
  }
  await put()
  await page.screenshot({ path: s2l ? SHOTS + '/s2l-' + name + '.png' : SHOTS + '/layouts-' + name + '-1440.png' })
  if (!second) return
  await page.setViewportSize({ width: 2320, height: 1290 })
  await put()
  await page.screenshot({ path: s2l ? SHOTS + '/s2l-' + name + '-2320.png' : SHOTS + '/layouts-' + name + '-2320.png' })
  await page.setViewportSize({ width: 1440, height: 900 })
  await settle(250)
}

async function openStep(id) {
  await page.goto(BASE + '/campaigns/' + id)
  await page.waitForSelector('.cp-brief .bf-part-template')
  if ((await part.getAttribute('aria-expanded')) !== 'true') await part.click()
  await page.waitForSelector('.bf-tpl')
  await page.waitForLoadState('networkidle', { timeout: 8000 }).catch(() => {})
  await settle(400)
}

/** The job of "Make 3 designs", answered from recorded events. */
async function stubJob(campaignId, layoutId) {
  // live: { head } answers the job at first with only its first events and as running, and gives the rest on the event stream (then "end"); gets and streams record what the page asked
  const st = {
    status: 'running',
    events: [],
    result: undefined,
    error: undefined,
    posted: [],
    cancelled: 0,
    listedId: undefined,
    layoutId,
    request: { count: 3 },
    live: undefined,
    gets: 0,
    streams: []
  }
  const events = (name) => JSON.parse(JSON.stringify(EVENTS[name]).replaceAll('__LAYOUT__', st.layoutId))
  const body = (id) => {
    const early = st.live && !st.live.served
    const status = early ? 'running' : st.status
    return {
      id,
      kind: 'designLayout',
      campaignId,
      status,
      request: st.request,
      createdAt: '2026-12-05T22:01:20.000Z',
      startedAt: '2026-12-05T22:01:21.000Z',
      ...(status === 'running' ? {} : { finishedAt: '2026-12-05T22:01:25.000Z' }),
      events: early ? st.events.slice(0, st.live.head) : st.events,
      ...(!early && st.result ? { result: st.result } : {}),
      ...(!early && st.error ? { error: st.error } : {})
    }
  }
  const handlers = []
  const on = async (pattern, fn) => {
    await page.route(pattern, fn)
    handlers.push([pattern, fn])
  }
  await on('**/api/campaigns/' + campaignId + '/layouts/generate', (route) => {
    if (route.request().method() !== 'POST') return route.fallback()
    st.posted.push(JSON.parse(route.request().postData() ?? '{}'))
    st.request = st.posted[st.posted.length - 1]
    if (st.live) st.live.served = false
    return route.fulfill({ status: 202, json: { jobId: jobIdFor(st.posted.length) } })
  })
  await on('**/api/jobs/job_layoutsdrv**', (route) => {
    const parts = new URL(route.request().url()).pathname.split('/')
    const id = parts[3]
    if (parts[4] === 'events') {
      if (!st.live)
        return route.fulfill({ status: 404, json: { error: { code: 'not_found', message: 'There is no such job.' } } })
      const last = Number(route.request().headers()['last-event-id'] ?? -1)
      st.streams.push(last)
      st.live.served = true
      const sse =
        st.events
          .filter((e) => e.seq > last)
          .map((e) => 'id: ' + e.seq + '\ndata: ' + JSON.stringify(e) + '\n\n')
          .join('') + 'event: end\ndata: {}\n\n'
      return route.fulfill({
        status: 200,
        headers: { 'content-type': 'text/event-stream', 'cache-control': 'no-cache' },
        body: sse
      })
    }
    if (parts[4] === undefined) st.gets++
    if (parts[4] === 'cancel') {
      st.cancelled++
      st.status = 'cancelled'
      st.events = events('cancelled')
      st.result = { layoutIds: [layoutId], refused: 0 }
    }
    return route.fulfill({ json: body(id) })
  })
  // the campaign's list of jobs (a page that has been left and opened again looks here for a job still running)
  await on('**/api/campaigns/' + campaignId + '/jobs', (route) => {
    if (route.request().method() !== 'GET' || st.status !== 'running' || st.posted.length === 0) return route.fallback()
    const { events: _events, ...summary } = body(st.listedId ?? jobIdFor(st.posted.length))
    return route.fulfill({ json: [summary] })
  })
  const set = (scenario, status, extra = {}) => {
    st.status = status
    st.events = events(scenario)
    st.result = extra.result
    st.error = extra.error
  }
  return { st, set, off: () => Promise.all(handlers.map(([p, f]) => page.unroute(p, f))) }
}

const imported = async (campaignId, plan) => {
  const r = await A('POST', '/api/campaigns/' + campaignId + '/layouts', { plan })
  if (r.status === 201) madeLayouts.add(r.json.id)
  return r
}

let before
try {
  // ---------------------------------------------------------------- 0. what the studio holds before
  before = {
    layouts: (await layoutsOf()).length,
    seededTemplates: await templateIds('?campaignId=' + SEEDED_ID),
    plainTemplates: await templateIds(),
    otherBrandTemplates: await templateIds('?campaignId=' + OTHER_BRAND_ID),
    providers: (await A('GET', '/api/providers')).json
  }
  const gemini = before.providers.find((p) => p.id === 'gemini')
  check(
    'the studio holds no made layout to begin with, and no provider key (the gemini entry is not available and names no layout model)',
    before.layouts === 0 && gemini?.available === false && !('layoutModel' in gemini),
    JSON.stringify(gemini)
  )

  // ---------------------------------------------------------------- 1. no key: the tile says so (the studio's own list, nothing stubbed)
  // The notices of jobs that ended while nobody looked stand over the bottom of the page and would catch the presses below.
  await clearActivity()
  await openStep(SEEDED_ID)
  const radios = page.locator('.bf-tpl-group [role="radio"]')
  const tile = page.locator('#bf-new-layout')
  // The studio lists the standard designs; the form draws two rows of them and the rest behind "Show all N standard designs".
  const stdCount = (await standardDesigns()).length
  await showAllStandard(page)
  check(
    'the layout cards are the standard designs the studio lists, and no card is a made one',
    (await radios.count()) === stdCount && (await page.locator('.bf-tpl[data-source="made"]').count()) === 0,
    String(await radios.count())
  )
  check(
    'the "Design now" tile comes after the cards, and is not one of the radios',
    (await tile.count()) === 1 &&
      (await page.locator('.bf-tpl-group [id="bf-new-layout"]').count()) === 0 &&
      (await tile.evaluate((el) => {
        const last = [...document.querySelectorAll('.bf-tpl-group [role="radio"]')].at(-1)
        return !!last && !!(last.compareDocumentPosition(el) & Node.DOCUMENT_POSITION_FOLLOWING)
      }))
  )
  check(
    'with no key the tile is disabled and says "Needs a Gemini key"',
    (await tile.isDisabled()) && ((await tile.textContent()) ?? '').includes('Needs a Gemini key'),
    await tile.textContent()
  )
  check(
    "its tooltip is the studio's own sentence, unchanged",
    (await tile.getAttribute('title')) === gemini.note && gemini.note === NO_KEY,
    String(await tile.getAttribute('title'))
  )
  check(
    "no maker is on the page, and nothing on it names a made layout's identifier or the key",
    (await page.locator('.lm').count()) === 0 && !ID.test(await text()) && !/GEMINI_API_KEY=/.test(await text())
  )
  await shot('no-key')

  // the new-campaign page: no campaign yet, so no made layout is listed and the tile says what to do first
  await page.goto(BASE + '/campaigns/new')
  await page.waitForSelector('.bf-part-template')
  await page.locator('.bf-part-template > button.disc-head').click()
  await page.waitForSelector('.bf-tpl')
  await settle(500)
  check(
    'on the new-campaign page with no key the tile is disabled and says "Needs a Gemini key" (the key comes before the campaign), over the standard designs only',
    (await page.locator('#bf-new-layout').isDisabled()) &&
      ((await page.locator('#bf-new-layout').textContent()) ?? '').includes('Needs a Gemini key') &&
      (await showAllStandard(page), await page.locator('.bf-tpl-group [role="radio"]').count()) === stdCount
  )
  await shot('new-campaign', { second: false })

  // ---------------------------------------------------------------- 2. plans the studio refuses (the import route, real answers)
  const dup = async (id, name) => {
    const r = await A('POST', '/api/campaigns/' + SEEDED_ID + '/duplicate', { id, name })
    madeCampaigns.push(id)
    return r
  }
  check('a copy of Golden Mornings was made for the drive', (await dup(COPY, 'Layouts drive copy')).status === 201)
  const refusedPlan = await A('POST', '/api/campaigns/' + COPY + '/layouts', {
    plan: OUT_OF_RANGE.layouts ? OUT_OF_RANGE : {}
  })
  check(
    "a plan with a value out of range is refused with the studio's sentence",
    refusedPlan.status === 422 &&
      refusedPlan.json.error.code === 'layout_refused' &&
      refusedPlan.json.error.details.problems[0] ===
        'square picture zoom: 999 is too large; use a whole number from 100 to 180',
    JSON.stringify(refusedPlan.json).slice(0, 220)
  )
  const refusedKey = await A('POST', '/api/campaigns/' + COPY + '/layouts', { plan: UNEXPECTED_KEY })
  check(
    "a plan with a key the format does not know is refused with the studio's sentence",
    refusedKey.status === 422 &&
      refusedKey.json.error.details.problems[0] ===
        'Not valid layout data: the top level has the key "layout", which is not one of: name, idea, type, layouts, headlineAccent, typeSet, banners, angle.',
    JSON.stringify(refusedKey.json).slice(0, 220)
  )
  check(
    'a refused plan leaves no layout and no change in the catalog',
    (await layoutsOf()).length === 0 &&
      JSON.stringify(await templateIds('?campaignId=' + COPY)) === JSON.stringify(before.seededTemplates) &&
      JSON.stringify(await templateIds()) === JSON.stringify(before.plainTemplates)
  )

  // ---------------------------------------------------------------- 3. the maker, with the provider list as it would be with a key (stubbed)
  const candidate = await imported(COPY, GOOD)
  check(
    'the good plan is imported as a candidate: the studio proved it on its sizes, and it came from a file',
    candidate.status === 201 &&
      candidate.json.status === 'candidate' &&
      candidate.json.source === 'file' &&
      candidate.json.proof.sizes > 0,
    String(candidate.status)
  )
  const first = candidate.json
  const unstub = await stubProviders(page)
  await openStep(COPY)
  S(
    'with a key the tile is enabled and nothing is open yet',
    (await tile.isEnabled()) && (await page.locator('.lm:visible').count()) === 0
  )
  await tile.focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('.lm:visible')
  S(
    'the tile opens the maker under the cards by keyboard, and says it is open',
    (await tile.getAttribute('aria-expanded')) === 'true' &&
      (await tile.getAttribute('aria-controls')) === (await page.locator('.lm').getAttribute('id'))
  )
  const field = page.locator('.lm:visible .field input')
  S(
    'the cursor is in the one line for a direction, which is optional',
    (await field.evaluate((el) => el === document.activeElement)) &&
      ((await page.locator('.lm:visible .field label').textContent()) ?? '')
        .replace(/\s+/g, ' ')
        .includes('Direction (optional)')
  )
  const make = page.locator('.lm:visible .lm-act button')
  S(
    'there is one button to ask, with the writer named quietly beside it',
    (await make.count()) === 1 &&
      ((await make.textContent()) ?? '').trim() === 'Make 3 designs' &&
      ((await page.locator('.lm:visible .lm-writer').textContent()) ?? '') === 'Gemini · gemini-3.8-flash' + '',
    (await page.locator('.lm:visible .lm-writer').textContent()) ?? ''
  )
  await shot('maker-open')
  await page.keyboard.press('Escape')
  S(
    'Escape closes the maker and the focus goes back to the tile',
    (await page.locator('.lm:visible').count()) === 0 &&
      (await tile.evaluate((el) => el === document.activeElement)) &&
      (await tile.getAttribute('aria-expanded')) === 'false'
  )
  await tile.click()
  await page.waitForSelector('.lm:visible')

  // the studio's real refusals, shown as they came (the page asks the real studio; only the provider list was stubbed)
  await make.click()
  await page.waitForSelector('.lm .notice')
  const noKey = (await page.locator('.lm:visible .notice').textContent()) ?? ''
  S(
    '"Make 3 designs" without a key shows the studio\'s own sentence, and no job was made',
    noKey.includes(NO_KEY) && (await A('GET', '/api/campaigns/' + COPY + '/jobs')).json.length === 0,
    noKey
  )
  S(
    'and it does not offer "Try again", because trying again cannot succeed',
    ((await make.textContent()) ?? '').trim() === 'Make 3 designs' &&
      (await page.getByRole('button', { name: 'Try again' }).count()) === 0
  )
  S(
    'the refusal is an alert, and does not name the key',
    (await page.locator('.lm:visible .notice').getAttribute('role')) === 'alert' && !/AIza|sk-/.test(noKey)
  )
  await shot('refused-no-key')
  await field.fill('x'.repeat(201))
  await field.press('Enter')
  await page.waitForFunction(
    () => /at most 200 characters/.test(document.querySelector('.lm .notice')?.textContent ?? ''),
    null,
    { timeout: 5000 }
  )
  S(
    'Enter in the line asks; a direction the studio refuses shows its sentence',
    ((await page.locator('.lm:visible .notice').textContent()) ?? '').includes(
      'The "direction" must be at most 200 characters, but has 201.'
    )
  )
  await field.fill('')
  await unstub()

  // legal line required, and a brief that is not complete: the studio's answers, from copies of the campaign
  await dup(LEGAL, 'Layouts drive legal')
  const legalView = (await A('GET', '/api/campaigns/' + LEGAL)).json
  const legalCampaign = JSON.parse(JSON.stringify(legalView.campaign))
  legalCampaign.copy.en.legalRequired = true
  await A('PUT', '/api/campaigns/' + LEGAL, { baseRevision: legalCampaign.revision, campaign: legalCampaign })
  const unstub2 = await stubProviders(page)
  await openStep(LEGAL)
  await tile.click()
  await page.waitForSelector('.lm:visible')
  await page.locator('.lm:visible .lm-act button').click()
  await page.waitForSelector('.lm .notice')
  const legalWords = (await page.locator('.lm:visible .notice').textContent()) ?? ''
  S(
    "a required legal line is refused with the studio's sentence, and trying again is not offered",
    legalWords.includes(
      'Layouts cannot be made while the legal line is marked required. Mark it as not required in the brief, or choose one of the standard designs that come with the studio.'
    ) && (await page.getByRole('button', { name: 'Try again' }).count()) === 0,
    legalWords
  )
  await shot('refused-legal', { second: false })
  S('and no job was made for it', (await A('GET', '/api/campaigns/' + LEGAL + '/jobs')).json.length === 0)
  // The refusal names the brief, which is on this very page: saving it with the line not required ends the refusal (the page asks again on the next press).
  const askButton = page.locator('.lm:visible .lm-act button')
  S(
    "while the legal line is required the ask button is off and the studio's sentence is shown",
    (await askButton.isDisabled()) &&
      ((await page.locator('.lm:visible .notice').textContent()) ?? '').includes(
        'Layouts cannot be made while the legal line is marked required.'
      )
  )
  const copyPart = page.locator('.bf-part-copy > button.disc-head')
  if ((await copyPart.getAttribute('aria-expanded')) !== 'true') await copyPart.click()
  const legalSaved = page.waitForResponse(
    (r) => r.request().method() === 'PUT' && r.url().endsWith('/api/campaigns/' + LEGAL)
  )
  await page.getByRole('switch', { name: /Legal line required/ }).click()
  const legalAnswer = await legalSaved
  await page
    .waitForFunction(() => document.querySelectorAll('.lm .notice').length === 0, null, { timeout: 5000 })
    .catch(() => undefined)
  S(
    'after the brief is saved with the line not required the sentence is gone and the ask button is on again',
    legalAnswer.status() === 200 &&
      (await page.locator('.lm:visible .notice').count()) === 0 &&
      (await askButton.isEnabled()),
    String(legalAnswer.status())
  )
  // the later editor check needs the line required again
  const legalNow = (await A('GET', '/api/campaigns/' + LEGAL)).json.campaign
  legalNow.copy.en.legalRequired = true
  check(
    'the legal line was put back to required for the editor part',
    (await A('PUT', '/api/campaigns/' + LEGAL, { baseRevision: legalNow.revision, campaign: legalNow })).status === 200
  )

  await dup(OPEN, 'Layouts drive open')
  const openView = (await A('GET', '/api/campaigns/' + OPEN)).json
  const openCampaign = JSON.parse(JSON.stringify(openView.campaign))
  openCampaign.brief.message = ''
  await A('PUT', '/api/campaigns/' + OPEN, { baseRevision: openCampaign.revision, campaign: openCampaign })
  const incomplete = await A('POST', '/api/campaigns/' + OPEN + '/layouts/generate', { count: 3 })
  check(
    'the studio refuses a layout for a brief that is not complete, with its sentence and the problems',
    incomplete.status === 422 &&
      incomplete.json.error.message === 'The creative brief is not complete, so no layout can be made yet.' &&
      incomplete.json.error.details.problems.length > 0,
    JSON.stringify(incomplete.json).slice(0, 200)
  )
  await openStep(OPEN)
  S(
    'the tile of an unfinished brief is disabled and says "Finish the brief first"',
    (await tile.isDisabled()) && ((await tile.textContent()) ?? '').includes('Finish the brief first'),
    await tile.textContent()
  )
  await shot('brief-unfinished', { second: false })
  await unstub2()

  // ---------------------------------------------------------------- 4. the job, from recorded events (stubbed)
  const unstub3 = await stubProviders(page)
  const job = await stubJob(COPY, first.id)
  await openStep(COPY)
  await tile.click()
  await page.waitForSelector('.lm:visible')
  await page.locator('.lm:visible .field input').fill('bright and loud')
  job.set('working', 'running')
  await page.locator('.lm:visible .lm-act button').click()
  await page.waitForSelector('.lm-slot')
  await page
    .waitForFunction(() => document.activeElement?.textContent?.trim() === 'Cancel', null, { timeout: 5000 })
    .catch(() => undefined)
  S(
    'after asking, the focus is on Cancel',
    (await active()).text === 'Cancel' && (await page.evaluate(() => !!document.activeElement?.closest('.lm-run'))),
    JSON.stringify(await active())
  )
  const slotWords = async () =>
    await page
      .locator('.lm-slot')
      .evaluateAll((els) =>
        els.map(
          (e) => e.querySelector('.lm-slot-name')?.textContent + ': ' + e.querySelector('.lm-slot-word')?.textContent
        )
      )
  S(
    'the request carried the direction and asked for three',
    JSON.stringify(job.st.posted[0]) === JSON.stringify({ count: 3, direction: 'bright and loud' }),
    JSON.stringify(job.st.posted)
  )
  S(
    'while it runs: three slots with their words "Checking…", "2nd try…" and "Asking…"',
    JSON.stringify(await slotWords()) ===
      JSON.stringify(['Design 1: Checking…', 'Design 2: 2nd try…', 'Design 3: Asking…']),
    JSON.stringify(await slotWords())
  )
  const working = await page.locator('.lm').evaluate((el) => ({
    cancel: [...el.querySelectorAll('button')].some((b) => b.textContent.trim() === 'Cancel'),
    make: [...el.querySelectorAll('button')].some((b) => /Make 3/.test(b.textContent)),
    writer: el.querySelector('.lm-writer')?.textContent,
    input: el.querySelector('input')?.disabled,
    color: getComputedStyle(el.querySelector('.lm-writer')).color
  }))
  S(
    'Cancel is there, the ask button is gone, the direction line is locked, and the model is named in a muted color',
    working.cancel &&
      !working.make &&
      working.input &&
      working.writer === 'Gemini · gemini-3.8-flash' &&
      working.color !== 'rgb(25, 22, 19)',
    JSON.stringify(working)
  )
  await shot('working')
  // one layout is ready, one was refused for good, one was not made; the job ended with one saved
  job.set('succeeded', 'succeeded', { result: { layoutIds: [first.id], refused: 1 } })
  await page.waitForFunction(() => document.querySelector('.lm-slot[data-state="refused"]'), null, { timeout: 8000 })
  await settle(400)
  const refusedCard = await page.locator('.lm-slot[data-state="refused"]').evaluate((el) => ({
    word: el.querySelector('.lm-slot-word')?.textContent,
    why: el.querySelector('.lm-slot-why')?.textContent,
    more: el.querySelector('.lm-slot-more button')?.textContent?.trim(),
    dashed: getComputedStyle(el).borderTopStyle
  }))
  S(
    'a refused layout is a dashed card that says "Refused", gives the first reason, and keeps the rest under "Why"',
    refusedCard.word === 'Refused' &&
      refusedCard.dashed === 'dashed' &&
      refusedCard.why ===
        'square: the text sits on the picture; move it, or put an opaque panel over the picture behind it.' &&
      refusedCard.more === 'Why',
    JSON.stringify(refusedCard)
  )
  await page.locator('.lm-slot-more button').click()
  const rest = await page.locator('.lm-slot-more li').allTextContents()
  S(
    '"Why" lists the other reasons as the studio wrote them',
    rest.length === 2 && rest[0].startsWith('square: panel 2 crosses the text area'),
    JSON.stringify(rest)
  )
  const notMade = await page.locator('.lm-slot[data-state="notMade"]').textContent()
  S(
    'a layout whose call failed says "Not made" and gives the studio\'s sentence',
    /Not made/.test(notMade) && notMade.includes('Gemini returned HTTP 429: Resource has been exhausted.'),
    notMade
  )
  S(
    "the layout that was saved is a card of its own, and the job's row for it is gone",
    (await page.locator('.lm-slot[data-state="ready"]').count()) === 0 && (await page.locator('.lm-card').count()) === 1
  )
  S(
    'the ask button is back, and says "Make 3 designs" because trying again was not needed',
    ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim() === 'Make 3 designs' &&
      (await page.getByRole('button', { name: 'Try again' }).count()) === 0
  )
  await shot('refused-card')
  await page.locator('.lm-slot-more button').click()

  // a provider failure
  job.set('failedStatus', 'failed', { error: 'Gemini returned status failed' })
  await page.locator('.lm:visible .lm-act button').click()
  await page.waitForFunction(
    () => /Gemini returned status failed/.test(document.querySelector('.lm .notice')?.textContent ?? ''),
    null,
    { timeout: 8000 }
  )
  S(
    'a provider failure is an alert with the studio\'s sentence, and the button now says "Try again"',
    (await page.locator('.lm:visible .notice').getAttribute('role')) === 'alert' &&
      ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim() === 'Try again',
    (await page.locator('.lm:visible .notice').textContent()) ?? ''
  )
  S(
    'the call that failed shows as "Not made" with the same sentence, not as a refusal',
    (await page.locator('.lm-slot[data-state="notMade"]').count()) === 1 &&
      (await page.locator('.lm-slot[data-state="refused"]').count()) === 0
  )
  await shot('failed')

  // none passed
  job.set('nonePassed', 'failed', { error: 'No layout passed the checks.' })
  await page.locator('.lm:visible .lm-act button').click()
  await page.waitForFunction(
    () => /None passed the checks\./.test(document.querySelector('.lm .notice')?.textContent ?? ''),
    null,
    { timeout: 8000 }
  )
  await settle(300)
  S(
    'when every layout was refused the alert says "None passed the checks.", three dashed cards say why, and the button says "Try again"',
    (await page.locator('.lm-slot[data-state="refused"]').count()) === 3 &&
      ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim() === 'Try again'
  )
  await shot('none-passed')

  // cancelled
  job.set('working', 'running')
  await page.locator('.lm:visible .lm-act button').click()
  await page.waitForSelector('.lm-slot[data-state="checking"]')
  await page.getByRole('button', { name: 'Cancel', exact: true }).click()
  await page.waitForFunction(() => /Cancelled\./.test(document.querySelector('.lm')?.textContent ?? ''), null, {
    timeout: 8000
  })
  await settle(300)
  S(
    'after Cancel no layout is still being made: no row is waiting, asking, checking or retrying, and none spins',
    (await page
      .locator('.lm-slot')
      .evaluateAll(
        (els) =>
          els.filter((e) => ['waiting', 'asking', 'checking', 'retrying'].includes(e.getAttribute('data-state') ?? ''))
            .length
      )) === 0 && (await page.locator('.lm-slots .spin').count()) === 0,
    JSON.stringify(await page.locator('.lm-slot').evaluateAll((els) => els.map((e) => e.getAttribute('data-state'))))
  )
  S(
    'the rows the job did not finish say "Stopped"',
    JSON.stringify(await slotWords()) === JSON.stringify(['Design 2: Stopped', 'Design 3: Stopped']),
    JSON.stringify(await slotWords())
  )
  S(
    'after Cancel, the focus is back on the ask button',
    await page.evaluate(() => {
      const a = document.activeElement
      return (
        !!a &&
        a.tagName === 'BUTTON' &&
        !!a.closest('.lm-act') &&
        !a.closest('.lm-run') &&
        /Make 3 designs/.test(a.textContent ?? '')
      )
    }),
    JSON.stringify(await active())
  )
  S(
    'Cancel asks the studio to stop the job; the page then says "Cancelled." and keeps the finished layout',
    job.st.cancelled === 1 &&
      (await page.locator('.lm-card').count()) === 1 &&
      ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim() === 'Make 3 designs'
  )
  await shot('cancelled')

  // leaving the page while layouts are being made, and coming back: the tile says so and the maker follows the job again
  job.set('working', 'running')
  await page.locator('.lm:visible .lm-act button').click()
  await page.waitForSelector('.lm-slot[data-state="checking"]')
  await openStep(COPY)
  await page
    .waitForFunction(() => /Working…/.test(document.querySelector('#bf-new-layout')?.textContent ?? ''), null, {
      timeout: 8000
    })
    .catch(() => undefined)
  S(
    'after leaving the page while layouts are being made and coming back, the tile says "Working…"',
    ((await tile.textContent()) ?? '').includes('Working…'),
    (await tile.textContent()) ?? ''
  )
  await tile.click()
  await page.waitForSelector('.lm:visible .lm-slot[data-state="checking"]')
  S(
    'and the maker shows the job again, with Cancel and no ask button',
    (await page.getByRole('button', { name: 'Cancel', exact: true }).count()) === 1 &&
      (await page.locator('.lm:visible .lm-act:not(.lm-run .lm-act) button').count()) === 0
  )
  await page.getByRole('button', { name: 'Cancel', exact: true }).click()
  await page.waitForFunction(() => /Cancelled\./.test(document.querySelector('.lm')?.textContent ?? ''), null, {
    timeout: 8000
  })
  // asking while another job of the campaign runs (409 conflict): the page follows that job and shows no refusal
  job.set('working', 'running')
  job.st.listedId = 'job_layoutsdrv98'
  const conflict = (route) =>
    route.request().method() === 'POST'
      ? route.fulfill({
          status: 409,
          json: { error: { code: 'conflict', message: 'Layouts are already being made for this campaign.' } }
        })
      : route.fallback()
  await page.route('**/layouts/generate', conflict)
  await page.locator('.lm:visible .lm-act button').click()
  await page.waitForSelector('.lm-slot[data-state="checking"]')
  S(
    'asking while layouts are already being made follows that job instead of showing a refusal',
    (await page.getByRole('button', { name: 'Cancel', exact: true }).count()) === 1 &&
      (await page.locator('.lm:visible .notice').count()) === 0
  )
  await page.getByRole('button', { name: 'Cancel', exact: true }).click()
  await page.waitForFunction(() => /Cancelled\./.test(document.querySelector('.lm')?.textContent ?? ''), null, {
    timeout: 8000
  })
  await page.unroute('**/layouts/generate', conflict)
  job.st.listedId = undefined

  // refusals the studio would give for a busy studio or another running job: offered Try again
  for (const [status, code, message] of [
    [429, 'busy', 'The studio already has 4 jobs queued or running. Wait for one to finish, or cancel one.'],
    [409, 'conflict', 'Layouts are already being made for this campaign.'],
    [
      409,
      'layout_limit',
      '200 made layouts are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read. Choose other layouts for those campaigns, or wait for those jobs to finish.'
    ]
  ]) {
    await job.off()
    const refuse = (route) =>
      route.request().method() === 'POST'
        ? route.fulfill({ status, json: { error: { code, message } } })
        : route.fallback()
    await page.route('**/layouts/generate', refuse)
    await page.locator('.lm:visible .lm-act button').click()
    await page.waitForFunction((m) => document.querySelector('.lm .notice')?.textContent?.includes(m), message, {
      timeout: 5000
    })
    const label = ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim()
    S(
      '"' +
        code +
        '" shows the studio\'s sentence and ' +
        (code === 'layout_limit' ? 'does not offer' : 'offers') +
        ' "Try again"',
      label === (code === 'layout_limit' ? 'Make 3 designs' : 'Try again'),
      label
    )
    await page.unroute('**/layouts/generate', refuse)
  }
  await job.off()
  await unstub3()

  // ---------------------------------------------------------------- 5. the candidates, drawn by the studio (the real ones)
  const second = await imported(COPY, LONG_NAME)
  check('a second plan, with a name of 32 letters and no space, is imported', second.status === 201)
  const unstub4 = await stubProviders(page)
  await openStep(COPY)
  await tile.click()
  await page.waitForSelector('.lm-card')
  await page.waitForFunction(
    () => [...document.querySelectorAll('.lm-card img')].every((i) => i.complete && i.naturalWidth > 0),
    null,
    { timeout: 20000 }
  )
  const cards = await page.locator('.lm-card').evaluateAll((els) =>
    els.map((c) => ({
      name: c.querySelector('.lm-name')?.textContent,
      from: (() => {
        const f = c.querySelector('.lm-from')?.cloneNode(true)
        f?.querySelector('.infotip-pop')?.remove()
        return f?.textContent
      })(),
      imgs: [...c.querySelectorAll('img')].map((i) => ({ w: i.naturalWidth, src: i.getAttribute('src') })),
      buttons: [...c.querySelectorAll('.lm-actions button')].map((b) => b.textContent.trim())
    }))
  )
  S(
    'two cards, newest first: the long-named layout, then Split Window',
    cards.length === 2 && cards[0].name === LONG_NAME.name && cards[1].name === 'Split Window',
    JSON.stringify(cards.map((c) => c.name))
  )
  S(
    'each card shows three previews, all drawn by the studio for this campaign and loaded',
    cards.every(
      (c) =>
        c.imgs.length === 3 &&
        c.imgs.every(
          (i) =>
            i.w > 0 && i.src.startsWith('/api/campaigns/' + COPY + '/preview.png?') && /templateId=made-/.test(i.src)
        )
    ),
    JSON.stringify(cards[0].imgs.map((i) => i.w))
  )
  S(
    "the three are the tallest, the squarest and the widest of the campaign's sizes, each different",
    await page
      .locator('.lm-card')
      .first()
      .evaluate((c) => {
        const s = [...c.querySelectorAll('img')].map((i) => new URL(i.src, location.href).searchParams.get('formatId'))
        return JSON.stringify(s) === JSON.stringify(['half-page', 'social-square', 'social-landscape'])
      })
  )
  S(
    'each card says where it came from ("Imported") and how many sizes were checked, and offers Use, Revise and Reject',
    cards.every((c) => /^Imported · \d+ sizes checked$/.test(c.from) && c.buttons.join(',') === 'Use,Revise,Reject'),
    JSON.stringify(cards.map((c) => c.from + ' / ' + c.buttons))
  )
  S(
    'the heading counts them, and no identifier of a made layout is on the screen',
    ((await page.locator('.lm-cands h4').textContent()) ?? '').includes('Designs to review') && !ID.test(await text())
  )
  const fit = await page.evaluate(() => {
    const box = document.querySelector('.lm').getBoundingClientRect()
    return [...document.querySelectorAll('.lm *')]
      .filter((e) => e.getBoundingClientRect().right > box.right + 1 && e.getBoundingClientRect().width > 0)
      .map((e) => e.className || e.tagName)
      .slice(0, 5)
  })
  S('nothing in the maker reaches past its edge, including the 32-letter name', fit.length === 0, JSON.stringify(fit))
  const idea = page.locator('.lm-card').first().locator('.infotip-btn:not(.infotip-txt)')
  await idea.click()
  S(
    'the layout\'s idea is behind a small "i", by click or key, and Escape closes it',
    ((await page.locator('.lm-card').first().locator('.infotip-pop').first().textContent()) ?? '').startsWith(
      'The same split window'
    ) &&
      (await page.keyboard.press('Escape'),
      await page.locator('.lm-card').first().locator('.infotip-pop').first().isHidden())
  )
  await shot('candidates')

  // keyboard: Use and Reject are reached by Tab with a visible focus
  await page.locator('.lm:visible .field input').focus()
  let reached
  for (let i = 0; i < 6; i++) {
    await page.keyboard.press('Tab')
    reached = await active()
    if (reached.label === 'Use ' + LONG_NAME.name) break
  }
  const ring = await page.evaluate(() => getComputedStyle(document.activeElement).boxShadow)
  S(
    'Tab reaches "Use" of the first card, which shows a focus ring',
    reached?.label === 'Use ' + LONG_NAME.name && ring !== 'none' && ring.includes('rgb'),
    JSON.stringify(reached) + ' ' + ring
  )

  // Reject: the card goes, and the focus moves on
  await page.locator('.lm-card').first().locator('.lm-actions button', { hasText: 'Reject' }).click()
  await page.waitForFunction(() => document.querySelectorAll('.lm-card').length === 1, null, { timeout: 5000 })
  const rejected = (await layoutsOf()).find((l) => l.id === second.json.id)
  S(
    'Reject removes the card, the studio keeps the layout as rejected, and it is announced',
    rejected?.status === 'rejected' &&
      (await page.locator('.lm:visible [role="status"]').allTextContents()).join(' ').includes('Design rejected.'),
    rejected?.status
  )
  S(
    "the focus goes to the next card's first button",
    (await active()).label === 'Use Split Window',
    JSON.stringify(await active())
  )
  S(
    'a rejected layout is not a choice anywhere: not in the catalog of the campaign',
    !(await templateIds('?campaignId=' + COPY)).includes(second.json.id)
  )

  // Use: accepted, selected in the picker with its real picture, announced
  const madeBefore = await page.locator('.bf-tpl[data-source="made"]').count()
  await page.locator('.lm-card').first().locator('.lm-actions button', { hasText: 'Use' }).click()
  await page.waitForSelector('.toast')
  S('Use says "Design added."', ((await page.locator('.toast').first().textContent()) ?? '').includes('Design added.'))
  await page.waitForSelector('.bf-tpl[data-source="made"]')
  await page.waitForFunction(() => document.querySelector('.bf-tpl[data-source="made"] img')?.complete, null, {
    timeout: 15000
  })
  const madeCard = await page.locator('.bf-tpl[data-source="made"]').evaluate((el) => ({
    checked: el.getAttribute('aria-checked'),
    name: el.querySelector('b')?.textContent,
    imgW: el.querySelector('img')?.naturalWidth,
    src: el.querySelector('img')?.getAttribute('src'),
    glyph: !!el.querySelector('svg[viewBox="0 0 120 80"]'),
    spark: !!el.querySelector('[aria-label="Imported"]'),
    focused: el === document.activeElement
  }))
  // Choosing a design the model made makes the campaign the model's: the picker then shows the model's designs, and the standard ones sit behind "Use a standard design".
  const madeAfter = await page.locator('.bf-tpl[data-source="made"]').count()
  S(
    "the picker has a new card for it, selected, with the studio's picture and a spark, never a drawn stand-in",
    madeAfter === madeBefore + 1 &&
      (await radios.count()) === madeAfter &&
      (await page.getByRole('button', { name: 'Use a standard design' }).count()) === 1 &&
      madeCard.checked === 'true' &&
      madeCard.name === 'Split Window' &&
      madeCard.imgW > 0 &&
      /^\/api\/campaigns\/layouts-drive-copy\/preview\.png\?/.test(madeCard.src) &&
      !madeCard.glyph &&
      madeCard.spark,
    JSON.stringify(madeCard)
  )
  S(
    'the focus moved to the card that changed, and the candidate card left the maker',
    madeCard.focused && (await page.locator('.lm-card').count()) === 0
  )
  S(
    'the studio now lists it for the campaign (with the campaign) and for no one else',
    (await templateIds('?campaignId=' + COPY)).length === stdCount + 1 &&
      !(await templateIds()).includes(first.id) &&
      !(await templateIds('?campaignId=' + OTHER_BRAND_ID)).includes(first.id)
  )
  await shot('accepted')
  // the choice is saved with the brief, and every creative is laid out with it
  await page.waitForFunction(
    () => /All changes saved/.test(document.querySelector('.cp-save')?.textContent ?? ''),
    null,
    { timeout: 15000 }
  )
  const saved = (await A('GET', '/api/campaigns/' + COPY)).json.campaign
  const matrix = (await A('GET', '/api/campaigns/' + COPY + '/matrix')).json
  const keys = matrix.cells.filter((c) => c.exists).map((c) => c.key)
  const origins = []
  for (const k of [keys[0], keys[Math.floor(keys.length / 2)], keys[keys.length - 1]])
    origins.push((await A('GET', '/api/campaigns/' + COPY + '/documents/' + k)).json.document.origin.templateId)
  S(
    "saved: the campaign's layout is the made one, and the creatives were laid out with it",
    saved.templateId === first.id && origins.every((o) => o === first.id),
    saved.templateId + ' ' + origins.join(',')
  )
  await page.reload()
  await page.waitForSelector('.cp-brief .bf')
  await page.locator('.bf-part-template > button.disc-head').click()
  await page.waitForSelector('.bf-tpl[data-source="made"] img')
  S(
    'after a reload the made layout is still the selected card',
    (await page.locator('.bf-tpl[data-source="made"]').getAttribute('aria-checked')) === 'true' &&
      ((await part.locator('.lrow-value').textContent()) ?? '').includes('Split Window')
  )
  await unstub4()

  // the new-campaign page and another brand's campaign: a made layout of this brand is listed nowhere else
  await page.goto(BASE + '/campaigns/new')
  await page.waitForSelector('.bf-part-template')
  await page.locator('.bf-part-template > button.disc-head').click()
  await page.waitForSelector('.bf-tpl')
  await settle(400)
  check(
    'the new-campaign page still lists the standard designs only, and the tile still says "Needs a Gemini key"',
    (await showAllStandard(page), await page.locator('.bf-tpl-group [role="radio"]').count()) === stdCount &&
      ((await page.locator('#bf-new-layout').textContent()) ?? '').includes('Needs a Gemini key')
  )
  await openStep(OTHER_BRAND_ID)
  check(
    'a campaign of another brand lists the standard designs only',
    (await showAllStandard(page), await page.locator('.bf-tpl-group [role="radio"]').count()) === stdCount
  )

  // ---------------------------------------------------------------- 6. the editor: the Design section
  const editorUrl = (id) => BASE + '/campaigns/' + id + '/editor/hot-cake-mix/social-square/en'
  const serverDoc = async () =>
    (await A('GET', '/api/campaigns/' + COPY + '/documents/hot-cake-mix/social-square/en')).json.document
  await page.goto(editorUrl(COPY))
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
  await page.waitForSelector('.ed-layout')
  await showAllStandard(page, '.ed-design-fold')
  await page.waitForFunction(
    (n) =>
      [...document.querySelectorAll('.ed-layout img')].length === n &&
      [...document.querySelectorAll('.ed-layout img')].every((i) => i.complete && i.naturalWidth > 0),
    1 + stdCount,
    { timeout: 20000 }
  )
  const cardsEd = await page.locator('.ed-layout').evaluateAll((els) =>
    els.map((e) => ({
      id: e.getAttribute('data-template'),
      current: e.hasAttribute('data-current'),
      spark: !!e.querySelector('[aria-label="Imported"]'),
      text: e.innerText.replace(/\s+/g, ' ').trim()
    }))
  )
  check(
    'the Design section lists the made design first and then the standard designs the studio lists, each with a preview',
    cardsEd.length === 1 + stdCount &&
      cardsEd[0].id === first.id &&
      cardsEd[0].spark &&
      cardsEd.slice(1).every((c) => !c.spark),
    JSON.stringify(cardsEd.map((c) => c.text))
  )
  check(
    'the made design is marked Current (the campaign uses it), and no identifier is shown',
    cardsEd[0].current && !ID.test(cardsEd.map((c) => c.text).join(' '))
  )
  await page.locator('.ed-insp-scroll').evaluate((e) => e.scrollTo(0, e.scrollHeight))
  await shot('editor-list', { scroll: null })
  const switchTo = async (id) => {
    await page.locator('.ed-layout[data-template="' + id + '"]').click()
    await page.locator('dialog[open]').getByRole('button', { name: 'Use this design', exact: true }).click()
    await page.waitForFunction(
      (t) => document.querySelector('.ed-layout[data-current]')?.getAttribute('data-template') === t,
      id,
      { timeout: 20000 }
    )
    await page.waitForFunction(
      () => /^\s*Saved\s*$/.test(document.querySelector('.ed-save')?.textContent ?? ''),
      null,
      { timeout: 10000 }
    )
  }
  await switchTo('orbit')
  check('a creative can be switched away from the made layout', (await serverDoc()).origin.templateId === 'orbit')
  await switchTo(first.id)
  const back = await serverDoc()
  check('and switched back to it', back.origin.templateId === first.id && back.layers.length > 0)

  // the list is read again after a layout is accepted: one page session, no reload (the editor read its list a moment ago)
  const extra = await imported(COPY, LONG_NAME)
  const unstub5 = await stubProviders(page)
  await page.evaluate(() => {
    window.__session = 1
  })
  await page
    .getByRole('button', { name: /^Brief/ })
    .first()
    .click()
  await page.waitForSelector('.cp-brief .bf-part-template')
  if ((await part.getAttribute('aria-expanded')) !== 'true') await part.click()
  await tile.click()
  await page.waitForSelector('.lm-card')
  await page.locator('.lm-card').first().locator('.lm-actions button', { hasText: 'Use' }).click()
  await page.waitForSelector('.toast')
  await page.waitForFunction(
    () => /All changes saved/.test(document.querySelector('.cp-save')?.textContent ?? ''),
    null,
    { timeout: 15000 }
  )
  await page
    .getByRole('link', { name: /^Open .+ in the editor$/ })
    .first()
    .click()
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
  await page.waitForFunction(
    () =>
      document.querySelectorAll('.ed-layout').length === 6 &&
      [...document.querySelectorAll('.ed-layout img')].every((i) => i.complete && i.naturalWidth > 0),
    null,
    { timeout: 20000 }
  )
  const names = await page.locator('.ed-layout-title').allTextContents()
  S(
    "a layout accepted in the brief is in the editor's list at once, in the same page session (the list was read again)",
    (await page.evaluate(() => window.__session)) === 1 &&
      names.length === 6 &&
      names.some((n) => n.startsWith(LONG_NAME.name)) &&
      (await page.locator('.ed-layout[data-template="' + extra.json.id + '"]').count()) === 1,
    JSON.stringify(names)
  )
  await page.locator('.ed-insp-scroll').evaluate((e) => e.scrollTo(0, e.scrollHeight))
  await shot('editor-list-long-name', { scroll: null, second: false })
  await unstub5()

  // ---------------------------------------------------------------- 7. the maker in the editor: "New designs" in the Design section
  const named = (name) => ({ ...GOOD, name })
  const accept = (id) => A('POST', '/api/layouts/' + id + '/accept')
  const edUrl = (id, fmt = 'social-square') => BASE + '/campaigns/' + id + '/editor/hot-cake-mix/' + fmt + '/en'
  const edDoc = async (id, fmt = 'social-square') =>
    (await A('GET', '/api/campaigns/' + id + '/documents/hot-cake-mix/' + fmt + '/en')).json.document
  const openEditor = async (id, fmt = 'social-square') => {
    await page.goto(edUrl(id, fmt))
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
    await page.waitForSelector('.ed-layout')
    await page.waitForFunction(
      () => [...document.querySelectorAll('.ed-layout img')].every((i) => i.complete && i.naturalWidth > 0),
      null,
      { timeout: 20000 }
    )
    await settle(300)
  }
  const edBtn = page.locator('#ed-new-layout')
  const dlg = page.locator('.ed-maker-box')
  const dlgOpen = () => dlg.isVisible()
  const edShot = async (name, { wide = false, inspector = false } = {}) => {
    await settle(400)
    if (inspector) await page.locator('.ed-insp-scroll').evaluate((e) => e.scrollTo(0, 0))
    await page.screenshot({ path: SHOTS + '/s2l-' + name + '.png' })
    if (!wide) return
    await page.setViewportSize({ width: 2320, height: 1290 })
    await settle(600)
    await page.screenshot({ path: SHOTS + '/s2l-' + name + '-2320.png' })
    await page.setViewportSize({ width: 1440, height: 900 })
    await settle(400)
  }
  const edImagesLoaded = () =>
    page.waitForFunction(
      () => [...document.querySelectorAll('.ed-maker-box img')].every((i) => i.complete && i.naturalWidth > 0),
      null,
      { timeout: 20000 }
    )
  const seen = []
  page.on('request', (r) => seen.push(r.method() + ' ' + new URL(r.url()).pathname))
  const count = (re) => seen.filter((s) => re.test(s)).length

  const EDC = 'layouts-drive-editor'
  check('a copy for the editor part was made', (await dup(EDC, 'Layouts drive editor')).status === 201)
  const campaignBefore = (await A('GET', '/api/campaigns/' + EDC)).json
  const baseTemplate = campaignBefore.campaign.templateId
  const baseName = (await A('GET', '/api/templates?campaignId=' + EDC)).json.find((t) => t.id === baseTemplate)?.name
  const m1 = await imported(EDC, named('Harbor Split'))
  await accept(m1.json.id)
  // made layouts belong to the brand: the list shows every accepted layout of the brand, so the cards are counted against the studio's own list
  const madeHeld = async (id) =>
    (await A('GET', '/api/templates?campaignId=' + id)).json.filter((t) => t.source === 'made').length

  // no key (the studio's own answer): the button is off with the studio's reason, and so is Revise in a made layout's menu
  await openEditor(EDC)
  check(
    'the editor offers "New designs" in the section whose title is exactly "Design"',
    ((await edBtn.textContent()) ?? '').trim() === 'New designs' &&
      (await page
        .locator('.ed-sec-head', { has: page.getByRole('heading', { name: 'Design', exact: true }) })
        .locator('#ed-new-layout')
        .count()) === 1
  )
  check(
    'with no key it is disabled, says "Needs a Gemini key" and carries the studio\'s own sentence as its tooltip',
    (await edBtn.isDisabled()) &&
      ((await page.locator('.ed-layout-why').textContent()) ?? '') === 'Needs a Gemini key' &&
      (await edBtn.getAttribute('title')) === NO_KEY,
    (await page.locator('.ed-layout-why').textContent()) ?? ''
  )
  await edShot('editor-maker-disabled', { wide: true })
  check(
    'only the made layouts have a menu: the standard designs that come with the studio have none',
    (await page.locator('.ed-layout-cell').count()) === (await madeHeld(EDC)) &&
      (await page.locator('.ed-layout-more').count()) === (await madeHeld(EDC)) &&
      (await showAllStandard(page, '.ed-design-fold'), await page.locator('.ed-layout').count()) ===
        stdCount + (await madeHeld(EDC)),
    (await page.locator('.ed-layout-cell').count()) + ' cells, ' + (await madeHeld(EDC)) + ' made'
  )
  const moreBtn = page.getByRole('button', { name: 'More for Harbor Split' })
  await moreBtn.focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('.mm-item')
  const menuItems = await page.locator('.mm-item').evaluateAll((els) =>
    els.map((e) => ({
      text: e.textContent.replace(/\s+/g, ' ').trim(),
      off: e.getAttribute('aria-disabled') === 'true',
      danger: e.classList.contains('mm-danger')
    }))
  )
  check(
    'its menu holds Revise (disabled, with the reason) and then Remove last, in red',
    menuItems.length === 2 &&
      menuItems[0].text.startsWith('Revise') &&
      menuItems[0].off &&
      menuItems[0].text.includes('Needs a Gemini key') &&
      menuItems[1].text === 'Remove' &&
      menuItems[1].danger &&
      !menuItems[1].off,
    JSON.stringify(menuItems)
  )
  await edShot('editor-card-menu')
  await page.keyboard.press('Escape')
  check(
    'Escape closes the menu and the focus is back on its button',
    (await page.locator('.mm-item').count()) === 0 && (await active()).label === 'More for Harbor Split',
    JSON.stringify(await active())
  )

  // with a key (stubbed): the dialog, empty; then the candidates with the creative as it is now stood first
  const unstubE = await stubProviders(page)
  await openEditor(EDC)
  S(
    'with a key the button is enabled and no reason is given',
    (await edBtn.isEnabled()) && (await page.locator('.ed-layout-why').count()) === 0
  )
  await edBtn.focus()
  await page.keyboard.press('Enter')
  await dlg.waitFor()
  S(
    'the button opens the maker in a dialog titled "New designs", and the cursor is in the one line',
    ((await page.locator('dialog[open] h3').first().textContent()) ?? '') === 'New designs' &&
      (await page.locator('.ed-maker-box .field input').evaluate((el) => el === document.activeElement))
  )
  S(
    'it is the same maker as the brief\'s: the direction line and "Make 3 designs", with the writer named',
    ((await dlg.locator('.lm-act button').textContent()) ?? '').trim() === 'Make 3 designs' &&
      ((await dlg.locator('.lm-writer').textContent()) ?? '') === 'Gemini · gemini-3.8-flash'
  )
  await edShot('editor-maker-open', { wide: true })
  await page.keyboard.press('Escape')
  S(
    'Escape closes the dialog and the focus goes back to the button',
    !(await dlgOpen()) && (await edBtn.evaluate((el) => el === document.activeElement))
  )

  // working (stubbed): the maker shows the job like any other, and the button says so while the dialog is closed
  const jobE = await stubJob(EDC, m1.json.id)
  jobE.set('working', 'running')
  await edBtn.click()
  await dlg.waitFor()
  await dlg.locator('.lm-act button').click()
  await page.waitForSelector('.ed-maker-box .lm-slot')
  S(
    'the request asked for three, without a direction',
    JSON.stringify(jobE.st.posted[0]) === JSON.stringify({ count: 3 }),
    JSON.stringify(jobE.st.posted)
  )
  S(
    "the three rows move with the studio's words, and Cancel has the focus",
    (await dlg.locator('.lm-slot').count()) === 3 && (await active()).text === 'Cancel'
  )
  await edShot('editor-maker-working', { wide: true })
  await dlg.getByRole('button', { name: 'Close', exact: true }).click()
  await page
    .waitForFunction(() => /Working…/.test(document.querySelector('#ed-new-layout')?.textContent ?? ''), null, {
      timeout: 5000
    })
    .catch(() => undefined)
  S(
    'closing the dialog leaves the job running, and the button says "Working…"',
    !(await dlgOpen()) && ((await edBtn.textContent()) ?? '').includes('Working…') && (await edBtn.isEnabled()),
    (await edBtn.textContent()) ?? ''
  )
  await edShot('editor-button-working', { inspector: true })

  // leaving the editor while it runs, and coming back
  await page.goto(BASE + '/campaigns/' + EDC)
  await page.waitForSelector('.cp-brief .bf-part-template')
  if ((await part.getAttribute('aria-expanded')) !== 'true') await part.click()
  await page.waitForSelector('.bf-tpl')
  await page
    .waitForFunction(() => /Working…/.test(document.querySelector('#bf-new-layout')?.textContent ?? ''), null, {
      timeout: 8000
    })
    .catch(() => undefined)
  S(
    'the brief page of the same campaign says "Working…" on its tile while the editor\'s job runs',
    ((await tile.textContent()) ?? '').includes('Working…'),
    (await tile.textContent()) ?? ''
  )
  await openEditor(EDC)
  await page
    .waitForFunction(() => /Working…/.test(document.querySelector('#ed-new-layout')?.textContent ?? ''), null, {
      timeout: 8000
    })
    .catch(() => undefined)
  S(
    'coming back to the editor, the button says "Working…" at once',
    ((await edBtn.textContent()) ?? '').includes('Working…'),
    (await edBtn.textContent()) ?? ''
  )
  await edBtn.click()
  await dlg.waitFor()
  await page.waitForSelector('.ed-maker-box .lm-slot[data-state="checking"]')
  S(
    'opening it shows the job again, with Cancel and no ask button',
    (await dlg.getByRole('button', { name: 'Cancel', exact: true }).count()) === 1 &&
      (await dlg.locator('.lm-act:not(.lm-run .lm-act) button').count()) === 0
  )
  await dlg.getByRole('button', { name: 'Cancel', exact: true }).click()
  await page.waitForFunction(
    () => /Cancelled\./.test(document.querySelector('.ed-maker-box')?.textContent ?? ''),
    null,
    { timeout: 8000 }
  )
  S(
    'Cancel stops it: the dialog says "Cancelled." and the button is "New designs" again',
    jobE.st.cancelled === 1 && ((await edBtn.textContent()) ?? '').trim() === 'New designs'
  )
  await jobE.off()
  await page.keyboard.press('Escape')

  // candidates: the studio's own drawings, this creative first, "Current" first of the cards
  const c1 = await imported(EDC, named('Harbor Tall'))
  const c2 = await imported(EDC, named('Harbor Wide'))
  await openEditor(EDC)
  await edBtn.click()
  await dlg.waitFor()
  await dlg.locator('.lm-card[data-layout-card]').first().waitFor()
  await edImagesLoaded()
  const cardsM = await dlg.locator('.lm-cands li').evaluateAll((els) =>
    els.map((c) => ({
      current: c.classList.contains('lm-current'),
      name: c.querySelector('.lm-name')?.textContent,
      from: c.querySelector('.lm-from')?.textContent,
      buttons: [...c.querySelectorAll('button')].map((b) => b.textContent.trim()),
      actions: [...c.querySelectorAll('.lm-actions button')].map((b) => b.textContent.trim()),
      imgs: [...c.querySelectorAll('img')].map((i) => i.getAttribute('src'))
    }))
  )
  S(
    '"Current" stands first, as a card that is not a button, named for the layout this creative has now',
    cardsM[0]?.current && cardsM[0].buttons.length === 0 && cardsM[0].from === 'Current' && cardsM[0].name === baseName,
    JSON.stringify(cardsM[0])
  )
  S(
    "the studio's own picture of this creative is on it (its render, not a stand-in)",
    /^\/api\/campaigns\/layouts-drive-editor\/documents\/hot-cake-mix\/social-square\/en\/render\.png/.test(
      cardsM[0]?.imgs[0] ?? ''
    ),
    cardsM[0]?.imgs[0]
  )
  S(
    'the candidates follow, newest first, each with Use here, Use for campaign, Revise and Reject',
    cardsM.length === 3 &&
      cardsM[1].name === 'Harbor Wide' &&
      cardsM[2].name === 'Harbor Tall' &&
      cardsM.slice(1).every((c) => c.actions.join(',') === 'Use here,Use for campaign,Revise,Reject'),
    JSON.stringify(cardsM.map((c) => c.name + ':' + c.actions))
  )
  const fmtsOf = (srcs) => srcs.map((s) => new URL(s, 'http://x').searchParams.get('formatId'))
  S(
    "each candidate is drawn on THIS creative first (the square), then on the campaign's other sizes",
    cardsM
      .slice(1)
      .every(
        (c) =>
          c.imgs.length === 3 &&
          fmtsOf(c.imgs)[0] === 'social-square' &&
          new Set(fmtsOf(c.imgs)).size === 3 &&
          c.imgs.every((s) => /templateId=made-/.test(s))
      ),
    JSON.stringify(cardsM.slice(1).map((c) => fmtsOf(c.imgs)))
  )
  await edShot('editor-maker-candidates', { wide: true })
  S(
    'the drawings reach nowhere past the dialog, and no identifier of a layout is on the screen',
    (await page.evaluate(() => {
      const box = document.querySelector('.ed-maker-box').getBoundingClientRect()
      return [...document.querySelectorAll('.ed-maker-box *')].filter(
        (e) => e.getBoundingClientRect().right > box.right + 1 && e.getBoundingClientRect().width > 0
      ).length
    })) === 0 && !ID.test(await text())
  )

  // double press on "Use here": one accept, one rebuild
  const before1 = { accept: count(/^POST \/api\/layouts\/[^/]+\/accept$/), rebuild: count(/\/rebuild$/) }
  await dlg.getByRole('button', { name: 'Use here Harbor Tall', exact: true }).dblclick()
  await page.waitForFunction(
    () =>
      [...document.querySelectorAll('.toast')].some((t) =>
        /Design changed\. Undo history cleared\./.test(t.textContent ?? '')
      ),
    null,
    { timeout: 20000 }
  )
  await settle(600)
  S(
    'a double press accepts the layout once and builds the creative once',
    count(/^POST \/api\/layouts\/[^/]+\/accept$/) - before1.accept === 1 && count(/\/rebuild$/) - before1.rebuild === 1,
    JSON.stringify({
      accept: count(/^POST \/api\/layouts\/[^/]+\/accept$/) - before1.accept,
      rebuild: count(/\/rebuild$/) - before1.rebuild
    })
  )
  const afterHere = await edDoc(EDC)
  const campaignAfterHere = (await A('GET', '/api/campaigns/' + EDC)).json.campaign
  S(
    '"Use here" gave this creative the layout and left the campaign\'s layout as it was',
    afterHere.origin.templateId === c1.json.id && campaignAfterHere.templateId === baseTemplate,
    afterHere.origin.templateId + ' ' + campaignAfterHere.templateId
  )
  S(
    'the studio holds the layout as accepted now',
    (await layoutsOf()).find((l) => l.id === c1.json.id)?.status === 'accepted'
  )
  S(
    'the dialog closed, and the notice says what happened',
    !(await dlgOpen()) &&
      (
        (await page.locator('.toast', { hasText: 'Design changed. Undo history cleared.' }).first().textContent()) ?? ''
      ).includes('Design changed. Undo history cleared.')
  )
  S(
    'the focus is back on "New designs"',
    await edBtn.evaluate((el) => el === document.activeElement),
    JSON.stringify(await active())
  )
  S(
    'the undo history is cleared, and the list in the inspector reads again: the layout is there and marked Current',
    (await page.getByRole('button', { name: 'Undo' }).isDisabled()) &&
      (await page.locator('.ed-layout[data-template="' + c1.json.id + '"][data-current]').count()) === 1 &&
      (await page.locator('.ed-layout-cell').count()) === (await madeHeld(EDC))
  )
  // what the dialog is called follows what the maker is doing: the design being revised, or new designs
  const closeDlg = () => dlg.locator('.ed-maker-head').getByRole('button', { name: 'Close', exact: true }).click()
  const dlgTitle = async () => ((await page.locator('dialog[open] h3').first().textContent()) ?? '').trim()
  await page.getByRole('button', { name: 'Revise this design', exact: true }).click()
  await dlg.waitFor()
  S(
    '"Revise this design" opens the maker titled "Revise Harbor Tall"',
    (await dlgTitle()) === 'Revise Harbor Tall',
    await dlgTitle()
  )
  await closeDlg()
  await edBtn.click()
  await dlg.waitFor()
  S(
    'then "New designs" opens it asking for new designs: the title is "New designs" and no revision is left',
    (await dlgTitle()) === 'New designs' && (await dlg.locator('.lm-rev').count()) === 0,
    await dlgTitle()
  )
  await closeDlg()
  await page.getByRole('button', { name: 'More for Harbor Tall' }).focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('.mm-item')
  await page.keyboard.press('Enter')
  await dlg.waitFor()
  S(
    '"Revise" in the menu of its card opens the maker titled "Revise Harbor Tall"',
    (await dlgTitle()) === 'Revise Harbor Tall',
    await dlgTitle()
  )
  await dlg.locator('.lm-rev').getByRole('button', { name: 'Cancel', exact: true }).click()
  await settle(300)
  S(
    'and the Cancel of the revision brings the title back to "New designs"',
    (await dlgTitle()) === 'New designs',
    await dlgTitle()
  )
  await closeDlg()
  await edShot('editor-after-use-here', { wide: true })

  // accept ok, next step refused (stubbed): the layout stays accepted, the studio's sentence is shown, nothing else changed
  const refusal = 'The layout does not fit the square: the headline needs 180 px and 120 px are free.'
  const stopRebuild = (route) =>
    route.request().method() === 'POST'
      ? route.fulfill({ status: 422, json: { error: { code: 'invalid', message: refusal } } })
      : route.fallback()
  await page.route('**/rebuild', stopRebuild)
  await edBtn.click()
  await dlg.waitFor()
  await dlg.locator('.lm-card[data-layout-card]').first().waitFor()
  const wideHere = dlg.getByRole('button', { name: 'Use here Harbor Wide', exact: true })
  await wideHere.focus()
  await page.keyboard.press('Enter')
  await page.waitForFunction(
    (m) => document.querySelector('.ed-maker-box .notice')?.textContent?.includes(m),
    refusal,
    { timeout: 8000 }
  )
  S(
    "the studio's refusal of the step after the accept is shown in the dialog, as it wrote it, and the dialog stays open",
    (await dlgOpen()) &&
      ((await dlg.locator('.notice').textContent()) ?? '').includes(refusal) &&
      (await dlg.locator('.notice').getAttribute('role')) === 'alert'
  )
  S(
    'the layout is accepted all the same and is in the list behind; the creative kept the layout it had',
    (await layoutsOf()).find((l) => l.id === c2.json.id)?.status === 'accepted' &&
      (await edDoc(EDC)).origin.templateId === c1.json.id &&
      (await dlg.locator('.lm-card[data-layout-card]').count()) === 0
  )
  await edShot('editor-maker-refused', { wide: true })
  await page.unroute('**/rebuild', stopRebuild)
  await page.keyboard.press('Escape')
  await page.waitForSelector('.ed-layout[data-template="' + c2.json.id + '"]')
  S(
    'closing it shows the list with the layout that was accepted (it can be chosen from there)',
    (await page.locator('.ed-layout[data-template="' + c2.json.id + '"]').count()) === 1
  )

  // "Use for campaign": the studio's own numbers in the sheet, nothing changes until it is confirmed
  const c3 = await imported(EDC, named('Harbor Square'))
  const counts = (await A('GET', '/api/campaigns/' + EDC)).json.counts
  await edBtn.click()
  await dlg.waitFor()
  await dlg.locator('.lm-card[data-layout-card]').first().waitFor()
  await edImagesLoaded()
  await dlg.getByRole('button', { name: 'Use for campaign Harbor Square', exact: true }).click()
  await page.waitForSelector('dialog[open] .cs')
  const sheetE = await page.locator('dialog[open] .cs').evaluate((el) => ({
    title: el.querySelector('h3')?.textContent,
    rows: [...el.querySelectorAll('.cs-body li')].map((li) => li.textContent.replace(/\s+/g, ' ').trim()),
    body: el.querySelector('.cs-body')?.firstChild?.textContent,
    buttons: [...el.querySelectorAll('button')].map((b) => b.textContent.trim()),
    focus: document.activeElement?.textContent?.trim()
  }))
  S(
    '"Use for campaign" asks first: the sheet names the layout and gives the studio\'s own counts',
    sheetE.title === 'Use Harbor Square for the campaign?' &&
      sheetE.rows.map((r) => r.replace(/\s+/g, '')).join(',') ===
        'Creatives' + counts.documents + ',Approvednow' + counts.approved,
    JSON.stringify(sheetE)
  )
  S(
    'its safe way out has the focus, and nothing was accepted or changed yet',
    sheetE.focus === 'Cancel' &&
      (await layoutsOf()).find((l) => l.id === c3.json.id)?.status === 'candidate' &&
      (await A('GET', '/api/campaigns/' + EDC)).json.campaign.templateId === baseTemplate
  )
  await edShot('editor-campaign-sheet', { wide: true })
  await page.keyboard.press('Escape')
  S(
    'Escape leaves the sheet and changes nothing',
    (await page.locator('dialog[open] .cs').count()) === 0 &&
      (await dlgOpen()) &&
      (await layoutsOf()).find((l) => l.id === c3.json.id)?.status === 'candidate'
  )
  await dlg.getByRole('button', { name: 'Use for campaign Harbor Square', exact: true }).click()
  await page.waitForSelector('dialog[open] .cs')
  // the step after the accept is refused (stubbed): the campaign keeps its layout, the layout is accepted
  const stopCampaign = (route) =>
    route.request().method() === 'PUT'
      ? route.fulfill({
          status: 409,
          json: {
            error: {
              code: 'revision_conflict',
              message: 'The campaign changed since you opened it. Open it again to see the new version.'
            }
          }
        })
      : route.fallback()
  await page.route('**/api/campaigns/' + EDC, stopCampaign)
  await page.keyboard.press('Tab')
  await page.keyboard.press('Enter')
  await page.waitForFunction(
    () =>
      /The campaign changed since you opened it/.test(
        document.querySelector('.ed-maker-box .notice')?.textContent ?? ''
      ),
    null,
    { timeout: 8000 }
  )
  S(
    "when the campaign cannot be changed after the accept, the studio's sentence is shown, the layout is accepted, the campaign keeps its layout",
    (await layoutsOf()).find((l) => l.id === c3.json.id)?.status === 'accepted' &&
      (await A('GET', '/api/campaigns/' + EDC)).json.campaign.templateId === baseTemplate &&
      (await page.locator('dialog[open] .cs').count()) === 0
  )
  await page.unroute('**/api/campaigns/' + EDC, stopCampaign)
  await page.keyboard.press('Escape')

  // the campaign is saved with the layout, then this creative cannot follow (the rebuild is refused, stubbed): the sentence starts with what is true of the campaign
  const c3b = await imported(EDC, named('Harbor Sash'))
  await edBtn.click()
  await dlg.waitFor()
  await dlg.locator('.lm-card[data-layout-card]').first().waitFor()
  await page.route('**/rebuild', stopRebuild)
  await dlg.getByRole('button', { name: 'Use for campaign Harbor Sash', exact: true }).click()
  await page.waitForSelector('dialog[open] .cs')
  await page.getByRole('button', { name: 'Use for campaign', exact: true }).click()
  await page.waitForFunction(
    (m) => document.querySelector('.ed-maker-box .notice')?.textContent?.includes(m),
    'The campaign uses Harbor Sash now. ' + refusal,
    { timeout: 15000 }
  )
  S(
    'when the campaign is saved with the layout and this creative then cannot follow, the sentence starts "The campaign uses Harbor Sash now." and goes on with the studio\'s own',
    (await A('GET', '/api/campaigns/' + EDC)).json.campaign.templateId === c3b.json.id &&
      (await page.locator('dialog[open] .cs').count()) === 0 &&
      (await dlgOpen())
  )
  await page.unroute('**/rebuild', stopRebuild)
  await page.keyboard.press('Escape')

  // the real thing, by keyboard: the sheet's Tab goes to the one action, Enter confirms
  await page.waitForFunction(
    () => ![...document.querySelectorAll('.toast')].some((t) => /Design changed/.test(t.textContent ?? '')),
    null,
    { timeout: 15000 }
  )
  const c4 = await imported(EDC, named('Harbor Banner'))
  await edBtn.click()
  await dlg.waitFor()
  await dlg.locator('.lm-card[data-layout-card]').first().waitFor()
  const hereBtn = dlg.getByRole('button', { name: 'Use for campaign Harbor Banner', exact: true })
  await hereBtn.focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('dialog[open] .cs')
  await page.keyboard.press('Tab')
  S(
    'Tab in the sheet reaches "Use for campaign"',
    (await active()).text === 'Use for campaign',
    JSON.stringify(await active())
  )
  await page.keyboard.press('Enter')
  await page.waitForFunction(
    () =>
      [...document.querySelectorAll('.toast')].some((t) =>
        /The campaign uses Harbor Banner now/.test(t.textContent ?? '')
      ),
    null,
    { timeout: 20000 }
  )
  await settle(600)
  const campaignNow = (await A('GET', '/api/campaigns/' + EDC)).json.campaign
  const docNow = await edDoc(EDC)
  S(
    '"Use for campaign" gave the campaign the layout and accepted it; this creative, which has a design of its own (from "Use here"), kept it',
    campaignNow.templateId === c4.json.id &&
      (await layoutsOf()).find((l) => l.id === c4.json.id)?.status === 'accepted' &&
      docNow.origin.templateId === c1.json.id &&
      docNow.origin.templateOverridden === true,
    campaignNow.templateId + ' ' + docNow.origin.templateId
  )
  S(
    'and the notice says so: the campaign uses it now, this creative stays as it was (it does not say the layout changed)',
    (
      (await page.locator('.toast', { hasText: 'The campaign uses Harbor Banner now' }).first().textContent()) ?? ''
    ).includes('The campaign uses Harbor Banner now. This creative has a design of its own, so it stays as it was.') &&
      (await page.locator('.toast', { hasText: 'Design changed' }).count()) === 0
  )
  S(
    'the dialog closed and the focus is on "New designs"',
    !(await dlgOpen()) && (await edBtn.evaluate((el) => el === document.activeElement)),
    JSON.stringify(await active())
  )
  await edShot('editor-after-use-campaign-own-layout', { wide: false })

  // a creative that follows the campaign takes the campaign's new layout
  const c5 = await imported(EDC, named('Harbor Portrait'))
  await openEditor(EDC, 'social-portrait')
  check(
    "the portrait creative follows the campaign (no layout of its own) and shows the campaign's layout as current",
    (await edDoc(EDC, 'social-portrait')).origin.templateOverridden !== true &&
      (await page.locator('.ed-layout[data-template="' + c4.json.id + '"][data-current]').count()) === 1
  )
  await edBtn.click()
  await dlg.waitFor()
  await dlg.locator('.lm-card[data-layout-card]').first().waitFor()
  await edImagesLoaded()
  S(
    'on the portrait creative the candidates are drawn on the portrait first',
    fmtsOf(
      await dlg
        .locator('.lm-card[data-layout-card]')
        .first()
        .locator('img')
        .evaluateAll((els) => els.map((i) => i.getAttribute('src')))
    )[0] === 'social-portrait'
  )
  await dlg.getByRole('button', { name: 'Use for campaign Harbor Portrait', exact: true }).click()
  await page.waitForSelector('dialog[open] .cs')
  await page.getByRole('button', { name: 'Use for campaign', exact: true }).click()
  await page.waitForFunction(
    () =>
      [...document.querySelectorAll('.toast')].some((t) =>
        /Design changed\. Undo history cleared\./.test(t.textContent ?? '')
      ),
    null,
    { timeout: 20000 }
  )
  await settle(600)
  const portraitNow = await edDoc(EDC, 'social-portrait')
  S(
    '"Use for campaign" gave the campaign the layout, accepted it, and this creative was laid out from it',
    (await A('GET', '/api/campaigns/' + EDC)).json.campaign.templateId === c5.json.id &&
      (await layoutsOf()).find((l) => l.id === c5.json.id)?.status === 'accepted' &&
      portraitNow.origin.templateId === c5.json.id &&
      portraitNow.origin.templateOverridden !== true,
    portraitNow.origin.templateId
  )
  S(
    'the dialog closed, the focus is on "New designs", the list names the new current layout, and the undo history is cleared',
    !(await dlgOpen()) &&
      (await edBtn.evaluate((el) => el === document.activeElement)) &&
      (await page.locator('.ed-layout[data-template="' + c5.json.id + '"][data-current]').count()) === 1 &&
      (await page.getByRole('button', { name: 'Undo' }).isDisabled()),
    JSON.stringify(await active())
  )
  await edShot('editor-after-use-campaign', { wide: true })
  await unstubE()

  // Remove in the editor: a layout this creative uses is refused with the studio's sentence; one nothing uses is removed and the list drops it at once
  const moreC1 = page.getByRole('button', { name: 'More for Harbor Portrait' })
  await moreC1.focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('.mm-item')
  await page.keyboard.press('ArrowDown')
  check(
    'its menu opens on Revise, and Remove is the last item',
    (await page.locator('.mm-item').count()) === 2 && (await page.locator('.mm-item').last().textContent()) === 'Remove'
  )
  await page.keyboard.press('Enter')
  await page.waitForSelector('dialog[open] .cs')
  const rmSheet = await page.locator('dialog[open] .cs').evaluate((el) => ({
    title: el.querySelector('h3')?.textContent,
    buttons: [...el.querySelectorAll('button')].map((b) => b.textContent.trim()),
    focus: document.activeElement?.textContent?.trim()
  }))
  check(
    '"Remove" opens the sheet "Remove design?" with "Remove design" and "Keep it"; "Keep it" has the focus',
    rmSheet.title === 'Remove design?' &&
      rmSheet.buttons.includes('Remove design') &&
      rmSheet.buttons.includes('Keep it') &&
      rmSheet.focus === 'Keep it',
    JSON.stringify(rmSheet)
  )
  const usedAnswer = await A('DELETE', '/api/layouts/' + c5.json.id)
  await page.getByRole('button', { name: 'Remove design', exact: true }).click()
  await page
    .waitForFunction(
      () =>
        document.querySelector(
          'dialog[open] .cs [role="alert"], dialog[open] .cs .cs-error, dialog[open] .cs .hint-error'
        ),
      null,
      { timeout: 8000 }
    )
    .catch(() => undefined)
  const inUse = await page.locator('dialog[open] .cs').evaluate((el) => ({
    text: el.innerText,
    remove: [...el.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Remove design')?.disabled,
    again: [...el.querySelectorAll('button')].some((b) => /Try again/.test(b.textContent))
  }))
  check(
    'a layout in use is refused with the studio\'s sentence as written, with no "Try again" and the Remove button off',
    usedAnswer.status === 409 &&
      usedAnswer.json.error.code === 'in_use' &&
      inUse.text.includes(usedAnswer.json.error.message) &&
      !inUse.again &&
      inUse.remove === true,
    usedAnswer.json.error?.message + ' | ' + inUse.text.replace(/\s+/g, ' ')
  )
  check(
    'the sheet no longer says the layout is removed for good beside the refusal, and the focus is on "Keep it" (the Remove button went off)',
    inUse.text.includes('Harbor Portrait cannot be brought back.') &&
      !/removed for good/.test(inUse.text) &&
      (await active()).text === 'Keep it',
    JSON.stringify(await active())
  )
  await edShot('editor-remove-in-use', { wide: true })
  await page.getByRole('button', { name: 'Keep it', exact: true }).click()
  check(
    '"Keep it" leaves the layout where it is',
    (await layoutsOf()).some((l) => l.id === c5.json.id) &&
      (await page.locator('.ed-layout[data-template="' + c5.json.id + '"]').count()) === 1
  )
  // a layout nothing uses: m1 (accepted, never used)
  await page.getByRole('button', { name: 'More for Harbor Split' }).click()
  await page.waitForSelector('.mm-item')
  await page.locator('.mm-item', { hasText: 'Remove' }).click()
  await page.waitForSelector('dialog[open] .cs')
  await edShot('editor-remove-sheet', { wide: true })
  await page.getByRole('button', { name: 'Remove design', exact: true }).click()
  await page.waitForFunction((id) => !document.querySelector('.ed-layout[data-template="' + id + '"]'), m1.json.id, {
    timeout: 8000
  })
  check(
    'a layout nothing uses is removed: the studio no longer holds it, and the list in the inspector dropped it at once (no reload)',
    !(await layoutsOf()).some((l) => l.id === m1.json.id) &&
      !(await templateIds('?campaignId=' + EDC)).includes(m1.json.id) &&
      (await page.locator('.ed-layout-cell').count()) === (await madeHeld(EDC))
  )
  S(
    'and says so: "Design removed."',
    (await page.locator('.toast').allTextContents()).join(' ').includes('Design removed.')
  )
  S(
    'after the removal the focus is not lost: it is on "New designs" (the current layout\'s card is a disabled button)',
    await page.evaluate(() => {
      const a = document.activeElement
      return (
        !!a &&
        a.tagName === 'BUTTON' &&
        !a.disabled &&
        (a.id === 'ed-new-layout' || a.matches('.ed-layout[data-current]'))
      )
    }),
    JSON.stringify(await active())
  )
  madeLayouts.delete(m1.json.id)

  // ---------------------------------------------------------------- 8. Revise, the live stream, Remove (in the brief)
  const RV = 'layouts-drive-revise'
  check('a copy for the Revise and Remove part was made', (await dup(RV, 'Layouts drive revise')).status === 201)
  const rvBase = (await A('GET', '/api/campaigns/' + RV)).json.campaign.templateId
  const r1 = await imported(RV, named('Harbor Split'))
  await accept(r1.json.id)
  const k1 = await imported(RV, named('Harbor Wide'))
  const genUrl = '/api/campaigns/' + RV + '/layouts/generate'
  const noDirection = await A('POST', genUrl, { count: 1, fromLayoutId: k1.json.id })
  check(
    'the studio refuses a revision with no direction, in its own words, and starts no job',
    noDirection.status === 400 &&
      noDirection.json.error.message === 'The "direction" must say what to change when a layout is revised.' &&
      (await A('GET', '/api/campaigns/' + RV + '/jobs')).json.length === 0,
    JSON.stringify(noDirection.json).slice(0, 200)
  )
  const keyless = await A('POST', genUrl, { count: 1, fromLayoutId: k1.json.id, direction: 'Bigger headline' })
  check(
    "with a direction it is the studio's no-key sentence that refuses (no key, no job)",
    keyless.status === 409 &&
      keyless.json.error.message === NO_KEY &&
      (await A('GET', '/api/campaigns/' + RV + '/jobs')).json.length === 0,
    JSON.stringify(keyless.json).slice(0, 200)
  )
  const unknownSource = await A('POST', genUrl, {
    count: 1,
    fromLayoutId: 'made-zzzzzzzz',
    direction: 'Bigger headline'
  })
  check(
    'a layout that does not exist answers as it always did (404)',
    unknownSource.status === 404,
    String(unknownSource.status)
  )

  // no key: the made layout's card has a menu whose Revise is off with the reason, and Remove is there
  await openStep(RV)
  check(
    'in the picker only the made layouts have a menu; the standard designs that come with the studio have none',
    (await page.locator('.bf-tpl-cell[data-menu]').count()) === (await madeHeld(RV)) &&
      (await page.locator('.bf-tpl-more').count()) === (await madeHeld(RV)),
    (await page.locator('.bf-tpl-cell[data-menu]').count()) + ' menus, ' + (await madeHeld(RV)) + ' made'
  )
  const moreSplit = page.getByRole('button', { name: 'More for Harbor Split' })
  await moreSplit.focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('.mm-item')
  const pickerMenu = await page.locator('.mm-item').evaluateAll((els) =>
    els.map((e) => ({
      text: e.textContent.replace(/\s+/g, ' ').trim(),
      off: e.getAttribute('aria-disabled') === 'true',
      danger: e.classList.contains('mm-danger')
    }))
  )
  check(
    "with no key the card's Revise is disabled and says why, and Remove is last, in red",
    pickerMenu.length === 2 &&
      pickerMenu[0].off &&
      pickerMenu[0].text.includes('Needs a Gemini key') &&
      pickerMenu[1].danger &&
      !pickerMenu[1].off,
    JSON.stringify(pickerMenu)
  )
  await shot('picker-menu', { s2l: true, scroll: '.bf-templates', second: false })
  await page.keyboard.press('Escape')

  // Revise from a candidate (stubbed provider list; the refusal of an empty line is the studio's own)
  const unstubV = await stubProviders(page)
  await openStep(RV)
  await tile.click()
  await page.waitForSelector('.lm-card')
  await page.waitForFunction(
    () => [...document.querySelectorAll('.lm-card img')].every((i) => i.complete && i.naturalWidth > 0),
    null,
    { timeout: 20000 }
  )
  const kReviseBtn = page.getByRole('button', { name: 'Revise Harbor Wide', exact: true })
  S(
    'a candidate has Revise beside Reject, quiet, after what the layout can be used for',
    (await page.locator('.lm-card[data-layout-card="' + k1.json.id + '"] .lm-aside button').allTextContents()).join(
      ','
    ) === 'Revise,Reject'
  )
  await kReviseBtn.click()
  S(
    'Revise opens ONE line, "What should change?", with a "Revise" button, and the cursor is in the line',
    ((await page.locator('.lm:visible .field label').textContent()) ?? '').replace(/\s+/g, ' ').trim() ===
      'What should change?' &&
      ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim() === 'Revise' &&
      (await page.locator('.lm:visible .field input').evaluate((el) => el === document.activeElement)) &&
      ((await page.locator('.lm-rev').textContent()) ?? '').replace(/\s+/g, ' ').includes('Revising Harbor Wide'),
    (await page.locator('.lm:visible .field label').textContent()) ?? ''
  )
  await shot('revise-open', { s2l: true, scroll: '.lm', second: true })
  await page.locator('.lm:visible .lm-act button').click()
  await page.waitForSelector('.lm .notice')
  S(
    '"Revise" with the line empty shows the studio\'s own sentence, and no job was made',
    ((await page.locator('.lm:visible .notice').textContent()) ?? '').includes(
      'The "direction" must say what to change when a layout is revised.'
    ) && (await A('GET', '/api/campaigns/' + RV + '/jobs')).json.length === 0
  )
  const real409 = await (async () => {
    await page.locator('.lm:visible .field input').fill('Bigger headline')
    await page.locator('.lm:visible .field input').press('Enter')
    await page.waitForFunction((m) => document.querySelector('.lm .notice')?.textContent?.includes(m), NO_KEY, {
      timeout: 5000
    })
    return (await page.locator('.lm:visible .notice').textContent()) ?? ''
  })()
  S(
    "with a line and no key the studio's no-key sentence is what the person reads",
    real409.includes(NO_KEY) && (await A('GET', '/api/campaigns/' + RV + '/jobs')).json.length === 0,
    real409
  )
  await page.getByRole('button', { name: 'Cancel', exact: true }).first().click()
  S(
    'Cancel on the revision line goes back to asking for three layouts',
    ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim() === 'Make 3 designs' &&
      ((await page.locator('.lm:visible .field label').textContent()) ?? '').includes('Direction')
  )

  // the job of a revision, running (stubbed; the page polls)
  const jobV = await stubJob(RV, k1.json.id)
  await kReviseBtn.click()
  jobV.set('revising', 'running')
  await page.locator('.lm:visible .field input').fill('Softer colors')
  await page.locator('.lm:visible .field input').press('Enter')
  await page.waitForSelector('.lm-slot')
  S(
    'the request is one layout from this one, with the line',
    JSON.stringify(jobV.st.posted[0]) ===
      JSON.stringify({ count: 1, fromLayoutId: k1.json.id, direction: 'Softer colors' }),
    JSON.stringify(jobV.st.posted)
  )
  S(
    'the maker shows it like any job: one row, "Checking…", and Cancel with the focus',
    (await page.locator('.lm-slot').count()) === 1 &&
      ((await page.locator('.lm-slot').textContent()) ?? '').includes('Checking…') &&
      (await active()).text === 'Cancel'
  )
  S(
    'the source stays where it was while the job runs',
    (await page.locator('.lm-card[data-layout-card="' + k1.json.id + '"]').count()) === 1
  )
  await shot('revise-running', { s2l: true, scroll: '.lm', second: true })
  await page.getByRole('button', { name: 'Cancel', exact: true }).first().click()
  await page.waitForFunction(() => /Cancelled\./.test(document.querySelector('.lm')?.textContent ?? ''), null, {
    timeout: 8000
  })
  S(
    'Cancel stops it, and the revision stays there to try again: the line and "Revise"',
    jobV.st.cancelled === 1 &&
      ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim() === 'Revise' &&
      ((await page.locator('.lm-rev').textContent()) ?? '').includes('Revising Harbor Wide')
  )

  // the same job on the LIVE stream (stubbed stream): the page asks for the stream after the events it already has
  const revised = await imported(RV, named('Harbor Revised'))
  jobV.st.layoutId = revised.json.id
  jobV.st.live = { head: 3, served: false }
  jobV.set('revised', 'succeeded', { result: { layoutIds: [revised.json.id], refused: 0 } })
  await page.locator('.lm:visible .field input').fill('Bigger headline')
  const getsBefore = jobV.st.gets
  await page.locator('.lm:visible .field input').press('Enter')
  await page.waitForFunction(
    () =>
      [...document.querySelectorAll('.lm [role="status"]')].some((e) => /1 design ready\./.test(e.textContent ?? '')),
    null,
    { timeout: 8000 }
  )
  S(
    "the page read the job's live stream, from the event after the last one it had (Last-Event-ID 3)",
    jobV.st.streams.length === 1 && jobV.st.streams[0] === 3,
    JSON.stringify(jobV.st.streams)
  )
  S(
    'and the stream ended the job: the page asked for the job twice (at the start, and at the end), it did not poll',
    jobV.st.gets - getsBefore === 2,
    String(jobV.st.gets - getsBefore)
  )
  await page.waitForFunction(() => document.querySelectorAll('.lm-card[data-layout-card]').length === 2, null, {
    timeout: 8000
  })
  const order = await page.locator('.lm-card[data-layout-card] .lm-name').allTextContents()
  S(
    'the new layout is the first card and the source stays below it',
    order[0] === 'Harbor Revised' && order[1] === 'Harbor Wide' && order.length === 2,
    JSON.stringify(order)
  )
  S(
    'the maker is plain again: "Direction", "Make 3 designs", the line empty',
    ((await page.locator('.lm:visible .field label').textContent()) ?? '').includes('Direction') &&
      ((await page.locator('.lm:visible .lm-act button').textContent()) ?? '').trim() === 'Make 3 designs' &&
      (await page.locator('.lm:visible .field input').inputValue()) === '' &&
      (await page.locator('.lm-rev').count()) === 0
  )
  await shot('revise-done', { s2l: true, scroll: '.lm', second: false })
  jobV.st.live = undefined
  await jobV.off()

  // Revise from the made layout's card: the menu by keyboard, the maker opens on the one line
  await page
    .getByRole('button', { name: 'Close', exact: true })
    .first()
    .click()
    .catch(() => undefined)
  await moreSplit.focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('.mm-item')
  await page.keyboard.press('Enter')
  await page.waitForSelector('.lm:visible .lm-rev')
  S(
    'the card\'s menu (by keyboard) opens the maker on "What should change?" for that layout, with the cursor in the line',
    ((await page.locator('.lm-rev').textContent()) ?? '').replace(/\s+/g, ' ').includes('Revising Harbor Split') &&
      (await page.locator('.lm:visible .field input').evaluate((el) => el === document.activeElement)) &&
      (await tile.getAttribute('aria-expanded')) === 'true'
  )
  const briefHeading = async () => ((await page.locator('.lm:visible .lm-head h4').textContent()) ?? '').trim()
  S(
    'the maker\'s heading says "Revise Harbor Split" while it revises that layout',
    (await briefHeading()) === 'Revise Harbor Split',
    await briefHeading()
  )
  const jobW = await stubJob(RV, r1.json.id)
  jobW.set('revising', 'running')
  await page.locator('.lm:visible .field input').fill('Picture on the left')
  await page.locator('.lm:visible .field input').press('Enter')
  await page.waitForSelector('.lm-slot')
  S(
    'and the job asks for one layout from the made layout',
    JSON.stringify(jobW.st.posted[0]) ===
      JSON.stringify({ count: 1, fromLayoutId: r1.json.id, direction: 'Picture on the left' }),
    JSON.stringify(jobW.st.posted)
  )
  // After a reload the maker is in no revision mode: a heading that names the design can only have been taken from the running job
  await openStep(RV)
  await tile.click()
  await page.waitForSelector('.lm-slot')
  S(
    'after a reload the heading of the running revision names the design it revises, read from the job',
    (await briefHeading()) === 'Revise Harbor Split' && (await page.locator('.lm-rev').count()) === 0,
    await briefHeading()
  )
  await page.getByRole('button', { name: 'Cancel', exact: true }).first().click()
  await page.waitForFunction(() => /Cancelled\./.test(document.querySelector('.lm')?.textContent ?? ''), null, {
    timeout: 8000
  })
  S(
    "once the job stops the heading is the tile's own word again",
    (await briefHeading()) === ((await tile.locator('b').textContent()) ?? '').trim(),
    await briefHeading()
  )
  await jobW.off()
  await unstubV()

  // the picker at 2320 wide: no card breaks "Full-bleed" or "Design now" over two lines
  // measured twice: with the studio's own provider list (no key: the tile is the disabled one that says so), then with the list stubbed (the tile is the open one)
  const measure = () =>
    page.locator('.bf-tpl b').evaluateAll((els) =>
      els.map((b) => {
        const r = document.createRange()
        r.selectNodeContents(b)
        const tops = new Set([...r.getClientRects()].map((x) => Math.round(x.top)))
        return {
          text: b.textContent,
          lines: tops.size,
          width: Math.round(b.closest('.bf-tpl').getBoundingClientRect().width)
        }
      })
    )
  await openStep(RV)
  await page.setViewportSize({ width: 2320, height: 1290 })
  await settle(600)
  const realLines = await measure()
  check(
    'at 2320 wide with no key (the real tile, "Needs a Gemini key") every card name is on one line, including "Full-bleed" and "Design now", and no card is narrower than 120 px',
    ((await tile.textContent()) ?? '').includes('Needs a Gemini key') &&
      realLines.some((l) => l.text === 'Full-bleed') &&
      realLines.some((l) => l.text === 'Design now') &&
      realLines.filter((l) => l.text.length <= 20).every((l) => l.lines === 1) &&
      realLines.every((l) => l.lines <= 3 && l.width >= 120),
    JSON.stringify(realLines)
  )
  await page.evaluate(() => document.querySelector('.bf-templates')?.scrollIntoView({ block: 'center' }))
  await settle(300)
  await page.screenshot({ path: SHOTS + '/s2l-picker-no-key-2320.png' })
  await page.setViewportSize({ width: 1440, height: 900 })
  const unstubW = await stubProviders(page)
  await openStep(RV)
  await page.setViewportSize({ width: 2320, height: 1290 })
  await settle(600)
  const lines = await measure()
  S(
    'at 2320 wide every card name is on one line, including "Full-bleed" and "Design now" (a 32-letter name with no space may wrap, up to its two lines)',
    lines.some((l) => l.text === 'Full-bleed') &&
      lines.some((l) => l.text === 'Design now') &&
      lines.filter((l) => l.text.length <= 20).every((l) => l.lines === 1) &&
      lines.every((l) => l.lines <= 3),
    JSON.stringify(lines)
  )
  S(
    'and no card is narrower than 120 px',
    lines.every((l) => l.width >= 120),
    JSON.stringify(lines.map((l) => l.width))
  )
  await page.evaluate(() => document.querySelector('.bf-templates')?.scrollIntoView({ block: 'center' }))
  await settle(300)
  await page.screenshot({ path: SHOTS + '/s2l-picker-2320.png' })
  await page.setViewportSize({ width: 1440, height: 900 })
  await settle(400)
  await page.evaluate(() => document.querySelector('.bf-templates')?.scrollIntoView({ block: 'center' }))
  await settle(300)
  const lines1440 = await page.locator('.bf-tpl b').evaluateAll((els) =>
    els.map((b) => {
      const r = document.createRange()
      r.selectNodeContents(b)
      return {
        text: b.textContent,
        lines: new Set([...r.getClientRects()].map((x) => Math.round(x.top))).size,
        made: !!b.closest('.bf-tpl-cell[data-menu]'),
        height: Math.round(b.getBoundingClientRect().height * 10) / 10
      }
    })
  )
  const own1440 = lines1440.filter((l) => !l.made)
  const oneLine1440 = Math.max(...own1440.map((l) => l.height))
  S(
    "at 1440 wide too: the studio's own names (the built-in layouts and \"Design now\") are on one line, and a made layout's name takes the card's two lines at most",
    own1440.length >= 5 &&
      own1440.every((l) => l.lines === 1) &&
      lines1440.every((l) => l.height <= 2 * oneLine1440 + 1),
    JSON.stringify(lines1440)
  )
  await page.screenshot({ path: SHOTS + '/s2l-picker-1440.png' })
  await unstubW()

  // Remove in the brief: first a layout the campaign uses (the studio refuses), then a layout nothing uses
  const campaignRv = (await A('GET', '/api/campaigns/' + RV)).json.campaign
  const useIt = JSON.parse(JSON.stringify(campaignRv))
  useIt.templateId = r1.json.id
  const put1 = await A('PUT', '/api/campaigns/' + RV, { baseRevision: useIt.revision, campaign: useIt })
  check(
    'the campaign was given the made layout, to see the refusal of its removal',
    put1.status === 200 && put1.json.campaign.templateId === r1.json.id,
    String(put1.status)
  )
  await openStep(RV)
  await moreSplit.focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('.mm-item')
  await page.keyboard.press('ArrowDown')
  await page.keyboard.press('Enter')
  await page.waitForSelector('dialog[open] .cs')
  const rm = await page.locator('dialog[open] .cs').evaluate((el) => ({
    title: el.querySelector('h3')?.textContent,
    body: el.querySelector('.cs-body')?.textContent,
    buttons: [...el.querySelectorAll('button')].map((b) => b.textContent.trim()),
    focus: document.activeElement?.textContent?.trim()
  }))
  check(
    'Remove opens "Remove design?" with "Remove design" and "Keep it", the safe one focused',
    rm.title === 'Remove design?' &&
      rm.buttons.join(',') === 'Keep it,Remove design' &&
      rm.focus === 'Keep it' &&
      rm.body.includes('Harbor Split'),
    JSON.stringify(rm)
  )
  await shot('remove-sheet', { s2l: true, scroll: null, second: true })
  const inUseAnswer = await A('DELETE', '/api/layouts/' + r1.json.id)
  await page.getByRole('button', { name: 'Remove design', exact: true }).click()
  await page.waitForSelector('dialog[open] .cs-error')
  const refused = await page.locator('dialog[open] .cs').evaluate((el) => ({
    error: el.querySelector('.cs-error')?.textContent,
    removeOff: [...el.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Remove design')?.disabled,
    again: [...el.querySelectorAll('button')].some((b) => /Try again/.test(b.textContent)),
    role: el.querySelector('.cs-error')?.getAttribute('role')
  }))
  check(
    'the studio\'s in_use refusal is shown as it wrote it, as an alert, without "Try again" and with Remove off',
    inUseAnswer.status === 409 &&
      inUseAnswer.json.error.code === 'in_use' &&
      refused.error === inUseAnswer.json.error.message &&
      refused.removeOff === true &&
      !refused.again &&
      refused.role === 'alert',
    JSON.stringify(refused) + ' | ' + inUseAnswer.json.error?.message
  )
  await shot('remove-in-use', { s2l: true, scroll: null, second: true })
  await page.keyboard.press('Escape')
  check(
    'Escape (the safe way out) closes the sheet and the layout is still held and listed',
    (await page.locator('dialog[open] .cs').count()) === 0 &&
      (await layoutsOf()).some((l) => l.id === r1.json.id) &&
      (await page.locator('.bf-tpl[data-template="' + r1.json.id + '"]').count()) === 1
  )
  // give the campaign another layout, then remove: gone from the picker and from every catalog
  const free = (await A('GET', '/api/campaigns/' + RV)).json.campaign
  free.templateId = rvBase
  check(
    'the campaign was given its first layout back',
    (await A('PUT', '/api/campaigns/' + RV, { baseRevision: free.revision, campaign: free })).status === 200
  )
  await openStep(RV)
  // a choice not saved yet (the save is held), then that layout is removed: the choice goes back to the layout the campaign has saved, not to another card
  let releaseSave
  const savedLater = new Promise((resolve) => {
    releaseSave = resolve
  })
  const holdSave = async (route) => {
    if (route.request().method() !== 'PUT') return route.fallback()
    await savedLater
    return route.abort()
  }
  await page.route('**/api/campaigns/' + RV, holdSave)
  await page.locator('.bf-tpl[data-template="' + r1.json.id + '"]').click()
  await page.getByRole('button', { name: 'More for Harbor Split' }).click()
  await page.waitForSelector('.mm-item')
  await page.locator('.mm-item', { hasText: 'Remove' }).click()
  await page.waitForSelector('dialog[open] .cs')
  await page.getByRole('button', { name: 'Remove design', exact: true }).click()
  await page.waitForFunction((id) => !document.querySelector('.bf-tpl[data-template="' + id + '"]'), r1.json.id, {
    timeout: 8000
  })
  await settle(400)
  const kept = await page
    .locator('.bf-tpl[aria-checked="true"]')
    .evaluateAll((els) => els.map((b) => b.getAttribute('data-template')))
  check(
    'removing the layout of an unsaved choice puts the choice back to the layout the campaign has saved, not to the first card',
    JSON.stringify(kept) === JSON.stringify([rvBase]),
    JSON.stringify(kept) + ' saved ' + rvBase
  )
  releaseSave()
  await page.unroute('**/api/campaigns/' + RV, holdSave)
  check(
    'a layout nothing uses is removed: the card is gone, the studio no longer holds it, and no catalog lists it',
    !(await layoutsOf()).some((l) => l.id === r1.json.id) &&
      !(await templateIds('?campaignId=' + RV)).includes(r1.json.id) &&
      (await page.locator('.bf-tpl-cell[data-menu]').count()) === (await madeHeld(RV))
  )
  S(
    'and the page says "Design removed."',
    (await page.locator('.toast').allTextContents()).join(' ').includes('Design removed.')
  )
  madeLayouts.delete(r1.json.id)
  // the editor's list reads again (this page session; no reload): the layout is not in it
  await page
    .getByRole('link', { name: /^Open .+ in the editor$/ })
    .first()
    .click()
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
  await page.waitForSelector('.ed-layout')
  check(
    'the editor of the same visit no longer lists it',
    (await page.locator('.ed-layout[data-template="' + r1.json.id + '"]').count()) === 0 &&
      (await page.locator('.ed-layout').count()) === 4 + (await madeHeld(RV))
  )

  // the legal line required: the editor's maker shows the studio's sentence and cannot be pressed again
  const unstubL = await stubProviders(page)
  await openEditor(LEGAL)
  await edBtn.click()
  await dlg.waitFor()
  await dlg.locator('.lm-act button').click()
  await page.waitForSelector('.ed-maker-box .notice')
  const legalE = (await dlg.locator('.notice').textContent()) ?? ''
  S(
    "a required legal line is refused in the editor's maker with the studio's sentence",
    legalE.includes(
      'Layouts cannot be made while the legal line is marked required. Mark it as not required in the brief, or choose one of the standard designs that come with the studio.'
    ),
    legalE
  )
  S(
    'and the ask button is disabled, and there is no "Try again"',
    (await dlg.locator('.lm-act button').isDisabled()) &&
      (await dlg.getByRole('button', { name: 'Try again' }).count()) === 0
  )
  await edShot('editor-maker-legal', { wide: false })
  await unstubL()
  // ---------------------------------------------------------------- end of the editor part
} catch (e) {
  check(
    'the drive ran to the end',
    false,
    String(e?.message ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' / ')
  )
  await page.screenshot({ path: SHOTS + '/layouts-99-failure.png' }).catch(() => undefined)
} finally {
  // ---------------------------------------------------------------- 8. teardown: the copies, then every layout made here
  for (const id of madeCampaigns) await A('DELETE', '/api/campaigns/' + id)
  const left = (await layoutsOf()).filter((l) => madeLayouts.has(l.id) || madeCampaigns.includes(l.campaignId))
  for (const l of left) await A('DELETE', '/api/layouts/' + l.id)
  const rest = await layoutsOf()
  check(
    'teardown: every layout made here is deleted and no copy is left, as many layouts as before',
    before !== undefined &&
      rest.length === before.layouts &&
      (await A('GET', '/api/campaigns')).json.every((c) => !madeCampaigns.includes(c.id)),
    rest.length + ' layouts left'
  )
  const same = async (query, was) => JSON.stringify(await templateIds(query)) === JSON.stringify(was)
  check(
    "teardown: the catalog is as it was found: the seeded campaign's, the plain one and the other brand's",
    before !== undefined &&
      (await same('?campaignId=' + SEEDED_ID, before.seededTemplates)) &&
      (await same('', before.plainTemplates)) &&
      (await same('?campaignId=' + OTHER_BRAND_ID, before.otherBrandTemplates))
  )
  await browser.close()
}
process.exit(await finish(pageErrors))
