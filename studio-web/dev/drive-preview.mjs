/*
 * Drives the preview of a picture in the real layout, in a real browser against a real studio server (no mock, and only the placeholder
 * provider: no image provider is ever called). A picture that is made, or chosen, is drawn inside the creative it would go into before
 * anyone uses it, and nothing is saved by looking. It works in a campaign of its own, a copy of the first seeded one that it deletes at the
 * end with every picture it made, so the seeded campaigns are never touched. It shows:
 *   - the campaign's Backdrop sheet with candidates the placeholder made: the switch on "Picture" (the pictures alone, as before) and on
 *     "In the layout" (each one drawn in the creative of the first preview size, the product over the backdrop), a larger view with
 *     "Now" beside "With this one" and the other sizes, and the sheet of the product alone (its candidate list is stubbed: the
 *     placeholder cannot make a product alone, so a cut-out the studio made from the reference photograph stands as the candidate; the
 *     previews the page asks for are the studio's real ones)
 *   - the editor's own sheet on a picture layer, in this creative as it is now, and the larger view
 *   - the three purposes of the generator (picture, product, backdrop), each in the layout
 *   - a candidate that cannot be placed: the tile says why and offers "Try again", which draws it once the cause is gone
 *   - the time the studio takes for five previews of each kind (min, median, max, from its X-Render-Ms header)
 *   - after all of it: the campaign's revision, its creatives and the candidates' status are what they were (read through the API)
 *   - "Use in this creative" still works, and the canvas then shows what the preview showed
 *   - a creative that keeps a picture of its own: the every-format preview of another candidate says "This creative keeps its own picture.", and the
 *     studio's X-Preview-Shows says "own"
 *   - a product sheet where the product has no backdrop (the second product is one flat picture): it says the plain backdrop the studio makes, and
 *     the cut-out (the list is stubbed) is drawn on it
 * Every check prints PASS or FAIL; the exit code is 1 when any failed. Screenshots go to SHOTS (preview-*.png).
 *
 *   node dev/drive-preview.mjs        (npm run drive:preview)
 *
 * Needs: the studio server with the seeded workspace, keyless (studio-web/dev/README.md), and the web app served on BASE. Environment:
 * BASE, SHOTS, CHROME_PATH (see drive-lib.mjs).
 */
import {
  apiAt,
  BASE,
  check,
  clearActivity,
  launchBrowser,
  requestHeaders,
  results,
  SEEDED,
  SHOTS,
  sleep,
  snapshot,
  snapshotDiff,
  until,
  waitSaved
} from './drive-lib.mjs'
import { createHash } from 'node:crypto'

const SOURCE = SEEDED[0]
const ID = 'drive-preview'
const camp = '/api/campaigns/' + ID
const view = async () => (await apiAt('GET', camp)).json
const matrixNow = async () => (await apiAt('GET', camp + '/matrix')).json
const sha = (value) =>
  createHash('sha256')
    .update(typeof value === 'string' ? value : JSON.stringify(value))
    .digest('hex')
const found = await snapshot()

// ---- a campaign of its own: a copy of the seeded one with its creatives. The first product stays split into a product and a backdrop; the
//      second becomes one flat picture, so that a creative with a Picture layer exists too.
if ((await apiAt('GET', camp)).status === 200) await apiAt('DELETE', camp)
const copied = await apiAt('POST', '/api/campaigns/' + SOURCE + '/duplicate', { id: ID, name: 'Drive preview' })
check(
  '(setup) a campaign of its own, copied from ' + SOURCE,
  copied.status === 201 || copied.status === 200,
  String(copied.status)
)
const start = (await view()).campaign
const brandId = start.brandId
const [P1, P2] = start.brief.products.map((p) => p.id)
const [N1, N2] = start.brief.products.map((p) => p.name)
const split = start.media[P1]
const LOCALE = 'en'
const assetIds = async () => {
  const ids = new Set()
  for (const s of ['active', 'candidate', 'rejected'])
    for (const a of (await apiAt('GET', '/api/assets?brandId=' + brandId + '&status=' + s + '&limit=100')).json
      ?.items ?? [])
      ids.add(a.id)
  return ids
}
const assetsAtStart = await assetIds()
{
  const next = JSON.parse(JSON.stringify(start))
  next.media[P2] = { heroAssetId: start.media[P2].heroAssetId }
  const saved = await apiAt('PUT', camp, { baseRevision: start.revision, campaign: next })
  check('(setup) the second product is one flat picture', saved.status === 200, String(saved.status))
}
const matrix0 = await matrixNow()
const SQUARE = (productId) => productId + '/social-square/' + LOCALE
const docOf = async (key) => (await apiAt('GET', camp + '/documents/' + key)).json?.document
const heroLayerOf = async (key) => (await docOf(key))?.layers.find((l) => l.link === 'hero')
check(
  '(setup) the first product has a product and a backdrop layer, the second a Picture layer, and every creative exists',
  split.productAssetId &&
    split.backdropAssetId &&
    matrix0.cells.every((c) => c.exists) &&
    (await docOf(SQUARE(P1))).layers.some((l) => l.link === 'product') &&
    (await docOf(SQUARE(P1))).layers.some((l) => l.link === 'backdrop') &&
    !!(await heroLayerOf(SQUARE(P2))),
  JSON.stringify(split)
)
const frames = matrix0.formats
const FORMAT = frames.find((f) => f.id === 'social-square')
// a cut-out the studio makes from the seeded reference photograph: the product alone, drawable as a candidate (the placeholder cannot make one)
const cutMade = await apiAt('POST', '/api/assets/' + start.media[P1].referenceAssetId + '/cutout')
const cutout = cutMade.json
check(
  '(setup) a cut-out of the reference photograph, to stand as a product candidate',
  cutMade.status === 201 && cutout.kind === 'cutout',
  String(cutMade.status)
)

