/*
 * Drives who designs a campaign (the model, or one of the standard designs) in a real browser against a real, keyless studio: the Design part
 * of the brief (the lead, the direction line, the switch, the cards), what New campaign creates, what the studio stores and reads back, the
 * refusals in the studio's words, the matrix's Design row, and what a production that could not use the model leaves on the matrix.
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-design.mjs
 *
 * The studio has no provider key and none is ever sent: the stage that asks the model cannot run. Checks that need a key to be present are made with
 * the provider list stubbed and are named "(stubbed)"; the design stage's running and finished states are shown from the events and the result block
 * as the studio writes them (dev/fixtures/design/produce-events.json), served for a production the page starts. The campaigns it makes are copies of a
 * seeded campaign and are deleted at the end; the seeded campaigns are only read.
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

const FIX = JSON.parse(readFileSync(new URL('./fixtures/design/produce-events.json', import.meta.url), 'utf8'))
const { browser, page, pageErrors } = await openBrowser({ allow: [400] })
const shot = (name) => page.screenshot({ path: SHOTS + '/design-' + name + '.png' })
const SEEDED_ID = 'summer-refresh'
const made = []
const settle = (ms = 500) => page.waitForTimeout(ms)
const net = () => page.waitForLoadState('networkidle', { timeout: 6000 }).catch(() => {})
const saved = async (timeout = 9000) => {
  await page.waitForFunction(
    () => /^(All changes saved|Not saved)$/.test(document.querySelector('.cp-save')?.textContent ?? ''),
    null,
    { timeout }
  )
  await net()
}
const saveWord = () => page.locator('.cp-save').textContent()
const view = async (id) => (await api('GET', BASE + '/api/campaigns/' + id)).json
const designOf = async (id) => (await api('GET', BASE + '/api/campaigns/' + id + '/design')).json
const part = () => page.locator('.bf-part-template > button.disc-head')
const lead = () => page.locator('.bf-design-lead')
const radios = () => page.locator('.bf-tpl-group [role="radio"]')
const tile = () => page.locator('#bf-new-layout')
const BAD = /\b(layouts?|templates?)\b/i

async function openPart() {
  if ((await part().getAttribute('aria-expanded')) !== 'true') {
    // The notices of jobs that ended while nobody looked stand over the bottom of the page and would catch the press.
    await clearActivity()
    await part().click()
  }
  await settle(450)
}
async function openBrief(id, query = '') {
  await page.goto(BASE + '/campaigns/' + id + query)
  await page.waitForSelector('.cp-brief .bf')
  await net()
  await settle(400)
}
/** The brand kit is in the part of its own (closed on a new brief): open it and choose the first kit. */
async function chooseBrand() {
  const head = page.locator('.bf-part-brand > button.disc-head')
  if ((await head.getAttribute('aria-expanded')) !== 'true') await head.click()
  await settle(350)
  await page.selectOption('#bf-brand', { index: 1 })
}
async function openNew() {
  await page.goto(BASE + '/campaigns/new')
  await page.waitForSelector('.bf')
  await net()
  await openPart()
}
/** A campaign with no creatives yet, made from a seeded one's brief (a copy made by "duplicate" carries the creatives too). */
async function copyOf(id, name, patch = {}) {
  const src = (await view(SEEDED_ID)).campaign
  const body = {
    id,
    name,
    brandId: src.brandId,
    brief: src.brief,
    objective: src.objective,
    templateId: src.templateId,
    formatIds: src.formatIds,
    copy: src.copy,
    media: src.media,
    ...patch
  }
  const r = await api('POST', BASE + '/api/campaigns', body)
  if (r.status !== 201)
    throw new Error('the campaign ' + id + ' was refused: ' + r.status + ' ' + JSON.stringify(r.json))
  made.push(id)
  return r.json
}

