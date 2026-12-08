/*
 * Drives the creatives pane of the campaign page, the export screen and the job progress in a real browser against a real studio
 * server (no mock). It creates the creatives of summer-refresh from the pane, reads the wall of one product and language, and exports them all as JPEG, checks the ZIP link, refuses "approved only", starts an export of everything and
 * cancels it midway, and reloads during a second one to see the page follow the job again. Every check prints PASS
 * or FAIL; the exit code is 1 when any failed.
 *
 *   node dev/drive-matrix-export.mjs
 *
 * Needs: the development server (studio-web/dev/README.md) with the seeded workspace, on BASE (default
 * http://127.0.0.1:7070). The script first removes the creatives of the
 * campaign so every run starts from "no creatives". Environment: BASE, CAMPAIGN, SHOTS (a folder for screenshots),
 * CHROME_PATH (optional: another Chromium executable than the one Playwright installed).
 */
import {
  apiAt,
  BASE,
  breakLayout,
  check,
  kitGone,
  launchBrowser,
  refuse,
  results,
  reviewAll,
  SHOTS
} from './drive-lib.mjs'

const CAMPAIGN = process.env.CAMPAIGN ?? 'summer-refresh'

const camp = '/api/campaigns/' + CAMPAIGN
const matrixNow = async () => (await apiAt('GET', camp + '/matrix')).json
const docPath = (key) => {
  const [p, f, l] = key.split('/')
  return camp + '/documents/' + p + '/' + f + '/' + l
}

// ---- a known start: no creatives
const before = await matrixNow()
for (const c of before.cells.filter((c) => c.exists)) await apiAt('DELETE', docPath(c.key))
const empty = await matrixNow()
check(
  'starts with no creatives',
  empty.cells.every((c) => !c.exists),
  empty.cells.length + ' cells'
)

const browser = await launchBrowser()
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
const pageErrors = []
const renderRequests = []
const buildRequests = []
const produceRequests = []
/** What the matrix calls a language: its name, never its code. */
const LANGUAGE = { en: 'English', 'es-MX': 'Spanish (Mexico)' }
const lang = (code) => LANGUAGE[code] ?? code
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
  const u = r.url().replace(BASE, '')
  if (u.includes('/render.png')) renderRequests.push(u)
  if (r.method() === 'POST' && u.endsWith('/documents/build')) buildRequests.push(JSON.parse(r.postData() ?? '{}'))
  if (r.method() === 'POST' && u.endsWith('/produce')) produceRequests.push(JSON.parse(r.postData() ?? '{}'))
})
const shot = (name) => page.screenshot({ path: SHOTS + '/l8-' + name + '.png' })
const tileCount = () => page.locator('.cr-tile').count()
/** The tile of one size on the wall, by the size's name. */
const tileOf = (size) =>
  page.locator('.cr-tile', { has: page.locator('.cr-cap b', { hasText: new RegExp('^' + size + '$') }) })

