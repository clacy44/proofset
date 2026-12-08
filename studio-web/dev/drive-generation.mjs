/*
 * Drives the Product pictures screen (blocks, sheet, history), the generation panel and the editor's "Generate a backdrop" action in a real browser
 * against a real studio server (no mock, and only the placeholder provider: no image provider is ever called). It
 * has the studio produce the campaign and the matrix follow it while the stages arrive, shows a refusal in the server's words (a product with no
 * picture and no provider; a run already in progress), generates backdrops (the one picture the placeholder can make: it cannot make a
 * product alone), rejects one, uses another for every format and checks through the API that exactly that product's creatives changed,
 * puts the earlier picture back, reads the history and replays a job, cancels a production midway, reloads during one, and from the
 * editor generates a backdrop for the Backdrop layer, uses it in this creative only, waits for "Saved", checks the stored
 * document, undoes it in one step, and uses another for every format. Every check prints PASS or FAIL; the exit
 * code is 1 when any failed. The campaign is put back as it was at the end.
 *
 *   node dev/drive-generation.mjs
 *
 * Needs: the development server (studio-web/dev/README.md) with the seeded workspace, on BASE (default
 * http://127.0.0.1:7070). Environment: BASE, CAMPAIGN, SHOTS (a folder
 * for screenshots), CHROME_PATH (optional: another Chromium executable than the one Playwright installed).
 */
import { apiAt, BASE, check, kitGone, launchBrowser, refuse, results, SHOTS, sleep, until } from './drive-lib.mjs'

const CAMPAIGN = process.env.CAMPAIGN ?? 'summer-refresh'

const camp = '/api/campaigns/' + CAMPAIGN
const docUrl = (key) => {
  const [p, f, l] = key.split('/')
  return camp + '/documents/' + p + '/' + f + '/' + l
}
const getDoc = async (key) => (await apiAt('GET', docUrl(key))).json?.document
// the picture that changes in every creative of a product when its backdrop changes: the layer linked to the backdrop (a creative has no "hero" layer any more)
const heroLayerOf = (doc) => doc?.layers.find((l) => l.type === 'image' && l.link === 'backdrop')
const campaignNow = async () => (await apiAt('GET', camp)).json
const keysOf = async (productId) =>
  (await apiAt('GET', camp + '/matrix')).json.cells
    .filter((c) => c.productId === productId && c.exists)
    .map((c) => c.key)
async function heroesOf(productId) {
  const keys = await keysOf(productId)
  const docs = await Promise.all(keys.map(getDoc))
  return { keys, assets: docs.map((d) => heroLayerOf(d)?.asset), docs }
}
const ms = (n) => (n < 1000 ? Math.round(n) + ' ms' : null)
const shapeFor = (w, h) => {
  const want = Math.log(w / h)
  let best = '1:1'
  let gap = Math.abs(want)
  for (const [s, r] of [
    ['9:16', 9 / 16],
    ['16:9', 16 / 9]
  ]) {
    const g = Math.abs(want - Math.log(r))
    if (g < gap - 1e-9) {
      best = s
      gap = g
    }
  }
  return best
}
const SHAPE_WORD = { '1:1': 'Square', '9:16': 'Tall', '16:9': 'Wide' }

/** Puts a creative's hero layer back on the campaign hero image and forgets the edit, as a person would with "Use campaign hero". */
async function restoreHeroOverride(key, hero) {
  const view = (await apiAt('GET', docUrl(key))).json
  if (!view?.document) return false
  const doc = view.document
  const layer = heroLayerOf(doc)
  if (!layer || (layer.asset === hero && !layer.overrides.includes('asset'))) return true
  layer.asset = hero
  const res = await apiAt('PUT', docUrl(key), {
    baseRevision: doc.revision,
    document: doc,
    reset: [{ layerId: layer.id, properties: ['asset', 'crop'] }]
  })
  const now = heroLayerOf(res.json?.document)
  return res.status === 200 && now?.asset === hero && !now.overrides.includes('asset')
}

// ---- a known start
const startCampaign = (await campaignNow()).campaign
const brandId = startCampaign.brandId
const PRODUCTS = startCampaign.brief.products
const [P1, P2] = PRODUCTS.map((p) => p.id)
const P1_NAME = PRODUCTS[0].name
const P2_NAME = PRODUCTS[1].name
const originalMedia = JSON.parse(JSON.stringify(startCampaign.media))
const hero1 = originalMedia[P1].backdropAssetId // the picture whose changes this drive follows: the product's backdrop
const hero2 = originalMedia[P2].backdropAssetId
for (const j of (await apiAt('GET', camp + '/jobs')).json) {
  if (j.status === 'queued' || j.status === 'running') await apiAt('POST', '/api/jobs/' + j.id + '/cancel')
}
await until(
  async () => (await apiAt('GET', camp + '/jobs')).json.every((j) => j.status !== 'queued' && j.status !== 'running'),
  20000
)
for (const a of (
  await apiAt('GET', '/api/assets?brandId=' + brandId + '&campaignId=' + CAMPAIGN + '&status=candidate&limit=100')
).json.items)
  await apiAt('POST', '/api/assets/' + a.id + '/reject')
/** Every asset of the brand the studio lists, by status (candidates and rejected ones included). */
const assetIds = async () => {
  const ids = new Set()
  for (const s of ['active', 'candidate', 'rejected'])
    for (const a of (await apiAt('GET', '/api/assets?brandId=' + brandId + '&status=' + s + '&limit=100')).json
      ?.items ?? [])
      ids.add(a.id)
  return ids
}
const assetsAtStart = await assetIds()
const providers = (await apiAt('GET', '/api/providers')).json
const usable = providers.filter((p) => p.available)
const before1 = await heroesOf(P1)
const before2 = await heroesOf(P2)
check(
  'starts with every ' + P1 + ' and ' + P2 + ' creative on the campaign hero images',
  before1.assets.length > 0 &&
    before1.assets.every((a) => a === hero1) &&
    before2.assets.length > 0 &&
    before2.assets.every((a) => a === hero2),
  before1.assets.length + ' + ' + before2.assets.length + ' creatives'
)
check(
  'starts with no candidate waiting',
  (await apiAt('GET', '/api/assets?brandId=' + brandId + '&campaignId=' + CAMPAIGN + '&status=candidate')).json.items
    .length === 0
)

const browser = await launchBrowser()
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
const pageErrors = []
const posts = []
page.on('pageerror', (e) => pageErrors.push('pageerror: ' + e.message))
page.on('console', (m) => {
  if (m.type() === 'error' && !/the server responded with a status of (400|404|409|422|429)/.test(m.text()))
    pageErrors.push('console: ' + m.text())
})
page.on('response', (r) => {
  if (r.status() >= 500)
    pageErrors.push('http ' + r.status() + ': ' + r.request().method() + ' ' + r.url().replace(BASE, ''))
})
page.on('request', (r) => {
  if (r.method() === 'POST')
    posts.push({ path: r.url().replace(BASE, ''), body: r.postData() ? JSON.parse(r.postData()) : null })
})
const lastPost = (suffix) => [...posts].reverse().find((p) => p.path.endsWith(suffix))
/** A screenshot of the state, with the page scrolled to its top or to a given element, on a tall window so the whole screen shows. */
const shot = async (name, at) => {
  await page.setViewportSize({ width: 1440, height: 1500 })
  await page.evaluate(() =>
    document.querySelectorAll('*').forEach((e) => {
      if (e.scrollTop > 0 && !e.closest('dialog')) e.scrollTop = 0
    })
  )
  if (at)
    await page
      .locator(at)
      .first()
      .evaluate((e) => e.scrollIntoView({ block: 'start' }))
      .catch(() => undefined)
  await sleep(250)
  await page.screenshot({ path: SHOTS + '/l8g-' + name + '.png' })
  await page.setViewportSize({ width: 1440, height: 900 })
}
const text = async (sel) =>
  (
    (await page
      .locator(sel)
      .first()
      .textContent()
      .catch(() => '')) ?? ''
  )
    .replace(/\s+/g, ' ')
    .trim()