const browser = await launchBrowser()
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
const pageErrors = []
const previews = []
page.on('pageerror', (e) => pageErrors.push('pageerror: ' + e.message))
page.on('console', (m) => {
  if (m.type() === 'error' && !/the server responded with a status of (400|404|409|422|429|500)/.test(m.text()))
    pageErrors.push('console: ' + m.text())
})
page.on('response', async (r) => {
  const url = r.url().replace(BASE, '')
  if (r.status() >= 500 && !/\/preview\/picture\.png|\/render\/document/.test(url))
    pageErrors.push('http ' + r.status() + ': ' + r.request().method() + ' ' + url)
  const here = r.request().method() === 'POST' && url.endsWith('/render/document')
  if (!here && !url.includes('/preview/picture.png')) return
  const body = here && r.status() === 200 ? await r.body().catch(() => undefined) : undefined
  const sent = here ? r.request().postDataJSON() : undefined
  previews.push({
    method: r.request().method(),
    url,
    status: r.status(),
    shows: r.headers()['x-preview-shows'],
    ms: Number(r.headers()['x-render-ms']),
    scale: sent?.scale,
    asset: sent?.document?.layers?.find((l) => l.link === 'hero')?.asset,
    body
  })
})
const shot = async (name) => page.screenshot({ path: SHOTS + '/preview-' + name + '.png' })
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
const FOCUS = 'dialog[open].dlg >> nth=-1'
const switchButton = (name) => page.locator(SHEET + ' .pv-switch').getByRole('button', { name, exact: true })
const placed = (ms = 90000) =>
  until(
    async () =>
      (await page.locator('.pv-frame').count()) > 0 &&
      (await page.locator('.pv-frame[data-state="placing"]').count()) === 0,
    ms,
    200
  )
/** The tiles of the grid, Current first (it is not a ".gp-cand"), and the state of each one's frame. */
const TILES = SHEET + ' .gp-grid > *'
const states = () =>
  page.locator(TILES + ' .pv-frame').evaluateAll((els) => els.map((e) => e.getAttribute('data-state')))
const sheetReady = () => page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
const generate = () => page.locator(SHEET).getByRole('button', { name: 'Generate', exact: true })
const heroPage = async (productId, well) => {
  await page.goto(BASE + '/campaigns/' + ID + '/generate?product=' + productId + '&well=' + well)
  await sheetReady()
  await sleep(500)
}
const openEditor = async (key) => {
  await page.goto(BASE + '/campaigns/' + ID + '/editor/' + key)
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 30000 })
  await sleep(500)
}
/** The cut-out as a candidate in the list the sheet asks for (status "candidate"); every other answer is the studio's own. */
const stubCutoutCandidate = async (productId = P1) => {
  const handler = async (route) => {
    const url = route.request().url()
    if (!/status=candidate/.test(url) || !url.includes('productId=' + productId)) return route.fallback()
    const res = await route.fetch()
    const list = await res.json()
    list.items = [...list.items, { ...cutout, productId, status: 'candidate' }]
    await route.fulfill({ response: res, json: list })
  }
  await page.route('**/api/assets?*', handler)
  return () => page.unroute('**/api/assets?*', handler)
}
/** Whether two PNGs, as the page decodes them, hold the same pixels. */
const samePixels = (a, b) =>
  page.evaluate(
    async ([x, y]) => {
      const load = async (b64) => {
        const blob = await (await fetch('data:image/png;base64,' + b64)).blob()
        const bmp = await createImageBitmap(blob)
        const c = new OffscreenCanvas(bmp.width, bmp.height)
        const g = c.getContext('2d')
        g.drawImage(bmp, 0, 0)
        return { w: bmp.width, h: bmp.height, d: g.getImageData(0, 0, bmp.width, bmp.height).data }
      }
      const [p, q] = await Promise.all([load(x), load(y)])
      if (p.w !== q.w || p.h !== q.h) return { same: false, why: p.w + 'x' + p.h + ' vs ' + q.w + 'x' + q.h }
      let differ = 0
      let worst = 0
      for (let i = 0; i < p.d.length; i++) {
        const diff = Math.abs(p.d[i] - q.d[i])
        if (diff > 0) differ++
        if (diff > worst) worst = diff
      }
      return { same: differ === 0, differ, worst }
    },
    [a.toString('base64'), b.toString('base64')]
  )