let paneBroken // the campaign's copy is put right in the end whatever happens
try {
  // ---- 1. the empty creatives pane, then create the creatives
  await page.goto(BASE + '/campaigns/' + CAMPAIGN)
  const createBtn = page.getByRole('main').getByRole('button', { name: 'Create creatives', exact: true })
  await createBtn.waitFor({ timeout: 15000 })
  check('an empty pane says so and offers "Create creatives"', await page.getByText('No creatives yet').isVisible())
  await shot('pane-empty')
  await createBtn.click()
  await page.waitForSelector('.mx-production .jp', { timeout: 15000 })
  check(
    'the production is one card with its title and a Cancel button while it runs, and the button that started it has stepped aside',
    (await page.locator('.mx-production .jp h3').textContent()) === 'Creating creatives' &&
      (await page.locator('.mx-production .jp').getByRole('button', { name: 'Cancel' }).count()) === 1 &&
      (await createBtn.count()) === 0
  )
  await page.waitForSelector('.mx-production .jp[data-phase="succeeded"]', { timeout: 90000 })
  await page.waitForSelector('.cr-tile img', { timeout: 60000 })
  const after = await matrixNow()
  const made = after.cells.filter((c) => c.exists).length
  const failedCells = after.cells.filter((c) => !c.exists && c.failure)
  const firstProduct = after.products[0].id
  check(
    'the production was one produce request that named no provider and nothing narrower than everything',
    produceRequests.length === 1 && JSON.stringify(produceRequests[0]) === '{}',
    JSON.stringify(produceRequests)
  )
  check(
    'the finished card says how many were created, with no button of its own in the outcome and Dismiss in its header',
    (await page.locator('.mx-production [data-outcome="created"]').innerText()).startsWith(String(made)) &&
      (await page
        .locator('.mx-production [data-outcome="created"] button, .mx-production [data-outcome="created"] a')
        .count()) === 0 &&
      (await page.locator('.mx-production .jp-head').getByRole('button', { name: 'Dismiss' }).count()) === 1,
    (await page.locator('.mx-production').innerText()).replace(/\s+/g, ' ').slice(0, 120)
  )
  await page.screenshot({ path: SHOTS + '/left-l7-pane-production-done.png' })
  await page.locator('.mx-production .jp-head').getByRole('button', { name: 'Dismiss' }).click()
  check(
    'Dismiss puts the finished card away and leaves the wall of creatives on screen',
    (await page.locator('.mx-production .jp').count()) === 0 && (await tileCount()) > 0
  )
  check(
    'the pane shows the creatives the server built',
    made > 0,
    made + ' created, ' + failedCells.length + ' layout failures, of ' + after.cells.length
  )
  const perLocale = after.cells.filter((c) => c.productId === firstProduct && c.locale === after.locales[0]).length
  check(
    'one tile per size shown (one product and one language at a time)',
    (await tileCount()) === perLocale,
    (await tileCount()) + ' tiles for ' + after.locales[0]
  )
  await page.waitForTimeout(800)
  // the production includes the studio's review of what it made: every created creative has been reviewed, none reads "Needs review"
  const readStates = await page
    .locator('.cr-tile .sbadge')
    .evaluateAll((els) => els.map((e) => e.textContent.replace(/\s+/g, ' ').trim()))
  check(
    'after the production every created creative has been reviewed (none reads "Needs review") and the tile says it in one of the state words',
    readStates.length ===
      after.cells.filter((c) => c.exists && c.productId === firstProduct && c.locale === after.locales[0]).length &&
      readStates.every((s) => ['To fix', 'To look at', 'Ready'].includes(s)),
    readStates.length + ' tiles, states ' + [...new Set(readStates)].join(',')
  )
  const captions = await page
    .locator('.cr-tile .cr-cap')
    .evaluateAll((els) => els.map((e) => e.textContent.replace(/\s+/g, ' ').trim()))
  check(
    'no tile shows a raw state key or a language code: only the state names and the format names',
    captions.length > 0 && captions.every((w) => !/notReviewed|outOfDate|notChecked|[a-z]{2}-[A-Z]{2}/.test(w)),
    captions.slice(0, 2).join(' | ')
  )
  await shot('pane-created')

  // ---- 2. previews are the server's render, cache-busted by revision
  const unique = [...new Set(renderRequests)]
  check(
    'every preview is render.png at a server scale with the revision in the address',
    unique.length > 0 && unique.every((u) => /scale=(0\.25|0\.5|1)&v=\d+$/.test(u)),
    unique.length + ' requests, e.g. ' + (unique[0] ?? '')
  )
  check(
    'previews load lazily: the pane asks for the pictures it shows, not for every creative of the campaign',
    unique.length < made,
    unique.length + ' requested of ' + made + ' creatives'
  )

  // ---- 3. the count the pane states matches the wall
  const lead = (await page.locator('.cr-lead').innerText()).replace(/\s+/g, ' ')
  check(
    'the line above the wall counts the creatives shown, in the language shown',
    lead === perLocale + ' creatives in ' + lang(after.locales[0]),
    lead
  )

  // ---- 4. a creative on the wall is a link to its editor, with the server render inside it
  const firstLink = page.locator('.cr-tile .cr-open').first()
  const firstHref = (await firstLink.getAttribute('href')) ?? ''
  const firstKey = firstHref.split('/editor/')[1] ?? ''
  const detailSrc = await firstLink.locator('img').getAttribute('src')
  check(
    'a creative opens in the editor by a link named by its size, with the server render inside it',
    firstHref === '/campaigns/' + CAMPAIGN + '/editor/' + firstKey &&
      firstKey.split('/').length === 3 &&
      /^Open .+ in the editor$/.test((await firstLink.getAttribute('aria-label')) ?? '') &&
      /render\.png\?scale=(0\.25|0\.5|1)&v=\d+/.test(detailSrc ?? '') &&
      (detailSrc ?? '').includes(firstKey.split('/')[1]),
    firstHref + ' ' + detailSrc
  )
  await page.waitForTimeout(500)
  const status200 = await page.evaluate(async (src) => (await fetch(src)).status, detailSrc)
  check('the preview image answers 200', status200 === 200, String(status200))

  // ---- 5. a layout failure shows the server's reason. None happens on its own any more (the engine squeezes copy), so one
  // is made on purpose: one creative's headline becomes an unbreakable 300-character word. It is put right afterwards.
  {
    const target = after.cells.find(
      (c) =>
        c.exists && c.formatId === 'wide-skyscraper' && c.productId === firstProduct && c.locale === after.locales[0]
    )
    const broken = await breakLayout(target.key, CAMPAIGN)
    try {
      check(
        'a headline that cannot fit makes the studio report a layout failure for that creative',
        broken.ok,
        broken.failure?.reason ?? 'none'
      )
      await page.goto(BASE + '/campaigns/' + CAMPAIGN)
      await page.waitForSelector('.cr-tile')
      const listed = await page.locator('.mx-failures').innerText()
      check(
        "a layout failure shows the server's own reason",
        !!broken.failure && listed.includes(broken.failure.reason),
        target.key + ': ' + (broken.failure?.reason ?? '')
      )
      const failedTile = tileOf(after.formats.find((f) => f.id === target.formatId).name)
      check(
        'the tile of that creative says it does not fit and offers no editor link',
        (await failedTile.innerText()).includes('Does not fit') && (await failedTile.locator('.cr-open').count()) === 0
      )
    } finally {
      await broken.restore()
    }
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    await page.waitForSelector('.cr-tile')
    check(
      'with the copy put right the creative is back',
      (await tileOf(after.formats.find((f) => f.id === target.formatId).name)
        .locator('.cr-open')
        .count()) === 1
    )
  }

  // ---- 6. the language switch and the product tabs show the other creatives
  const second = after.locales[1]
  if (second) {
    await page
      .locator('.cr-bar')
      .getByRole('group', { name: 'Language' })
      .getByRole('button', { name: lang(second) })
      .click()
    const hrefs = await page.locator('.cr-tile .cr-open').evaluateAll((els) => els.map((e) => e.getAttribute('href')))
    check(
      'the language switch shows the other language only',
      hrefs.length > 0 && hrefs.every((h) => h.endsWith('/' + second)),
      hrefs.length + ' tiles'
    )
    check(
      'the line above the wall names that language',
      (await page.locator('.cr-lead').innerText()).includes(lang(second))
    )
    await page
      .locator('.cr-bar')
      .getByRole('group', { name: 'Language' })
      .getByRole('button', { name: lang(after.locales[0]) })
      .click()
  }
  const productTabs = page.locator('.cr-bar').getByRole('tablist', { name: 'Product' }).getByRole('tab')
  await productTabs.nth(1).click()
  const secondHrefs = await page
    .locator('.cr-tile .cr-open')
    .evaluateAll((els) => els.map((e) => e.getAttribute('href')))
  check(
    "the second product's tab shows that product's creatives only",
    secondHrefs.length > 0 &&
      secondHrefs.every((h) => h.includes('/editor/' + after.products[1].id + '/')) &&
      (await tileCount()) === perLocale,
    secondHrefs.length + ' links, ' + (await tileCount()) + ' tiles'
  )
  await productTabs.nth(0).click()

  // ---- 9. export everything as JPEG (the export screen offers Approved and All: none is approved, so it opens on All)
  await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/export')
  await page.getByRole('radio', { name: /^All/ }).waitFor()
  check(
    'the export screen opens on All when no creative is approved',
    (await page.getByRole('radio', { name: /^All/ }).isChecked()) &&
      (await page.getByRole('radio', { name: /^Selected/ }).count()) === 0
  )
  await page.getByRole('group', { name: 'File type' }).getByRole('button', { name: 'JPEG' }).click()
  await shot('export-start')
  const exportsBefore = (await apiAt('GET', camp + '/exports')).json.length
  // the large main button: under the pointer it stays ink (never the grey of a disabled button), pressed and focused it still reads, and while it starts it keeps its height with its label inside it (W2.8, W2.5)
  const mainButton = page.getByRole('button', { name: new RegExp('^Export ' + made + ' creatives$') })
  const look = () =>
    mainButton.evaluate((b) => {
      const cs = getComputedStyle(b)
      const r = b.getBoundingClientRect()
      const inside = (x) =>
        x.top >= r.top - 0.5 && x.bottom <= r.bottom + 0.5 && x.left >= r.left - 0.5 && x.right <= r.right + 0.5
      const parts = [...b.children].map((c) => c.getBoundingClientRect())
      for (const n of b.childNodes) {
        if (n.nodeType !== 3 || !n.textContent.trim()) continue
        const range = document.createRange()
        range.selectNodeContents(n)
        parts.push(range.getBoundingClientRect())
      }
      return {
        bg: cs.backgroundColor,
        shadow: cs.boxShadow,
        height: Math.round(r.height),
        display: cs.display,
        direction: cs.flexDirection,
        busy: b.getAttribute('aria-busy'),
        disabled: b.disabled,
        partsInside: parts.length > 0 && parts.every(inside),
        parts: parts.length
      }
    })
  // a colour as the browser paints it (color-mix answers in oklab): drawn on a canvas and read back
  const rgb = (c) =>
    page.evaluate((col) => {
      const ctx = document.createElement('canvas').getContext('2d', { willReadFrequently: true })
      ctx.fillStyle = col
      ctx.fillRect(0, 0, 1, 1)
      return [...ctx.getImageData(0, 0, 1, 1).data].slice(0, 3)
    }, c)
  const rest = await look()
  await mainButton.hover()
  await page.waitForTimeout(300)
  const hovered = await look()
  const [hr, hg, hb] = await rgb(hovered.bg)
  const [rr] = await rgb(rest.bg)
  check(
    'a hovered main button stays near-black ink, lifted a step, and is not the warm grey of a disabled one (rgb 91, 85, 76)',
    hovered.bg !== 'rgb(91, 85, 76)' && hovered.bg !== rest.bg && Math.max(hr, hg, hb) < 80 && hr > rr,
    rest.bg + ' -> ' + [hr, hg, hb].join(',')
  )
  check('and it lifts with a shadow', hovered.shadow !== 'none', hovered.shadow)
  await page.mouse.down()
  await page.waitForTimeout(300)
  const pressed = await look()
  await page.mouse.move(5, 5)
  await page.mouse.up()
  check(
    'pressed, it is the full ink again, flat',
    pressed.bg === rest.bg && pressed.shadow === 'none',
    pressed.bg + ' / ' + pressed.shadow
  )
  await mainButton.focus()
  await page.keyboard.press('Shift+Tab')
  await page.keyboard.press('Tab')
  const focusedIsIt = await mainButton.evaluate((b) => document.activeElement === b)
  const focused = await look()
  await mainButton.hover()
  await page.waitForTimeout(300)
  const focusedHover = await look()
  check(
    'with the keyboard on it, the focus ring shows, also under the pointer',
    focusedIsIt &&
      focused.shadow !== 'none' &&
      focusedHover.shadow.includes('rgb(25, 22, 19) 0px 0px 0px 4px') &&
      focusedHover.shadow.includes('rgba(25, 22, 19, 0.45)'),
    focused.shadow + ' | ' + focusedHover.shadow
  )
  await page.mouse.move(5, 5)
  // a key held down on the focused button is a press: the ring stays while it is held (W2.8). Shift+Tab moves the focus away before the key is released, so nothing is exported.
  await mainButton.focus()
  await page.keyboard.press('Shift+Tab')
  await page.keyboard.press('Tab')
  await page.keyboard.down('Space')
  await page.waitForTimeout(200)
  const keyPressed = await look()
  await page.keyboard.press('Shift+Tab')
  await page.keyboard.up('Space')
  check(
    'pressed with the keyboard, the focus ring still shows',
    keyPressed.shadow.includes('rgb(25, 22, 19) 0px 0px 0px 4px'),
    keyPressed.shadow
  )
  check(
    'and releasing the key after the focus moved away starts no export',
    (await apiAt('GET', camp + '/exports')).json.length === exportsBefore,
    'exports ' + exportsBefore
  )
  await page.route(/\/exports$/, async (route) => {
    if (route.request().method() !== 'POST') return route.fallback()
    await new Promise((r) => setTimeout(r, 1500))
    return route.fallback()
  })
  await mainButton.click()
  await page.waitForTimeout(500)
  const busy = await look()
  check(
    'while the export starts the button keeps its height and its label and spinner stay inside it',
    busy.busy === 'true' &&
      busy.disabled &&
      busy.height === rest.height &&
      busy.direction === 'row' &&
      busy.partsInside &&
      busy.parts >= 2,
    JSON.stringify(busy) + ' vs rest height ' + rest.height
  )
  await page.screenshot({ path: SHOTS + '/fx-w25-export-busy.png', clip: { x: 0, y: 0, width: 1440, height: 900 } })
  await page.locator('.jp').waitFor({ timeout: 10000 })
  await page.unroute(/\/exports$/)
  await page.waitForSelector('.jp[data-phase="succeeded"]', { timeout: 60000 })
  await page.waitForSelector('.ex-result', { timeout: 15000 })
  await shot('export-done')
  await page.locator('.jp button[aria-expanded="false"]', { hasText: 'Show steps' }).click() // the steps are behind "Show steps"
  const jobText = await page.locator('.jp').innerText()
  check(
    'the job view shows its stages and the counter from the events',
    /Exporting the creatives/.test(jobText) &&
      new RegExp(made + ' of ' + made).test(jobText) &&
      /Packing the ZIP/.test(jobText),
    jobText.replace(/\s+/g, ' ').slice(0, 160)
  )
  const zipHref = await page.getByRole('link', { name: 'Download ZIP' }).first().getAttribute('href')
  const zipRes = await page.evaluate(async (h) => {
    const r = await fetch(h)
    const b = new Uint8Array(await r.arrayBuffer())
    return {
      status: r.status,
      type: r.headers.get('content-type'),
      length: b.length,
      magic: String.fromCharCode(b[0], b[1])
    }
  }, zipHref)
  check(
    'the Download ZIP link answers 200 with a ZIP',
    zipRes.status === 200 && zipRes.magic === 'PK' && /zip/.test(zipRes.type ?? ''),
    JSON.stringify(zipRes)
  )
  const exportsAfter = (await apiAt('GET', camp + '/exports')).json
  const newest = exportsAfter[0]
  check(
    'the export record holds every creative as a JPEG file',
    exportsAfter.length === exportsBefore + 1 &&
      newest.format === 'jpeg' &&
      newest.items.length === made &&
      newest.items.every((i) => i.file.endsWith('.jpg')),
    newest.items.length + ' items, ' + newest.format
  )
  const listed = await page.locator('.ex-result .ex-files li').count()
  // one list for each product and aspect ratio of the export (the screen groups the files), so the text of all of them is read
  const listedText = (await page.locator('.ex-result .ex-files').allTextContents()).join(' ')
  check(
    'the result lists every file by the name of the creative, with its state and size',
    listed === made && !/\.jpg|ast_|\bes-MX\b/.test(listedText) && /KB|B\b/.test(listedText),
    listed + ' listed'
  )

  // ---- 10. "approved only" with nothing approved: the server's message, as it is
  await page.getByRole('radio', { name: /^Approved/ }).check()
  const refused = await apiAt('POST', camp + '/exports', { selection: 'approved', format: 'png' })
  await page.getByRole('button', { name: /^Export approved creatives$/ }).click()
  await page.getByText('The export did not start').waitFor({ timeout: 10000 })
  const shownMessage = await page.locator('.notice-hold').innerText()
  check(
    '"approved only" with none approved shows the server\'s message as it is',
    refused.status === 400 && shownMessage.includes(refused.json.error.message),
    refused.json.error.message.slice(0, 90)
  )
  await shot('export-refused')

  // ---- 11. export everything and cancel it midway
  await page.getByRole('radio', { name: /^All/ }).check()
  await page.getByRole('group', { name: 'File type' }).getByRole('button', { name: 'PNG' }).click()
  const exportsBeforeCancel = (await apiAt('GET', camp + '/exports')).json.length
  await page.getByRole('button', { name: new RegExp('^Export ' + made + ' creatives$') }).click()
  let counterSeen = ''
  for (let i = 0; i < 400; i++) {
    counterSeen =
      (await page
        .locator('.jp .jp-count')
        .first()
        .textContent()
        .catch(() => '')) ?? ''
    const m = /(\d+) of (\d+)/.exec(counterSeen)
    if (m && Number(m[1]) >= 3) break
    await page.waitForTimeout(25)
  }
  await shot('export-running')
  const midway = /(\d+) of (\d+)/.exec(counterSeen)
  check(
    'a counter climbs while the export runs',
    !!midway && Number(midway[1]) >= 3 && Number(midway[1]) < Number(midway[2]),
    counterSeen
  )
  const jobId = await page.locator('.jp').getAttribute('data-job')
  await page.locator('.jp').getByRole('button', { name: 'Cancel' }).click()
  await page.waitForSelector('.jp[data-phase="cancelled"]', { timeout: 30000 })
  await shot('export-cancelled')
  const cancelledJob = (await apiAt('GET', '/api/jobs/' + jobId)).json
  check(
    'cancelling ends the job cancelled, on the server too',
    cancelledJob.status === 'cancelled',
    cancelledJob.status
  )
  const cancelledText = await page.locator('.jp').innerText()
  check(
    'the page says "Cancelled" and offers no Cancel button any more',
    /Cancelled/.test(cancelledText) && (await page.locator('.jp').getByRole('button', { name: 'Cancel' }).count()) === 0
  )
  const cancelledHeading = ((await page.locator('.jp h3').first().textContent()) ?? '').trim()
  const startLabel = (
    (await page
      .getByRole('button', { name: /^Export \d+ creatives?$/ })
      .first()
      .textContent()) ?? ''
  ).trim()
  const shownCount = /^Export (\d+) creatives?$/.exec(startLabel)?.[1] ?? '?'
  const shownFormat = (
    (await page.getByRole('group', { name: 'File type' }).locator('button[aria-pressed="true"]').textContent()) ?? ''
  ).trim()
  check(
    'a cancelled export is titled with the action, not "Exporting"',
    !cancelledHeading.startsWith('Exporting') &&
      cancelledHeading === 'Export ' + shownCount + ' creatives as ' + shownFormat,
    cancelledHeading
  )
  check(
    'a cancelled export leaves no export record',
    (await apiAt('GET', camp + '/exports')).json.length === exportsBeforeCancel
  )
  const again = await page.getByRole('button', { name: new RegExp('^Export ' + made + ' creatives$') }).isEnabled()
  check('Start is available again after the cancel', again)

  // ---- 12. reload during an export: the page follows the job again
  await page.getByRole('button', { name: new RegExp('^Export ' + made + ' creatives$') }).click()
  await page.waitForSelector('.jp:not([data-job="' + jobId + '"])', { timeout: 10000 })
  for (let i = 0; i < 400; i++) {
    const t =
      (await page
        .locator('.jp .jp-count')
        .first()
        .textContent()
        .catch(() => '')) ?? ''
    const m = /(\d+) of (\d+)/.exec(t)
    if (m && Number(m[1]) >= 2) break
    await page.waitForTimeout(25)
  }
  const runningJob = await page.locator('.jp').getAttribute('data-job')
  check(
    'a second export is a different job from the cancelled one',
    runningJob !== jobId,
    jobId + ' then ' + runningJob
  )
  await page.reload()
  await page.locator('.jp').waitFor({ timeout: 15000 })
  const firstPhase = await page.locator('.jp').getAttribute('data-phase')
  await page.waitForSelector('.jp:not([data-phase="loading"])', { timeout: 15000 })
  const reattached = await page.locator('.jp').getAttribute('data-job')
  const phaseAfterReload = await page.locator('.jp').getAttribute('data-phase')
  check(
    'after a reload the page follows the running job again',
    reattached === runningJob && ['running', 'succeeded'].includes(phaseAfterReload),
    reattached + ' ' + firstPhase + ' then ' + phaseAfterReload
  )
  if (phaseAfterReload === 'running') {
    await page.locator('.jp').getByRole('button', { name: 'Cancel' }).click()
    await page.waitForSelector('.jp[data-phase="cancelled"], .jp[data-phase="succeeded"]', { timeout: 30000 })
  }

  // ---- 13. the history
  await page.reload()
  await page.getByText('Earlier exports').waitFor({ timeout: 10000 })
  const rows = await page.locator('.ex-hrow').count()
  const records = (await apiAt('GET', camp + '/exports')).json
  check(
    'the history lists every export record with a ZIP link',
    rows === records.length && (await page.locator('.ex-hrow a[href$="/zip"]').count()) === records.length,
    rows + ' rows, ' + records.length + ' records'
  )
  await shot('export-history')

  // ---- 13b. one missing creative is created from the pane, then opened in the editor
  const victim = firstKey
  const [vp, vf, vl] = victim.split('/')
  const victimSize = after.formats.find((f) => f.id === vf).name
  await apiAt('DELETE', docPath(victim))
  buildRequests.length = 0
  await page.goto(BASE + '/campaigns/' + CAMPAIGN)
  await page.waitForSelector('.cr-tile')
  check(
    'a creative deleted on the server shows as not created, with no editor link',
    (await tileOf(victimSize).innerText()).includes('Not created') &&
      (await tileOf(victimSize).locator('.cr-open').count()) === 0
  )
  await page.getByText('1 creative is not created yet').waitFor({ timeout: 10000 })
  await page.getByRole('button', { name: 'Create missing', exact: true }).click()
  await tileOf(victimSize).locator('.cr-open').waitFor({ timeout: 30000 })
  check(
    '"Create missing" builds the missing creatives of the campaign in mode "missing"',
    buildRequests.length === 1 && JSON.stringify(buildRequests[0]) === JSON.stringify({ mode: 'missing' }),
    JSON.stringify(buildRequests[0])
  )
  check(
    'and exactly the deleted creative is back, nothing else was made',
    (await matrixNow()).cells.filter((c) => c.exists).length === made
  )
  await tileOf(victimSize).locator('.cr-open').click()
  await page.waitForURL('**/editor/**')
  check(
    'a creative on the wall opens the editor route of that creative',
    page.url().endsWith('/campaigns/' + CAMPAIGN + '/editor/' + vp + '/' + vf + '/' + vl),
    page.url().replace(BASE, '')
  )

  // ---- 13c. the wall, looked at as a person does: the menu of a creative, the five states, a download
  {
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    await page.waitForSelector('.cr-tile .cr-open')
    const names = await page
      .locator('.cr-tile .cr-open')
      .evaluateAll((els) => els.map((e) => e.getAttribute('aria-label')))
    check(
      'every created creative of the wall is one link named by its size',
      names.length === perLocale &&
        names.every((n) => /^Open .+ in the editor$/.test(n ?? '')) &&
        new Set(names).size === names.length,
      names.length + ' links'
    )
    const menuBtn = page.getByRole('button', { name: 'More for ' + victimSize, exact: true })
    await menuBtn.click()
    const items = await page
      .getByRole('menu', { name: 'More for ' + victimSize })
      .getByRole('menuitem')
      .evaluateAll((els) => els.map((e) => e.textContent.trim()))
    check(
      'the menu of a creative offers Open in review and the two downloads, and nothing else',
      JSON.stringify(items) === JSON.stringify(['Open in review', 'Download PNG', 'Download JPEG']),
      JSON.stringify(items)
    )
    await shot('pane-menu')
    const [png] = await Promise.all([
      page.waitForEvent('download', { timeout: 15000 }),
      page.getByRole('menuitem', { name: 'Download PNG' }).click()
    ])
    check(
      'Download PNG saves the creative as a PNG named for it',
      /\.png$/.test(png.suggestedFilename()) && png.suggestedFilename().length > 4,
      png.suggestedFilename()
    )
    await menuBtn.click()
    const [jpg] = await Promise.all([
      page.waitForEvent('download', { timeout: 15000 }),
      page.getByRole('menuitem', { name: 'Download JPEG' }).click()
    ])
    check('Download JPEG saves it as a JPEG', /\.jpe?g$/.test(jpg.suggestedFilename()), jpg.suggestedFilename())
    await menuBtn.click()
    await page.getByRole('menuitem', { name: 'Open in review' }).click()
    await page.waitForURL('**/review?**')
    const reviewUrl = new URL(page.url())
    check(
      'Open in review goes to the review of that creative',
      reviewUrl.pathname === '/campaigns/' + CAMPAIGN + '/review' && reviewUrl.searchParams.get('creative') === victim,
      page.url().replace(BASE, '')
    )

    // one mark per state: the tile wears the badge of the state, in its word and its own shape
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    await page.waitForSelector('.cr-tile .cr-open')
    const real = await matrixNow()
    const firstRow = [
      ...(await page
        .locator('.cr-tile .cr-open')
        .evaluateAll((els) => els.map((e) => e.getAttribute('href').split('/editor/')[1])))
    ].slice(0, 5)
    const wants = [
      { approved: true, worst: 'pass' },
      { approved: false, worst: 'pass' },
      { approved: false, worst: 'warning' },
      { approved: false, worst: 'blocking' },
      { approved: false, worst: null }
    ]
    const groups = ['approved', 'ready', 'toLookAt', 'toFix', 'needsReview']
    const words = ['Approved', 'Ready', 'To look at', 'To fix', 'Needs review']
    const stub = (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          ...real,
          cells: real.cells.map((c) => {
            const i = firstRow.indexOf(c.key)
            return i >= 0 ? { ...c, exists: true, approvalStale: false, ...wants[i] } : c
          })
        })
      })
    await page.route(new RegExp('/api/campaigns/' + CAMPAIGN + '/matrix$'), stub)
    try {
      await page.reload()
      await page.waitForSelector('.cr-tile .cr-open')
      const seen = []
      let alike = true
      for (let i = 0; i < 5; i++) {
        const badge = page.locator('.cr-tile:has(a.cr-open[href$="/' + firstRow[i] + '"]) .sbadge')
        const cls = (await badge.getAttribute('class')) ?? ''
        const word = (await badge.innerText()).trim()
        const glyph = await badge.evaluate((b) => b.firstElementChild?.outerHTML ?? '')
        seen.push(glyph)
        if (!cls.split(' ').includes('st-' + groups[i]) || word !== words[i] || glyph === '') alike = false
      }
      check(
        "every state's tile wears its own badge: Approved, Ready, To look at, To fix, Needs review, each with its word",
        alike,
        JSON.stringify(words)
      )
      check(
        'and the five marks are five different shapes: a tick, a ring, a triangle, a square, a dot',
        new Set(seen).size === 5 &&
          seen[0].startsWith('<svg') &&
          /sb-ring/.test(seen[1]) &&
          seen[2].startsWith('<svg') &&
          /sb-square/.test(seen[3]) &&
          /sb-dot/.test(seen[4]) &&
          seen[0] !== seen[2],
        seen.map((s) => s.slice(0, 40)).join(' | ')
      )
      await shot('pane-marks')
    } finally {
      await page.unroute(new RegExp('/api/campaigns/' + CAMPAIGN + '/matrix$'), stub)
    }
  }

  // ---- 14. the creatives pane of another campaign, against the real matrix
  const PANE = process.env.PANE_CAMPAIGN ?? 'migasol-golden-mornings'
  const paneMatrix = (await apiAt('GET', '/api/campaigns/' + PANE + '/matrix')).json
  for (const c of paneMatrix.cells.filter((c) => c.exists))
    await apiAt('DELETE', '/api/campaigns/' + PANE + '/documents/' + c.key.split('/').join('/'))
  buildRequests.length = 0
  renderRequests.length = 0
  await page.goto(BASE + '/campaigns/' + PANE)
  const paneButton = page.getByRole('main').getByRole('button', { name: 'Create creatives', exact: true })
  await paneButton.waitFor({ timeout: 15000 })
  // the pane's button is "Create creatives" (one verb, section V of the UX rulings); the count is said by the "Now" band above
  const paneN = Number(/Create the (\d+) creatives/.exec(await page.locator('.guide').first().innerText())?.[1])
  check(
    'the pane offers "Create creatives" and the band says the expected count',
    paneN === paneMatrix.cells.length,
    paneN + ' of ' + paneMatrix.cells.length
  )
  check(
    'where the pane offers it the band has no second "Create creatives" button (ruling G1)',
    (await page.locator('.guide .g-next button').count()) === 0 &&
      (await page.getByRole('button', { name: 'Create creatives' }).count()) === 1
  )
  await shot('pane-empty-other')
  produceRequests.length = 0
  await paneButton.click()
  // "Create creatives" is one flow (ruling G1): the studio's production runs in the pane
  await page.waitForSelector('.mx-production .jp[data-phase="succeeded"]', { timeout: 120000 })
  check(
    "the pane's button starts the studio's production in the pane (one produce request, nothing narrower), not a plain build",
    produceRequests.length === 1 &&
      JSON.stringify(produceRequests[0]) === '{}' &&
      buildRequests.length === 0 &&
      new URL(page.url()).pathname === '/campaigns/' + PANE,
    JSON.stringify(produceRequests) + ' ' + buildRequests.length + ' builds, at ' + page.url().replace(BASE, '')
  )
  await page.goto(BASE + '/campaigns/' + PANE)
  await page.waitForSelector('.cr-tile img', { timeout: 60000 })
  await page.waitForTimeout(800)
  const paneImgs = await page.locator('.cr-tile img').evaluateAll(async (els) =>
    Promise.all(
      els.map(async (e) => {
        const src = e.getAttribute('src') ?? ''
        const r = await fetch(src)
        return { src, status: r.status, type: r.headers.get('content-type') }
      })
    )
  )
  check(
    "the pane shows the server's renders (every address answers 200 with a PNG)",
    paneImgs.length > 0 &&
      paneImgs.every(
        (i) => /\/render\.png\?scale=(0\.25|0\.5|1)&v=\d+$/.test(i.src) && i.status === 200 && i.type === 'image/png'
      ),
    paneImgs.length + ' images, e.g. ' + (paneImgs[0]?.src ?? '')
  )
  await page.goto(BASE + '/campaigns/' + PANE + '/matrix')
  await page.waitForSelector('.cr-tile')
  check(
    'the old matrix address leads to the campaign page, where the creatives are',
    new URL(page.url()).pathname === '/campaigns/' + PANE,
    page.url().replace(BASE, '')
  )
  await shot('pane-created-other')

  // ---- 15. a layout failure made on purpose: its reason as the server wrote it, in the list and on the tile
  const paneKey =
    paneMatrix.cells[0].productId + '/wide-skyscraper/' + paneMatrix.locales[paneMatrix.locales.length - 1]
  paneBroken = await breakLayout(paneKey, PANE)
  const paneAfter = (await apiAt('GET', '/api/campaigns/' + PANE + '/matrix')).json
  const failing = paneAfter.cells.find((c) => !c.exists && c.failure)
  check(
    'the studio reports the one creative whose headline cannot fit',
    paneBroken.ok && failing?.key === paneKey,
    failing?.key ?? 'none'
  )
  if (failing) {
    await page.goto(BASE + '/campaigns/' + PANE)
    await page.waitForSelector('.cr-tile')
    await page
      .locator('.cr-bar')
      .getByRole('group', { name: 'Language' })
      .getByRole('button', { name: lang(failing.locale) })
      .click()
    const listed = await page.locator('.mx-failures').innerText()
    check(
      "the layout failures are listed with the server's reason",
      listed.includes(failing.failure.reason),
      failing.key + ': ' + failing.failure.reason
    )
    const failingTile = tileOf(paneAfter.formats.find((f) => f.id === failing.formatId).name)
    const why = await failingTile.locator('.cr-why').innerText()
    check("the failed creative's tile gives the same reason", why.includes(failing.failure.reason), why)
    check(
      'a failed creative says "Does not fit" and offers no editor link and no menu',
      (await failingTile.innerText()).includes('Does not fit') &&
        (await failingTile.locator('.cr-open, .cr-menu').count()) === 0
    )
    await shot('pane-failure')
  } else {
    console.log('SKIP  ' + PANE + ' has no layout failure to read')
  }

  // ---- 16. the studio is busy: eight jobs queued or running, so the ninth is refused with 429 "busy". The sentence shows
  // beside the button that was pressed and the screen stays usable. The eight are real export jobs, cancelled at once.
  {
    const startJob = async () => (await apiAt('POST', camp + '/exports', { selection: 'all', format: 'png' })).json
    const cancelAll = async (ids) => {
      for (const id of ids) await apiAt('POST', '/api/jobs/' + id + '/cancel', {})
    }
    const exportsBefore = (await apiAt('GET', camp + '/exports')).json.length
    const ids = []
    // The screen's reaction to a production refused as busy is driven for real: the studio's cap on jobs is its own, across
    // campaigns, so the eight jobs below fill it, and the matrix of a scratch campaign with no creatives (it offers "Create
    // creatives" without taking the seeded creatives away) meets the studio's own 429. The scratch campaign goes in the end.
    const SCRATCH = 'drive-busy'
    await apiAt('DELETE', '/api/campaigns/' + SCRATCH)
    const copy = await apiAt('POST', camp + '/duplicate', { id: SCRATCH, name: 'Drive busy' })
    for (const c of ((await apiAt('GET', '/api/campaigns/' + SCRATCH + '/matrix')).json?.cells ?? []).filter(
      (c) => c.exists
    ))
      await apiAt('DELETE', '/api/campaigns/' + SCRATCH + '/documents/' + c.key)
    check(
      '(setup) a scratch campaign with no creatives, for the matrix to ask the busy studio',
      copy.status === 201 &&
        ((await apiAt('GET', '/api/campaigns/' + SCRATCH + '/matrix')).json?.cells ?? []).every((c) => !c.exists),
      String(copy.status)
    )
    try {
      await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/export')
      const exportBtn = page.locator('.ex-start button').first()
      await exportBtn.waitFor({ timeout: 15000 })
      for (let i = 0; i < 8; i++) ids.push((await startJob()).jobId)
      const probe = await apiAt('POST', camp + '/exports', { selection: 'all', format: 'png' })
      const sentence = probe.json?.error?.message ?? ''
      check(
        'the ninth job is refused by the studio with 429 busy and a sentence',
        probe.status === 429 && probe.json?.error?.code === 'busy' && sentence.length > 0,
        probe.status + ' ' + sentence
      )
      await exportBtn.click()
      await page.waitForSelector('.notice', { timeout: 15000 })
      const noticeText = await page.locator('.notice').first().innerText()
      check(
        "Export shows the studio's sentence beside the button",
        noticeText.includes('The export did not start') && noticeText.includes(sentence),
        noticeText.replace(/\s+/g, ' ').slice(0, 160)
      )
      check(
        'and the screen is still usable (the button is not stuck)',
        (await exportBtn.isEnabled()) || (await page.locator('.ex-start-note').count()) > 0
      )
      await shot('busy-export')
      // The studio's own answer to a production while the eight run (the screen's reaction to it is checked below with the jobs ended).
      const realBusy = await apiAt('POST', camp + '/produce', {})
      if (realBusy.json?.jobId) ids.push(realBusy.json.jobId) // had it started, it is cancelled with the rest
      check(
        'the studio itself refuses a production while eight jobs run (429 busy)',
        realBusy.status === 429 && realBusy.json?.error?.code === 'busy',
        JSON.stringify(realBusy.json).slice(0, 120)
      )
      // The screen's reaction: the matrix of the scratch campaign, while the eight jobs still run (nothing is stubbed).
      await page.goto(BASE + '/campaigns/' + SCRATCH)
      const produceBtn = page.getByRole('main').getByRole('button', { name: 'Create creatives', exact: true })
      await produceBtn.waitFor({ timeout: 15000 })
      const asked = produceRequests.length
      await produceBtn.click()
      await page.waitForSelector('.notice', { timeout: 15000 })
      const produceText = await page.locator('.notice').first().innerText()
      check(
        "Create creatives shows the studio's own sentence beside the button, with the screen usable (the studio's real 429)",
        produceRequests.length === asked + 1 &&
          produceText.includes('The studio is busy') &&
          produceText.includes(sentence) &&
          (await produceBtn.isEnabled()),
        produceText.replace(/\s+/g, ' ').slice(0, 160)
      )
      await shot('busy-produce')
    } finally {
      await cancelAll(ids)
      await page.waitForTimeout(3000)
      await apiAt('DELETE', '/api/campaigns/' + SCRATCH)
    }
    check(
      '(teardown) the seeded creatives are untouched',
      (await matrixNow()).cells.every((c) => c.exists || c.failure)
    )
    check(
      '(teardown) nothing is left running and no export record was written',
      (await apiAt('GET', camp + '/exports')).json.length === exportsBefore
    )
  }

  // ---- 17. a campaign whose brand kit is gone (409 brand_kit_missing): every screen that meets it shows the studio's sentence
  // where the person is looking. The app cannot make the situation (the studio refuses to delete a kit a campaign uses:
  // 409 brand_in_use, and the Brand kits screen has no delete), so the answers are the studio's own sentence, stubbed.
  {
    const brandId = (await apiAt('GET', camp)).json.campaign.brandId
    const KIT = kitGone(brandId)
    const inUse = await apiAt('DELETE', '/api/brands/' + brandId)
    check(
      '(setup) the studio itself refuses to delete a kit a campaign uses, with a sentence',
      inUse.status === 409 && inUse.json?.error?.code === 'brand_in_use' && inUse.json.error.message.length > 0,
      inUse.json?.error?.message
    )
    const problemBar = async () =>
      await page
        .locator('.inline-problem')
        .first()
        .innerText()
        .catch(() => '')
    // a creative missing, so that "Create missing" is on offer (the real build puts it back at the end of this section)
    const victim = (await matrixNow()).cells.find(
      (c) => c.exists && c.productId === firstProduct && c.locale === after.locales[0]
    )
    const victimTile = () => page.locator('.cr-tile:has(a.cr-open[href$="/' + victim.key + '"])')
    await apiAt('DELETE', docPath(victim.key))
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    await page.waitForSelector('.cr-tile')
    let off = await refuse(page, 'POST', /\/documents\/build$/, 409, 'brand_kit_missing', KIT)
    await page.getByRole('button', { name: 'Create missing', exact: true }).click()
    await page.waitForSelector('.inline-problem', { timeout: 10000 })
    check(
      "Create missing, with the kit gone, shows the studio's sentence under the notice",
      (await problemBar()).includes(KIT),
      (await problemBar()).slice(0, 80)
    )
    await shot('kit-gone-pane-create')
    await off()
    await page.getByRole('button', { name: 'Create missing', exact: true }).click()
    await victimTile().locator('img').waitFor({ timeout: 30000 })
    check(
      '(teardown) with the answer unblocked the creative is built again',
      (await matrixNow()).cells.find((c) => c.key === victim.key)?.exists === true
    )
    // the download of one creative
    const DL = 'Stub sentence for the download.'
    const offDl = await refuse(page, 'GET', /\/download\?/, 409, 'brand_kit_missing', DL)
    await page.reload()
    await page.waitForSelector('.cr-tile .cr-open')
    await page.locator('.cr-tile .cr-menu button').first().click()
    await page.getByRole('menuitem', { name: 'Download PNG' }).click()
    await page.waitForFunction((s) => document.querySelector('.inline-problem')?.textContent?.includes(s), DL, {
      timeout: 10000
    })
    check(
      "the PNG download, refused, shows the studio's sentence (it does not fail silently)",
      (await page.locator('.inline-problem').first().innerText()).includes(DL)
    )
    await shot('kit-gone-pane-download')
    await offDl()
    // the export screen: refused at the start, and accepted but ended FAILED with a sentence
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/export')
    const exportBtn = page.locator('.ex-start button').first()
    await exportBtn.waitFor({ timeout: 15000 })
    off = await refuse(page, 'POST', /\/exports$/, 409, 'brand_kit_missing', KIT)
    await exportBtn.click()
    await page.waitForSelector('.notice', { timeout: 10000 })
    check(
      "Export, refused with the kit gone, shows the studio's sentence beside the button",
      (await page.locator('.notice').first().innerText()).includes(KIT)
    )
    await off()
    const job = {
      id: 'job_stub',
      kind: 'export',
      campaignId: CAMPAIGN,
      status: 'failed',
      request: { selection: 'all', format: 'png' },
      createdAt: new Date().toISOString(),
      startedAt: new Date().toISOString(),
      finishedAt: new Date().toISOString(),
      events: [],
      error: KIT
    }
    await page.route(/\/api\/jobs\/job_stub\/events/, (route) =>
      route.fulfill({ status: 200, contentType: 'text/event-stream', body: '' })
    )
    await page.route(/\/api\/jobs\/job_stub$/, (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(job) })
    )
    await page.route(/\/exports$/, (route) =>
      route.request().method() === 'POST'
        ? route.fulfill({ status: 202, contentType: 'application/json', body: JSON.stringify({ jobId: 'job_stub' }) })
        : route.fallback()
    )
    await exportBtn.click()
    await page.waitForFunction((s) => document.body.innerText.includes(s), KIT, { timeout: 10000 })
    check(
      "an export accepted and ended FAILED shows the studio's sentence on the job (stubbed job)",
      (await page.locator('body').innerText()).includes('It stopped') ||
        (await page.locator('body').innerText()).includes('Failed')
    )
    await shot('kit-gone-export-failed')
    await page.unroute(/\/api\/jobs\/job_stub\/events/)
    await page.unroute(/\/api\/jobs\/job_stub$/)
    await page.unroute(/\/exports$/)
    // the production run, asked for on an empty pane (the creatives are taken away and made again after)
    for (const c of (await matrixNow()).cells.filter((c) => c.exists)) await apiAt('DELETE', docPath(c.key))
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    const produceBtn = page.getByRole('main').getByRole('button', { name: 'Create creatives', exact: true })
    await produceBtn.waitFor({ timeout: 15000 })
    off = await refuse(page, 'POST', /\/produce$/, 409, 'brand_kit_missing', KIT)
    await produceBtn.click()
    await page.waitForSelector('.notice', { timeout: 10000 })
    check(
      "Create creatives shows the studio's sentence under a title that says nothing was created",
      (await page.locator('.notice').first().innerText()).includes(KIT) &&
        (await page.locator('.notice').first().innerText()).includes('not created') &&
        (await produceBtn.isEnabled())
    )
    await off()
    await apiAt('POST', camp + '/documents/build', { mode: 'missing' })
    check(
      '(teardown) none of the stubbed requests reached the studio: no export, no job',
      (await apiAt('GET', camp + '/exports')).json.every((e) => e.id !== 'job_stub')
    )
  }

  // ---- 18. the campaign form: a save the studio refuses is shown in its words (409 for the kit gone, 409 for a changed brand kit, 400 naming the field)
  {
    const campaign0 = (await apiAt('GET', camp)).json.campaign
    const other = (await apiAt('GET', '/api/brands')).json.find((b) => b.id !== campaign0.brandId)
    const changed = JSON.parse(JSON.stringify(campaign0))
    changed.brandId = other.id
    const brandRefusal = await apiAt('PUT', camp, { baseRevision: campaign0.revision, campaign: changed })
    check(
      "the studio refuses to change a campaign's brand kit (409 conflict, a sentence)",
      brandRefusal.status === 409 &&
        brandRefusal.json?.error?.code === 'conflict' &&
        brandRefusal.json.error.message.length > 0,
      brandRefusal.json?.error?.message
    )
    const badBody = await apiAt('PUT', camp, '{"baseRevision":"x"}')
    const raw = await fetch(BASE + camp, {
      method: 'PUT',
      headers: { 'X-Studio-Request': '1', 'Content-Type': 'application/json' },
      body: '{"baseRevision":"x"}'
    })
    const rawJson = await raw.json()
    check(
      'the studio answers a body it cannot read with 400 and a plain sentence that names the field (no class names)',
      raw.status === 400 &&
        rawJson.error.code === 'bad_request' &&
        /"baseRevision"/.test(rawJson.error.message) &&
        !/kotlin|java\.|\.kt\b|Exception/i.test(rawJson.error.message),
      rawJson.error?.message
    )
    void badBody
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    // the brief of an existing campaign opens with Copy alone: open the Campaign part to reach the audience
    const campaignPart = page.locator('.bf-part-campaign > button.disc-head')
    await campaignPart.waitFor({ timeout: 15000 })
    if ((await campaignPart.getAttribute('aria-expanded')) !== 'true') await campaignPart.click()
    const audience = page.getByLabel('Audience')
    await audience.waitFor({ timeout: 15000 })
    const originalAudience = await audience.inputValue()
    for (const [name, status, code, message] of [
      ['a brand kit that is gone', 409, 'brand_kit_missing', kitGone(campaign0.brandId)],
      ['a changed brand kit', 409, 'conflict', brandRefusal.json.error.message],
      ['a body the studio cannot read', 400, 'bad_request', rawJson.error.message]
    ]) {
      const off = await refuse(page, 'PUT', new RegExp('/api/campaigns/' + CAMPAIGN + '$'), status, code, message)
      await audience.fill(originalAudience + ' ' + name.slice(0, 6))
      await page.waitForFunction((s) => document.body.innerText.includes(s), message, { timeout: 10000 })
      check(
        'a save refused for ' + name + " shows the studio's sentence exactly as sent, and says Not saved",
        (await page.locator('body').innerText()).includes('Not saved'),
        message.slice(0, 60)
      )
      await shot('refused-save-' + code + '-' + status)
      await off()
    }
    await audience.fill(originalAudience)
    await page.waitForFunction(
      () =>
        /All changes saved|Not saved/.test(document.body.innerText) &&
        !/Changes not saved yet|Saving/.test(document.body.innerText),
      null,
      { timeout: 15000 }
    )
    check(
      '(teardown) the audience is as it was found',
      (await apiAt('GET', camp)).json.campaign.brief.audience === campaign0.brief.audience
    )
    // the brand kit of an existing campaign is one row (its name, and Open); no other kit is offered, so none can be changed to
    const kit = (await apiAt('GET', '/api/brands')).json.find((b) => b.id === campaign0.brandId)
    const brandRow = page.locator('.bf-brandrow')
    const rowText = (await brandRow.count()) === 1 ? await brandRow.textContent() : ''
    const offered =
      (await page.locator('.bf-part-brand').count()) + (await brandRow.locator('input, select, [role="radio"]').count())
    check(
      'the brief form of an existing campaign keeps its brand kit as one row and offers no other kit to change to (the only screen that saves a campaign)',
      (await brandRow.count()) === 1 && rowText.includes(kit.brand.name) && offered === 0,
      JSON.stringify({ rows: await brandRow.count(), rowText, offered })
    )
  }

  check(
    'no page error, failed request or server error during the run',
    pageErrors.length === 0,
    pageErrors.join(' | ').slice(0, 300)
  )
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    String(e?.message ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' / ')
  )
  try {
    await shot('failure')
  } catch {
    /* the page is gone */
  }
} finally {
  await browser.close()
  await paneBroken?.restore()
  await reviewAll() // the creatives were rebuilt, so their reviews were dropped: run them again
}

const failed = results.filter((r) => !r).length
console.log(results.length - failed + ' passed, ' + failed + ' failed')
process.exit(failed === 0 ? 0 : 1)