const side = '.mx-production .jp'
const phase = async (sel) =>
  page
    .locator(sel)
    .first()
    .getAttribute('data-phase')
    .catch(() => null)
const SHEET = 'dialog[open]'
const block = (productId) => 'section.pb[data-product="' + productId + '"]'
/** The Product pictures screen; with a product, the sheet of its backdrop opens too (the ?product=&well=backdrop address). */
const openGeneration = async (productId) => {
  await page.goto(
    BASE + '/campaigns/' + CAMPAIGN + '/generate' + (productId ? '?product=' + productId + '&well=backdrop' : '')
  )
  await page.waitForSelector('section.pb', { timeout: 20000 })
  if (productId) await page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
}
/** The campaign page, where its creatives are shown and a production is made and followed (the Creative matrix page is gone). */
const openMatrix = async () => {
  await page.goto(BASE + '/campaigns/' + CAMPAIGN)
  await page.waitForSelector('.cr', { timeout: 20000 })
}
const backdropWell = (productId) => page.locator(block(productId) + ' .pw[data-well="backdrop"]')
const stageStates = async (sel) =>
  page
    .locator(sel + ' .jp-stage')
    .evaluateAll((els) => els.map((e) => e.getAttribute('data-stage') + ':' + e.getAttribute('data-state')))
/** Opens the closed steps of a card so its stages can be read. */
const showSteps = async (sel) => {
  const btn = page.locator(sel + ' button[aria-expanded="false"]', { hasText: 'Show steps' })
  if ((await btn.count()) > 0) await btn.first().click()
}
const generateButton = () => page.locator(SHEET).getByRole('button', { name: 'Generate', exact: true })
const waitPhase = (sel, want, ms = 20000) => until(async () => want.includes(await phase(sel)), ms)
/** Starts the production the way the studio's API takes it, so the matrix has a job to follow. */
const startProduction = async () => {
  const out = await apiAt('POST', camp + '/produce', { provider: 'placeholder' })
  return out
}
/**
 * Records, inside the page, every state the production card is drawn in: its phase, its stage list (id and state of each stage) and
 * its counter, with the job the card follows and the moment (performance.now in the page) it was first drawn so. The page itself notes each change, so a state that lasts only a moment is kept (a script that asks the page now and
 * then misses what happens between two of its questions, and a slow machine makes the questions slower). Read with `seenOfProduction`.
 */
const recordProduction = () =>
  page.addInitScript(() => {
    window.__jp = []
    const note = () => {
      const jp = document.querySelector('.mx-production .jp')
      if (!jp) return
      const phase = jp.getAttribute('data-phase')
      const stages = [...jp.querySelectorAll('.jp-stage')]
        .map((e) => e.getAttribute('data-stage') + ':' + e.getAttribute('data-state'))
        .join(',')
      const count = jp.querySelector('.jp-count')?.textContent ?? ''
      const job = jp.getAttribute('data-job')
      const last = window.__jp[window.__jp.length - 1]
      if (!last || last.job !== job || last.phase !== phase || last.stages !== stages || last.count !== count)
        window.__jp.push({ job, phase, stages, count, t: performance.now() })
    }
    const watch = () =>
      new MutationObserver(note).observe(document.documentElement, {
        childList: true,
        subtree: true,
        attributes: true,
        characterData: true
      })
    if (document.documentElement) watch()
    else document.addEventListener('DOMContentLoaded', watch)
  })
const seenOfProduction = () => page.evaluate(() => window.__jp)
/**
 * Opens the matrix so that it finds a production at its first event, however slow the machine is. The page asks the studio for the
 * campaign's jobs once, when it opens, and follows a production it finds; so that one read is held back until the production has been
 * started through the API, then let through. (The studio's answer is its own: nothing is stubbed.) Returns what startProduction returned.
 */
const openMatrixAsProductionStarts = async () => {
  const jobsRead = new RegExp('/api/campaigns/' + CAMPAIGN + '/jobs(\\?.*)?$')
  let release
  const gate = new Promise((r) => (release = r))
  let asked
  const askedFirst = new Promise((r) => (asked = r))
  const handler = async (route) => {
    if (route.request().method() !== 'GET') return route.fallback()
    asked(true)
    await gate
    return route.fallback()
  }
  await page.route(jobsRead, handler)
  try {
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    const arrived = await Promise.race([askedFirst, sleep(20000).then(() => false)])
    if (!arrived) throw new Error("the campaign page did not ask for the campaign's jobs")
    return await startProduction()
  } finally {
    release()
    await page.unroute(jobsRead, handler)
  }
}

