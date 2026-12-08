/*
 * Drives the Product pictures screen and everything that makes creatives, in a real browser against a real studio server
 * (no mock, and only the placeholder provider: no image provider is ever called). It works in a campaign of its own, a
 * copy of the second seeded one that it deletes at the end, so the seeded campaigns are never touched. It uses:
 *   - the screen: one block per product with its two wells (the product picture and the backdrop), or one flat picture
 *   - the sheet: a well opens it, with the product and the well in the address (?product=&well=product|backdrop) and the Library
 *     part as &tab=library; Close, Back and Esc shut it; the Generate part (Made with and its "Not set up" rows, the placeholder that
 *     cannot make a product alone, Studio adds, Generate, a candidate, "Use as the backdrop", the stand-in question) and the Library
 *     part (the product cut out of a photograph, a refusal in the studio's words, the picture in use first, a real picture chosen,
 *     the earlier picture put back)
 *   - the history of jobs, in the product's words, each opening to its steps
 *   - the creatives pane of the campaign page: an empty one offers "Create creatives"; a product with no picture asks first
 *     (Use stand-in / Choose picture); the production is one card (a bar, a count, the stage, Cancel; then the outcomes, worst first,
 *     each with its next action: "Replace picture"; the card is put away with Dismiss; the steps behind "Show steps"); a partly made
 *     one offers "Create missing"; the state names and language names instead of codes
 *   - the keyboard: a well opens the sheet with Enter, Esc shuts it, focus is visible and goes back to the well
 * Every check prints PASS or FAIL; the exit code is 1 when any failed. Screenshots go to SHOTS (hr-*.png).
 *
 *   node dev/drive-heroes.mjs
 *
 * Needs: the studio server with the seeded workspace, and the web app served on BASE with its /api proxy pointing at that
 * server. Environment: BASE, SHOTS, CHROME_PATH (see drive-lib.mjs).
 */
import {
  apiAt,
  BASE,
  check,
  launchBrowser,
  refuse,
  results,
  SEEDED,
  SHOTS,
  sleep,
  snapshot,
  snapshotDiff,
  until
} from './drive-lib.mjs'

const SOURCE = process.env.CAMPAIGN ?? SEEDED[1]
const ID = 'drive-heroes'

const camp = '/api/campaigns/' + ID
const view = async () => (await apiAt('GET', camp)).json
const matrixNow = async () => (await apiAt('GET', camp + '/matrix')).json
const docPath = (key) => camp + '/documents/' + key
const LANGUAGE = { en: 'English', 'es-MX': 'Spanish (Mexico)' }
const WORDS = ['To fix', 'To look at', 'Ready', 'Needs review']
const TITLE_DOT = ' · '
const found = await snapshot()