const median = (xs) => [...xs].sort((p, q) => p - q)[Math.floor(xs.length / 2)]

try {
  // ---- 1. candidates the placeholder makes, on the campaign's Backdrop sheet (pressing Generate, as a person does)
  await heroPage(P1, 'backdrop')
  check(
    'the Backdrop sheet shows the switch, "Show" with Picture and In the layout, before any candidate',
    (await switchButton('Picture').count()) === 1 &&
      (await switchButton('In the layout').count()) === 1 &&
      (await text(SHEET + ' .pv-switch-lbl')) === 'Show'
  )
  for (let n = 1; n <= 2; n++) {
    await generate().click()
    await page
      .waitForSelector(SHEET + ' .gp-cand:nth-of-type(' + (n + 1) + ')', { timeout: 30000 })
      .catch(() => undefined)
    await until(
      async () =>
        (await page.locator(SHEET + ' .gp-cand').count()) >= n &&
        (await page.locator(SHEET + ' .jp[data-phase="succeeded"]').count()) > 0,
      30000
    )
    await placed()
    await sleep(600)
  }
  const made = (
    await apiAt('GET', '/api/assets?brandId=' + brandId + '&status=candidate&productId=' + P1 + '&limit=100')
  ).json.items
  check(
    'two candidates were made by the placeholder, both stand-ins',
    made.length === 2 && made.every((a) => a.provenance.placeholder === true && a.kind === 'background'),
    String(made.length)
  )
  // the picture of the second product: one candidate through the API (the same job the sheet starts)
  const second = await apiAt('POST', camp + '/generations', {
    productId: P2,
    shape: '1:1',
    count: 1,
    provider: 'placeholder'
  })
  const jobDone = await until(async () => {
    const j = (await apiAt('GET', '/api/jobs/' + second.json.jobId)).json
    return j?.status === 'succeeded' ? j : undefined
  }, 30000)
  check(
    'a placeholder picture was made for the second product',
    second.status === 202 && !!jobDone,
    String(second.status)
  )
  const heroCandidate = jobDone?.result.assetIds[0]
  // The jobs above ended with nobody looking at some of them: nothing waits to be seen, so no notice lies over the screens that follow.
  await clearActivity()

  // ---- the data as it is before anything is looked at: from here on, nothing may change it
  const candidatesBefore = async () => {
    const out = []
    for (const s of ['active', 'candidate', 'rejected'])
      for (const a of (await apiAt('GET', '/api/assets?brandId=' + brandId + '&status=' + s + '&limit=100')).json.items)
        out.push(a.id + ' ' + a.status)
    return out.sort()
  }
  const dataNow = async () => {
    const c = (await view()).campaign
    const m = await matrixNow()
    const docs = []
    for (const cell of m.cells) {
      const d = (await apiAt('GET', camp + '/documents/' + cell.key)).json
      docs.push(cell.key + ' rev=' + d.document.revision + ' ' + sha(d.document) + ' ' + sha(d.stamp ?? ''))
    }
    return { revision: c.revision, campaign: sha(c), docs, assets: await candidatesBefore() }
  }
  const before = await dataNow()
  const rendered0 = previews.length

  // ---- 2. the same sheet: the switch on "Picture" (today's view), then "In the layout"
  const openedAt = previews.length
  await heroPage(P1, 'backdrop')
  check(
    'the switch starts on "In the layout" where a layout can be drawn',
    (await switchButton('In the layout').getAttribute('aria-pressed')) === 'true'
  )
  await placed()
  await switchButton('Picture').click()
  await sleep(500)
  const alone = await page.locator(TILES).count()
  check(
    'on "Picture" no tile has a layout frame: each shows its picture alone, as before',
    (await page.locator(SHEET + ' .pv-frame').count()) === 0 &&
      alone === 3 &&
      (await page.locator(TILES + ' .gp-cand-img img').count()) === 3,
    'tiles ' + alone
  )
  check(
    'the "Show" line under the header is gone on "Picture"',
    (await page.locator(SHEET + ' .pv-notes').count()) === 0
  )
  await shot('1-picture-view')
  await switchButton('In the layout').click()
  const asked = previews.length
  await placed()
  const await0Caption = await text(SHEET + ' .pv-notes')
  const FIRST =
    frames.find((f) => (await0Caption || '').includes(f.name + ' ' + f.width + ' × ' + f.height)) ?? frames[0]
  const st = await states()
  check(
    'on "In the layout" every tile (Current and the two candidates) becomes the creative, as an image',
    st.length === 3 && st.every((s) => s === 'ready'),
    st.join(',')
  )
  const geometry = await page
    .locator(TILES + ' .pv-img')
    .evaluateAll((els) =>
      els.map((e) => ({ w: e.naturalWidth, h: e.naturalHeight, boxW: e.clientWidth, boxH: e.clientHeight }))
    )
  check(
    'each tile holds the picture of the first preview size (' +
      FIRST.name +
      ") in that creative's own proportion, and the frame is as wide as the tile",
    geometry.length === 3 &&
      geometry.every((g) => g.w > 0 && Math.abs(g.w / g.h - FIRST.width / FIRST.height) < 0.01 && g.boxW > 150),
    JSON.stringify(geometry[0])
  )
  const everyAsked = previews.slice(openedAt).filter((p) => p.url.includes('/preview/picture.png'))
  check(
    'the page asked the studio for each tile (Current and the two candidates) and each answer is a real picture of the candidate, in the backdrop role',
    everyAsked.length === 3 &&
      everyAsked.every((p) => p.status === 200 && p.shows === 'candidate') &&
      everyAsked.every((p) => p.url.includes('role=backdrop')),
    everyAsked.map((p) => p.status + ' ' + p.shows).join(', ')
  )
  const caption = await text(SHEET + ' .pv-notes')
  check(
    'the line under the header names the size and says nothing is saved',
    caption === 'In ' + FIRST.name + ' ' + FIRST.width + ' × ' + FIRST.height + '. Nothing is saved until you use one.',
    caption
  )
  await page
    .locator(SHEET + ' .gp-cand')
    .nth(1)
    .hover()
  await shot('2-in-the-layout-hover')
  await page.mouse.move(700, 880)
  await shot('2-in-the-layout')
  const larger0 = await page
    .locator(SHEET + ' .pv-larger')
    .nth(1)
    .evaluate((el) => {
      const b = el.getBoundingClientRect()
      const f = el.closest('.gp-cand-img').getBoundingClientRect()
      return { h: Math.round(b.height), top: Math.round(b.top - f.top), frame: Math.round(f.height) }
    })
  check(
    'the "Larger" control is a small corner button at the top of the frame, not stretched',
    larger0.h < 40 && larger0.top < 20,
    JSON.stringify(larger0)
  )

  // ---- 4. the larger view: Now beside With this one, and the other sizes
  const larger = page.locator(SHEET + ' .pv-larger').nth(1)
  await larger.focus()
  await larger.click()
  await page.waitForSelector('.pv-focus', { timeout: 10000 })
  await placed()
  const focusText = await text('.pv-focus')
  const captions = await page.locator('.pv-focus .pv-pair .pv-cap').allTextContents()
  check(
    'the larger view shows "Now" and "With this one", in that order, under the candidate\'s name',
    JSON.stringify(captions) === '["Now","With this one"]' && made.some((a) => focusText.startsWith(a.name)),
    JSON.stringify(captions) + ' ' + focusText.slice(0, 60)
  )
  check(
    "it offers the other sizes as every format would show them, and the candidate's own buttons and Close",
    focusText.includes('Other sizes, if used for every format') &&
      focusText.includes('Use as the backdrop') &&
      (await page.locator('.pv-focus .pv-strip .pv-frame').count()) >= 1,
    focusText.slice(0, 200)
  )
  const pairImgs = await page
    .locator('.pv-focus .pv-pair .pv-img')
    .evaluateAll((els) => els.map((e) => e.getAttribute('src')))
  check('the two frames are two different pictures', pairImgs.length === 2 && pairImgs[0] !== pairImgs[1])
  await sleep(300)
  await shot('4-larger-now-with-this-one')
  const fit = await page.locator('.pv-focus').evaluate((el) => ({ scroll: el.scrollHeight, client: el.clientHeight }))
  check(
    'the larger view needs no scrolling at 1440 x 900 to reach its buttons',
    fit.scroll <= fit.client + 1,
    JSON.stringify(fit)
  )
  await page.keyboard.press('Escape')
  await page.waitForSelector('.pv-focus', { state: 'detached', timeout: 5000 })
  check(
    'Esc closes the larger view, the sheet stays, and the focus is back on "Larger"',
    (await page.locator(SHEET).count()) === 1 &&
      (await page.evaluate(() => document.activeElement?.className ?? '')).includes('pv-larger')
  )
  const beforeToggle = previews.length
  await switchButton('Picture').click()
  await switchButton('In the layout').click()
  await sleep(800)
  check(
    'switching away and back asks the studio for nothing more (the previews are kept)',
    previews.length === beforeToggle && (await page.locator(TILES + ' .pv-frame[data-state="ready"]').count()) === 3,
    previews.length - beforeToggle + ' more'
  )

  // ---- 3b. the product alone (its candidate is the cut-out, listed by a stub; the previews are the studio's own)
  const unstub = await stubCutoutCandidate()
  await heroPage(P1, 'product')
  await placed()
  const productStates = await states()
  const productAsked = previews.filter((p) => p.url.includes('role=product'))
  check(
    '(stubbed list) the product sheet shows the cut-out as a candidate in the layout: the studio drew it on the backdrop the product has',
    productStates.length === 2 &&
      productStates.every((s) => s === 'ready') &&
      productAsked.length >= 1 &&
      productAsked.every((p) => p.status === 200 && p.shows === 'candidate'),
    productStates.join(',') + ' ' + productAsked.map((p) => p.status + ' ' + p.shows).join(',')
  )
  const productNotes = await text(SHEET + ' .pv-notes')
  await page.mouse.move(700, 880)
  await shot('3-purpose-product')
  await shot('6-hero-sheet-in-the-layout')
  await switchButton('Picture').click()
  await sleep(400)
  check(
    "the hero sheet's switch puts its pictures back alone",
    (await page.locator(SHEET + ' .pv-frame').count()) === 0 &&
      (await page.locator(TILES + ' .gp-cand-img img').count()) === 2
  )
  await shot('6-hero-sheet-picture-view')
  console.log('     hero sheet, product well, notes under the header: ' + productNotes)
  unstub()

  // ---- 3c and 6. the editor: the sheet of a Picture layer, in this creative as it is now
  await openEditor(SQUARE(P2))
  await page
    .getByRole('option', { name: /Flat picture/ })
    .first()
    .click()
  const inspectorButton = page.locator('.ed-inspector').getByRole('button', { name: 'Generate a picture', exact: true })
  await inspectorButton.waitFor({ timeout: 10000 })
  await inspectorButton.click()
  await sheetReady()
  await sleep(400)
  check(
    'the choice "Picture" made on the hero sheet is remembered by the editor\'s sheet too (one choice for the browser)',
    (await switchButton('Picture').getAttribute('aria-pressed')) === 'true' &&
      (await page.locator(SHEET + ' .pv-frame').count()) === 0
  )
  await switchButton('In the layout').click()
  await placed()
  const hereAsked = previews.filter((p) => p.method === 'POST')
  const editorStates = await states()
  check(
    "the editor's sheet on a Picture layer shows the switch and draws Current and the candidate in this creative",
    (await switchButton('In the layout').getAttribute('aria-pressed')) === 'true' &&
      editorStates.length === 2 &&
      editorStates.every((s) => s === 'ready') &&
      hereAsked.length >= 2,
    editorStates.join(',') + ' posts ' + hereAsked.length
  )
  const editorCaption = await text(SHEET + ' .pv-notes')
  check(
    'its line says this creative, with the size',
    editorCaption ===
      'In this creative, ' +
        FORMAT.name +
        ' ' +
        FORMAT.width +
        ' × ' +
        FORMAT.height +
        '. Nothing is saved until you use one.',
    editorCaption
  )
  await page.mouse.move(700, 880)
  await shot('3-purpose-picture')
  await shot('6-editor-generate-in-the-layout')
  await switchButton('Picture').click()
  await sleep(400)
  check(
    "the same switch puts the editor's pictures back alone",
    (await page.locator(SHEET + ' .pv-frame').count()) === 0
  )
  await shot('6-editor-generate-picture-view')
  await switchButton('In the layout').click()
  await placed()
  await page
    .locator(SHEET + ' .pv-larger')
    .first()
    .click()
  await page.waitForSelector('.pv-focus', { timeout: 10000 })
  await placed()
  const hereFocus = await text('.pv-focus')
  check(
    'in the editor the larger view offers this creative and the other sizes',
    hereFocus.includes('Use in this creative') &&
      hereFocus.includes('Use for every format') &&
      hereFocus.includes('Other sizes, if used for every format'),
    hereFocus.slice(0, 200)
  )
  await shot('6-editor-larger')
  await page.keyboard.press('Escape')
  await page.waitForSelector('.pv-focus', { state: 'detached', timeout: 5000 })
  const hereBody = previews.find((p) => p.method === 'POST' && p.asset === heroCandidate && p.body)
  // the Backdrop layer of the first product in the editor: the same sheet, a backdrop in this creative only
  await page.keyboard.press('Escape')
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 5000 })

  // ---- 3a. the three purposes together were seen above: backdrop (2), product (3-purpose-product), picture (3-purpose-picture)
  await heroPage(P1, 'backdrop')
  await placed()
  await page.mouse.move(700, 880)
  await shot('3-purpose-backdrop')
  await page.keyboard.press('Escape')

  // ---- the time the studio takes: five previews of each kind, each one new to it
  const fresh = made[0].id
  const ms = { every: [], here: [] }
  const slow = []
  for (const f of frames.slice(0, 5)) {
    const q = new URLSearchParams({
      productId: P1,
      formatId: f.id,
      locale: LOCALE,
      assetId: fresh,
      role: 'backdrop',
      scale: '0.5'
    })
    const t0 = Date.now()
    const res = await fetch(BASE + camp + '/preview/picture.png?' + q)
    const buf = Buffer.from(await res.arrayBuffer())
    slow.push(res.status === 200 && buf.length > 1000)
    ms.every.push(Number(res.headers.get('x-render-ms')))
  }
  for (const f of frames.slice(0, 5)) {
    const doc = await docOf(P2 + '/' + f.id + '/' + LOCALE)
    const layer = doc.layers.find((l) => l.link === 'hero')
    layer.asset = heroCandidate
    const res = await fetch(BASE + camp + '/render/document', {
      method: 'POST',
      headers: requestHeaders('POST', true),
      body: JSON.stringify({ locale: LOCALE, scale: 0.5, document: doc })
    })
    const buf = Buffer.from(await res.arrayBuffer())
    slow.push(res.status === 200 && buf.length > 1000)
    ms.here.push(Number(res.headers.get('x-render-ms')))
  }
  const summary = (xs) =>
    'min ' +
    Math.min(...xs) +
    ' ms, median ' +
    median(xs) +
    ' ms, max ' +
    Math.max(...xs) +
    ' ms (' +
    xs.join(', ') +
    ')'
  check(
    'five previews of the every-format kind and five of the this-creative kind were drawn by the studio',
    slow.length === 10 && slow.every(Boolean)
  )
  console.log('     X-Render-Ms, every format (preview/picture.png, scale 0.5, five sizes): ' + summary(ms.every))
  console.log('     X-Render-Ms, this creative (render/document, scale 0.5, five sizes): ' + summary(ms.here))
  const seen = previews.filter((p) => !Number.isNaN(p.ms))
  console.log("     the page's own previews so far: " + seen.length + ' answers, ' + summary(seen.map((p) => p.ms)))

  // ---- 7. nothing was saved by looking
  const after = await dataNow()
  check(
    "the campaign's revision and file are what they were",
    after.revision === before.revision && after.campaign === before.campaign,
    before.revision + ' -> ' + after.revision
  )
  check(
    'every creative (revision, layers and stamp) is what it was',
    JSON.stringify(after.docs) === JSON.stringify(before.docs),
    before.docs
      .filter((d, i) => d !== after.docs[i])
      .slice(0, 2)
      .join(' | ')
  )
  check(
    'the candidates are still candidates, and no picture was made or lost by looking (' +
      before.assets.length +
      ' pictures)',
    JSON.stringify(after.assets) === JSON.stringify(before.assets),
    after.assets.filter((a) => !before.assets.includes(a)).join(', ')
  )
  check(
    'the studio was asked ' + (previews.length - rendered0) + ' times for a preview and saved nothing',
    previews.length - rendered0 > 10
  )

  // ---- "Use in this creative": the canvas then shows what the preview showed
  await openEditor(SQUARE(P2))
  await page
    .getByRole('option', { name: /Flat picture/ })
    .first()
    .click()
  await page.locator('.ed-inspector').getByRole('button', { name: 'Generate a picture', exact: true }).click()
  await sheetReady()
  await placed()
  const tileAsset = previews.filter((p) => p.method === 'POST' && p.asset === heroCandidate && p.body).pop()
  await page.locator(SHEET).getByRole('button', { name: 'Use in this creative' }).click()
  const anyway = page.getByRole('button', { name: 'Use anyway' })
  if (await anyway.count()) await anyway.click()
  await page.waitForSelector(SHEET, { state: 'detached', timeout: 20000 })
  await waitSaved(page)
  await sleep(800)
  const usedLayer = await heroLayerOf(SQUARE(P2))
  check(
    '"Use in this creative" put the candidate on the layer, as it did before the preview existed',
    usedLayer?.asset === heroCandidate,
    usedLayer?.asset
  )
  const png = await fetch(BASE + camp + '/documents/' + SQUARE(P2) + '/render.png?scale=' + tileAsset.scale)
  const savedPng = Buffer.from(await png.arrayBuffer())
  const same = await samePixels(tileAsset.body, savedPng)
  check(
    'the creative as saved is drawn as the preview drew it (same pixels, scale ' + tileAsset.scale + ')',
    same.same,
    JSON.stringify(same)
  )
  await shot('8-used-in-this-creative')
  // ---- 5. a candidate that cannot be placed: the copy cannot be laid out, so the studio says why; "Try again" draws it once it can
  const okCopy = (await view()).campaign
  const bad = JSON.parse(JSON.stringify(okCopy))
  bad.brief.message = 'W'.repeat(300)
  const broke = await apiAt('PUT', camp, { baseRevision: okCopy.revision, campaign: bad })
  check(
    '(setup) the headline of the copy is one unbreakable word, which cannot be laid out',
    broke.status === 200,
    String(broke.status)
  )
  await heroPage(P1, 'backdrop')
  await until(
    async () =>
      (await page.locator(SHEET + ' .pv-frame[data-state="failed"]').count()) >= 1 &&
      (await page.locator('.pv-frame[data-state="placing"]').count()) === 0,
    60000,
    200
  )
  const failedTiles = await page.locator(SHEET + ' .pv-frame[data-state="failed"]').count()
  const failedText = await text(SHEET + ' .pv-frame[data-state="failed"] .pv-foot')
  check(
    'a tile that cannot be placed says "Not placed: " and the studio\'s reason, and offers "Try again", with the picture alone behind it',
    failedTiles >= 1 &&
      failedText.startsWith('Not placed: ') &&
      failedText.length > 25 &&
      (await page.locator(SHEET + ' .pv-frame[data-state="failed"] .pv-alone img').count()) >= 1 &&
      failedText.endsWith('Try again'),
    failedText.slice(0, 200)
  )
  await page
    .locator(SHEET + ' .gp-cand')
    .nth(1)
    .hover()
  await shot('5-not-placed-try-again')
  const putBack = await apiAt('PUT', camp, {
    baseRevision: (await view()).campaign.revision,
    campaign: { ...okCopy, revision: undefined }
  })
  check('(setup) the headline is put back', putBack.status === 200, String(putBack.status))
  await sleep(500)
  const retry = page
    .locator(SHEET + ' .pv-frame[data-state="failed"]')
    .first()
    .getByRole('button', { name: 'Try again' })
  await retry.click()
  await until(
    async () =>
      (await page
        .locator(SHEET + ' .gp-cand')
        .first()
        .locator('.pv-frame[data-state="ready"]')
        .count()) >= 0 && (await page.locator(SHEET + ' .pv-frame[data-state="failed"]').count()) < failedTiles,
    30000,
    200
  )
  check(
    '"Try again" asks the studio again and the tile becomes the creative',
    (await page.locator(SHEET + ' .pv-frame[data-state="failed"]').count()) === failedTiles - 1 &&
      (await page.locator(SHEET + ' .pv-frame[data-state="ready"] .pv-img').count()) >= 1
  )
  await page.keyboard.press('Escape')

  // ---- 9. a creative that keeps a picture of its own: the every-format preview says so, and does not draw the candidate in it
  const ownKey = P1 + '/' + FIRST.id + '/' + LOCALE
  const ownDoc = await docOf(ownKey)
  const ownLayer = ownDoc.layers.find((l) => l.link === 'backdrop')
  ownLayer.asset = made[0].id
  const ownSaved = await apiAt('PUT', camp + '/documents/' + ownKey, {
    baseRevision: ownDoc.revision,
    document: ownDoc
  })
  const ownNow = (await docOf(ownKey)).layers.find((l) => l.link === 'backdrop')
  check(
    '(setup) the backdrop of the first product in ' + FIRST.name + ' is a picture chosen for that creative alone',
    ownSaved.status === 200 && ownNow.asset === made[0].id && ownNow.overrides.includes('asset'),
    ownSaved.status + ' ' + ownNow.asset + ' ' + ownNow.overrides.join('+')
  )
  const ownAt = previews.length
  await heroPage(P1, 'backdrop')
  await placed()
  const ownTiles = await page.locator(TILES).evaluateAll((els) =>
    els.map((e) => ({
      id: e.getAttribute('data-asset'),
      state: e.querySelector('.pv-frame')?.getAttribute('data-state')
    }))
  )
  const ownFor = (id) => ownTiles.find((t) => t.id === id)
  const ownFoot = await text(SHEET + ' .pv-frame[data-state="own"] .pv-foot')
  check(
    'a candidate that the creative cannot show (it keeps its own picture) is drawn as the creative is, and the tile says "This creative keeps its own picture."',
    ownFor(made[1].id)?.state === 'own' && ownFoot === 'This creative keeps its own picture.',
    JSON.stringify(ownTiles) + ' ' + ownFoot
  )
  check(
    "the candidate that is the creative's own picture is drawn with it, as any other candidate is",
    ownFor(made[0].id)?.state === 'ready',
    JSON.stringify(ownFor(made[0].id))
  )
  const ownAsked = previews.slice(ownAt).filter((p) => p.url.includes('/preview/picture.png') && p.status === 200)
  check(
    'the studio said so itself: its answer for that candidate carries X-Preview-Shows "own", and the one for the creative\'s own picture "candidate"',
    ownAsked.some((p) => p.shows === 'own') && ownAsked.some((p) => p.shows === 'candidate'),
    ownAsked.map((p) => p.shows).join(',')
  )
  await page.mouse.move(700, 880)
  await shot('9-own-picture')
  await page.keyboard.press('Escape')

  // ---- 10. a product sheet where the product has no backdrop (the second product is one flat picture): the plain backdrop the studio makes is
  //         said, and the cut-out is drawn on it. The studio does not keep a product picture without a backdrop, so a flat picture is how this state arises.
  const flat = (await view()).campaign.media[P2]
  check(
    '(setup) the second product is one flat picture: no product picture and no backdrop',
    !!flat.heroAssetId && !flat.productAssetId && !flat.backdropAssetId,
    JSON.stringify(flat)
  )
  const unstubBare = await stubCutoutCandidate(P2)
  const bareAt = previews.length
  await heroPage(P2, 'product')
  await placed()
  const bareStates = await states()
  const bareAsked = previews.slice(bareAt).filter((p) => p.url.includes('role=product'))
  const bareText = await text(SHEET)
  check(
    '(stubbed list) the product sheet of a product with no backdrop says "No backdrop yet: shown on the plain backdrop the studio makes when you use it." and draws the cut-out in the layout, as its only tile (nothing is Current for a flat picture)',
    bareText.includes('No backdrop yet: shown on the plain backdrop the studio makes when you use it.') &&
      bareStates.length === 1 &&
      bareStates.every((s) => s === 'ready') &&
      bareAsked.length >= 1 &&
      bareAsked.every((p) => p.status === 200 && p.shows === 'candidate'),
    bareStates.join(',') + ' ' + bareAsked.map((p) => p.status + ' ' + p.shows).join(',')
  )
  await page.mouse.move(700, 880)
  await shot('10-no-backdrop')
  await switchButton('Picture').click()
  await sleep(300)
  check(
    'on "Picture" the line about the plain backdrop is gone with the layout',
    !(await text(SHEET)).includes('No backdrop yet: shown on the plain backdrop'),
    (await text(SHEET + ' .pv-notes')) || ''
  )
  unstubBare()
  await page.keyboard.press('Escape')
} catch (e) {
  check('the drive ran to its end', false, String(e && e.stack ? e.stack.split('\n').slice(0, 4).join(' | ') : e))
  await page.screenshot({ path: SHOTS + '/preview-failed.png' }).catch(() => undefined)
} finally {
  await browser.close().catch(() => undefined)
  // ---- put everything back: the campaign of its own goes, with every picture made for it
  await apiAt('DELETE', camp)
  const left = [...(await assetIds())].filter((id) => !assetsAtStart.has(id))
  for (const id of left) await apiAt('DELETE', '/api/assets/' + id)
  const gone = [...(await assetIds())].filter((id) => !assetsAtStart.has(id))
  check(
    'the campaign of its own and every picture made for it are gone',
    (await apiAt('GET', camp)).status === 404 && gone.length === 0,
    gone.join(',')
  )
  const diff = snapshotDiff(found, await snapshot())
  check('the seeded campaigns and kits are as they were found', diff.length === 0, diff.slice(0, 3).join(' | '))
  check('no console or page errors', pageErrors.length === 0, pageErrors.slice(0, 3).join(' | '))
  const failed = results.filter((r) => !r).length
  console.log('\n' + (results.length - failed) + ' passed, ' + failed + ' failed')
  process.exit(failed === 0 ? 0 : 1)
}