try {
  // ---- 1. the screen as it opens
  await openGeneration()
  check(
    'the Product pictures screen opens with its title and no sentence under it',
    (await text('.pagehdr h1, .pagehdr h2')) === 'Product pictures' && (await text('.pagehdr')) === 'Product pictures'
  )
  check(
    'one block per product, each with the name of its product and its two pictures (the product alone and the backdrop)',
    (await page.locator('section.pb').count()) === PRODUCTS.length &&
      (await text(block(P1))).includes(P1_NAME) &&
      (await page.locator(block(P1)).getAttribute('data-set')) === 'layers' &&
      (await page.locator(block(P1) + ' .pw').count()) === 2,
    await text('section.pb')
  )
  check(
    'the sheet is closed until a well is chosen',
    (await page.locator(SHEET).count()) === 0 && !page.url().includes('product=')
  )
  await backdropWell(P1).click()
  await page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
  check(
    "choosing the backdrop well opens that product's Backdrop sheet, on the Generate part, and the address says which",
    (await text(SHEET + ' .hs-title h3')).startsWith(P1_NAME) &&
      page.url().includes('product=' + P1) &&
      page.url().includes('well=backdrop') &&
      !page.url().includes('tab=') &&
      (await page.getByRole('tab', { name: 'Generate' }).getAttribute('aria-selected')) === 'true' &&
      (await page.getByRole('tab', { name: 'Library' }).count()) === 1
  )
  await page.getByRole('button', { name: 'Close', exact: true }).click()
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 })
  check('Close shuts the sheet and the address is the list again', !page.url().includes('product='), page.url())
  await openGeneration(P1)
  await page.getByRole('button', { name: /^Made with/ }).click()
  const items = await page.locator('[role="menuitemradio"]').evaluateAll((els) =>
    els.map((e) => ({
      text: (e.textContent ?? '').replace(/\s+/g, ' ').trim(),
      disabled: e.disabled === true || e.getAttribute('aria-disabled') === 'true',
      checked: e.getAttribute('aria-checked') === 'true'
    }))
  )
  check(
    '"Made with" lists every provider; the ones that are not set up are disabled and say "Not set up"',
    items.length === providers.length &&
      items.filter((i) => !i.disabled).length === usable.length &&
      items.filter((i) => i.disabled).every((i) => i.text.includes('Not set up')) &&
      items.filter((i) => i.disabled).length === providers.length - usable.length,
    JSON.stringify(items)
  )
  check(
    'the placeholder is the maker chosen while it is the only one set up (no stand-in by accident of a hidden choice)',
    usable.length !== 1 ||
      (items.filter((i) => i.checked).length === 1 && items.find((i) => i.checked).text.startsWith('Placeholder')),
    JSON.stringify(items.filter((i) => i.checked))
  )
  await page.keyboard.press('Escape')
  await page.waitForSelector('[role="menu"]', { state: 'detached', timeout: 5000 }).catch(() => undefined)
  const formText = await text(SHEET + ' .gp-form')
  check(
    'a provider that takes no reference photo offers none, and says nothing about it',
    !formText.includes('Reference photo') &&
      (await page.getByRole('button', { name: /reference photo/i }).count()) === 0,
    formText.slice(0, 160)
  )
  check(
    'the placeholder makes one picture: there is no stepper to set a count, and no sentence explaining why',
    (await page.locator(SHEET + ' .gp-stepper').count()) === 0 && !formText.includes('always makes one picture')
  )
  const promptApi = (
    await apiAt('GET', camp + '/prompt?productId=' + P1 + '&shape=1:1&withReference=false&purpose=background')
  ).json
  const promptBox = await page.locator(SHEET + ' .gp-form textarea').inputValue()
  const adds = page.locator(SHEET + ' .gp-form').getByRole('button', { name: 'Studio adds', exact: true })
  check('"Studio adds" is closed until it is opened', (await adds.getAttribute('aria-expanded')) === 'false')
  await adds.click()
  const always = (
    (await page
      .locator(SHEET + ' .gp-form [role="region"]')
      .first()
      .textContent()) ?? ''
  )
    .replace(/\s+/g, ' ')
    .trim()
  check(
    'the prompt box holds the server\'s creative prompt and the fixed part is behind "Studio adds"',
    promptBox === promptApi.creativePrompt &&
      promptApi.fullPrompt === promptApi.creativePrompt + ' ' + always &&
      (await adds.getAttribute('aria-expanded')) === 'true',
    always.slice(0, 60)
  )
  await adds.click()
  check('"Studio adds" closes again', (await adds.getAttribute('aria-expanded')) === 'false')
  await shot('generation-start')

  // ---- 2. produce the campaign with the placeholder; the matrix follows it, the stages arriving one after another
  await recordProduction()
  const started0 = await openMatrixAsProductionStarts()
  check('(setup) the studio took the production', started0.status === 202, JSON.stringify(started0.json).slice(0, 100))
  // From here the page does the waiting: it is asked to say when the creating stage runs and when the production has ended, and the
  // studio's own pace (about seven seconds for this campaign) is all that either takes.
  await page
    .waitForFunction(
      () =>
        document.querySelector('.mx-production .jp [data-stage="composeAndCheck"][data-state="running"]') !== null ||
        ['succeeded', 'failed', 'cancelled'].includes(
          document.querySelector('.mx-production .jp')?.getAttribute('data-phase') ?? ''
        ),
      null,
      { timeout: 60000 }
    )
    .catch(() => undefined)
  if ((await stageStates(side).catch(() => [])).includes('composeAndCheck:running')) {
    await showSteps(side)
    await shot('generation-producing')
  }
  await page
    .waitForFunction(
      () =>
        ['succeeded', 'failed', 'cancelled'].includes(
          document.querySelector('.mx-production .jp')?.getAttribute('data-phase') ?? ''
        ),
      null,
      { timeout: 120000 }
    )
    .catch(() => undefined)
  const endPhase = await phase(side)
  const seen = await seenOfProduction()
  // only the states of the card that follows the production this script started
  const mine = seen.filter((s) => s.job === started0.json.jobId)
  const running = mine.filter((s) => (s.phase === 'running' || s.phase === 'waiting') && s.stages !== '')
  const stagesIn = (s) => s.stages.split(',').filter(Boolean).length
  const finalStages = mine.length > 0 ? stagesIn(mine[mine.length - 1]) : 0
  // the sizes of the stage list in the order the page drew them, each once
  const growth = running.map(stagesIn).filter((n, i, all) => i === 0 || n !== all[i - 1])
  const counts = new Set(running.map((s) => s.count).filter(Boolean))
  // The time the stages took to arrive on the page, against the time the studio took for the whole production: stages that came one after
  // another spread over the production, while stages held back and drawn in a burst at the end fall in a small part of it.
  const firstPartial = running.find((s) => stagesIn(s) < finalStages)
  const endedAt = mine.find((s) => ['succeeded', 'failed', 'cancelled'].includes(s.phase))
  const job = (await apiAt('GET', '/api/jobs/' + started0.json.jobId)).json
  const serverMs = Date.parse(job.finishedAt) - Date.parse(job.startedAt)
  const span = firstPartial && endedAt ? endedAt.t - firstPartial.t : 0
  check(
    'the creatives pane followed the production the studio took, and it ends finished',
    endPhase === 'succeeded' && (await page.locator(side).first().getAttribute('data-job')) === started0.json.jobId,
    String(endPhase)
  )
  check(
    'the stages arrived one after another while it ran (not all at the end)',
    growth.length >= 2 &&
      growth.every((n, i) => i === 0 || n > growth[i - 1]) &&
      growth[0] < finalStages &&
      running.length > 3 &&
      counts.size >= 3 &&
      Number.isFinite(serverMs) &&
      serverMs > 0 &&
      span >= 0.25 * serverMs,
    'stage list sizes drawn while running: ' +
      growth.join(',') +
      ' of ' +
      finalStages +
      ' at the end; ' +
      counts.size +
      ' counter values in ' +
      running.length +
      ' states drawn while running; span ' +
      Math.round(span) +
      ' ms of ' +
      serverMs +
      ' ms the studio took'
  )
  const order = ['localize', 'legalCheck', 'resolveHeroes', 'composeAndCheck', 'report', 'import', 'review']
  await showSteps(side)
  const finalIds = (await stageStates(side)).map((s) => s.split(':')[0])
  const inOrder = order.filter((s) => finalIds.includes(s))
  check(
    'the pipeline\'s stages show in the pipeline\'s order, behind "Show steps"',
    inOrder.length >= 5 && JSON.stringify(finalIds.filter((s) => order.includes(s))) === JSON.stringify(inOrder),
    finalIds.join(' > ')
  )
  const stepsText = await text(side)
  check(
    'the step that finds the pictures reads "Getting the product pictures", and no step of the card says "hero image"',
    /Getting the product pictures/.test(stepsText) && !/hero images?/i.test(stepsText),
    stepsText.replace(/\s+/g, ' ').slice(0, 300)
  )
  await page.screenshot({ path: SHOTS + '/left-l2-matrix-production-steps.png' })
  check(
    'the creatives stage kept a counter of what it made',
    seen.length > 0 && (await page.locator(side + ' .jp-steps').count()) >= 1,
    await text(side + ' .jp-steps')
  )
  const produceJob = (await apiAt('GET', camp + '/jobs')).json.find((j) => j.kind === 'produce')
  const created = page.locator('.mx-production [data-outcome="created"]')
  const failedRow = page.locator('.mx-production [data-outcome="failed"]')
  check(
    "the outcome says what the server's result says: the creatives made, and the failed ones only when there were any",
    (produceJob.result.built === 0
      ? (await created.count()) === 0
      : (await created.locator('b').textContent()) === String(produceJob.result.built)) &&
      (produceJob.result.failed === 0
        ? (await failedRow.count()) === 0
        : (await failedRow.locator('b').textContent()) === String(produceJob.result.failed)),
    JSON.stringify(produceJob.result)
  )
  check(
    'a finished production on the campaign page offers no "Open matrix" (the person is already on it) and is put away with Dismiss',
    (await page.locator('.mx-production').getByRole('button', { name: 'Open matrix' }).count()) === 0 &&
      (await page.locator('.mx-production .jp-head').getByRole('button', { name: 'Dismiss' }).count()) === 1
  )
  await shot('generation-produced')

  // ---- 3. a refusal in the server's words: a product with no hero image and no provider (the server's own answer, then the screen's)
  const cur = (await campaignNow()).campaign
  const noHero = JSON.parse(JSON.stringify(cur))
  noHero.media[P1] = {}
  const put = await apiAt('PUT', camp, { baseRevision: cur.revision, campaign: noHero })
  check('(setup) the first product lost its hero image', put.status === 200)
  const refusalApi = (await apiAt('POST', camp + '/produce', {})).json
  check(
    'the studio refuses a production of a product with no hero image and names the product',
    refusalApi?.error?.code === 'no_hero_source' && JSON.stringify(refusalApi.error).includes(P1),
    JSON.stringify(refusalApi?.error).slice(0, 140)
  )
  await openGeneration()
  check(
    'the product with no picture is an empty block and says it has no product picture yet',
    (await page.locator(block(P1)).getAttribute('data-set')) === 'empty' &&
      (await text(block(P1))).includes('No product picture yet.'),
    await text(block(P1))
  )
  await shot('generation-refusal')
  await page
    .locator(block(P1) + ' .pw[data-well="product"]')
    .getByRole('button', { name: 'Generate' })
    .click()
  await page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
  check(
    'its empty well opens the sheet on that product, where one can be made or chosen',
    (await text(SHEET + ' .hs-title h3')).startsWith(P1_NAME) &&
      (await page.getByRole('tab', { name: 'Library' }).count()) === 1
  )
  const cur2 = (await campaignNow()).campaign
  const restored = JSON.parse(JSON.stringify(cur2))
  restored.media[P1] = { ...originalMedia[P1] }
  check(
    '(teardown) the first product has its hero image again',
    (await apiAt('PUT', camp, { baseRevision: cur2.revision, campaign: restored })).status === 200
  )

  // ---- 3b. a refusal because a run is already going
  const started = await apiAt('POST', camp + '/produce', { provider: 'placeholder' })
  const conflictApi = (await apiAt('POST', camp + '/produce', {})).json
  await openMatrix()
  await page.waitForSelector(side + '[data-job]', { timeout: 15000 })
  check(
    "a run already going is refused in the server's words, and the matrix shows that run instead of starting another",
    started.status === 202 &&
      conflictApi?.error?.code === 'conflict' &&
      (await page.locator(side).first().getAttribute('data-job')) === started.json.jobId,
    JSON.stringify(conflictApi?.error).slice(0, 120)
  )
  await apiAt('POST', '/api/jobs/' + started.json.jobId + '/cancel')
  await until(async () => (await apiAt('GET', '/api/jobs/' + started.json.jobId)).json.status === 'cancelled', 20000)

  // ---- 4. generate, reject, generate again with an edited prompt, use for every format
  await openGeneration(P1)
  check(
    "(setup) the first product's backdrop is the one in the sheet",
    (await text(SHEET + ' .hs-title h3')) === P1_NAME + ' \u00b7 Backdrop'
  )
  {
    // a busy studio (429) answers the Generate button in its own sentence, beside it, and the sheet stays usable (stubbed: the
    // real 429 is driven for Export and Produce in drive-matrix-export)
    const busy = 'The studio already has 8 jobs queued or running. Wait for one to finish, or cancel one.'
    await page.route('**/api/campaigns/*/generations', (route) =>
      route.fulfill({
        status: 429,
        contentType: 'application/json',
        body: JSON.stringify({ error: { code: 'busy', message: busy } })
      })
    )
    await generateButton().click()
    await page.waitForSelector(SHEET + ' .gp .notice', { timeout: 10000 })
    check(
      "a busy answer to Generate shows the studio's sentence and leaves the sheet usable (stubbed 429)",
      (await page.locator(SHEET + ' .gp').innerText()).includes(busy) && (await generateButton().isEnabled())
    )
    await shot('generation-busy', '.gp')
    await page.unroute('**/api/campaigns/*/generations')
  }
  await generateButton().click()
  await page.waitForSelector('.gp-cand', { timeout: 30000 })
  await until(async () => (await phase('.gp .jp')) === 'succeeded', 20000)
  const genBody = lastPost('/generations')?.body
  check(
    "the request is the contract's, with the untouched prompt left to the server",
    genBody?.productId === P1 &&
      genBody?.shape === '1:1' &&
      genBody?.count === 1 &&
      genBody?.provider === 'placeholder' &&
      genBody?.purpose === 'background' &&
      genBody?.creativePrompt === undefined &&
      genBody?.referenceAssetId === undefined,
    JSON.stringify(genBody)
  )
  const genJob = (await apiAt('GET', camp + '/jobs')).json.find((j) => j.kind === 'generateHero')
  const genDetail = (await apiAt('GET', '/api/jobs/' + genJob.id)).json
  const candId = genDetail.result.assetIds[0]
  check(
    'one candidate appeared, the one the job saved',
    (await page.locator('.gp-cand').count()) === 1 &&
      (await page.locator('.gp-cand').first().getAttribute('data-asset')) === candId,
    candId
  )
  const candAsset = (await apiAt('GET', '/api/assets/' + candId)).json
  const candText = await text('.gp-cand')
  check(
    'the card shows who made it, with no timing',
    candAsset.status === 'candidate' && candText.includes('Placeholder') && !/\d\s?ms\b/.test(candText),
    candText
  )
  check(
    'only failed provider calls are listed, so a finished placeholder run lists none',
    (await page.locator('.gp-calls').count()) === 0
  )
  check(
    "a placeholder candidate is labelled Stand-in, by the studio's own flag",
    candText.includes('Stand-in') &&
      candAsset.provenance.placeholder === true &&
      (await page.locator('.gp-cand').first().getAttribute('data-placeholder')) !== null
  )
  check(
    '"Use in this creative" is not offered on the screen; "Use as the backdrop" is, and Reject sits in the picture\'s menu',
    (await page.locator(SHEET).getByRole('button', { name: 'Use in this creative' }).count()) === 0 &&
      (await page.locator(SHEET).getByRole('button', { name: 'Use as the backdrop' }).count()) === 1 &&
      (await page.getByRole('button', { name: 'Reject' }).count()) === 0
  )
  await shot('generation-candidate', '.gp')

  // an edited prompt is sent as written; the second candidate is there too
  const custom = 'A sunlit stone ledge in summer light, nothing on it.'
  await page.locator(SHEET + ' .gp-form textarea').fill(custom)
  await generateButton().click()
  await until(async () => (await page.locator('.gp-cand').count()) === 2, 30000)
  await until(async () => (await phase('.gp .jp')) === 'succeeded', 20000)
  check(
    'an edited prompt is sent as written',
    lastPost('/generations')?.body?.creativePrompt === custom,
    JSON.stringify(lastPost('/generations')?.body)
  )
  const waiting = (
    await apiAt(
      'GET',
      '/api/assets?brandId=' + brandId + '&campaignId=' + CAMPAIGN + '&productId=' + P1 + '&status=candidate'
    )
  ).json.items
  check(
    'two candidates are waiting on the server and two are on screen',
    waiting.length === 2 && (await page.locator('.gp-cand').count()) === 2,
    waiting.map((a) => a.id).join(',')
  )
  const second = waiting.find((a) => a.id !== candId)
  check(
    "the second candidate's stored prompts are the written one and the full prompt",
    second.provenance.creativePrompt === custom &&
      second.provenance.prompt.startsWith(custom) &&
      second.provenance.shape === '1:1'
  )

  // a reload loses nothing
  await openGeneration(P1)
  const afterReload = await page.locator('.gp-cand').evaluateAll((els) => els.map((e) => e.getAttribute('data-asset')))
  check(
    'after a reload both candidates are still listed (from the asset list)',
    afterReload.length === 2 && afterReload.includes(candId) && afterReload.includes(second.id),
    afterReload.join(',')
  )
  await page.keyboard.press('Escape')
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 }).catch(() => undefined)
  check(
    'the backdrop well says how many new pictures wait, once the sheet is closed',
    (await text(block(P1) + ' .pw[data-well="backdrop"]')).includes('2 new pictures to look at'),
    await text(block(P1) + ' .pw[data-well="backdrop"]')
  )
  await openGeneration(P1)

  // reject one, from the picture's menu
  await page
    .locator('.gp-cand[data-asset="' + candId + '"]')
    .getByRole('button', { name: 'More for this picture' })
    .click()
  await page.getByRole('menuitem', { name: 'Reject' }).click()
  await until(async () => (await page.locator('.gp-cand').count()) === 1, 15000)
  check(
    '"Reject" marks the asset rejected on the server and removes the card',
    (await apiAt('GET', '/api/assets/' + candId)).json.status === 'rejected' &&
      (await page.locator('.gp-cand[data-asset="' + candId + '"]').count()) === 0
  )

  // use the other as the hero: a stand-in is asked about first
  await page
    .locator('.gp-cand[data-asset="' + second.id + '"]')
    .getByRole('button', { name: 'Use as the backdrop' })
    .click()
  await page.getByRole('button', { name: 'Use anyway' }).waitFor({ timeout: 10000 })
  check(
    'a stand-in asks first and says what it costs, and nothing changed yet',
    (await text('dialog[open]')).includes("Creatives using it can't be approved") &&
      (await campaignNow()).campaign.media[P1].backdropAssetId === hero1
  )
  await page.getByRole('button', { name: 'Use anyway' }).click()
  await page.waitForSelector(SHEET + ' .gp .notice', { timeout: 20000 })
  await until(async () => (await text(SHEET + ' .gp .notice')).includes('need review again'), 15000)
  const noticeText = await text(SHEET + ' .gp .notice')
  const after1 = await heroesOf(P1)
  const after2 = await heroesOf(P2)
  const media = (await campaignNow()).campaign.media
  const usage = (await apiAt('GET', '/api/assets/' + second.id + '/usage')).json
  const docsUsing = usage.filter((u) => u.type === 'document').length
  check(
    "the campaign's backdrop for the product is now the accepted asset and the asset is active",
    media[P1].backdropAssetId === second.id && (await apiAt('GET', '/api/assets/' + second.id)).json.status === 'active'
  )
  check(
    'every creative of that product now uses it, through the API',
    after1.assets.length === before1.assets.length && after1.assets.every((a) => a === second.id),
    after1.assets.length + ' creatives'
  )
  check(
    "the other product's creatives and hero are untouched",
    after2.assets.length === before2.assets.length &&
      after2.assets.every((a) => a === hero2) &&
      media[P2].backdropAssetId === hero2
  )
  const strip = (d) =>
    JSON.stringify(d.layers.map((l) => (l.type === 'image' && l.link === 'backdrop' ? { ...l, asset: 'X' } : l)))
  check(
    'nothing else in any of those creatives changed (every other layer is the same)',
    before1.docs.every((d, i) => strip(d) === strip(after1.docs[i]))
  )
  check(
    "the notice says how many creatives need review again, as the server's usage says",
    docsUsing === after1.assets.length &&
      noticeText.includes('Backdrop changed') &&
      noticeText.includes(docsUsing + ' creatives need review again'),
    noticeText
  )
  check(
    "the backdrop's sheet now says Stand-in beside its name",
    (await text(SHEET + ' .hs-title')).includes('Stand-in'),
    await text(SHEET + ' .hs-title')
  )
  await shot('generation-every-format', '.gp')

  // put the earlier picture back
  await page.getByRole('button', { name: 'Use earlier picture' }).click()
  await until(async () => (await text(SHEET + ' .gp .notice')).includes('Earlier picture is back'), 20000)
  const back1 = await heroesOf(P1)
  check(
    '"Use earlier picture" restores the backdrop and every creative of that product',
    (await campaignNow()).campaign.media[P1].backdropAssetId === hero1 && back1.assets.every((a) => a === hero1),
    back1.assets.length + ' creatives'
  )

  // ---- 5. the history
  await openGeneration()
  await page.waitForSelector('.gn-hrow', { timeout: 15000 })
  const jobsNow = (await apiAt('GET', camp + '/jobs')).json
  const firstShown = await page.locator('.gn-hrow').count()
  check(
    'a long history shows the newest eight jobs and a "Show all" row for the rest',
    jobsNow.length <= 8
      ? firstShown === jobsNow.length
      : firstShown === 8 && (await page.getByRole('button', { name: 'Show all ' + jobsNow.length }).count()) === 1,
    firstShown + ' of ' + jobsNow.length
  )
  if (jobsNow.length > 8) await page.getByRole('button', { name: 'Show all ' + jobsNow.length }).click()
  const rows = await page.locator('.gn-hrow').evaluateAll((els) =>
    els.map((e) => ({
      id: e.getAttribute('data-job'),
      kind: e.getAttribute('data-kind'),
      status: e.getAttribute('data-status'),
      text: e.textContent
    }))
  )
  check(
    "the history lists the server's jobs, newest first",
    rows.length === jobsNow.length && rows.every((r, i) => r.id === jobsNow[i].id),
    rows.length + ' jobs'
  )
  const fmt = (m) =>
    m < 1000
      ? (m / 1000).toFixed(1) + ' s'
      : Math.round(m / 1000) < 60
        ? Math.round(m / 1000) + ' s'
        : Math.floor(Math.round(m / 1000) / 60) + ' min ' + String(Math.round(m / 1000) % 60).padStart(2, '0') + ' s'
  const finishedJob = jobsNow.find((j) => j.kind === 'produce' && j.status === 'succeeded')
  const finishedRow = rows.find((r) => r.id === finishedJob.id)
  const wantDuration = fmt(
    Date.parse(finishedJob.finishedAt) - Date.parse(finishedJob.startedAt ?? finishedJob.createdAt)
  )
  check(
    'a finished job shows its own duration and the result the server reported, under the name of what it did',
    finishedRow.text.includes(wantDuration) &&
      finishedRow.text.includes(finishedJob.result.built + ' created') &&
      (finishedJob.result.failed === 0 || finishedRow.text.includes(finishedJob.result.failed + ' failed')) &&
      finishedRow.text.includes('Finished') &&
      finishedRow.text.includes(
        finishedJob.result.built + (finishedJob.result.built === 1 ? ' creative' : ' creatives') + ' created'
      ),
    finishedRow.text.replace(/\s+/g, ' ')
  )
  check(
    'the history names jobs in the product\'s words (Backdrop for ..., "N creatives created", Create creatives) and shows no identifier',
    rows.every(
      (r) =>
        /Product picture|Backdrop|Flat picture|\d+ creatives? created|Creatives created|Create creatives|Export/.test(
          r.text
        ) && !/generateHero|produce|[a-z]+_[a-z0-9]{8}/.test(r.text)
    ),
    rows.map((r) => r.text.replace(/\s+/g, ' ').slice(0, 50)).join(' | ')
  )
  const cancelledRow = rows.find((r) => r.status === 'cancelled')
  check('a cancelled job says Cancelled', cancelledRow !== undefined && cancelledRow.text.includes('Cancelled'))
  await page
    .locator('.gn-hrow[data-job="' + finishedJob.id + '"] button[aria-expanded]')
    .first()
    .click()
  await page.waitForSelector('.gn-replay[data-phase="succeeded"]', { timeout: 20000 })
  const replayStages = await stageStates('.gn-replay')
  check(
    'opening a job shows its events',
    (await page.locator('.gn-replay').getAttribute('data-job')) === finishedJob.id &&
      replayStages.length >= 5 &&
      replayStages.every((s) => s.endsWith(':done')),
    replayStages.join(' ')
  )
  await page.locator('.gn-hrow[data-job="' + finishedJob.id + '"]').scrollIntoViewIfNeeded()
  await shot('generation-history', '.hp-history')

  // ---- 6. cancel a production midway
  const midJob = await startProduction()
  await openMatrix()
  await page.waitForSelector(side + '[data-job]', { timeout: 20000 })
  await showSteps(side)
  const midway = await until(
    async () => (await stageStates(side).catch(() => [])).some((s) => s === 'composeAndCheck:running'),
    60000,
    40
  )
  check('the production reached the creating stage', midway === true)
  const cancelBtn = page.locator(side).getByRole('button', { name: 'Cancel' })
  await cancelBtn.click()
  const ended = await until(async () => (await phase(side)) === 'cancelled', 30000)
  const cancelJob = (await apiAt('GET', camp + '/jobs')).json.find((j) => j.kind === 'produce')
  check(
    'Cancel ends the production as cancelled, on the screen and on the server',
    ended === true && cancelJob.status === 'cancelled' && cancelJob.id === midJob.json.jobId,
    cancelJob.status
  )
  check(
    'no outcome is shown for a cancelled production, and no billing sentence is made up for a request that named no provider',
    (await page.locator('.mx-production .jp-outs').count()) === 0 &&
      (await page.locator('.mx-production .notice').count()) === 0 &&
      (await text(side + ' .jp-line')).startsWith('Cancelled'),
    await text(side + ' .jp-line')
  )
  check(
    'the creatives were not lost by the cancel',
    (await apiAt('GET', camp)).json.counts.documents === before1.assets.length + before2.assets.length
  )
  await shot('generation-cancelled')
  await openGeneration()
  check(
    'the cancelled production is the newest job in the history',
    (await page.locator('.gn-hrow').first().getAttribute('data-job')) === cancelJob.id
  )

  // a reload during a production follows it again
  const again0 = await startProduction()
  await openMatrix()
  await until(
    async () => (await stageStates(side).catch(() => [])).length >= 0 && (await page.locator(side).count()) > 0,
    30000,
    40
  )
  await page.reload()
  await page.waitForSelector(side + '[data-job]', { timeout: 20000 })
  const again = await until(
    async () =>
      (await page.locator(side).first().getAttribute('data-job')) === again0.json.jobId &&
      ['running', 'waiting', 'succeeded'].includes(await phase(side)),
    15000
  )
  check(
    'a reload during a production follows the same job again',
    again0.status === 202 && again === true,
    again0.json?.jobId
  )
  if ((await phase(side)) === 'running' || (await phase(side)) === 'waiting') {
    await page
      .locator(side)
      .getByRole('button', { name: 'Cancel' })
      .click()
      .catch(() => undefined)
  }
  await until(async () => ['cancelled', 'succeeded', 'failed'].includes(await phase(side)), 40000)

  // ---- 7. the editor
  const editorUrl = BASE + '/campaigns/' + CAMPAIGN + '/editor/' + P1 + '/social-square/en'
  const key = P1 + '/social-square/en'
  const docBefore = await getDoc(key)
  const heroBefore = heroLayerOf(docBefore)
  const otherKey = P1 + '/social-portrait/en'
  const openEditor = async () => {
    await page.goto(editorUrl)
    await page.waitForSelector('[role="option"]', { timeout: 30000 })
    await page
      .getByRole('option', { name: /Backdrop/ })
      .first()
      .click()
    await page.locator('.ed-inspector').getByRole('button', { name: 'Generate a backdrop' }).waitFor({ timeout: 10000 })
  }
  await openEditor()
  await shot('editor-inspector')
  await page.locator('.ed-inspector').getByRole('button', { name: 'Generate a backdrop' }).click()
  await page.waitForSelector('dialog[open] .gp', { timeout: 10000 })
  await page.waitForSelector('dialog[open] .gp-form textarea:not([disabled])', { timeout: 15000 })
  // the dialog starts on the shape the layer's own picture was made in, when the studio recorded one, else on the one closest to the layer's box
  const madeIn = (await apiAt('GET', '/api/assets/' + heroBefore.asset)).json?.provenance?.shape
  const wantShape = SHAPE_WORD[madeIn] ? madeIn : shapeFor(heroBefore.width, heroBefore.height)
  const pressed = await page.locator('dialog[open] .seg button[aria-pressed="true"]').first().textContent()
  check(
    "the dialog opens for this creative's product on the shape the Backdrop layer's picture was made in (else the one closest to its box)",
    (await text('dialog[open] h3')) === 'Backdrops for ' + P1_NAME && pressed === SHAPE_WORD[wantShape],
    pressed + ' for ' + heroBefore.width + 'x' + heroBefore.height
  )
  await generateButton().click()
  await page.waitForSelector('dialog[open] .gp-cand', { timeout: 30000 })
  await until(async () => (await phase('dialog[open] .jp')) === 'succeeded', 20000)
  check(
    'the dialog offers both uses on the candidate, and Reject in its menu',
    (await page.locator('dialog[open]').getByRole('button', { name: 'Use in this creative' }).count()) === 1 &&
      (await page.locator('dialog[open]').getByRole('button', { name: 'Use for every format' }).count()) === 1 &&
      (await page.locator('dialog[open]').getByRole('button', { name: 'More for this picture' }).count()) === 1
  )
  await shot('editor-dialog')
  const editorGen = (await apiAt('GET', camp + '/jobs')).json.find((j) => j.kind === 'generateHero')
  const editorCand = (await apiAt('GET', '/api/jobs/' + editorGen.id)).json.result.assetIds[0]
  await page
    .locator('dialog[open] .gp-cand[data-asset="' + editorCand + '"]')
    .getByRole('button', { name: 'Use in this creative' })
    .click()
  await page.getByRole('button', { name: 'Use anyway' }).click()
  await page.waitForSelector('dialog[open]', { state: 'detached', timeout: 20000 }).catch(() => undefined)
  const saved = await until(async () => heroLayerOf(await getDoc(key)).asset === editorCand, 20000)
  const savedDoc = await getDoc(key)
  check(
    '"Use in this creative" saved the layer\'s new picture in the stored document',
    saved === true,
    heroLayerOf(savedDoc)?.asset
  )
  check(
    'it is an override for this format only',
    heroLayerOf(savedDoc).overrides.includes('asset') &&
      heroLayerOf(await getDoc(otherKey)).asset === hero1 &&
      (await campaignNow()).campaign.media[P1].backdropAssetId === hero1
  )
  await until(async () => (await page.locator('.ed-save').getAttribute('data-status')) === 'saved', 15000)
  check('the editor says Saved', (await text('.ed-save-text')) === 'Saved')
  await shot('editor-used')
  await page.getByRole('button', { name: 'Undo' }).click()
  const undone = await until(async () => heroLayerOf(await getDoc(key)).asset === hero1, 20000)
  const undoneDoc = await getDoc(key)
  check(
    'one undo takes the picture and its crop back, and that is saved too',
    undone === true && JSON.stringify(heroLayerOf(undoneDoc).crop) === JSON.stringify(heroBefore.crop),
    JSON.stringify(heroLayerOf(undoneDoc).crop)
  )
  await until(async () => (await page.locator('.ed-save').getAttribute('data-status')) === 'saved', 15000)
  await page.getByRole('button', { name: 'Redo' }).click()
  const redone = await until(async () => heroLayerOf(await getDoc(key)).asset === editorCand, 20000)
  check('redo puts the picture back and saves it', redone === true)
  await until(async () => (await page.locator('.ed-save').getAttribute('data-status')) === 'saved', 15000)
  await page.reload()
  await page.waitForSelector('[role="option"]', { timeout: 30000 })
  await page
    .getByRole('option', { name: /Backdrop/ })
    .first()
    .click()
  const shown = await until(async () => (await text('.ed-asset')).includes('Stand-in picture'), 15000)
  check(
    'after a reload the editor shows the new picture on the Backdrop layer',
    shown === true && heroLayerOf(await getDoc(key)).asset === editorCand,
    await text('.ed-asset')
  )
  check(
    '(teardown) this creative follows the campaign hero image again',
    (await restoreHeroOverride(key, hero1)) === true
  )
  await page.reload()
  await page.waitForSelector('[role="option"]', { timeout: 30000 })
  await page
    .getByRole('option', { name: /Backdrop/ })
    .first()
    .click()
  await page.locator('.ed-inspector').getByRole('button', { name: 'Generate a backdrop' }).waitFor({ timeout: 10000 })

  // from the editor, for every format
  await page.locator('.ed-inspector').getByRole('button', { name: 'Generate a backdrop' }).click()
  await page.waitForSelector('dialog[open] .gp-form textarea:not([disabled])', { timeout: 15000 })
  await generateButton().click()
  await page.waitForSelector('dialog[open] .gp-cand', { timeout: 30000 })
  await until(async () => (await phase('dialog[open] .jp')) === 'succeeded', 20000)
  const gen2 = (await apiAt('GET', camp + '/jobs')).json.find((j) => j.kind === 'generateHero')
  const cand2 = (await apiAt('GET', '/api/jobs/' + gen2.id)).json.result.assetIds[0]
  await page
    .locator('dialog[open] .gp-cand[data-asset="' + cand2 + '"]')
    .getByRole('button', { name: 'Use for every format' })
    .click()
  await page.getByRole('button', { name: 'Use anyway' }).click()
  await page.waitForSelector('dialog[open] .notice', { timeout: 20000 })
  await until(async () => (await text('dialog[open] .notice')).includes('has to reload'), 15000)
  const reloadNote = await text('dialog[open] .notice')
  const every = await heroesOf(P1)
  check(
    'from the editor, "Use for every format" changes every creative of the product',
    every.assets.every((a) => a === cand2) && (await campaignNow()).campaign.media[P1].backdropAssetId === cand2,
    every.assets.length + ' creatives'
  )
  check(
    'the editor says this creative reloads and that undo starts again',
    reloadNote.includes('has to reload') &&
      reloadNote.includes('undo history starts again') &&
      (await page.getByRole('button', { name: 'Reload this creative' }).count()) === 1,
    reloadNote
  )
  await shot('editor-every-format')
  await page.getByRole('button', { name: 'Reload this creative' }).click()
  await page.waitForSelector('[role="option"]', { timeout: 30000 })
  await page
    .getByRole('option', { name: /Backdrop/ })
    .first()
    .click()
  const shown2 = await until(async () => (await text('.ed-asset')).includes('Stand-in picture'), 15000)
  check(
    'after the reload the open creative shows the new backdrop',
    shown2 === true && heroLayerOf(await getDoc(key)).asset === cand2,
    await text('.ed-asset')
  )
  const restore = await apiAt('POST', '/api/assets/' + hero1 + '/accept', {
    campaignId: CAMPAIGN,
    useAs: 'backdrop',
    forProduct: P1
  })
  const final1 = await heroesOf(P1)
  check(
    '(teardown) the first product has its hero image in every creative again',
    restore.status === 200 && final1.assets.every((a) => a === hero1)
  )

  // ---- 7. a stand-in stays a stand-in: a duplicate of one and the same bytes uploaded again are flagged in the library like
  // the original, a creative that uses one is marked To fix in review, and its approval is refused with the studio's sentence
  {
    const gen = await apiAt('POST', camp + '/generations', {
      productId: P1,
      shape: '1:1',
      count: 1,
      provider: 'placeholder',
      purpose: 'background'
    })
    const job = await until(async () => {
      const j = (await apiAt('GET', '/api/jobs/' + gen.json.jobId)).json
      return j && ['succeeded', 'failed', 'cancelled'].includes(j.status) ? j : undefined
    }, 30000)
    const standIn = job?.result?.assetIds?.[0]
    check(
      '(setup) the placeholder provider made a stand-in picture, which the studio flags',
      !!standIn && (await apiAt('GET', '/api/assets/' + standIn)).json.provenance.placeholder === true,
      String(standIn)
    )
    await apiAt('POST', '/api/assets/' + standIn + '/accept', { campaignId: CAMPAIGN })
    const standName = 'drive stand-in' // a name of its own: the earlier steps left pictures with the generated names
    await apiAt('PATCH', '/api/assets/' + standIn, { name: standName })
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/assets')
    await page.waitForSelector('button[aria-label^="Select "]', { timeout: 20000 })
    await page.locator('button[aria-label="Select ' + standName + '"]').click()
    // The pane no longer offers Duplicate (UX assets 11); the copy is made through the API, which the editor still uses.
    check('the detail pane offers no Duplicate', (await page.getByRole('button', { name: 'Duplicate' }).count()) === 0)
    const before = await page.locator('button[aria-label^="Select "]').count()
    await apiAt('POST', '/api/assets/' + standIn + '/duplicate')
    await page.reload()
    await until(async () => (await page.locator('button[aria-label^="Select "]').count()) === before + 1, 15000)
    const copyName = standName + ' copy'
    const copy = (await apiAt('GET', '/api/assets?brandId=' + brandId + '&limit=100')).json.items.find(
      (a) => a.name === copyName
    )
    check(
      "a duplicate of a stand-in is a stand-in too, by the studio's own flag",
      copy?.provenance.placeholder === true && copy.provenance.origin === 'derived',
      JSON.stringify(copy?.provenance).slice(0, 120)
    )
    const bytes = Buffer.from(await (await fetch(BASE + '/api/assets/' + standIn + '/original')).arrayBuffer())
    await page
      .locator('input[type="file"]')
      .first()
      .setInputFiles({ name: 'drive-reupload.png', mimeType: 'image/png', buffer: bytes })
    await until(async () => (await page.locator('button[aria-label^="Select drive-reupload"]').count()) > 0, 20000)
    const re = (await apiAt('GET', '/api/assets?brandId=' + brandId + '&limit=100')).json.items.find((a) =>
      a.name.startsWith('drive-reupload')
    )
    check(
      'the same bytes uploaded again are a stand-in too',
      re?.provenance.placeholder === true && re.provenance.origin === 'uploaded',
      JSON.stringify(re?.provenance).slice(0, 120)
    )
    await page.reload()
    await page.waitForSelector('button[aria-label^="Select "]', { timeout: 20000 })
    const flagged = await page
      .locator('.al-tile')
      .evaluateAll((ts) =>
        ts
          .filter((t) => t.querySelector('.al-flag-standin'))
          .map((t) => t.querySelector('button.al-thumb')?.getAttribute('aria-label'))
      )
    const standIns = (await apiAt('GET', '/api/assets?brandId=' + brandId + '&limit=100')).json.items.filter(
      (a) => a.provenance.placeholder === true
    ).length
    check(
      'the library marks the stand-in, its duplicate and its re-upload with a "Stand-in" flag, and every other stand-in, and nothing else',
      flagged.length === standIns &&
        flagged.includes('Select ' + standName) &&
        flagged.includes('Select ' + copyName) &&
        flagged.some((n) => n?.startsWith('Select drive-reupload')),
      flagged.length + ' flagged of ' + standIns + ' stand-ins'
    )
    await shot('library-standin', '.al-grid')
    await page.locator('button[aria-label="Select ' + copyName + '"]').click()
    await page.waitForSelector('.al-detail .tag:has-text("Stand-in picture")', { timeout: 10000 })
    check(
      'the detail of the duplicate says "Stand-in picture" and that a creative using it is marked To fix in review, and never "blocked"',
      (await text('.al-detail')).includes('Stand-in picture') &&
        (await text('.al-detail .ad-standin')).includes('marked To fix in review and cannot be approved') &&
        !/block/i.test(await text('.al-detail .ad-standin')),
      (await text('.al-detail .ad-standin')).slice(0, 120)
    )
    await page.screenshot({ path: SHOTS + '/shots/fx-C2-asset-standin-detail.png' })
    // a creative that uses the duplicate is To fix in review, and the approval is refused beside the button
    const useCopy = await apiAt('POST', '/api/assets/' + copy.id + '/accept', {
      campaignId: CAMPAIGN,
      useAs: 'backdrop',
      forProduct: P1
    })
    await apiAt('POST', camp + '/review', {})
    await page.goto(
      BASE + '/campaigns/' + CAMPAIGN + '/review?creative=' + encodeURIComponent(P1 + '/social-square/en')
    )
    await page.waitForSelector('.rv-detail', { timeout: 20000 })
    await page.waitForSelector('.rv-detail .rv-group[data-status="blocking"]', { timeout: 20000 })
    const blockedText = await text('.rv-detail')
    const serverReview = (await apiAt('GET', camp + '/documents/' + P1 + '/social-square/en/review')).json
    const standOutcome = serverReview.outcomes.find((o) => o.check === 'placeholder_image' && o.status === 'blocking')
    check(
      "a creative that uses the duplicate is To fix in review, with the studio's sentence",
      useCopy.status === 200 && !!standOutcome && blockedText.includes(standOutcome.message),
      standOutcome?.message
    )
    const refusalText = await text('.rv-appr')
    check(
      'no Approve is offered: the footer says it cannot be approved yet and offers to replace the picture (the studio\'s stand-in sentence is in the "To fix" list above it, checked in the step before; the footer no longer repeats it)',
      (await page
        .locator('.rv-detail')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0 &&
        refusalText.includes("Can't be approved yet") &&
        (await page.locator('.rv-appr-fixes').getByRole('link', { name: 'Replace picture' }).count()) === 1,
      refusalText.slice(0, 120)
    )
    await page.screenshot({ path: SHOTS + '/l10-standin-approve-refused.png' })
    const back = await apiAt('POST', '/api/assets/' + hero1 + '/accept', {
      campaignId: CAMPAIGN,
      useAs: 'backdrop',
      forProduct: P1
    })
    const final2 = await heroesOf(P1)
    check(
      '(teardown) the first product has its hero image in every creative again',
      back.status === 200 && final2.assets.every((a) => a === hero1)
    )
  }

  // ---- 8. a campaign whose brand kit is gone (409 brand_kit_missing, stubbed: the app cannot remove a kit a campaign uses): Generate says why
  {
    const KIT = kitGone(brandId)
    await openGeneration(P1)
    const off = await refuse(page, 'POST', /\/generations$/, 409, 'brand_kit_missing', KIT)
    await generateButton().click()
    await page.waitForSelector('.gp .notice', { timeout: 10000 })
    check(
      "Generate, refused with the kit gone, shows the studio's sentence and the sheet stays usable",
      (await text('.gp .notice')).includes(KIT) && (await generateButton().isEnabled())
    )
    await shot('generation-kit-gone', '.gp')
    await off()
  }
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    e instanceof Error ? e.stack?.split('\n').slice(0, 4).join(' | ') : String(e)
  )
  await shot('failure').catch(() => undefined)
} finally {
  // ---- put everything back as it was
  try {
    const now = (await campaignNow()).campaign
    for (const [pid, hero] of [
      [P1, hero1],
      [P2, hero2]
    ]) {
      if (now.media[pid]?.backdropAssetId !== hero)
        await apiAt('POST', '/api/assets/' + hero + '/accept', {
          campaignId: CAMPAIGN,
          useAs: 'backdrop',
          forProduct: pid
        })
    }
    for (const a of (
      await apiAt('GET', '/api/assets?brandId=' + brandId + '&campaignId=' + CAMPAIGN + '&status=candidate&limit=100')
    ).json.items)
      await apiAt('POST', '/api/assets/' + a.id + '/reject')
    await restoreHeroOverride(P1 + '/social-square/en', hero1)
    for (const j of (await apiAt('GET', camp + '/jobs')).json)
      if (j.status === 'queued' || j.status === 'running') await apiAt('POST', '/api/jobs/' + j.id + '/cancel')
    await until(
      async () =>
        (await apiAt('GET', camp + '/jobs')).json.every((j) => j.status !== 'queued' && j.status !== 'running'),
      20000
    )
    // the pictures this run generated are removed again (the heroes and overrides that used them are back first)
    const left = []
    for (const id of await assetIds()) {
      if (assetsAtStart.has(id)) continue
      const del = await apiAt('DELETE', '/api/assets/' + id)
      if (del.status !== 204 && del.status !== 200) left.push(id + ' (' + del.status + ')')
    }
    if (left.length) console.log('NOTE could not remove generated assets: ' + left.join(', '))
    await apiAt('POST', camp + '/review', {})
  } catch (e) {
    console.log('NOTE could not put everything back: ' + e)
  }
  await browser.close()
}

check('no page errors, no console errors, no 5xx answers', pageErrors.length === 0, pageErrors.slice(0, 3).join(' | '))
const failed = results.filter((r) => !r).length
console.log('\n' + (results.length - failed) + ' passed, ' + failed + ' failed')
process.exit(failed === 0 ? 0 : 1)