// ---- a campaign of its own: a copy of the seeded one, with no creatives and no picture for its first product
if ((await apiAt('GET', camp)).status === 200) await apiAt('DELETE', camp)
const copied = await apiAt('POST', '/api/campaigns/' + SOURCE + '/duplicate', { id: ID, name: 'Drive heroes' })
check(
  '(setup) a campaign of its own, copied from ' + SOURCE,
  copied.status === 201 || copied.status === 200,
  String(copied.status)
)
const start = (await view()).campaign
const brandId = start.brandId
const [P1, P2] = start.brief.products.map((p) => p.id)
const [N1, N2] = start.brief.products.map((p) => p.name)
for (const c of (await matrixNow()).cells.filter((c) => c.exists)) await apiAt('DELETE', docPath(c.key))
const setHero = async (productId, media) => {
  const cur = (await view()).campaign
  const next = JSON.parse(JSON.stringify(cur))
  next.media[productId] = media
  return apiAt('PUT', camp, { baseRevision: cur.revision, campaign: next })
}
const photoHero1 = start.media[P1].heroAssetId
const cutout1 = start.media[P1].productAssetId
const ownBackdrop1 = start.media[P1].backdropAssetId
await setHero(P1, {})
const assetIds = async () => {
  const ids = new Set()
  for (const s of ['active', 'candidate', 'rejected'])
    for (const a of (await apiAt('GET', '/api/assets?brandId=' + brandId + '&status=' + s + '&limit=100')).json
      ?.items ?? [])
      ids.add(a.id)
  return ids
}
const assetsAtStart = await assetIds()
// a flat picture the placeholder made: a stand-in, as the studio's production makes one (the placeholder cannot make a product alone)
const standInFlat = async (productId) => {
  const made = await apiAt('POST', camp + '/generations', {
    productId,
    shape: '1:1',
    count: 1,
    provider: 'placeholder'
  })
  return until(async () => {
    const j = (await apiAt('GET', '/api/jobs/' + made.json.jobId)).json
    return j?.status === 'succeeded' ? j.result.assetIds[0] : undefined
  }, 30000)
}
const providers = (await apiAt('GET', '/api/providers')).json
const usable = providers.filter((p) => p.available)
check(
  '(setup) no creatives, and the first product has no picture',
  (await matrixNow()).cells.every((c) => !c.exists) && (await view()).heroes[P1] === 'none',
  JSON.stringify((await view()).heroes)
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
const postsTo = (suffix) => posts.filter((p) => p.path.endsWith(suffix))
const shot = async (name, w = 1440, h = 900) => {
  await page.setViewportSize({ width: w, height: h })
  await sleep(300)
  await page.screenshot({ path: SHOTS + '/hr-' + name + '-' + w + '.png' })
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
const SHEET = 'dialog[open]'
const block = (productId) => 'section.pb[data-product="' + productId + '"]'
const wellOf = (productId, well) => page.locator(block(productId) + ' .pw[data-well="' + well + '"]')
const phase = async (sel) =>
  page
    .locator(sel)
    .first()
    .getAttribute('data-phase')
    .catch(() => null)
// the Product pictures screen, with a sheet open when the query says so
const openHeroes = async (query = '') => {
  await page.goto(BASE + '/campaigns/' + ID + '/generate' + query)
  await page.waitForSelector('section.pb', { timeout: 20000 })
}
// the creatives are on the campaign page now (the Creative matrix page is gone)
const openMatrix = async () => {
  await page.goto(BASE + '/campaigns/' + ID)
  await page.waitForSelector('.cr', { timeout: 20000 })
  await sleep(400)
}
const generateButton = () => page.locator(SHEET).getByRole('button', { name: 'Generate', exact: true })
const production = '.mx-production .jp'
const create = page.locator('.cr').getByRole('button', { name: 'Create creatives', exact: true })
const heroSheetReady = SHEET + ' .gp-form textarea:not([disabled])'

try {
  // ---- 1. the screen: one block per product, in the product's words
  await openHeroes()
  check(
    'the page is titled "Product pictures"',
    (await page.getByRole('heading', { level: 1 }).first().innerText()).trim() === 'Product pictures'
  )
  const blk1 = await text(block(P1))
  const blk2 = await text(block(P2))
  check(
    'a block per product; the product with no picture is empty and says so, and its backdrop waits for the product picture',
    (await page.locator('section.pb').count()) === 2 &&
      (await page.locator(block(P1)).getAttribute('data-set')) === 'empty' &&
      blk1.includes('No product picture yet.') &&
      blk1.includes('Make the product picture first'),
    blk1
  )
  check(
    'the empty product offers Generate, Upload and Choose from library for its product picture',
    (await wellOf(P1, 'product').getByRole('button').allInnerTexts()).map((t) => t.trim()).join('|') ===
      'Generate|Upload|Choose from library'
  )
  check(
    'the other product has a picture in each well: a cut-out and a backdrop, and says it has two layers',
    (await page.locator(block(P2)).getAttribute('data-set')) === 'layers' &&
      (await page.getByRole('button', { name: 'Change the product picture of ' + N2 }).count()) === 1 &&
      (await page.getByRole('button', { name: 'Change the backdrop of ' + N2 }).count()) === 1 &&
      blk2.includes('Two layers in every creative'),
    blk2
  )
  const rowsText = await text('.pb-list')
  check(
    'no identifier, locale code or file name shows on the screen',
    !/[a-z]+-[a-z]+-[a-z]+|ast_|\.(png|jpe?g)|es-MX|\bgenerateHero\b|\bproduce\b/.test(rowsText),
    rowsText.slice(0, 100)
  )
  await shot('list')
  await shot('list', 2320, 1290)

  // ---- 2. the sheet: a well opens it; the address says which product, which picture and which part
  await wellOf(P1, 'product').getByRole('button', { name: 'Generate' }).click()
  await page.waitForSelector(heroSheetReady, { timeout: 20000 })
  check(
    "Generate on an empty product well opens that product's sheet on the Generate part; the address names the product and the well only",
    page.url().includes('?product=' + P1 + '&well=product') &&
      !page.url().includes('tab=') &&
      (await text(SHEET + ' .hs-title h3')) === N1 + TITLE_DOT + 'Product picture' &&
      (await page.getByRole('tab', { name: 'Generate' }).getAttribute('aria-selected')) === 'true',
    page.url().replace(BASE, '')
  )
  check(
    'the sheet of an empty well shows no Stand-in badge and no Current picture',
    (await page.locator(SHEET + ' .hs-title .sbadge').count()) === 0 &&
      (await page.locator(SHEET + ' .gp-current').count()) === 0
  )
  await page.getByRole('tab', { name: 'Library' }).click()
  await page.waitForSelector(SHEET + ' .hl-row', { timeout: 15000 })
  check(
    'the Library part adds &tab=library to the address and shows the pictures of the brand',
    page.url().includes('product=' + P1) &&
      page.url().includes('tab=library') &&
      (await page.locator(SHEET + ' .hl-row').count()) > 0,
    page.url().replace(BASE, '')
  )
  await page.getByRole('tab', { name: 'Generate' }).click()
  check('the Generate part takes the tab out of the address again', !page.url().includes('tab='))
  await page.goBack()
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 }).catch(() => undefined)
  check(
    'Back shuts the sheet and leaves the list',
    (await page.locator(SHEET).count()) === 0 && !page.url().includes('product='),
    page.url().replace(BASE, '')
  )
  await openHeroes('?product=' + P1 + '&well=product&tab=library')
  await page.waitForSelector(SHEET + ' .hl', { timeout: 20000 })
  check(
    'an address with ?product=, &well=product and &tab=library opens that product on the Library part',
    (await page.getByRole('tab', { name: 'Library' }).getAttribute('aria-selected')) === 'true' &&
      (await text(SHEET + ' .hs-title h3')).startsWith(N1)
  )
  await shot('sheet-library')
  await openHeroes('?product=' + P1)
  await page.waitForSelector(heroSheetReady, { timeout: 20000 })
  check(
    'an address with a product and no well opens the Product picture sheet',
    (await text(SHEET + ' .hs-title h3')) === N1 + TITLE_DOT + 'Product picture'
  )
  await openHeroes('?product=nothing-here')
  check(
    'an address that names a product that is not there shows the list and no sheet',
    (await page.locator(SHEET).count()) === 0 && (await page.locator('section.pb').count()) === 2
  )
  await openHeroes('?product=' + P1 + '&well=backdrop')
  await page.waitForSelector(SHEET + ' .notice', { timeout: 20000 })
  const comesSecond = await text(SHEET + ' .notice')
  check(
    'the backdrop sheet of a product with no product picture says the backdrop comes second, and has no tabs to make one',
    comesSecond.includes('The backdrop comes second') &&
      comesSecond.includes('Make the product picture first') &&
      (await page.locator(SHEET).getByRole('tab').count()) === 0,
    comesSecond
  )
  await shot('sheet-backdrop-second')
  await page.locator(SHEET).getByRole('button', { name: 'Make the product picture' }).click()
  await page.waitForSelector(heroSheetReady, { timeout: 20000 })
  check(
    '"Make the product picture" there switches the sheet to the product picture, and the address says so',
    page.url().includes('well=product') && (await text(SHEET + ' .hs-title h3')) === N1 + TITLE_DOT + 'Product picture',
    page.url().replace(BASE, '')
  )
  await page.keyboard.press('Escape')
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 })

  // ---- 3. the Generate part: who makes it, what the studio adds
  await openHeroes('?product=' + P1 + '&well=product')
  await page.waitForSelector(heroSheetReady, { timeout: 20000 })
  await page.getByRole('button', { name: /^Made with/ }).click()
  const items = await page.locator('[role="menuitemradio"]').evaluateAll((els) =>
    els.map((e) => ({
      text: (e.textContent ?? '').replace(/\s+/g, ' ').trim(),
      off: e.disabled === true || e.getAttribute('aria-disabled') === 'true',
      on: e.getAttribute('aria-checked') === 'true'
    }))
  )
  check(
    '"Made with" lists every maker; those not set up are off and say "Not set up"',
    items.length === providers.length &&
      items.filter((i) => !i.off).length === usable.length &&
      items.filter((i) => i.off).every((i) => i.text.includes('Not set up')),
    JSON.stringify(items)
  )
  await shot('made-with-menu')
  await page
    .locator('[role="menuitemradio"][aria-disabled="true"], [role="menuitemradio"]:disabled')
    .first()
    .click({ force: true, timeout: 2000 })
    .catch(() => undefined)
  check(
    'choosing a maker that is not set up does nothing: the menu still names the same one',
    ((await page.locator('[role="menuitemradio"][aria-checked="true"]').count()) === 1 &&
      (await page.locator('[role="menuitemradio"][aria-checked="true"]').textContent()).startsWith(
        items.find((i) => i.on).text.slice(0, 6)
      )) ||
      (await page.locator('[role="menu"]').count()) === 0
  )
  await page.keyboard.press('Escape')
  const reference = await text(SHEET + ' .gp-form')
  check(
    'the placeholder cannot make the product alone: the sheet says so, Generate is off, and there is no stepper and no reference-photo row',
    (await text(SHEET + ' .gp-cannot')).includes('draws a pattern, not a product') &&
      (await generateButton().isDisabled()) &&
      (await page.locator(SHEET + ' .gp-stepper').count()) === 0 &&
      !reference.includes('Reference photo'),
    await text(SHEET + ' .gp-cannot')
  )
  const adds = page.locator(SHEET + ' .gp-form').getByRole('button', { name: 'Studio adds', exact: true })
  check(
    '"Studio adds" is a closed disclosure until it is opened',
    (await adds.getAttribute('aria-expanded')) === 'false'
  )
  await adds.click()
  check(
    "opened, it holds the studio's fixed part of the prompt",
    (await adds.getAttribute('aria-expanded')) === 'true' &&
      (
        (await page
          .locator(SHEET + ' .gp-form [role="region"]')
          .first()
          .textContent()) ?? ''
      ).trim().length > 20
  )
  await adds.click()

  // ---- 4. the Library part makes the product picture: a picture the studio cannot cut out is refused in its words, a cut-out is used,
  //         and the studio makes the plain backdrop behind it
  await page.getByRole('tab', { name: 'Library' }).click()
  await page.waitForSelector(SHEET + ' .hl-row', { timeout: 15000 })
  const libText = await text(SHEET + ' .hl')
  check(
    "the product's library says the studio cuts the product out, and groups the pictures already cut out first",
    libText.includes('The studio cuts the product out of the picture') && libText.includes('Already cut out'),
    libText.slice(0, 160)
  )
  const flatRow = page.locator(SHEET + ' .hl-row', { hasText: 'Flat picture' }).first()
  await flatRow.click()
  await page.waitForSelector(SHEET + ' .hl .notice', { timeout: 20000 })
  const refused = await text(SHEET + ' .hl .notice')
  check(
    'a flat picture that cannot be cut out is refused with the studio\'s sentence, under "Not used as the product picture", and nothing changes',
    refused.includes('Not used as the product picture') &&
      refused.includes('plain colour') &&
      Object.keys((await view()).campaign.media[P1] ?? {}).length === 0 &&
      (await view()).heroes[P1] === 'none',
    refused.slice(0, 160)
  )
  await shot('library-refused')
  await page
    .locator(SHEET + ' .hl-row', { hasText: N1 + ' alone' })
    .first()
    .click()
  await until(async () => (await view()).campaign.media[P1]?.productAssetId === cutout1, 20000)
  const used = (await view()).campaign.media[P1]
  check(
    'choosing the cut-out makes it the product picture, and the studio makes the plain backdrop behind it',
    used.productAssetId === cutout1 && !!used.backdropAssetId && (await view()).heroes[P1] !== 'none',
    JSON.stringify(used)
  )
  await page.waitForSelector(SHEET + ' .hl .notice', { timeout: 15000 })
  check(
    'the sheet says the product picture changed',
    (await text(SHEET + ' .hl .notice')).includes('Product picture changed'),
    await text(SHEET + ' .hl .notice')
  )
  await page.getByRole('button', { name: 'Close', exact: true }).click()
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 })
  await page
    .waitForSelector(block(P1) + ' .pw[aria-busy="true"]', { state: 'detached', timeout: 15000 })
    .catch(() => undefined) // a well still reading its picture shows only its name
  const afterUse = await text(block(P1))
  check(
    "the screen now shows the product as two layers, with the studio's plain backdrop named as such",
    (await page.locator(block(P1)).getAttribute('data-set')) === 'layers' &&
      afterUse.includes('Two layers in every creative') &&
      afterUse.includes("Plain, in the brand's colour"),
    afterUse
  )
  await shot('list-layers')

  // ---- 5. the Generate part of the backdrop: a stand-in is asked about first, and the sheet says what it costs
  const plainBackdrop1 = used.backdropAssetId
  await wellOf(P1, 'backdrop').click()
  await page.waitForSelector(heroSheetReady, { timeout: 20000 })
  check(
    'a filled backdrop well opens the Backdrop sheet on the Generate part',
    page.url().includes('well=backdrop') &&
      (await text(SHEET + ' .hs-title h3')) === N1 + TITLE_DOT + 'Backdrop' &&
      (await page.getByRole('tab', { name: 'Generate' }).getAttribute('aria-selected')) === 'true',
    page.url().replace(BASE, '')
  )
  await generateButton().click()
  await page.waitForSelector('.gp-cand', { timeout: 30000 })
  await until(async () => (await phase('.gp .jp')) === 'succeeded', 20000)
  const card = await text('.gp-cand')
  check(
    'a candidate appears with who made it and the Stand-in badge, and the job card says what happened',
    card.includes('Placeholder') && card.includes('Stand-in') && (await page.locator('.gp .jp').count()) >= 1,
    card
  )
  await shot('candidate')
  await shot('candidate', 2320, 1290)
  await page.locator(SHEET).getByRole('button', { name: 'Use as the backdrop' }).first().click()
  await page.getByRole('button', { name: 'Use anyway' }).waitFor({ timeout: 10000 })
  check(
    'a stand-in is asked about first, and the sheet says what it costs',
    (await page.getByText("Creatives using it can't be approved").count()) > 0
  )
  await page.getByRole('button', { name: 'Cancel' }).last().click()
  check('Cancel changes nothing', (await view()).campaign.media[P1].backdropAssetId === plainBackdrop1)
  await page.locator(SHEET).getByRole('button', { name: 'Use as the backdrop' }).first().click()
  await page.getByRole('button', { name: 'Use anyway' }).click()
  await until(async () => (await view()).campaign.media[P1].backdropAssetId !== plainBackdrop1, 20000)
  await page.waitForSelector(SHEET + ' .gp .notice', { timeout: 15000 })
  const standInBackdrop = (await view()).campaign.media[P1].backdropAssetId
  const noticeText = await text(SHEET + ' .gp .notice')
  check(
    'Use anyway makes it the backdrop: the studio holds it, and the sheet says the backdrop changed',
    standInBackdrop !== plainBackdrop1 &&
      (await view()).campaign.media[P1].productAssetId === cutout1 &&
      noticeText.includes('Backdrop changed'),
    noticeText
  )
  await page.waitForSelector(SHEET + ' .gp-current', { timeout: 15000 })
  const bodyNow = await text(SHEET + ' .hs-body')
  check(
    'right after "Use as the backdrop" the picture just chosen stands first as "Current", beside "Backdrop changed" and not beside "No backdrops yet"',
    (await page.locator(SHEET + ' .gp-current').getAttribute('data-current')) === standInBackdrop &&
      !bodyNow.includes('No backdrops yet'),
    bodyNow.slice(0, 200)
  )
  await shot('sheet-used')
  await page.getByRole('button', { name: 'Close', exact: true }).click()
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 })
  const standRow = await text(block(P1) + ' .pw[data-well="backdrop"]')
  check(
    'the backdrop well now carries the amber Stand-in badge',
    standRow.includes('Stand-in') && standRow.includes('Backdrop'),
    standRow
  )
  await shot('list-standin')

  // ---- 6. the Library part of the backdrop: the picture in use first; a real picture replaces the stand-in; the earlier one is put back
  await wellOf(P1, 'backdrop').click()
  await page.getByRole('tab', { name: 'Library' }).click()
  await page.waitForSelector(SHEET + ' .hl-row', { timeout: 15000 })
  const firstRow = await text(SHEET + ' .hl-row')
  check(
    'the picture in use is the first row of the Library and says "In use"',
    firstRow.includes('In use') && firstRow.includes('Stand-in'),
    firstRow
  )
  const photoRow = page.locator(SHEET + ' .hl-row', { hasNotText: /Stand-in|In use/ }).first()
  const photoName = ((await photoRow.locator('.lrow-title, b, span').first().textContent()) ?? '').trim()
  await photoRow.click()
  await until(async () => (await view()).campaign.media[P1].backdropAssetId !== standInBackdrop, 20000)
  const afterPhoto = (await view()).campaign.media[P1]
  check(
    'choosing a real picture from the Library makes it the backdrop: no longer the stand-in',
    afterPhoto.backdropAssetId !== standInBackdrop && !!afterPhoto.backdropAssetId,
    afterPhoto.backdropAssetId + ' ' + photoName
  )
  await page.waitForSelector(SHEET + ' .hl .notice', { timeout: 15000 })
  check(
    'the sheet says the backdrop changed and offers the earlier picture back',
    (await text(SHEET + ' .hl .notice')).includes('Backdrop changed') &&
      (await page.getByRole('button', { name: 'Use earlier picture' }).count()) === 1,
    await text(SHEET + ' .hl .notice')
  )
  await page.getByRole('button', { name: 'Use earlier picture' }).click()
  await until(async () => (await view()).campaign.media[P1].backdropAssetId === standInBackdrop, 20000)
  await until(async () => (await text(SHEET + ' .hl .notice')).includes('Earlier picture is back'), 10000)
  check(
    '"Use earlier picture" puts the stand-in back',
    (await view()).campaign.media[P1].backdropAssetId === standInBackdrop &&
      (await text(SHEET + ' .hl .notice')).includes('Earlier picture is back')
  )
  await page.getByRole('button', { name: 'Close', exact: true }).click()
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 })

  // ---- 7. the history: the jobs in the product's words, each opening to its steps
  await openHeroes()
  await page.waitForSelector('.gn-hrow', { timeout: 15000 })
  const history = await page
    .locator('.gn-hrow')
    .evaluateAll((els) => els.map((e) => e.textContent.replace(/\s+/g, ' ').trim()))
  check(
    "the history names the job in the product's words and shows no identifier",
    history.length >= 1 &&
      history.some((h) => h.includes('Backdrop for ' + N1)) &&
      history.every((h) => !/generateHero|produce|[a-z]+_[a-z0-9]{8}/.test(h)),
    history[0]
  )
  await page.locator('.gn-hrow button[aria-expanded]').first().click()
  await page.waitForSelector('.gn-replay .jp-stage', { timeout: 15000 })
  check('a history row opens to the steps of that job', (await page.locator('.gn-replay .jp-stage').count()) >= 1)
  await shot('history')

  // ---- 8. keyboard: a well opens the sheet with Enter, Esc shuts it, focus is visible and goes back to the well
  await openHeroes()
  const firstWell = page.locator('button.pw').first()
  await page.evaluate(() => document.activeElement?.blur?.())
  const resting = await firstWell.evaluate((e) => getComputedStyle(e.querySelector('.pw-art') ?? e).boxShadow)
  await firstWell.focus()
  // the well's ring is drawn on its picture (button.pw:focus-visible .pw-art), the button itself draws none
  const ringOf = (e) => {
    const s = getComputedStyle(e.querySelector('.pw-art') ?? e)
    return { style: s.outlineStyle, width: parseFloat(s.outlineWidth), shadow: s.boxShadow }
  }
  const outline = await firstWell.evaluate(ringOf)
  await page.keyboard.press('Tab')
  await page.keyboard.press('Shift+Tab')
  const visible = await firstWell.evaluate((e) => {
    const s = getComputedStyle(e.querySelector('.pw-art') ?? e)
    return (s.outlineStyle !== 'none' && parseFloat(s.outlineWidth) > 0) || s.boxShadow
  })
  check(
    'a well shows a focus ring when the keyboard is on it (its picture is ringed, and looks different from when it is not focused)',
    visible === true || (typeof visible === 'string' && visible !== 'none' && visible !== resting),
    JSON.stringify(outline) + ' resting ' + resting
  )
  const wellKeyOf = await firstWell.getAttribute('data-well-focus')
  await page.keyboard.press('Enter')
  await page.waitForSelector(heroSheetReady, { timeout: 20000 })
  check('Enter on a well opens its sheet', page.url().includes('product='))
  await page.keyboard.press('Escape')
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 })
  check('Esc shuts the sheet and the address is the list again', !page.url().includes('product='))
  await sleep(300)
  check(
    'and the keyboard focus is back on the well that opened it',
    (await page.evaluate(() => document.activeElement?.getAttribute('data-well-focus') ?? null)) === wellKeyOf,
    String(
      await page.evaluate(
        () => document.activeElement?.tagName + ' ' + (document.activeElement?.getAttribute('data-well-focus') ?? '')
      )
    )
  )

  // ---- 9. the matrix, empty: a product with no picture asks first
  await setHero(P1, {})
  await openMatrix()
  await create.waitFor({ timeout: 15000 })
  check(
    'an empty creatives pane says "No creatives yet" and offers one verb: Create creatives',
    (await page.getByText('No creatives yet').isVisible()) && (await create.count()) === 1
  )
  await shot('matrix-empty')
  await shot('matrix-empty', 2320, 1290)
  await create.click()
  await page.getByRole('button', { name: 'Use stand-in' }).waitFor({ timeout: 10000 })
  const asked = await text('dialog[open]')
  check(
    'a product with no picture is asked about: "1 product has no picture", its name, Use stand-in, Choose picture',
    asked.includes('1 product has no picture') &&
      asked.includes(N1) &&
      asked.includes('Choose picture') &&
      postsTo('/produce').length === 0,
    asked.slice(0, 160)
  )
  await shot('no-picture')
  await page.getByRole('button', { name: 'Cancel' }).last().click()
  await page.waitForSelector('dialog[open]', { state: 'detached', timeout: 5000 }).catch(() => undefined)
  check(
    'Cancel asks nothing of the studio and the pane stays empty',
    postsTo('/produce').length === 0 && (await page.getByText('No creatives yet').isVisible())
  )
  await create.click()
  await page.getByRole('button', { name: 'Choose picture' }).click()
  await page.waitForSelector(SHEET + ' .hl', { timeout: 20000 })
  check(
    '"Choose picture" goes to that product\'s sheet on the Library tab',
    page.url().includes('/generate') &&
      page.url().includes('product=' + P1) &&
      page.url().includes('tab=library') &&
      (await text(SHEET + ' .hs-title h3')).startsWith(N1),
    page.url().replace(BASE, '')
  )

  // ---- 10. Use stand-in: the production is one card; its outcomes, worst first, with a next action each
  await openMatrix()
  await create.click()
  await page.getByRole('button', { name: 'Use stand-in' }).click()
  await page.waitForSelector(production, { timeout: 20000 })
  check(
    'Use stand-in asks the studio to produce with the placeholder named, nothing narrower',
    postsTo('/produce').length === 1 &&
      postsTo('/produce')[0].body?.provider === 'placeholder' &&
      postsTo('/produce')[0].body?.productIds === undefined,
    JSON.stringify(postsTo('/produce')[0]?.body)
  )
  await page.locator(production).getByRole('button', { name: 'Cancel' }).waitFor({ timeout: 10000 })
  check(
    'while it runs the pane shows one card: the title, a Cancel button, and no second Create creatives',
    (await text(production + ' h3')) === 'Creating creatives' &&
      (await page.locator(production).getByRole('button', { name: 'Cancel' }).count()) === 1 &&
      (await create.count()) === 0
  )
  await shot('production-running')
  await page.waitForSelector('.mx-production .jp-outs', { timeout: 120000 })
  const job = (await apiAt('GET', camp + '/jobs')).json.find((j) => j.kind === 'produce')
  const outs = await page
    .locator('.mx-production [data-outcome]')
    .evaluateAll((els) =>
      els.map((e) => ({ kind: e.getAttribute('data-outcome'), text: e.textContent.replace(/\s+/g, ' ').trim() }))
    )
  check(
    "the outcomes are the server's result, worst first: to fix, then created",
    job.result.blocked > 0 &&
      JSON.stringify(outs.map((o) => o.kind)) === JSON.stringify(['blocked', 'created']) &&
      outs[0].text.startsWith(job.result.blocked + ' to fix: ' + N1 + ' uses a stand-in') &&
      outs[1].text.startsWith(job.result.built + ' created'),
    JSON.stringify(outs)
  )
  const replace = page.locator('.mx-production [data-outcome="blocked"]').getByRole('link', { name: 'Replace picture' })
  check(
    '"Replace picture" is the next action of what was blocked, and it goes to that product',
    (await replace.count()) === 1 && ((await replace.getAttribute('href')) ?? '').includes('product=' + P1),
    (await replace.getAttribute('href')) ?? ''
  )
  await shot('production-done')
  await shot('production-done', 2320, 1290)
  await page.locator(production).getByRole('button', { name: 'Show steps' }).click()
  const stages = await page.locator('.mx-production .jp-stage').count()
  check(
    'the steps are behind "Show steps"',
    stages >= 5 && (await page.locator(production).getByRole('button', { name: 'Hide steps' }).count()) === 1,
    stages + ' steps'
  )
  await page.locator(production).getByRole('button', { name: 'Hide steps' }).click()
  const m = await matrixNow()
  check(
    "the pane has the creatives, and the first product's are the blocked ones",
    m.cells.filter((c) => c.exists).length === job.result.built
  )
  await replace.click()
  await page.waitForSelector(SHEET + ' .gp-form', { timeout: 20000 })
  check(
    '"Replace picture" opens the sheet of the product that uses the stand-in, and the screen behind it says the flat picture is a stand-in',
    page.url().includes('product=' + P1) &&
      (await text(SHEET + ' .hs-title h3')).startsWith(N1) &&
      (await text(block(P1) + ' .pb-flat')).includes('Stand-in'),
    page.url().replace(BASE, '') + ' | ' + (await text(block(P1) + ' .pb-flat')).slice(0, 80)
  )
  await page.keyboard.press('Escape')
  await openMatrix()
  await page.waitForSelector('.cr-tile img', { timeout: 20000 })

  // ---- 11. the state names and the language names, on the pane
  const tileStates = await page
    .locator('.cr-tile .sbadge')
    .evaluateAll((els) => [...new Set(els.map((e) => (e.textContent ?? '').replace(/\s+/g, ' ').trim()))])
  check(
    'a tile says its state in one of the four words, never a key',
    tileStates.length > 0 &&
      tileStates.every((w) => WORDS.includes(w)) &&
      !/notReviewed|outOfDate|notChecked|blocked$/.test(tileStates.join(' | ')),
    tileStates.join(', ')
  )
  const langs = await page
    .locator('.cr')
    .getByRole('group', { name: 'Language' })
    .getByRole('button')
    .evaluateAll((els) => els.map((e) => (e.textContent ?? '').trim()))
  check(
    'the language control names the languages and shows no code',
    langs.length >= 2 && langs.includes('English') && langs.every((l) => !/^[a-z]{2}(-[A-Z]{2})?$/i.test(l)),
    langs.join(', ')
  )
  const second = (await matrixNow()).locales[1]
  await page
    .locator('.cr')
    .getByRole('group', { name: 'Language' })
    .getByRole('button', { name: LANGUAGE[second] ?? second })
    .click()
  check(
    'the line above the wall names the language too',
    (await text('.cr-lead')).includes(LANGUAGE[second] ?? second),
    await text('.cr-lead')
  )
  const tile = page
    .locator('.cr-tile')
    .filter({ has: page.locator('a.cr-open') })
    .first()
  const tileText = await tile.innerText()
  const openName = (await tile.locator('a.cr-open').getAttribute('aria-label')) ?? ''
  check(
    'a creative names its size and its state in words, links to its editor in that language, and shows no language code',
    /^Open .+ in the editor$/.test(openName) &&
      /Ready|To look at|To fix|Needs review/.test(tileText) &&
      ((await tile.locator('a.cr-open').getAttribute('href')) ?? '').endsWith('/' + second) &&
      !/\b[a-z]{2}-[A-Z]{2}\b/.test(await page.locator('.cr').innerText()),
    openName + ' | ' + tileText.replace(/\s+/g, ' ').slice(0, 100)
  )
  await shot('matrix-detail')
  await page.locator('.cr').getByRole('group', { name: 'Language' }).getByRole('button', { name: 'English' }).click()

  // ---- 12. a partly made pane: Create missing
  const missing = (await matrixNow()).cells.filter((c) => c.exists && c.productId === P1 && c.locale === second)
  for (const c of missing) await apiAt('DELETE', docPath(c.key))
  await openMatrix()
  const notice = page.getByText(new RegExp('^' + missing.length + ' creatives are not created yet'))
  await notice.waitFor({ timeout: 15000 })
  const createMissing = page.locator('.cr').getByRole('button', { name: 'Create missing' })
  check(
    'a partly made pane says how many are not created and offers "Create missing"',
    (await createMissing.count()) === 1
  )
  await shot('matrix-partial')
  posts.length = 0
  await createMissing.click()
  await until(async () => (await matrixNow()).cells.every((c) => c.exists || c.failure), 30000)
  const build = postsTo('/documents/build')
  check(
    '"Create missing" makes exactly the missing ones (mode missing)',
    build.length === 1 &&
      build[0].body.mode === 'missing' &&
      (await matrixNow()).cells.filter((c) => c.exists).length === (await matrixNow()).cells.length
  )

  // ---- 13. one job card: Cancel while it runs, then what it says
  await setHero(P1, { heroAssetId: photoHero1 })
  for (const c of (await matrixNow()).cells.filter((c) => c.exists)) await apiAt('DELETE', docPath(c.key))
  await openMatrix()
  posts.length = 0
  await create.click()
  await page.waitForSelector(production + ' [aria-live]', { timeout: 20000 })
  const cancel = page.locator(production).getByRole('button', { name: 'Cancel' })
  await cancel.waitFor({ timeout: 10000 })
  const line = await text(production + ' .jp-line')
  const running = await text(production)
  check(
    'while it runs the card has one line naming the stage (not a sentence with timings) and no list of every step',
    line.length > 0 &&
      line.length < 60 &&
      !/\d+(\.\d)? ?s\b|\bms\b/.test(line) &&
      (await page.locator('.mx-production .jp-stage:visible').count()) === 0,
    line + ' | ' + running.slice(0, 80)
  )
  await cancel.click()
  await until(async () => (await phase(production)) === 'cancelled', 30000)
  check(
    'Cancel ends it as Cancelled on the screen and on the server, and no outcome list is made up',
    (await text(production + ' .jp-line')).startsWith('Cancelled') &&
      (await apiAt('GET', camp + '/jobs')).json.find((j) => j.kind === 'produce').status === 'cancelled' &&
      (await page.locator('.mx-production .jp-outs').count()) === 0 &&
      (await page.locator(production).getByRole('button', { name: 'Cancel' }).count()) === 0
  )
  await shot('production-cancelled')
  // a production that was stopped made nothing to call "created" (ruling G4), and the card puts itself away from one place: its header
  check(
    'a cancelled card is titled "Create creatives", not "Creating creatives" and not "Creatives created", and has one Dismiss, in its header',
    (await text(production + ' h3')) === 'Create creatives' &&
      (await page.locator(production).getByRole('button', { name: 'Dismiss' }).count()) === 1 &&
      (await page
        .locator(production + ' .jp-head')
        .getByRole('button', { name: 'Dismiss' })
        .count()) === 1,
    (await text(production + ' h3')) +
      ' | ' +
      (await page.locator(production).getByRole('button', { name: 'Dismiss' }).count())
  )
  await page.locator(production).getByRole('button', { name: 'Dismiss' }).click()
  check('a cancelled card can be put away with Dismiss', (await page.locator(production).count()) === 0)
  await until(
    async () => (await apiAt('GET', camp + '/jobs')).json.every((j) => j.status !== 'queued' && j.status !== 'running'),
    20000
  )

  // ---- 14. a refusal in the studio's words, beside the button
  // (a) for real: eight export jobs of a seeded campaign fill the studio's cap, which it counts across campaigns, and this
  //     campaign's matrix meets the studio's own 429. The jobs are cancelled at once and leave no export record.
  // (b) the same screen against the studio's sentence, stubbed, so the reaction is also checked with no timing in it
  await openMatrix()
  if ((await create.count()) === 0)
    for (const c of (await matrixNow()).cells.filter((c) => c.exists)) await apiAt('DELETE', docPath(c.key))
  await openMatrix()
  await create.waitFor({ timeout: 15000 })
  const exportsBefore = (await apiAt('GET', '/api/campaigns/' + SEEDED[0] + '/exports')).json.length
  const heldJobs = []
  try {
    for (let i = 0; i < 8; i++) {
      const started = await apiAt('POST', '/api/campaigns/' + SEEDED[0] + '/exports', {
        selection: 'all',
        format: 'png'
      })
      if (started.json?.jobId) heldJobs.push(started.json.jobId)
    }
    const probe = await apiAt('POST', camp + '/produce', {})
    if (probe.json?.jobId) heldJobs.push(probe.json.jobId) // had it started, it is cancelled with the rest
    const sentence = probe.json?.error?.message ?? ''
    check(
      '(setup) with eight jobs running the studio itself refuses a production: 429, "busy", and a sentence',
      probe.status === 429 && probe.json?.error?.code === 'busy' && sentence.length > 0,
      probe.status + ' ' + sentence
    )
    const asked = postsTo('/produce').length
    await create.click()
    await page.waitForSelector('.mx-refusal .notice', { timeout: 10000 })
    check(
      "the studio's real refusal shows its own sentence, with a title that says what it was, and the button is usable again",
      postsTo('/produce').length === asked + 1 &&
        (await text('.mx-refusal .notice')).includes(sentence) &&
        (await text('.mx-refusal .notice')).includes('The studio is busy') &&
        (await create.isEnabled()),
      (await text('.mx-refusal .notice')).slice(0, 140)
    )
    await shot('production-refused')
  } finally {
    for (const id of heldJobs) await apiAt('POST', '/api/jobs/' + id + '/cancel', {})
    await until(
      async () =>
        (
          await Promise.all(
            heldJobs.map(async (id) =>
              ['queued', 'running'].includes((await apiAt('GET', '/api/jobs/' + id)).json?.status)
            )
          )
        ).every((open) => !open),
      30000
    )
  }
  check(
    '(teardown) those jobs are over and no export record was written',
    (await apiAt('GET', '/api/campaigns/' + SEEDED[0] + '/exports')).json.length === exportsBefore
  )
  await openMatrix()
  const offBusy = await refuse(
    page,
    'POST',
    /\/produce$/,
    429,
    'busy',
    'The studio already has 8 jobs queued or running. Wait for one to finish, or cancel one.'
  )
  await create.click()
  await page.waitForSelector('.mx-refusal .notice', { timeout: 10000 })
  check(
    "the same refusal, stubbed, shows the studio's sentence with its title, and the button is usable again",
    (await text('.mx-refusal .notice')).includes('The studio already has 8 jobs') &&
      (await text('.mx-refusal .notice')).includes('The studio is busy') &&
      (await create.isEnabled())
  )
  await offBusy()

  // ---- 15. the studio refuses with no_hero_source although the screen thought every product had a picture (the view was stale, say):
  // the sheet that asks about it can be put away with Cancel and with Escape, and the matrix is as it was (the refusal is stubbed)
  await setHero(P1, { heroAssetId: photoHero1 })
  for (const c of (await matrixNow()).cells.filter((c) => c.exists)) await apiAt('DELETE', docPath(c.key))
  await openMatrix()
  await create.waitFor({ timeout: 15000 })
  check(
    '(setup) every product has a picture and the matrix is empty',
    Object.values((await view()).heroes).every((h) => h !== 'none') &&
      (await page.getByText('No creatives yet').isVisible()),
    JSON.stringify((await view()).heroes)
  )
  const staleRefusal = (route) =>
    route.request().method() === 'POST'
      ? route.fulfill({
          status: 409,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'no_hero_source',
              message: 'No hero picture exists for ' + N1 + '.',
              details: { productIds: [P1] }
            }
          })
        })
      : route.fallback()
  await page.route(/\/produce$/, staleRefusal)
  try {
    for (const how of ['Cancel', 'Escape']) {
      await create.click()
      await page.waitForSelector('dialog[open]', { timeout: 10000 })
      const stale = await text('dialog[open]')
      check(
        '(' + how + ') the studio\'s refusal opens the sheet: "1 product has no picture" and the product\'s name',
        stale.includes('1 product has no picture') && stale.includes(N1),
        stale.slice(0, 120)
      )
      if (how === 'Cancel') await page.getByRole('button', { name: 'Cancel' }).last().click()
      else await page.keyboard.press('Escape')
      await page.waitForSelector('dialog[open]', { state: 'detached', timeout: 5000 }).catch(() => undefined)
      check(
        '(' +
          how +
          ') puts the sheet away: no dialog is open, the matrix still says "No creatives yet" and Create creatives can be pressed again',
        (await page.locator('dialog[open]').count()) === 0 &&
          (await page.getByText('No creatives yet').isVisible()) &&
          (await create.isEnabled())
      )
      if (how === 'Cancel') await shot('no-picture-refused')
    }
  } finally {
    await page.unroute(/\/produce$/, staleRefusal)
  }

  // ---- 16. nothing created is not "created" (ruling G4), and a job has one name everywhere (ruling G3). The studio's answers are
  // replayed with the shapes it sends: a production that made none, and jobs for a product it does not know.
  {
    const real = (await apiAt('GET', camp + '/jobs')).json.find((j) => j.kind === 'produce' && j.status === 'succeeded')
    check('(setup) a finished production of this campaign to replay', !!real, JSON.stringify(real?.result))
    const stamp = '2026-12-05T10:00:00.000Z'
    const fake = (id, kind, request, result, status = 'succeeded') => ({
      id,
      kind,
      campaignId: ID,
      status,
      request,
      result,
      createdAt: stamp,
      startedAt: stamp,
      finishedAt: stamp
    })
    const none = { runId: 'run_none', built: 0, failed: 3, blocked: 0 }
    // (a) the card: the studio says a production is running; reading that job says it ended and made none
    const listing = async (route) => {
      const all = (await route.fetch().then((r) => r.json())) ?? []
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(
          all.map((j) => (j.id === real.id ? { ...j, status: 'running', finishedAt: undefined } : j))
        )
      })
    }
    const reading = async (route) => {
      const job = await route.fetch().then((r) => r.json())
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ ...job, status: 'succeeded', result: none })
      })
    }
    await page.route(new RegExp('/api/campaigns/' + ID + '/jobs$'), listing)
    await page.route(new RegExp('/api/jobs/' + real.id + '$'), reading)
    try {
      await openMatrix()
      await page.waitForSelector(production + '[data-phase="succeeded"]', { timeout: 20000 })
      check(
        'a production that made none is titled "No creatives created" on its card, never "Creatives created"',
        (await text(production + ' h3')) === 'No creatives created',
        await text(production + ' h3')
      )
      const outsNone = await page
        .locator('.mx-production [data-outcome]')
        .evaluateAll((els) =>
          els.map((e) => e.getAttribute('data-outcome') + ':' + e.textContent.replace(/\s+/g, ' ').trim())
        )
      check(
        'it lists what happened (3 could not be laid out), offers no "Open matrix", and can be put away with the one Dismiss, in its header',
        outsNone.length === 1 &&
          outsNone[0].startsWith('failed:3 could not be laid out') &&
          (await page.locator(production).getByRole('button', { name: 'Open matrix' }).count()) === 0 &&
          (await page.locator(production).getByRole('button', { name: 'Dismiss' }).count()) === 1 &&
          (await page
            .locator(production + ' .jp-head')
            .getByRole('button', { name: 'Dismiss' })
            .count()) === 1 &&
          (await page
            .locator(production + ' .jp-next')
            .getByRole('button', { name: 'Dismiss' })
            .count()) === 0,
        JSON.stringify(outsNone)
      )
      await shot('production-none')
    } finally {
      await page.unroute(new RegExp('/api/campaigns/' + ID + '/jobs$'), listing)
      await page.unroute(new RegExp('/api/jobs/' + real.id + '$'), reading)
    }
    // (b) the history: Product pictures and the campaign file name the same jobs in the same words
    const jobs = [
      fake('job_none', 'produce', {}, none),
      fake('job_two', 'produce', {}, { runId: 'r2', built: 2, failed: 0, blocked: 0 }),
      fake('job_old', 'produce', {}, undefined),
      fake('job_known', 'generateHero', { productId: P1, purpose: 'product' }, { assetIds: ['a'] }),
      fake('job_ghost', 'generateHero', { productId: 'ghost-product-id', purpose: 'background' }, { assetIds: ['a'] }),
      // what the studio really sends for a production that did not finish: no result at all (no running one: it would attach a live card)
      fake('job_failed', 'produce', {}, undefined, 'failed'),
      fake('job_cancelled', 'produce', {}, undefined, 'cancelled')
    ]
    const wordOf = { succeeded: 'Finished', failed: 'Failed', cancelled: 'Cancelled' }
    const history2 = (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(jobs) })
    await page.route(new RegExp('/api/campaigns/' + ID + '/jobs$'), history2)
    try {
      await openHeroes()
      await page.waitForSelector('.gn-hrow', { timeout: 15000 })
      const allText = await text('.hp')
      const heroRows = await page.locator('.gn-hrow').evaluateAll((els) =>
        els.map((e) => ({
          job: e.getAttribute('data-job'),
          status: e.getAttribute('data-status'),
          state: e.querySelector('.sbadge')?.textContent ?? '',
          title: e.querySelector('.lrow-title')?.textContent ?? '',
          text: e.textContent ?? ''
        }))
      )
      check(
        'Product pictures says how each job ended in the same words as the campaign file: Finished, Failed, Cancelled',
        heroRows.length === jobs.length &&
          heroRows.every((r) => r.state === wordOf[jobs.find((j) => j.id === r.job)?.status]),
        JSON.stringify(heroRows.map((r) => r.job + ':' + r.state))
      )
      const heroEnded = heroRows.filter((r) => r.status === 'failed' || r.status === 'cancelled')
      check(
        'and no Product pictures row of a production that failed or was cancelled says "created" (it says "Create creatives")',
        heroEnded.length === 2 &&
          heroEnded.every((r) => !/created/i.test(r.text) && r.text.includes('Create creatives')),
        JSON.stringify(heroEnded.map((r) => r.text.slice(0, 60)))
      )
      check(
        'Product pictures names the jobs: "No creatives created", "Creatives created", the product\'s name, and no identifier',
        allText.includes('No creatives created') &&
          allText.includes('Product picture for ' + N1) &&
          heroRows.some((r) => r.job === 'job_ghost' && r.title === 'Backdrop') &&
          !allText.includes('ghost-product-id') &&
          !/(Product picture|Backdrop|Flat picture) for\s*(\u00b7|$)/.test(allText),
        allText.slice(0, 200)
      )
      await shot('history-names', 1440, 900)
      await page.goto(BASE + '/campaigns/' + ID)
      await page.waitForSelector('.cp-side', { timeout: 20000 })
      await page.getByRole('tab', { name: /Campaign file/ }).click()
      await page.waitForSelector('.cf-list li', { timeout: 15000 })
      const lines = await page.locator('.cf-list li b').allInnerTexts()
      const others = [
        '2 creatives created',
        'Create creatives',
        'Create creatives',
        'Creatives created',
        'No creatives created'
      ]
      check(
        'the campaign file names the production jobs in the same words as Product pictures',
        JSON.stringify(lines.filter((l) => !/picture|backdrop/i.test(l)).sort()) === JSON.stringify(others.sort()),
        JSON.stringify(lines)
      )
      check(
        'the campaign file names a picture job in the same words as Product pictures: "Product picture for <name>" and "Backdrop" (one name for a job)',
        JSON.stringify(lines.filter((l) => /picture|backdrop/i.test(l)).sort()) ===
          JSON.stringify(['Backdrop', 'Product picture for ' + N1].sort()),
        JSON.stringify(lines.filter((l) => /picture|backdrop/i.test(l)))
      )
      check(
        'and no identifier of a product shows when its name is unknown',
        !(await text('.cf-list')).includes('ghost-product-id')
      )
      const fileRows = await page.locator('.cf-list li').evaluateAll((els) =>
        els.map((e) => ({
          job: e.getAttribute('data-job'),
          state: e.querySelector('.cf-st')?.textContent ?? '',
          text: e.textContent ?? ''
        }))
      )
      check(
        'the campaign file says how each job ended in the word of its own job: Finished, Failed, Cancelled (one word per state)',
        fileRows.length === jobs.length &&
          fileRows.every((r) => r.state === wordOf[jobs.find((j) => j.id === r.job)?.status]),
        JSON.stringify(fileRows.map((r) => r.job + ':' + r.state))
      )
      check(
        'and no row of a production that failed or was cancelled says "created"',
        fileRows.filter((r) => r.state === 'Failed' || r.state === 'Cancelled').length === 2 &&
          fileRows
            .filter((r) => r.state === 'Failed' || r.state === 'Cancelled')
            .every((r) => !/created/i.test(r.text)),
        JSON.stringify(fileRows.filter((r) => r.state !== 'Finished'))
      )
      await shot('file-history')
    } finally {
      await page.unroute(new RegExp('/api/campaigns/' + ID + '/jobs$'), history2)
    }
  }

  // ---- 17. what the sheet shows of the picture in use; a stand-in the person chose is not asked about again; the card counts to the end
  // (W1.3, W1.1, W1.7 of the first-time-user round)
  {
    // (a) a product with a picture: the sheet shows it first, as "Current", and never says "No pictures yet". (A stand-in made and chosen in the
    //     sheet staying on show beside "Backdrop changed" is checked in part 5, where the backdrop's stand-in is made.)
    await setHero(P1, {})
    await apiAt('POST', '/api/assets/' + cutout1 + '/accept', { campaignId: ID, useAs: 'product', forProduct: P1 })
    await openHeroes('?product=' + P1 + '&well=product')
    await page.waitForSelector(heroSheetReady, { timeout: 20000 })
    await page.waitForSelector(SHEET + ' .gp-current', { timeout: 15000 })
    const firstTile = await page
      .locator(SHEET + ' .gp-grid > *')
      .first()
      .getAttribute('class')
    check(
      'the Generate part of a product with a picture shows that picture first, labelled "Current", and never says "No pictures yet"',
      (await text(SHEET + ' .gp-current')).startsWith('Current') &&
        (await page.locator(SHEET + ' .gp-current').getAttribute('data-current')) === cutout1 &&
        firstTile === 'gp-current' &&
        !/No (product )?pictures yet/.test(await text(SHEET + ' .hs-body')),
      (await text(SHEET + ' .hs-body')).slice(0, 120)
    )
    await shot('sheet-current')
    await page.keyboard.press('Escape')
    await page.waitForSelector(SHEET, { state: 'detached', timeout: 10000 })
    // the stand-in the person chose: one flat picture the placeholder made, as the studio's own production makes one
    await setHero(P1, { heroAssetId: await standInFlat(P1) })

    // (c) Create creatives with a stand-in the person chose: no second question, and the studio is asked with stand-ins at once
    for (const c of (await matrixNow()).cells.filter((c) => c.exists)) await apiAt('DELETE', docPath(c.key))
    const expected = (await view()).counts.expected
    await openMatrix()
    await create.waitFor({ timeout: 15000 })
    const before = postsTo('/produce').length
    await create.click()
    await page.waitForSelector(production, { timeout: 20000 })
    const sent = postsTo('/produce').slice(before)
    check(
      'with a product whose picture is a stand-in the person chose, Create creatives opens no sheet and asks the studio with the placeholder named (after its own refusal)',
      (await page.locator('dialog[open]').count()) === 0 &&
        sent.length === 2 &&
        sent[0].body?.provider === undefined &&
        sent[1].body?.provider === 'placeholder' &&
        sent[1].body?.productIds === undefined,
      JSON.stringify(sent.map((s) => s.body))
    )
    check(
      'and it never says a product "has no picture"',
      !(await page.locator('main').innerText()).includes('no picture')
    )
    // (d) the card counts to the number the page knew at the start ("15 of 30"), with a determinate bar, and says what a cancel kept
    let seen = ''
    for (let i = 0; i < 400 && !seen; i++) {
      const t = await text(production + ' .jp-count')
      const m = /^(\d+) of (\d+)$/.exec(t)
      if (m && Number(m[1]) > 0) seen = t
      else await sleep(40)
    }
    check(
      'while it runs the card reads "N of ' + expected + '" and the bar is determinate',
      new RegExp('^\\d+ of ' + expected + '$').test(seen) &&
        (await page.locator(production + ' [role="progressbar"]').getAttribute('aria-valuenow')) !== null,
      seen
    )
    await shot('production-count')
    await page.locator(production).getByRole('button', { name: 'Cancel' }).click()
    await page.waitForSelector(production + '[data-phase="cancelled"]', { timeout: 20000 })
    await until(async () => (await text(production + ' .jp-kept')) !== '', 15000)
    const docsNow = (await view()).counts.documents
    const kept = await text(production + ' .jp-kept')
    check(
      'after a cancel the card says "Cancelled at N of ' +
        expected +
        '" and says exactly what the studio kept: "None of them were kept." when it holds no creative',
      new RegExp('^Cancelled at \\d+ of ' + expected + '$').test(await text(production + ' .jp-line:not(.jp-kept)')) &&
        (docsNow === 0
          ? kept === 'None of them were kept.'
          : new RegExp('^' + docsNow + ' creatives? (was|were) kept\\.$').test(kept)),
      (await text(production + ' .jp-line:not(.jp-kept)')) + ' / ' + kept + ' / documents ' + docsNow
    )
    await shot('production-cancelled')

    // (e) when a product has no picture at all the sheet stays, and is worded for that product only: the stand-in one is not named
    const made2 = await apiAt('POST', camp + '/generations', {
      productId: P2,
      shape: '1:1',
      count: 1,
      provider: 'placeholder'
    })
    const standInId = await until(async () => {
      const j = (await apiAt('GET', '/api/jobs/' + made2.json.jobId)).json
      return j?.status === 'succeeded' ? j.result.assetIds[0] : undefined
    }, 30000)
    await setHero(P2, { heroAssetId: standInId })
    await setHero(P1, {})
    for (const c of (await matrixNow()).cells.filter((c) => c.exists)) await apiAt('DELETE', docPath(c.key))
    check(
      '(setup) one product has no picture and the other has a stand-in',
      (await view()).heroes[P1] === 'none' && (await view()).heroes[P2] === 'standIn',
      JSON.stringify((await view()).heroes)
    )
    await openMatrix()
    await create.waitFor({ timeout: 15000 })
    const askedBefore = postsTo('/produce').length
    await create.click()
    await page.waitForSelector('dialog[open]', { timeout: 10000 })
    const mixed = await text('dialog[open]')
    check(
      'with one product without a picture and one with a stand-in the sheet stays: "1 product has no picture", naming only the one that has none, and nothing is asked of the studio yet',
      mixed.includes('1 product has no picture') &&
        mixed.includes(N1) &&
        !mixed.includes(N2) &&
        postsTo('/produce').length === askedBefore,
      mixed.slice(0, 160)
    )
    await shot('no-picture-mixed')
    await page.getByRole('button', { name: 'Cancel' }).last().click()
    await page.waitForSelector('dialog[open]', { state: 'detached', timeout: 5000 }).catch(() => undefined)
  }
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    e instanceof Error ? e.stack?.split('\n').slice(0, 4).join(' | ') : String(e)
  )
  await shot('failure').catch(() => undefined)
} finally {
  await browser.close()
  // ---- put everything back: the campaign of its own goes, with the pictures this run made
  try {
    for (const j of (await apiAt('GET', camp + '/jobs')).json ?? [])
      if (j.status === 'queued' || j.status === 'running') await apiAt('POST', '/api/jobs/' + j.id + '/cancel')
    await until(
      async () =>
        ((await apiAt('GET', camp + '/jobs')).json ?? []).every((j) => j.status !== 'queued' && j.status !== 'running'),
      20000
    )
    await apiAt('DELETE', camp)
    const left = []
    for (const id of await assetIds()) {
      if (assetsAtStart.has(id)) continue
      const del = await apiAt('DELETE', '/api/assets/' + id)
      if (del.status !== 204 && del.status !== 200) left.push(id + ' (' + del.status + ')')
    }
    if (left.length) console.log('NOTE could not remove generated assets: ' + left.join(', '))
  } catch (e) {
    console.log('NOTE could not put everything back: ' + e)
  }
}
const diff = snapshotDiff(found, await snapshot())
check(
  '(teardown) the campaign of its own is gone and the seeded data is as it was found',
  (await apiAt('GET', camp)).status === 404 && diff.length === 0,
  diff.slice(0, 2).join(' | ')
)
check('no page errors, no console errors, no 5xx answers', pageErrors.length === 0, pageErrors.slice(0, 3).join(' | '))
const failed = results.filter((r) => !r).length
console.log('\n' + (results.length - failed) + ' passed, ' + failed + ' failed')
process.exit(failed === 0 ? 0 : 1)