try {
  // ---------------------------------------------------------------- 1. the studio has no key (the control for everything that follows)
  const providers = (await api('GET', BASE + '/api/providers')).json
  const gemini = providers.find((p) => p.id === 'gemini')
  check(
    'the studio under test has no Gemini key: its provider list says so, in a sentence',
    gemini && gemini.available === false && gemini.note.length > 10,
    JSON.stringify(gemini)
  )
  const NOTE = gemini.note

  // ---------------------------------------------------------------- 2. New campaign, with no key
  await openNew()
  check(
    'the Design part says "Standard design" and, under it, the studio\'s own sentence for why the model cannot be used',
    (await lead().locator('.bf-design-title').textContent()) === 'Standard design' &&
      (await lead().locator('.bf-design-line').allTextContents()).join('|') === NOTE,
    await lead().innerText()
  )
  check(
    'with no key there is no direction line, no switch to the model and no switch to the standard designs',
    (await page.locator('#bf-design-direction').count()) === 0 &&
      (await page.locator('.bf-design-switch').count()) === 0
  )
  // The studio lists the standard designs; the form draws two rows of them and the rest behind "Show all N standard designs".
  const stdCount = (await standardDesigns()).length
  await showAllStandard(page)
  check(
    'the standard designs the studio lists are the cards, none made, one checked',
    (await radios().count()) === stdCount &&
      (await page.locator('.bf-tpl[data-source="made"]').count()) === 0 &&
      (await page.locator('.bf-tpl[aria-checked="true"]').count()) === 1
  )
  check(
    'the tile that asks for designs is disabled and says why in three words',
    (await tile().isDisabled()) && ((await tile().textContent()) ?? '').includes('Needs a Gemini key'),
    await tile().textContent()
  )
  const chosen = ((await page.locator('.bf-tpl[aria-checked="true"] b').textContent()) ?? '').trim()
  const rowText = ((await part().locator('.lrow-value').textContent()) ?? '').trim()
  check(
    'the closed row says the chosen standard design and the sizes',
    ['Diagonal', 'Orbit', 'Arch', 'Full-bleed'].includes(chosen) &&
      new RegExp('^' + chosen + '\\s*\\S?\\s*15 sizes$').test(rowText),
    chosen + ' | ' + rowText
  )
  check(
    'the brief says "Design"/"Choose a design" and nowhere "layout" or "template" in its Design part (positive control: the words are found in "New layout")',
    !BAD.test(await page.locator('.bf-part-template').innerText()) &&
      BAD.test('New layout') &&
      BAD.test('the template'),
    ''
  )
  await shot('new-keyless')

  // ---------------------------------------------------------------- 3. a campaign made through the form, with no key, is a standard one
  await page.fill('#bf-name', 'Design drive form')
  await chooseBrand()
  const posted = []
  page.on('request', (r) => {
    if (r.method() === 'POST' && new URL(r.url()).pathname === '/api/campaigns')
      posted.push(JSON.parse(r.postData() ?? '{}'))
  })
  await page.getByRole('button', { name: 'Create campaign' }).click()
  await page.waitForURL(/\/campaigns\/(?!new$)[^/]+$/)
  const formId = decodeURIComponent(new URL(page.url()).pathname.split('/')[2])
  made.push(formId)
  check(
    'the form posts designMode "standard" and no direction when the model cannot be used',
    posted.length === 1 && posted[0].designMode === 'standard' && !('designDirection' in posted[0]),
    JSON.stringify(posted[0]?.designMode)
  )
  const stored = (await view(formId)).campaign
  check(
    'the studio stored it as a standard campaign with no direction, and reads it back that way',
    stored.designMode === 'standard' &&
      stored.designDirection === undefined &&
      (await designOf(formId)).mode === 'standard' &&
      (await designOf(formId)).next === 'standard',
    JSON.stringify([stored.designMode, stored.designDirection])
  )
  await net()

  // ---------------------------------------------------------------- 4. New campaign, with a key (stubbed)
  let unstub = await stubProviders(page)
  await openNew()
  check(
    '(stubbed) the Design part says who will design, without saying anything was made, and the direction line is there',
    (await lead().locator('.bf-design-title').textContent()) === 'Gemini will design' &&
      !/Designed by/.test(await lead().innerText()) &&
      (await page.locator('#bf-design-direction').count()) === 1 &&
      (await page.locator('#bf-design-direction').getAttribute('placeholder')) === 'Big headline, picture on the right',
    await lead().innerText()
  )
  check(
    '(stubbed) the lead tells that banners follow a standard design, as 15 sizes include some',
    /Banners follow a standard design/.test(await lead().innerText())
  )
  check(
    '(stubbed) no standard design is drawn or checked until it is asked for; the switch is the first stop',
    (await radios().count()) === 0 &&
      (await page.locator('.bf-tpl[aria-checked="true"]').count()) === 0 &&
      (await page.locator('.bf-design-switch').getAttribute('id')) === 'bf-template-first' &&
      (await page.locator('.bf-design-switch').getAttribute('aria-expanded')) === 'false'
  )
  check(
    '(stubbed) the closed row says who will design and the sizes',
    ((await part().locator('.lrow-value').textContent()) ?? '').includes('Gemini will design'),
    await part().locator('.lrow-value').textContent()
  )
  await shot('new-ai')
  await page.locator('.bf-design-switch').focus()
  await page.keyboard.press('Enter')
  await settle(450)
  check(
    '(stubbed) the keyboard brings in the standard designs (aria-expanded true), two rows and the rest behind "Show all N" with the studio\'s own N; none is checked, the model still designs',
    (await radios().count()) > 0 &&
      ((await page.locator('.bf-tpl-fold').count()) === 0
        ? (await radios().count()) === stdCount
        : ((await page.locator('.bf-tpl-fold').textContent()) ?? '').trim() ===
          'Show all ' + stdCount + ' standard designs') &&
      (await page.locator('.bf-design-switch').getAttribute('aria-expanded')) === 'true' &&
      (await page.locator('.bf-tpl[aria-checked="true"]').count()) === 0
  )
  check(
    '(stubbed) the switch keeps the keyboard focus',
    (await page.evaluate(() => document.activeElement?.className ?? '')).includes('bf-design-switch')
  )
  await page.locator('.bf-tpl[data-template="orbit"]').click()
  await settle(300)
  check(
    '(stubbed) choosing a standard design makes it a standard campaign: "Standard design", the card checked, no direction line, and "Let Gemini design" to go back',
    (await lead().locator('.bf-design-title').textContent()) === 'Standard design' &&
      (await page.locator('.bf-tpl[aria-checked="true"]').getAttribute('data-template')) === 'orbit' &&
      (await page.locator('#bf-design-direction').count()) === 0 &&
      (await page.locator('.bf-design-switch').textContent())?.trim() === 'Let Gemini design'
  )
  await shot('new-ai-chose-standard')
  await page.locator('.bf-design-switch').click()
  await settle(300)
  check(
    '(stubbed) "Let Gemini design" gives the design back to the model and leaves the chosen standard design alone',
    (await lead().locator('.bf-design-title').textContent()) === 'Gemini will design' &&
      (await page.locator('#bf-design-direction').count()) === 1
  )
  await page.fill('#bf-design-direction', '  Big headline, picture on the right  ')
  await page.fill('#bf-name', 'Design drive model')
  await chooseBrand()
  posted.length = 0
  await page.getByRole('button', { name: 'Create campaign' }).click()
  await page.waitForURL(/\/campaigns\/(?!new$)[^/]+$/)
  const aiId = decodeURIComponent(new URL(page.url()).pathname.split('/')[2])
  made.push(aiId)
  check(
    '(stubbed) the form posts designMode "ai" with the direction, and the saved design (Orbit) stays what a fallback would use',
    posted.length === 1 &&
      posted[0].designMode === 'ai' &&
      posted[0].designDirection === 'Big headline, picture on the right' &&
      posted[0].templateId === 'orbit',
    JSON.stringify([posted[0]?.designMode, posted[0]?.designDirection, posted[0]?.templateId])
  )
  const aiStored = await designOf(aiId)
  check(
    'the studio stored both and reads them back: mode ai, the direction trimmed, and (no key) that the next production uses a standard design',
    aiStored.mode === 'ai' &&
      aiStored.direction === 'Big headline, picture on the right' &&
      aiStored.next === 'fallback' &&
      aiStored.writerAvailable === false &&
      aiStored.unavailableNote === NOTE &&
      aiStored.current.templateId === 'orbit',
    JSON.stringify(aiStored)
  )
  await net()
  await unstub()

  // ---------------------------------------------------------------- 5. the brief of a campaign that exists
  const copy = 'design-drive-copy'
  await copyOf(copy, 'Design drive copy', { designMode: 'ai', designDirection: 'Quiet and light' })
  await openBrief(copy, '?focus=design')
  const focused = await page.evaluate(() => document.activeElement?.id ?? '')
  check(
    "with no key a campaign that is set to the model is shown as a standard one (the design it will use), with the studio's sentence and its cards to choose from",
    (await lead().locator('.bf-design-title').textContent()) === 'Standard design' &&
      (await showAllStandard(page), await radios().count()) === stdCount &&
      (await page.locator('#bf-design-direction').count()) === 0 &&
      (await page.locator('.bf-design-switch').count()) === 0,
    await lead().innerText()
  )
  check(
    '?focus=design opens the Design part and puts the focus on its first card',
    (await part().getAttribute('aria-expanded')) === 'true' && focused === 'bf-template-first',
    focused
  )
  await shot('brief-ai-keyless')
  unstub = await stubProviders(page)
  await openBrief(copy, '?focus=design')
  check(
    '(stubbed) a campaign set to the model reads its direction back into the line, and the lead says who will design',
    (await page.locator('#bf-design-direction').inputValue()) === 'Quiet and light' &&
      (await lead().locator('.bf-design-title').textContent()) === 'Gemini will design',
    await page.locator('#bf-design-direction').inputValue()
  )
  // The focus is read first: showing the designs behind the fold moves it to the control that was pressed.
  check(
    '(stubbed) ?focus=design brings in the standard designs and focuses the first of them',
    (await page.evaluate(() => document.activeElement?.id)) === 'bf-template-first' &&
      (await showAllStandard(page), await radios().count()) === stdCount
  )
  await page.fill('#bf-design-direction', 'Big headline')
  await saved()
  check(
    '(stubbed) the direction is saved as it is typed and the studio reads it back',
    (await saveWord()) === 'All changes saved' && (await designOf(copy)).direction === 'Big headline',
    await saveWord()
  )
  await page.fill('#bf-design-direction', '')
  await saved()
  const cleared = await designOf(copy)
  check(
    '(stubbed) a blank line takes the direction away: the studio holds none',
    cleared.direction === undefined && cleared.mode === 'ai',
    JSON.stringify(cleared.direction)
  )
  await page.fill('#bf-design-direction', 'x'.repeat(201))
  await saved()
  const tooLong = await page.locator('#bf-design-direction').evaluate((el) => el.closest('.field')?.innerText ?? '')
  check(
    '(stubbed) 201 characters are refused in the studio\'s way and worded "Keep it to 200 characters." beside the line; nothing is stored',
    (await saveWord()) === 'Not saved' &&
      tooLong.includes('Keep it to 200 characters.') &&
      (await designOf(copy)).direction === undefined,
    tooLong
  )
  await shot('brief-direction-too-long')
  await page.fill('#bf-design-direction', 'Big headline')
  await saved()
  check(
    '(stubbed) a line that fits is saved again and the refusal is gone',
    (await saveWord()) === 'All changes saved' &&
      !(await page.locator('.bf-part-template').innerText()).includes('Keep it to 200')
  )
  await page.locator('.bf-tpl[data-template="arch"]').click()
  await saved()
  const std = await designOf(copy)
  check(
    '(stubbed) choosing a standard design is saved as a standard campaign with that design, and keeps the direction',
    std.mode === 'standard' &&
      std.current.templateId === 'arch' &&
      std.direction === 'Big headline' &&
      std.next === 'standard',
    JSON.stringify([std.mode, std.current.templateId, std.direction, std.next])
  )
  check(
    '(stubbed) it is then a standard design with the way back to the model',
    (await lead().locator('.bf-design-title').textContent()) === 'Standard design' &&
      (await page.locator('.bf-design-switch').textContent())?.trim() === 'Let Gemini design' &&
      (await page.locator('#bf-design-direction').count()) === 0
  )
  await page.locator('.bf-design-switch').click()
  await saved()
  const back = await designOf(copy)
  check(
    '(stubbed) "Let Gemini design" is saved as the model\'s again and the saved design stays Arch',
    back.mode === 'ai' && back.current.templateId === 'arch',
    JSON.stringify([back.mode, back.current.templateId])
  )
  await shot('brief-ai-ready')
  await unstub()

  // ---------------------------------------------------------------- 6. a production the model does not design (real, keyless): the standard design is used and the studio says why
  const curName = (await designOf(copy)).current.name
  await page.goto(BASE + '/campaigns/' + copy)
  await page.waitForSelector('.cr')
  await net()
  const rowEmpty = await page.locator('.mx-design').count()
  check(
    "before any production the matrix says the studio's sentence for why the model will not design, in a warning, and the Design row carries no buttons the studio would refuse",
    rowEmpty === 1 &&
      (await page.locator('.mx-design-note').textContent())?.trim() === NOTE &&
      (await page.locator('.mx-design-note').getAttribute('data-design')) === 'next' &&
      (await page.locator('#mx-redesign').count()) === 0,
    await page.locator('.mx-design').innerText()
  )
  await shot('matrix-before')
  const produceBodies = []
  page.on('request', (r) => {
    if (r.method() === 'POST' && /\/produce$/.test(new URL(r.url()).pathname))
      produceBodies.push(JSON.parse(r.postData() ?? '{}'))
  })
  await page.getByRole('button', { name: 'Create creatives' }).click()
  await page.waitForSelector('.mx-production .jp[data-phase="succeeded"]', { timeout: 120000 })
  await settle(600)
  check(
    'the web asks for the production without saying what to do about the design (the studio decides)',
    produceBodies.length === 1 && !('design' in produceBodies[0]) && !('redesign' in produceBodies[0]),
    JSON.stringify(produceBodies)
  )
  const jobs = (await api('GET', BASE + '/api/campaigns/' + copy + '/jobs')).json
  const job = (await api('GET', BASE + '/api/jobs/' + jobs.find((j) => j.kind === 'produce').id)).json
  const stage = job.events.filter((e) => e.stage === 'design')
  const block = job.result?.design
  check(
    'the production\'s design events are one stage "design": it starts, warns once and finishes as a fallback; no model was called',
    stage.filter((e) => e.type === 'stageStarted').length === 1 &&
      stage.filter((e) => e.type === 'warning').length === 1 &&
      stage.filter((e) => e.type === 'stageFinished').length === 1 &&
      job.events.every((e) => e.stage !== 'ask' && e.stage !== 'prove') &&
      job.events.filter((e) => e.type === 'providerCall').every((e) => e.data?.provider !== 'gemini'),
    JSON.stringify(stage.map((e) => e.type))
  )
  check(
    "result.design says it was a fallback to a standard design, with a code (never shown) and the studio's sentence",
    block?.outcome === 'fallback' &&
      block.source === 'standard' &&
      typeof block.reason === 'string' &&
      typeof block.message === 'string' &&
      block.message.length > 20,
    JSON.stringify(block)
  )
  const msg = block?.message ?? ''
  const cardLine = page.locator('.mx-production .jp-design[data-design="fallback"]')
  await cardLine.waitFor({ timeout: 15000 }) // the card words its result once the campaign was read again
  check(
    "the production card says the studio's sentence once, as a warning (a note, not an alert and not a failure)",
    (await cardLine.count()) === 1 &&
      ((await cardLine.textContent()) ?? '').includes(msg) &&
      (await cardLine.getAttribute('role')) === 'note' &&
      (await page.locator('.mx-production .jp-fail').count()) === 0 &&
      (await page.locator('.mx-production').evaluate((el, m) => el.textContent.split(m).length - 1, msg)) === 1,
    await cardLine.textContent()
  )
  check('the code of the reason is shown nowhere', !(await page.locator('.cr').innerText()).includes(block.reason))
  check(
    'while the card says it, the Design row does not say it again',
    (await page.locator('.mx-design-note').count()) === 0 &&
      (await page.locator('.mx-design .mx-design-name').textContent()) === curName
  )
  check(
    "the outcome rows are still the creatives' own (the design line is not one of them)",
    (await page.locator('.mx-production [data-outcome]').count()) >= 1 &&
      (await page.locator('.mx-production .jp-design[data-outcome]').count()) === 0
  )
  await shot('production-fallback')
  await page.getByRole('button', { name: 'Dismiss' }).click()
  await settle(500)
  const rowNote = page.locator('.mx-design-note[data-design="fallback"]')
  check(
    "after Dismiss the Design row keeps the studio's sentence as a warning, and names the standard design",
    (await rowNote.count()) === 1 &&
      ((await rowNote.textContent()) ?? '').includes(msg) &&
      (await rowNote.getAttribute('role')) === 'note' &&
      (await page.locator('.mx-design .mx-design-name').textContent()) === curName &&
      ((await page.locator('.mx-design .ed-design-by').textContent()) ?? '').includes('Standard design'),
    await page.locator('.mx-design').innerText()
  )
  await page.reload()
  await page.waitForSelector('.mx-design')
  await net()
  check(
    'it survives a reload',
    (await page.locator('.mx-design-note[data-design="fallback"]').count()) === 1 &&
      ((await page.locator('.mx-design-note').textContent()) ?? '').includes(msg)
  )
  check(
    'the row has the way to the other designs: a link to the Design part of the brief',
    (await page.locator('.mx-design-other').getAttribute('href')) === '/campaigns/' + copy + '?focus=design' &&
      (await page.locator('.mx-design-other').textContent()) === 'Other designs'
  )
  check(
    'with no key the row draws no New designs or Revise this design, and nothing in it overflows at 1440',
    (await page.locator('#mx-redesign').count()) === 0 &&
      (await page.locator('.mx-design').evaluate((el) => el.scrollWidth <= el.clientWidth)) === true
  )
  await shot('matrix-after')
  await page.setViewportSize({ width: 2320, height: 1290 })
  await settle(400)
  await shot('matrix-after-2320')
  await page.setViewportSize({ width: 1440, height: 900 })
  // a design chosen after the production makes the sentence out of date
  await page.goto(BASE + '/campaigns/' + copy)
  await page.waitForSelector('.cp-brief .bf')
  await net()
  await openPart()
  await page.locator('.bf-tpl[data-template="orbit"]').click()
  await saved()
  await page.goto(BASE + '/campaigns/' + copy)
  await page.waitForSelector('.mx-design')
  await net()
  check(
    'a standard design chosen after that production, the sentence about it is gone',
    (await page.locator('.mx-design-note[data-design="fallback"]').count()) === 0 &&
      (await page.locator('.mx-design .mx-design-name').textContent()) === 'Orbit'
  )

  // ---------------------------------------------------------------- 7. the design stage running and finished (events and result as the studio writes them; the stage itself cannot run without a key)
  const stubRun = async (scenario) => {
    const st = { phase: 'running', started: false, jobId: 'job_designdrv_' + scenario }
    const body = () => {
      const s = scenario === 'running' ? { events: FIX.running } : FIX[scenario]
      return {
        id: st.jobId,
        kind: 'produce',
        campaignId: stubId,
        status: st.phase,
        request: {},
        createdAt: '2026-12-06T16:00:00.000Z',
        startedAt: '2026-12-06T16:00:01.000Z',
        ...(st.phase === 'running' ? {} : { finishedAt: '2026-12-06T16:00:09.000Z' }),
        events: st.phase === 'running' && scenario !== 'running' ? s.events.slice(0, 7) : s.events,
        ...(st.phase === 'running' || scenario === 'running' ? {} : { result: s.result })
      }
    }
    await page.route('**/api/campaigns/' + stubId + '/produce', (route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      st.started = true
      return route.fulfill({ status: 202, json: { jobId: st.jobId } })
    })
    await page.route('**/api/jobs/' + st.jobId + '**', (route) => {
      const parts = new URL(route.request().url()).pathname.split('/')
      if (parts[4] === 'events')
        return route.fulfill({ status: 404, json: { error: { code: 'not_found', message: 'There is no such job.' } } })
      return route.fulfill({ json: body() })
    })
    await page.route('**/api/campaigns/' + stubId + '/jobs', (route) =>
      route.request().method() === 'GET' && st.started && st.phase === 'running'
        ? route.fulfill({ json: [(({ events, ...rest }) => rest)(body())] })
        : route.fallback()
    )
    return {
      st,
      off: async () => {
        await page.unroute('**/api/campaigns/' + stubId + '/produce')
        await page.unroute('**/api/jobs/' + st.jobId + '**')
        await page.unroute('**/api/campaigns/' + stubId + '/jobs')
      }
    }
  }
  const stubId = 'design-drive-stub'
  await copyOf(stubId, 'Design drive stub', { designMode: 'ai' })
  unstub = await stubProviders(page)
  let run = await stubRun('made')
  await page.goto(BASE + '/campaigns/' + stubId)
  await page.waitForSelector('.cr')
  await net()
  await page.getByRole('button', { name: 'Create creatives' }).click()
  await page.waitForSelector('.mx-production .jp[data-phase="running"]', { timeout: 15000 })
  const line = () => page.locator('.mx-production .jp-line').first().textContent()
  check(
    '(stubbed) while the design stage is open the card says "Designing the creatives · 1 of 3 done", counted by the design each event names',
    (await line())?.trim() === 'Designing the creatives · 1 of 3 done',
    await line()
  )
  await page
    .locator('.mx-production .disc-head, .mx-production summary')
    .first()
    .click()
    .catch(() => {})
  await settle(300)
  const steps = await page
    .locator('.mx-production .jp-stage')
    .evaluateAll((els) => els.map((e) => e.getAttribute('data-stage') + ':' + e.getAttribute('data-state')))
  check(
    '(stubbed) its steps are "design" running, with the maker\'s own two steps inside it',
    steps[0] === 'design:running' && steps.includes('ask:running') && steps.includes('prove:running'),
    steps.join(' ')
  )
  const stepWords = await page.locator('.mx-production .jp-stage b').allTextContents()
  check(
    '(stubbed) the steps are named in our words: "Designing the creatives", "Asking for designs", "Checking the designs"',
    stepWords.includes('Designing the creatives') &&
      stepWords.includes('Asking for designs') &&
      stepWords.includes('Checking the designs'),
    stepWords.join(' | ')
  )
  await shot('production-designing')
  run.st.phase = 'succeeded'
  await page.waitForSelector('.mx-production .jp[data-phase="succeeded"]', { timeout: 15000 })
  await settle(500)
  const madeLine = page.locator('.mx-production .jp-design[data-design="made"]')
  await madeLine.waitFor({ timeout: 15000 }) // the card words its result once the campaign was read again
  check(
    '(stubbed) a design the model made is named with its maker: "Orbit Glow" and "Designed by Gemini"',
    (await madeLine.count()) === 1 &&
      ((await madeLine.textContent()) ?? '').includes('Orbit Glow') &&
      ((await madeLine.textContent()) ?? '').includes('Designed by Gemini'),
    await madeLine.textContent()
  )
  check(
    '(stubbed) a design made by the model is no warning: no "fallback" line, no warning list',
    (await page.locator('.mx-production .jp-design[data-design="fallback"]').count()) === 0 &&
      (await page.locator('.mx-production .jp-warn').count()) === 0
  )
  const stepsDone = await page
    .locator('.mx-production .jp-stage')
    .evaluateAll((els) => els.map((e) => e.getAttribute('data-stage') + ':' + e.getAttribute('data-state')))
  check(
    "(stubbed) every step has finished, the maker's two inside the design stage included",
    stepsDone.every((s) => s.endsWith(':done')),
    stepsDone.join(' ')
  )
  await shot('production-made')
  await page
    .getByRole('button', { name: 'Dismiss' })
    .click()
    .catch(() => {})
  await run.off()
  // the same card for a fallback, from the events the studio writes
  run = await stubRun('fallback')
  await page.reload()
  await page.waitForSelector('.cr')
  await net()
  await page.getByRole('button', { name: 'Create creatives' }).click()
  await page.waitForSelector('.mx-production .jp[data-phase="running"]', { timeout: 15000 })
  run.st.phase = 'succeeded'
  await page.waitForSelector('.mx-production .jp[data-phase="succeeded"]', { timeout: 15000 })
  await settle(500)
  const fbLine = page.locator('.mx-production .jp-design[data-design="fallback"]')
  await fbLine.waitFor({ timeout: 15000 })
  const fbMsg = FIX.fallback.result.design.message
  check(
    "(stubbed) a fallback says the studio's message once, as a warning: in the card, not again among its warnings",
    (await fbLine.count()) === 1 &&
      ((await fbLine.textContent()) ?? '').includes(fbMsg) &&
      (await page.locator('.mx-production').evaluate((el, m) => el.textContent.split(m).length - 1, fbMsg)) === 1 &&
      (await page.locator('.mx-production .jp-fail').count()) === 0,
    (await fbLine.count()) +
      ' line(s), ' +
      (await page.locator('.mx-production').evaluate((el, m) => el.textContent.split(m).length - 1, fbMsg)) +
      ' time(s) in the card, ' +
      (await page.locator('.mx-production .jp-fail').count()) +
      ' failure list(s)'
  )
  check(
    '(stubbed) and never as a failure: the card still says the creatives were finished',
    (await page.locator('.mx-production .jp').getAttribute('data-phase')) === 'succeeded'
  )
  await run.off()
  await unstub()

  // ---------------------------------------------------------------- 8. the matrix\'s Design row for a made design (stubbed catalog), and the editor\'s line for a banner
  const MADE = {
    templateId: 'made-stubfam1',
    source: 'model',
    name: 'Orbit Glow',
    idea: 'A circle window.',
    provider: 'gemini',
    model: 'gemini-3.8-flash',
    family: 'arch',
    familyName: 'Arch'
  }
  unstub = await stubProviders(page)
  const designStub = async (route) => {
    if (route.request().method() !== 'GET') return route.fallback()
    const res = await route.fetch()
    const j = await res.json()
    await route.fulfill({
      response: res,
      json: {
        ...j,
        mode: 'ai',
        writerAvailable: true,
        writerModel: 'gemini-3.8-flash',
        unavailableNote: undefined,
        next: 'design',
        nextReason: undefined,
        current: MADE
      }
    })
  }
  await page.route('**/api/campaigns/' + SEEDED_ID + '/design', designStub)
  await page.goto(BASE + '/campaigns/' + SEEDED_ID)
  await page.waitForSelector('.mx-design .mx-design-name')
  await net()
  const row = page.locator('.mx-design')
  check(
    '(stubbed) the row names a made design with its maker and model, "Gemini designs next", and the spark',
    (await row.locator('.mx-design-name').textContent()) === 'Orbit Glow' &&
      (await row.locator('.ed-design-by').innerText()).replace(/\s+/g, ' ').includes('Gemini · gemini-3.8-flash') &&
      (await row.locator('.ed-design-by').innerText()).includes('Gemini designs next') &&
      (await row.locator('.ed-design-spark').count()) === 1,
    await row.innerText()
  )
  check(
    '(stubbed) New designs and Revise this design are there, and so is the way to the other designs',
    (await page.locator('#mx-redesign').textContent())?.trim() === 'New designs' &&
      (await row.getByRole('button', { name: 'Revise this design' }).count()) === 1 &&
      (await row.locator('.mx-design-other').count()) === 1
  )
  await page.locator('#mx-redesign').focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('dialog[open] .lm', { timeout: 5000 })
  check(
    '(stubbed) New designs opens the maker in a dialog titled "New designs", with one way to use a design: "Use for campaign"',
    (await page.locator('dialog[open] h3').first().textContent()) === 'New designs' &&
      (await page.locator('dialog[open] .lm').count()) === 1,
    await page.locator('dialog[open] h3').first().textContent()
  )
  await shot('matrix-redesign-dialog')
  await page.keyboard.press('Escape')
  await settle(300)
  check(
    '(stubbed) Escape closes it and the focus goes back to New designs',
    (await page.locator('dialog[open]').count()) === 0 &&
      (await page.evaluate(() => document.activeElement?.id)) === 'mx-redesign'
  )
  const reviseBtn = row.getByRole('button', { name: 'Revise this design', exact: true })
  await reviseBtn.click()
  await page.waitForSelector('dialog[open] .lm', { timeout: 5000 })
  const titleNow = async () => ((await page.locator('dialog[open] h3').first().textContent()) ?? '').trim()
  check(
    '(stubbed) Revise this design opens the maker titled "Revise Orbit Glow"',
    (await titleNow()) === 'Revise Orbit Glow',
    await titleNow()
  )
  await page.keyboard.press('Escape')
  await settle(300)
  await page.locator('#mx-redesign').click()
  await page.waitForSelector('dialog[open] .lm', { timeout: 5000 })
  check(
    '(stubbed) and New designs after it opens the maker asking for new designs, titled "New designs", with no revision left',
    (await titleNow()) === 'New designs' && (await page.locator('dialog[open] .lm-rev').count()) === 0,
    await titleNow()
  )
  await page.keyboard.press('Escape')
  await settle(300)
  check(
    '(stubbed) the row wraps and never scrolls sideways at 1440',
    (await row.evaluate((el) => el.scrollWidth <= el.clientWidth)) === true
  )
  await shot('matrix-made')
  await page.setViewportSize({ width: 900, height: 900 })
  await settle(300)
  check('(stubbed) nor at 900 wide', (await row.evaluate((el) => el.scrollWidth <= el.clientWidth)) === true)
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.unroute('**/api/campaigns/' + SEEDED_ID + '/design', designStub)

  // the editor: a banner creative of a made design says what it follows; a square one does not
  const cells = (await api('GET', BASE + '/api/campaigns/' + SEEDED_ID + '/matrix')).json
  const wide = cells.formats.find(
    (f) => f.width / f.height >= 2.2 && cells.cells.some((c) => c.formatId === f.id && c.exists)
  )
  const square = cells.formats.find((f) => f.width === f.height)
  const key = (f) => cells.cells.find((c) => c.formatId === f.id && c.locale === 'en' && c.exists).key
  const templatesStub = async (route) => {
    if (route.request().method() !== 'GET' || !route.request().url().includes('campaignId=')) return route.fallback()
    const res = await route.fetch()
    const j = await res.json()
    await route.fulfill({
      response: res,
      json: [
        {
          id: MADE.templateId,
          name: MADE.name,
          description: MADE.idea,
          categories: [],
          source: 'made',
          provider: 'gemini',
          model: 'gemini-3.8-flash',
          family: 'arch',
          familyName: 'Arch'
        },
        ...j
      ]
    })
  }
  const docStub = (k) => async (route) => {
    if (route.request().method() !== 'GET') return route.fallback()
    const res = await route.fetch()
    const j = await res.json()
    j.document.origin = { ...(j.document.origin ?? {}), templateId: MADE.templateId }
    await route.fulfill({ response: res, json: j })
  }
  await page.route('**/api/templates**', templatesStub)
  for (const [f, wantFamily] of [
    [wide, true],
    [square, false]
  ]) {
    const k = key(f)
    const doc = docStub(k)
    await page.route('**/api/campaigns/' + SEEDED_ID + '/documents/' + k, doc)
    await page.goto(BASE + '/campaigns/' + SEEDED_ID + '/editor/' + k)
    await page.waitForSelector('[data-layouts-anchor] .ed-design-now', { timeout: 20000 })
    await net()
    const nowText = (await page.locator('.ed-design-now').innerText()).replace(/\s+/g, ' ')
    check(
      "(stubbed) the editor's Design section names the made design with its maker and model" +
        (wantFamily
          ? ' and says a banner size follows its family'
          : ', and says nothing about a family for a size that is not a banner'),
      nowText.includes('Orbit Glow') &&
        nowText.includes('Gemini · gemini-3.8-flash') &&
        (wantFamily ? nowText.includes('This size follows Arch') : !/follows/.test(nowText)),
      nowText
    )
    if (wantFamily) await shot('editor-banner')
    await page.unroute('**/api/campaigns/' + SEEDED_ID + '/documents/' + k, doc)
  }
  await page.unroute('**/api/templates**', templatesStub)
  await unstub()

  // ---------------------------------------------------------------- 9. words and secrets
  const surfaces = []
  await openBrief(copy)
  await openPart()
  surfaces.push(["the brief's Design part", await page.locator('.bf-part-template').innerText()])
  await page.goto(BASE + '/campaigns/' + copy)
  await page.waitForSelector('.mx-design')
  await net()
  surfaces.push(["the matrix's Design row", await page.locator('.mx-design').innerText()])
  await page.goto(BASE + '/campaigns/' + SEEDED_ID + '/editor/' + key(square))
  await page.waitForSelector('[data-layouts-anchor] .ed-design-now', { timeout: 20000 })
  await net()
  surfaces.push(["the editor's Design section", await page.locator('[data-layouts-anchor]').innerText()])
  check(
    'the Design surfaces say "design" and never "layout" or "template" (the verb "lay out" is another word)',
    surfaces.every(([, t]) => !BAD.test(t)),
    surfaces
      .filter(([, t]) => BAD.test(t))
      .map(([n, t]) => n + ': ' + (t.match(BAD) ?? [''])[0])
      .join(' | ')
  )
  const everything = []
  for (const p of ['/campaigns/new', '/campaigns/' + copy]) {
    await page.goto(BASE + p)
    await net()
    everything.push(await page.evaluate(() => document.documentElement.innerHTML))
  }
  check(
    'no key shape and no variable assignment is on any of these pages',
    everything.every((h) => !/AIza|GEMINI_API_KEY=|sk-[A-Za-z0-9]{12}/.test(h))
  )
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    String(e?.stack ?? e)
      .split('\n')
      .slice(0, 4)
      .join(' | ')
  )
  try {
    await shot('failure')
  } catch {
    /* the page is gone */
  }
} finally {
  for (const id of made) {
    await api('DELETE', BASE + '/api/campaigns/' + id)
  }
  const left = (await api('GET', BASE + '/api/campaigns')).json.filter((c) => made.includes(c.id)).length
  check('the campaigns the drive made are gone', left === 0, String(left))
  await browser.close()
}
process.exit(await finish(pageErrors))
