/*
 * Drives the creative review, the approvals, the review inside the editor, the matrix's review actions and the guide
 * strip in a real browser against a real studio server (no mock). On migasol-golden-mornings it:
 *   - reviews every creative and checks the segmented control adds up to the 60 creatives and to the server's own counts;
 *   - edits a creative through the API so that a legal check blocks it, and watches it read "Changed since the review",
 *     then "To fix" after "Review again", with the footer offering the layer to edit (and no Approve), and the editor landing on that layer;
 *   - looks for an Approve on the blocked creative (there is none, and no approval request is sent);
 *   - puts it right in the editor (the review panel selects the layer, the headline is retyped), reviews again, approves
 *     it, and watches the matrix cell and the guide strip follow;
 *   - approves "all ready" and checks exactly the ready ones were approved;
 *   - exports "Approved" and compares the ZIP's files with the approved set;
 *   - removes one approval, and checks a creative that changed under an open review is refused as changed.
 * Every change it makes is undone at the end (approvals removed, texts and overrides reset, reviews run again).
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-review.mjs
 *
 * BASE serves the app as built (the review route, the matrix, the export screen, and the editor, whose right panel
 * has a Review tab). It proxies /api to the studio server. Environment: CAMPAIGN, SHOTS, CHROME_PATH (optional: another Chromium than the one Playwright installed)
 * (see drive-lib.mjs).
 */
import {
  BASE,
  CAMPAIGN,
  SHOTS,
  api,
  check,
  finish,
  kitGone,
  openBrowser,
  refuse,
  resetOverrides,
  setHeadline,
  waitSaved
} from './drive-lib.mjs'

/** The editor's right panel has two tabs, Design and Review: this opens one. */
const panelButton = (page, name) =>
  page.getByRole('group', { name: 'Panel', exact: true }).getByRole('button', { name: new RegExp('^' + name) })
const tab = async (page, name) => {
  await page
    .getByRole('group', { name: 'Panel', exact: true })
    .getByRole('button', { name: new RegExp('^' + name) })
    .click()
  await page.waitForTimeout(150)
}
const K = 'maple-style-syrup/story/en' // blocked by an edit, then put right in the editor
let Y = '' // a creative with something not checked, changed under an open review: chosen from the matrix
let X = '' // an approved creative that is edited afterwards: chosen from the approved ones
const NP = 'hot-cake-mix/social-square/en' // its picture is hidden (a warning), then its legal line (a block when the brief requires it)
const HEADLINE_FREE = 'Free mornings, golden'
const camp = BASE + '/api/campaigns/' + CAMPAIGN
const docUrl = (key) => camp + '/documents/' + key
const matrixNow = async () => (await api('GET', camp + '/matrix')).json
const countsNow = async () => (await api('GET', camp)).json.counts
const approvedKeys = async () =>
  (await matrixNow()).cells
    .filter((c) => c.approved && !c.approvalStale)
    .map((c) => c.key)
    .sort()
const sameSet = (a, b) => JSON.stringify([...a].sort()) === JSON.stringify([...b].sort())
const shot = (page, name) => page.screenshot({ path: SHOTS + '/l9-' + name + '.png' })
const reviewUrl = (key) =>
  BASE + '/campaigns/' + CAMPAIGN + '/review' + (key ? '?creative=' + encodeURIComponent(key) : '')

/** The file names of a ZIP, read from its central directory. */
function zipNames(bytes) {
  const v = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  let eocd = -1
  for (let i = bytes.length - 22; i >= 0; i--) {
    if (v.getUint32(i, true) === 0x06054b50) {
      eocd = i
      break
    }
  }
  if (eocd < 0) return []
  const count = v.getUint16(eocd + 10, true)
  let p = v.getUint32(eocd + 16, true)
  const names = []
  for (let n = 0; n < count; n++) {
    if (v.getUint32(p, true) !== 0x02014b50) break
    const nameLen = v.getUint16(p + 28, true)
    const extraLen = v.getUint16(p + 30, true)
    const commentLen = v.getUint16(p + 32, true)
    names.push(new TextDecoder().decode(bytes.subarray(p + 46, p + 46 + nameLen)))
    p += 46 + nameLen + extraLen + commentLen
  }
  return names
}

// ---------------------------------------------------------------- a known start
const health = await api('GET', BASE + '/api/health')
check("the studio answers through the app's proxy", health.status === 200 && health.json.ok === true, BASE)
for (const key of [K]) await resetOverrides(docUrl(key))
for (const c of (await matrixNow()).cells) if (c.approved) await api('DELETE', docUrl(c.key) + '/approval')
await api('POST', camp + '/review', {})
const start = await matrixNow()
check(
  'starts with 60 creatives, none approved, none edited',
  start.cells.length === 60 && start.cells.every((c) => c.exists && !c.approved && c.worst != null),
  start.cells.length + ' cells'
)
check(
  'the creative to block starts with something not checked',
  start.cells.find((c) => c.key === K)?.worst === 'notChecked',
  String(start.cells.find((c) => c.key === K)?.worst)
)

// The seeded creatives all carry a generated backdrop, and a generated picture is "not checked" for lettering, so none of them reads Ready.
// A few are made Ready on purpose, the way a person would: their backdrop layer is deleted (the review then finds nothing to look at).
// finally{} puts the layer back by a rebuild that restores the slot.
const READY = [
  'hot-cake-mix/story/en',
  'hot-cake-mix/social-landscape/en',
  'hot-cake-mix/widescreen/en',
  'hot-cake-mix/social-portrait/en'
]

const { browser, page, pageErrors, shot: _unused, mark } = await openBrowser()
const reviewPosts = []
const approvalPosts = []
const reviewGets = []
const listGets = [] // GET .../reviews: every stored review in one answer, run without any check
page.on('request', (r) => {
  if (r.method() === 'GET' && /\/campaigns\/[^/]+\/reviews$/.test(r.url())) listGets.push(r.url())
  const u = r.url().replace(BASE, '')
  if (r.method() === 'POST' && u.endsWith('/review')) reviewPosts.push({ url: u, body: r.postData() ?? '' })
  if (r.method() === 'POST' && u.endsWith('/approval')) approvalPosts.push({ url: u, body: r.postData() ?? '' })
  if (r.method() === 'GET' && u.includes('/documents/') && u.endsWith('/review'))
    reviewGets.push({ url: u, at: Date.now() })
})
const text = (sel) => page.locator(sel).first().innerText()
const rowState = (key) => page.locator('.rv-row[data-key="' + key + '"]').getAttribute('data-state')
/** The count on a segment of the review's one segmented control: all, toFix, toLookAt, ready, approved. */
const segN = async (value) =>
  Number(await page.locator('.rv-bar .seg button[data-value="' + value + '"] .seg-count').innerText())
/** The creatives of the list in a state that has no segment of its own ("Needs review": out of date or never reviewed). */
const needReview = async () =>
  await page.locator('.rv-row[data-state="outOfDate"], .rv-row[data-state="notReviewed"]').count()
const segments = async () => ({
  toFix: await segN('toFix'),
  toLookAt: await segN('toLookAt'),
  ready: await segN('ready'),
  approved: await segN('approved')
})
const settled = async () => {
  await page.waitForSelector('.rv-bar .seg', { timeout: 20000 })
  await page.waitForFunction(() => !document.body.innerText.includes('Reading the review of'), null, { timeout: 30000 })
}
const body = () => page.locator('body').innerText()
/** The tile of one creative on the creatives pane of the campaign page: it opens the product and the language of the key, then finds the tile by its link. */
async function paneTile(key) {
  const [product, , locale] = key.split('/')
  await page.goto(BASE + '/campaigns/' + CAMPAIGN)
  await page.waitForSelector('.cr-tile')
  await page.locator('.cr-bar [data-tab="' + product + '"]').click()
  await page.locator('.cr-bar [data-value="' + locale + '"]').click()
  const tile = page.locator('.cr-tile:has(a.cr-open[href$="/' + key + '"])')
  await tile.waitFor({ timeout: 15000 })
  return tile
}
/** The state word a creative wears on the pane. */
const paneState = async (key) => ((await (await paneTile(key)).locator('.sbadge').innerText()) ?? '').trim()

try {
  // the set-up comes after the browser is open, so a failure to open it leaves the data as it was
  for (const key of READY) {
    const cur = (await api('GET', docUrl(key))).json.document
    const doc = JSON.parse(JSON.stringify(cur))
    doc.layers = doc.layers.filter((l) => l.id !== 'backdrop')
    doc.removedSlots = [...(cur.removedSlots ?? []), 'backdrop']
    await api('PUT', docUrl(key), { baseRevision: cur.revision, document: doc })
  }
  await api('POST', camp + '/review', {})
  check(
    '(setup) four creatives are made Ready on purpose: the backdrop layer is taken out and the review passes',
    (await matrixNow()).cells
      .filter((c) => READY.includes(c.key))
      .every((c) => c.worst === 'pass' || c.worst === 'info'),
    JSON.stringify((await matrixNow()).cells.filter((c) => READY.includes(c.key)).map((c) => c.worst))
  )
  // ---- 1. Review all creatives, and the summary
  reviewGets.length = 0
  listGets.length = 0
  await page.goto(reviewUrl())
  await settled()
  await page.locator('.rv-row').first().click()
  await page.waitForTimeout(600)
  check(
    'the first load reads every stored review in one request, and none per creative',
    listGets.length === 1 && reviewGets.length === 0,
    listGets.length + ' list read(s), ' + reviewGets.length + ' per creative'
  )
  check(
    'the screen has a title, one sentence and one main action',
    (await text('.pagehdr')).includes('Creative review') &&
      (await page.getByRole('button', { name: 'Review all creatives' }).count()) === 1
  )
  // W3.4: one review button. Every review is current here, so it is the plain "Review all creatives", secondary: the page's filled button is not the one that re-runs the checks
  const headBtns = page.locator('.pagehdr .btn')
  const headClass = (await headBtns.first().getAttribute('class')) ?? ''
  check(
    'W3.4 every review current: one review button, "Review all creatives", and it is secondary (no "Review again")',
    (await headBtns.count()) === 1 &&
      (await headBtns.first().innerText()).trim() === 'Review all creatives' &&
      /\bsecondary\b/.test(headClass) &&
      !/\bprimary\b/.test(headClass) &&
      (await page
        .locator('.pagehdr')
        .getByRole('button', { name: /^Review again/ })
        .count()) === 0,
    headClass + ' | ' + (await headBtns.count()) + ' buttons: ' + (await headBtns.allInnerTexts()).join(' / ')
  )
  await page.locator('.pagehdr').scrollIntoViewIfNeeded()
  await page.waitForTimeout(500)
  await page.screenshot({ path: SHOTS + '/shots/fx-W3.4-review-current.png' })
  reviewPosts.length = 0
  await page.getByRole('button', { name: 'Review all creatives' }).click()
  await page.waitForFunction(() => /Reviewed 60 creatives/.test(document.body.innerText), null, { timeout: 60000 })
  const reviewToast = (
    (await page
      .locator('.toast')
      .first()
      .innerText()
      .catch(() => '')) ?? ''
  )
    .replace(/\s+/g, ' ')
    .trim()
  await page.waitForTimeout(450)
  await page.screenshot({ path: SHOTS + '/shots/fx-C2-review-toast.png' })
  check(
    '"Review all creatives" sends one review request with an empty body',
    reviewPosts.length === 1 &&
      reviewPosts[0].url.endsWith('/campaigns/' + CAMPAIGN + '/review') &&
      JSON.parse(reviewPosts[0].body || '{}') !== null &&
      Object.keys(JSON.parse(reviewPosts[0].body || '{}')).length === 0,
    JSON.stringify(reviewPosts)
  )
  await settled()
  const seg = await segments()
  const counts = await countsNow()
  check(
    'there is one segmented control (All, To fix, To look at, Ready, Approved), each with its count, and no tiles',
    (await page.locator('.rv-bar .seg button').allInnerTexts())
      .map((t) => t.replace(/\s*\d+$/, '').trim())
      .join('|') === 'All|To fix|To look at|Ready|Approved' && (await page.locator('.rv-tile').count()) === 0
  )
  check(
    'the segments and the creatives that need a review add up to the 60 creatives',
    (await segN('all')) === 60 && seg.toFix + seg.toLookAt + seg.ready + seg.approved + (await needReview()) === 60,
    JSON.stringify(seg)
  )
  const m0 = await matrixNow()
  check(
    "To fix agrees with the studio's own blocking count, and To look at with its warnings and what could not be checked",
    seg.toFix === counts.blocking &&
      seg.toLookAt === counts.warnings + m0.cells.filter((c) => c.worst === 'notChecked').length,
    'segments ' + seg.toFix + '/' + seg.toLookAt + ' server ' + counts.blocking + '/' + counts.warnings
  )
  // C2: the toast after a review says the states' own words, from the same counts as the segmented control: "1 to fix, 3 to look at, 2 ready"
  const toastWanted =
    'Reviewed 60 creatives: ' +
    [
      [counts.blocking, 'to fix'],
      [seg.toLookAt, 'to look at'],
      [seg.ready, 'ready'],
      [seg.approved, 'approved']
    ]
      .filter(([n]) => n > 0)
      .map(([n, w]) => n + ' ' + w)
      .join(', ') +
    '.'
  check(
    'the toast after "Review all creatives" reads in the states\' words and counts as the control does, and never "blocked", "passed" or "with warnings"',
    reviewToast === toastWanted && !/blocked|passed|with warning|not checked/i.test(reviewToast),
    reviewToast + ' | wanted ' + toastWanted
  )
  check(
    'Ready agrees with the matrix',
    seg.ready === m0.cells.filter((c) => c.worst === 'pass' || c.worst === 'info').length,
    JSON.stringify(seg)
  )
  check(
    'every row has a state badge in the words of the vocabulary',
    (await page.locator('.rv-row .sbadge').count()) === 60 &&
      (await page.locator('.rv-row .sbadge').allInnerTexts()).every((t) =>
        ['To fix', 'To look at', 'Ready', 'Approved', 'Needs review'].includes(t.trim())
      )
  )
  check(
    'a language is named, never shown as a code',
    !/\b(EN|ES-MX|en|es-MX)\b/.test(await text('.rv-list')) && (await text('.rv-list')).includes('Spanish (Mexico)')
  )
  const guide0 = await body()
  // Round 2: the seeded creatives review with no warnings on the repaired server, so the strip is held to the studio's
  // own counts (a number of warnings only when the studio counts some) rather than to the four of the old server.
  check(
    "the guide strip shows the review's real state from the counts",
    counts.warnings > 0
      ? new RegExp('Review[\\s\\S]{0,30}' + counts.warnings + ' warnings?').test(guide0)
      : !/\b\d+ warnings?\b/.test(guide0.split('Review')[1]?.slice(0, 80) ?? ''),
    counts.warnings + ' warnings by the studio'
  )
  await shot(page, 'review-summary')

  // ---- 1b. a refusal: the studio answers 429 busy (stubbed here: the studio does not refuse a review for being busy)
  {
    const busy = 'The studio already has 8 jobs queued or running. Wait for one to finish, or cancel one.'
    await page.route('**/api/campaigns/*/review', (route) =>
      route.fulfill({
        status: 429,
        contentType: 'application/json',
        body: JSON.stringify({ error: { code: 'busy', message: busy } })
      })
    )
    await page.getByRole('button', { name: 'Review all creatives' }).click()
    await page.waitForSelector('.pagehdr ~ .inline-problem', { timeout: 10000 })
    check(
      "a busy answer to Review shows the studio's sentence beside the buttons and the screen stays usable (stubbed 429)",
      (await text('.pagehdr ~ .inline-problem')).includes(busy) &&
        (await page.getByRole('button', { name: 'Review all creatives' }).isEnabled()),
      (await text('.pagehdr ~ .inline-problem')).slice(0, 80)
    )
    await shot(page, 'review-busy')
    await page.unroute('**/api/campaigns/*/review')
  }

  // ---- 2. filters
  await page.locator('.rv-bar .seg button[data-value="toLookAt"]').click()
  check(
    'the state filter shows exactly the creatives in that state',
    (await page.locator('.rv-row').count()) === seg.toLookAt &&
      (await page.locator('.rv-row:not([data-state="notChecked"]):not([data-state="warning"])').count()) === 0,
    seg.toLookAt + ' rows'
  )
  await page.getByRole('button', { name: /^All languages, language/ }).click()
  await page.getByRole('menuitemradio', { name: /^Spanish \(Mexico\)/ }).click()
  const esNotChecked = m0.cells.filter((c) => c.worst === 'notChecked' && c.locale === 'es-MX').length
  check(
    'state and language filters work together (the language is named in the menu)',
    (await page.locator('.rv-row').count()) === esNotChecked &&
      (await page.getByRole('button', { name: /^Spanish \(Mexico\), language/ }).count()) === 1,
    esNotChecked + ' expected'
  )
  await page.getByRole('button', { name: /^All products, product/ }).click()
  await page.getByRole('menuitemradio', { name: /^Maple/ }).click()
  const mapleEs = m0.cells.filter(
    (c) => c.worst === 'notChecked' && c.locale === 'es-MX' && c.productId === 'maple-style-syrup'
  ).length
  check('and with the product filter', (await page.locator('.rv-row').count()) === mapleEs, mapleEs + ' expected')
  check(
    'the segments count what is shown for the chosen product and language',
    (await segN('all')) === 15 && (await segN('toLookAt')) === mapleEs,
    (await segN('all')) + ' / ' + (await segN('toLookAt'))
  )
  await page.getByRole('button', { name: 'Show all' }).click()
  check('"Show all" clears every filter', (await page.locator('.rv-row').count()) === 60 && (await segN('all')) === 60)
  await page.locator('.rv-bar .seg button[data-value="toFix"]').click()
  check(
    'a state nobody is in says so in words',
    (await page.locator('.rv-row').count()) === 0 && (await text('.rv-none')) === 'Nothing to fix.',
    await text('.rv-none')
  )
  await page.locator('.rv-bar .seg button[data-value="all"]').click()

  // ---- 3. a creative with something not checked reads "Not checked", with the studio's own sentence
  const ncKey = m0.cells.find(
    (c) => c.worst === 'notChecked' && c.productId === 'maple-style-syrup' && c.locale === 'en' && c.key !== K
  ).key
  Y = m0.cells.find(
    (c) =>
      c.worst === 'notChecked' &&
      c.productId === 'maple-style-syrup' &&
      c.locale === 'en' &&
      c.key !== K &&
      c.key !== ncKey
  ).key
  await resetOverrides(docUrl(Y))
  const ncServer = (await api('GET', docUrl(ncKey) + '/review')).json
  const ncOutcome = ncServer.outcomes.find((o) => o.status === 'notChecked')
  await page.locator('.rv-row[data-key="' + ncKey + '"]').click()
  await page.waitForSelector('.rv-detail[data-key="' + ncKey + '"] .rv-outcomes')
  const ncText = await text('.rv-detail')
  check(
    'the detail says "Not checked" and gives the studio\'s own sentence',
    ncText.includes('Not checked') && ncText.includes(ncOutcome.message),
    ncOutcome.message.slice(0, 70)
  )
  check(
    'a not-checked creative is not shown as passed or as a fault',
    !(await page.locator('.rv-detail-title .sbadge').innerText()).match(/Passed|Blocked|Warning/),
    await page.locator('.rv-detail-title .sbadge').innerText()
  )
  check('the check is named in plain words', ncText.includes('Lettering in generated pictures'))
  await shot(page, 'review-not-checked')

  // ---- 4. a warning: what it measured, and the layer it names
  // Round 2: nothing in the seeded data warns any more, so a warning is made on purpose: the logo of one creative is made
  // too small (a "logo is too small" warning that names the logo layer). It is put right again after this part.
  const warnKey = 'maple-style-syrup/social-square/en'
  const warnDoc = (await api('GET', docUrl(warnKey))).json.document
  const warnEdit = JSON.parse(JSON.stringify(warnDoc))
  const warnLogo = warnEdit.layers.find((l) => l.id === 'logo')
  warnLogo.width = 30
  warnLogo.height = 26
  check(
    'a creative is edited on purpose so that its logo is too small (setup)',
    (await api('PUT', docUrl(warnKey), { baseRevision: warnDoc.revision, document: warnEdit })).status === 200
  )
  await api('POST', camp + '/review', { keys: [warnKey] })
  await page.goto(reviewUrl())
  await settled()
  check(
    'the matrix and the review call it a warning',
    (await matrixNow()).cells.find((c) => c.key === warnKey).worst === 'warning' &&
      (await rowState(warnKey)) === 'warning',
    await rowState(warnKey)
  )
  const warnServer = (await api('GET', docUrl(warnKey) + '/review')).json
  const warnOutcome = warnServer.outcomes.find((o) => o.status === 'warning')
  await page.locator('.rv-row[data-key="' + warnKey + '"]').click()
  await page.waitForSelector('.rv-detail .rv-group[data-status="toLookAt"]')
  const warnText = await text('.rv-detail')
  check(
    "a warning shows the studio's sentence, grouped under To look at",
    warnText.includes(warnOutcome.message) && warnText.includes('To look at'),
    warnOutcome.check
  )
  if (warnOutcome.layerId) {
    const [, wf, wl] = warnKey.split('/')
    await page.locator('.rv-detail .rv-out[data-status="warning"] button:has-text("Go to layer")').first().click()
    await page.waitForURL('**/editor/**')
    check(
      '"Go to layer" lands on the creative with ?layer=<layer id>',
      page.url().includes('/editor/' + warnKey) && page.url().includes('layer=' + warnOutcome.layerId),
      page.url().replace(BASE, '')
    )
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    await page.waitForSelector('.ed-insp-head h2', { timeout: 10000 })
    const layerName = (await api('GET', docUrl(warnKey))).json.document.layers.find(
      (l) => l.id === warnOutcome.layerId
    ).name
    check('the editor selects that layer', (await text('.ed-insp-head h2')) === layerName, layerName)
    await tab(page, 'Review')
    await page.waitForSelector('.rv-slot .rv-outcomes', { timeout: 15000 })
    check(
      'in the editor\'s Review tab the same jump is called "Go to layer" (not "Select layer")',
      (await page
        .locator('.rv-slot .rv-out[data-status="warning"]')
        .getByRole('button', { name: 'Go to layer', exact: true })
        .count()) >= 1 && (await page.locator('.rv-slot').getByRole('button', { name: 'Select layer' }).count()) === 0
    )
    await tab(page, 'Design')
    void wf
    void wl
    await shot(page, 'editor-layer')
  }
  // the Review tab carries a sign for the warning, tone "warning", with the number of things to look at
  {
    const sign = panelButton(page, 'Review').locator('.ed-tab-sign')
    await sign.waitFor({ timeout: 10000 }).catch(() => undefined)
    check(
      'the Review tab shows a sign for the warning',
      (await sign.count()) === 1 &&
        (await sign.getAttribute('data-tone')) === 'warning' &&
        Number((await sign.textContent())?.trim()) === warnServer.outcomes.filter((o) => o.status === 'warning').length,
      (await sign.textContent().catch(() => '')) ?? ''
    )
    await shot(page, 'editor-warning-sign')
  }
  // put the warning creative right: the overrides reset (the logo is back to the template's size), reviewed again
  await resetOverrides(docUrl(warnKey))
  await api('POST', camp + '/review', { keys: [warnKey] })
  check(
    '(teardown) the creative that was made to warn is back to the template and reviewed',
    (await matrixNow()).cells.find((c) => c.key === warnKey).worst !== 'warning'
  )

  // ---- 5. make one creative blocked by a real edit through the API
  const cleanLayers = (await api('GET', docUrl(K))).json.document.layers.find((l) => l.id === 'headline').text
  const put = await setHeadline(docUrl(K), HEADLINE_FREE)
  check(
    'an edit through the API (a prohibited word in the headline) is saved',
    put.status === 200 && put.json.document.revision > 1,
    'revision ' + put.json?.document?.revision
  )
  const mAfterEdit = (await matrixNow()).cells.find((c) => c.key === K)
  check(
    'the matrix then reports no review that counts for it (worst is absent)',
    mAfterEdit.worst == null,
    JSON.stringify(mAfterEdit)
  )
  await page.goto(reviewUrl(K))
  await settled()
  check(
    'the review lists it as "Needs review"',
    (await rowState(K)) === 'outOfDate' &&
      (await needReview()) === 1 &&
      (await page.locator('.rv-row[data-key="' + K + '"] .sbadge').innerText()).trim() === 'Needs review',
    await rowState(K)
  )
  const detailEdited = await text('.rv-detail')
  check(
    'its footer says why, once (the creative changed, from the studio\'s field), and offers "Review now" and no Approve',
    (await text('.rv-appr')).includes('Changed since the review.') &&
      !detailEdited.includes('Out of date') &&
      (await page.locator('.rv-appr').getByRole('button', { name: 'Review now' }).count()) === 1 &&
      (await page
        .locator('.rv-detail')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0,
    (await text('.rv-appr')).replace(/\s+/g, ' ')
  )
  check(
    'the segments and the creatives that need a review still add up to 60',
    (await segN('all')) === 60 &&
      Object.values(await segments()).reduce((a, b) => a + b, 0) + (await needReview()) === 60
  )
  check(
    '"Review again (1)" is offered for exactly the one out of date',
    (await page.getByRole('button', { name: 'Review again (1)' }).count()) === 1
  )
  {
    const cls = (await page.locator('.pagehdr .btn').first().getAttribute('class')) ?? ''
    check(
      'W3.4 some, not all, need a review: the one button is "Review again (1)", filled, and "Review all creatives" is gone',
      (await page.locator('.pagehdr .btn').count()) === 1 &&
        /\bprimary\b/.test(cls) &&
        (await page.locator('.pagehdr').getByRole('button', { name: 'Review all creatives' }).count()) === 0,
      cls
    )
    await page.locator('.pagehdr').scrollIntoViewIfNeeded()
    await page.waitForTimeout(500)
    await page.screenshot({ path: SHOTS + '/shots/fx-W3.4-review-again.png' })
  }
  const guideEdited = await body()
  check('the guide strip asks for a new review of it', /Review 1 creative again/.test(guideEdited), 'next step')
  await shot(page, 'review-edited')

  reviewPosts.length = 0
  await page.getByRole('button', { name: 'Review again (1)' }).click()
  await page.waitForFunction(
    (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') === 'blocked',
    K,
    { timeout: 30000 }
  )
  const againToast = (
    (await page
      .locator('.toast')
      .first()
      .innerText()
      .catch(() => '')) ?? ''
  )
    .replace(/\s+/g, ' ')
    .trim()
  check(
    'the toast for that one review says "1 to fix" in the state\'s own word',
    againToast === 'Reviewed 1 creative: 1 to fix.',
    againToast
  )
  check(
    '"Review again (1)" reviews exactly that creative',
    reviewPosts.length === 1 && JSON.stringify(JSON.parse(reviewPosts[0].body).keys) === JSON.stringify([K]),
    reviewPosts[0]?.body
  )
  await page.waitForSelector('.rv-detail .rv-group[data-status="blocking"]')
  const legalServer = (await api('GET', docUrl(K) + '/review')).json.outcomes.find(
    (o) => o.status === 'blocking' && o.check === 'legal_prohibited_word'
  )
  const detailBlocked = await text('.rv-detail')
  check(
    'it is now To fix, and the legal outcome is listed under To fix',
    legalServer?.layerId === 'headline' &&
      detailBlocked.includes('Legal check') &&
      detailBlocked.includes(legalServer.message) &&
      (await page.locator('.rv-detail-title .sbadge').innerText()).trim() === 'To fix',
    legalServer?.message
  )
  check(
    'the segmented control shows 1 To fix and the guide strip says so',
    (await segN('toFix')) === 1 &&
      /1 to fix/.test(await body()) &&
      /Fix 1 creative in Review/.test(await body()) &&
      !/blocked|blocking issue/i.test(await text('.guide'))
  )
  await shot(page, 'review-blocked')

  // ---- 6. a creative that cannot be approved is not offered Approve: the footer gives the reason and the one action that helps
  approvalPosts.length = 0
  const footBlocked = await text('.rv-appr')
  // The foot no longer repeats the studio's sentence (the polish lane dropped it: the To fix list a few lines above says it); the foot says it cannot be approved yet and offers the fix.
  check(
    "the footer says it cannot be approved yet, and the studio's reason stands in the To fix list of the same detail",
    footBlocked.includes("Can't be approved yet") &&
      (await text('.rv-detail .rv-group[data-status="blocking"]')).includes(legalServer.message),
    footBlocked.replace(/\s+/g, ' ').slice(0, 120)
  )
  check(
    'there is no Approve, no Approve and next and no Note on it',
    (await page
      .locator('.rv-detail')
      .getByRole('button', { name: /^Approve/ })
      .count()) === 0 && (await page.locator('.rv-detail').getByLabel('Note (optional)').count()) === 0
  )
  check(
    'its one action is to edit the layer the outcome names (one primary button for the one cause)',
    (await page.locator('.rv-appr-fixes .btn').count()) === 1 &&
      (await page.locator('.rv-appr-fixes').getByRole('button', { name: 'Edit Headline' }).count()) === 1
  )
  check('and no approval request was sent', approvalPosts.length === 0 && (await approvedKeys()).length === 0)
  await shot(page, 'review-to-fix')

  // ---- 7. "Edit Headline" in the footer lands on the layer
  await page.locator('.rv-appr-fixes').getByRole('button', { name: 'Edit Headline' }).click()
  await page.waitForURL('**/editor/**')
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
  await page.waitForSelector('.ed-insp-head h2', { timeout: 10000 })
  check(
    'from the footer the editor lands on the Headline layer',
    page.url().includes('layer=headline') && (await text('.ed-insp-head h2')) === 'Headline',
    page.url().replace(BASE, '')
  )
  check(
    'the link opens the panel on Design, not Review',
    (await panelButton(page, 'Design').getAttribute('aria-pressed')) === 'true' &&
      (await panelButton(page, 'Review').getAttribute('aria-pressed')) === 'false'
  )
  await page
    .waitForFunction(() => document.activeElement?.matches('[data-content-field]'), null, { timeout: 8000 })
    .catch(() => undefined)
  const landed = await page.evaluate(() => {
    const e = document.activeElement
    return {
      field: !!e && e.matches('[data-content-field]'),
      caret: !!e && 'selectionStart' in e && e.selectionStart === e.value.length && e.selectionEnd === e.value.length,
      tag: e?.tagName
    }
  })
  check(
    'the Content field of that layer has the keyboard focus, the caret at the end of the words (opened with a layer named in the address)',
    landed.field && landed.caret,
    JSON.stringify(landed)
  )
  await shot(page, 'editor-edit-headline-landing')

  // ---- 8. put it right in the editor, where the review panel is
  {
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + K)
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    // the Design / Review switch by keyboard: one tab stop, the arrow keys choose and move the focus, the focus can be seen
    {
      const grp = page.getByRole('group', { name: 'Panel', exact: true })
      const stops = await grp.locator('button').evaluateAll((b) => b.filter((x) => x.tabIndex === 0).length)
      await panelButton(page, 'Design').focus()
      await page.keyboard.press('ArrowRight')
      await page.waitForTimeout(200)
      const onReview =
        (await panelButton(page, 'Review').getAttribute('aria-pressed')) === 'true' &&
        (await page.evaluate(() => document.activeElement?.textContent?.trim().startsWith('Review')))
      const ring = await page.evaluate(
        () =>
          getComputedStyle(document.activeElement).outlineStyle !== 'none' &&
          parseFloat(getComputedStyle(document.activeElement).outlineWidth) >= 2
      )
      await page.keyboard.press('ArrowLeft')
      await page.waitForTimeout(200)
      const backOnDesign =
        (await panelButton(page, 'Design').getAttribute('aria-pressed')) === 'true' &&
        (await page.evaluate(() => document.activeElement?.textContent?.trim().startsWith('Design')))
      check(
        'the Design / Review switch has one tab stop, and the arrow keys choose a tab and move the focus with a visible ring',
        stops === 1 && onReview && ring && backOnDesign,
        'stops ' + stops + ', review ' + onReview + ', ring ' + ring + ', back ' + backOnDesign
      )
    }
    await tab(page, 'Review')
    await page.waitForSelector('.rv-slot .rv-outcomes', { timeout: 15000 })
    const blockingN = (await api('GET', docUrl(K) + '/review')).json.outcomes.filter(
      (o) => o.status === 'blocking'
    ).length
    const sign = panelButton(page, 'Review').locator('.ed-tab-sign')
    check(
      'the Review tab carries the number of blocking outcomes (' +
        blockingN +
        ') before it is opened, and its tooltip says "to fix"',
      (await sign.innerText()) === String(blockingN) &&
        (await sign.getAttribute('data-tone')) === 'blocked' &&
        (await sign.getAttribute('title')) === blockingN + ' to fix',
      (await sign.innerText()) + ' / ' + (await sign.getAttribute('title'))
    )
    check(
      'the panel is styled when the editor is opened directly (the review styles come with it)',
      (await page.locator('.rv-slot-body').evaluate((el) => getComputedStyle(el).paddingLeft)) !== '0px'
    )
    const fixBtn = page.locator('.rv-slot').getByRole('button', { name: 'Edit Headline' })
    const box = await fixBtn.boundingBox()
    const vh = await page.evaluate(() => window.innerHeight)
    check(
      'the action for what blocks is on screen with the review open, without scrolling the panel',
      !!box && box.y >= 0 && box.y + box.height <= vh,
      JSON.stringify(box)
    )
    check(
      "and the editor's panel offers no Approve on it either",
      (await page
        .locator('.rv-slot')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0
    )
    const slotText = await text('.rv-slot')
    check(
      'the review panel in the editor shows the blocked result with its outcomes',
      /To fix/.test(await text('.rv-slot-head')) &&
        slotText.includes('Legal check') &&
        slotText.includes(legalServer.message)
    )
    await fixBtn.click()
    await page.waitForSelector('.ed-insp-head h2')
    check('clicking an outcome selects its layer', (await text('.ed-insp-head h2')) === 'Headline')
    check(
      'and switches the panel to Design, to fix it',
      (await page
        .getByRole('group', { name: 'Panel', exact: true })
        .getByRole('button', { name: 'Design' })
        .getAttribute('aria-pressed')) === 'true'
    )
    await tab(page, 'Review')
    await shot(page, 'editor-slot-blocked')
    await page.screenshot({ path: SHOTS + '/l7c-review-blocked.png' })
    await tab(page, 'Design')
    const field = page.locator('[data-content-field]').first()
    await field.click()
    await page.keyboard.press('Control+A')
    reviewGets.length = 0
    await page.keyboard.type(cleanLayers, { delay: 30 })
    const during = reviewGets.length
    check(
      'typing does not read the review on every keystroke',
      during === 0,
      during + ' review reads while typing ' + cleanLayers.length + ' characters'
    )
    await waitSaved(page, 15000)
    await page.waitForTimeout(1800)
    check(
      'after the save settles the review is read once',
      reviewGets.length >= 1 && reviewGets.length <= 2,
      reviewGets.length + ' read(s)'
    )
    await tab(page, 'Review')
    const edited = await text('.rv-slot')
    check(
      'the panel says "Changed since the review." after the edit, and offers "Review now"',
      edited.includes('Changed since the review.') &&
        (await page.locator('.rv-slot').getByRole('button', { name: 'Review now' }).count()) === 1
    )
    const first = await page.locator('.rv-slot-body').evaluate((body) => {
      const f = body.firstElementChild
      return {
        text: f?.textContent ?? '',
        button:
          !!f?.querySelector('button') &&
          [...f.querySelectorAll('button')].some((b) => b.textContent.trim() === 'Review now')
      }
    })
    check(
      '"Changed since the review." and "Review now" stand first in the panel, and no second "Review now" is left at the foot',
      first.text.startsWith('Changed since the review.') &&
        first.button &&
        (await page.locator('.rv-slot > .rv-appr').count()) === 0,
      JSON.stringify(first)
    )
    const earlier = page.locator('.rv-slot .rv-earlier > button')
    check(
      'the earlier results are closed under "Earlier results", and none of them is on show',
      (await earlier.count()) === 1 &&
        ((await earlier.textContent()) ?? '').startsWith('Earlier results') &&
        (await earlier.getAttribute('aria-expanded')) === 'false' &&
        !(await page.locator('.rv-slot .rv-outcomes').first().isVisible()),
      await earlier.textContent()
    )
    await shot(page, 'editor-slot-edited')
    await earlier.click()
    await page.waitForTimeout(400)
    check(
      '"Earlier results" opens to the earlier review\'s outcomes, shown quieter, and the layer button there reads "Go to layer"',
      (await earlier.getAttribute('aria-expanded')) === 'true' &&
        (await page.locator('.rv-slot .rv-outcomes.earlier').first().isVisible()) &&
        (await text('.rv-slot')).includes('Legal check') &&
        (await page.locator('.rv-slot').getByRole('button', { name: 'Select layer' }).count()) === 0
    )
    await shot(page, 'editor-slot-edited-earlier')
    await earlier.click()
    reviewPosts.length = 0
    await page.locator('.rv-slot .rv-appr').getByRole('button', { name: 'Review now' }).click()
    await page.waitForFunction(
      () => !document.querySelector('.rv-slot')?.innerText.includes('Changed since the review.'),
      null,
      { timeout: 20000 }
    )
    const worstNow = (await api('GET', docUrl(K) + '/review')).json
    check(
      'reviewing again in the editor gives a current result that is no longer blocked',
      reviewPosts.length === 1 && worstNow.stale === false && worstNow.worst !== 'blocking',
      'worst ' + worstNow.worst
    )
    check('the panel shows the new state', !/To fix/.test(await text('.rv-slot-head')), await text('.rv-slot-head'))
    await shot(page, 'editor-slot-reviewed')
  }

  // a creative that passed: the Review tab says nothing extra, and the panel shows the passed state
  {
    const passKey = (await matrixNow()).cells.find((c) => c.worst === 'pass' && !c.approved && c.key !== K)?.key
    check('a creative that passes the review exists to look at', !!passKey)
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + passKey)
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    await tab(page, 'Review')
    await page.waitForSelector('.rv-slot .rv-outcomes', { timeout: 15000 })
    check(
      'a passed creative shows no count on the Review tab',
      (await panelButton(page, 'Review').locator('.ed-tab-sign').count()) === 0
    )
    check(
      'its panel offers Approve',
      (await page.locator('.rv-slot').getByRole('button', { name: 'Approve', exact: true }).count()) === 1
    )
    await page.screenshot({ path: SHOTS + '/l7c-review-passed.png' })
  }

  // ---- 9. approve it, and the matrix cell and the guide strip follow
  await page.goto(reviewUrl(K))
  await settled()
  const kState = await rowState(K)
  check(
    'after the review it is no longer blocked and not out of date',
    kState !== 'blocked' && kState !== 'outOfDate',
    kState
  )
  approvalPosts.length = 0
  await page.locator('.rv-detail').getByLabel('Note (optional)').fill('Checked the lettering in the picture by eye.')
  await page.locator('.rv-detail').getByRole('button', { name: 'Approve', exact: true }).click()
  await page.waitForFunction(
    (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') === 'approved',
    K,
    { timeout: 15000 }
  )
  const kRev = (await api('GET', docUrl(K))).json.document.revision
  check(
    'Approve sends the reviewed revision and the note',
    approvalPosts.length === 1 &&
      JSON.parse(approvalPosts[0].body).revision === kRev &&
      JSON.parse(approvalPosts[0].body).note === 'Checked the lettering in the picture by eye.',
    approvalPosts[0]?.body
  )
  // the footer shows the time and the note once the studio's list of reviews has been read again after the approval
  await page
    .locator('.rv-detail .rv-appr-note')
    .waitFor({ timeout: 10000 })
    .catch(() => {})
  const kDetail = await text('.rv-detail')
  const kApproval = (await api('GET', camp + '/reviews')).json.results.find((r) => r.key === K).approval
  check(
    "an approved creative shows when it was approved and its note, from the studio's approval field",
    !!kApproval &&
      kDetail.includes('Approved') &&
      kDetail.includes('Checked the lettering in the picture by eye.') &&
      (await page.locator('.rv-detail [data-testid="approval-when"]').count()) === 1,
    JSON.stringify(kApproval)
  )
  await shot(page, 'review-approved-note')
  check(
    'the studio now has it approved, and the segmented control counts one approved',
    sameSet(await approvedKeys(), [K]) && (await segN('approved')) === 1
  )
  check(
    'an approved creative says so once: one badge, and in its footer the time, the note and "Remove approval" (no Approve)',
    (await page.locator('.rv-detail-title .sbadge').count()) === 1 &&
      (await page.locator('.rv-detail-title .sbadge').innerText()).trim() === 'Approved' &&
      (await page.locator('.rv-appr').getByRole('button', { name: 'Remove approval' }).count()) === 1 &&
      (await page
        .locator('.rv-detail')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0
  )
  check('the guide strip follows: "1/60 approved"', /1\/60 approved/.test(await body()))
  await shot(page, 'review-approved')
  await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + K)
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
  await page.waitForSelector('.ed-tab-sign[data-tone="approved"]', { timeout: 15000 })
  check(
    'an approved creative shows a check on the Review tab',
    (await panelButton(page, 'Review').locator('.ed-tab-sign').getAttribute('data-tone')) === 'approved'
  )
  await tab(page, 'Review')
  check(
    'and its panel says Approved',
    /Approved/.test(await text('.rv-slot')),
    (await text('.rv-slot')).replace(/\s+/g, ' ').slice(0, 80)
  )
  await page.screenshot({ path: SHOTS + '/l7c-review-approved.png' })
  check('the creatives pane follows: the creative reads Approved', (await paneState(K)) === 'Approved')
  await shot(page, 'pane-states')

  // ---- 10. approve all that passed
  await page.goto(reviewUrl())
  await settled()
  const m1 = await matrixNow()
  const passedNow = m1.cells.filter((c) => (c.worst === 'pass' || c.worst === 'info') && !c.approved).map((c) => c.key)
  const bulkBtn = page.getByRole('button', { name: /^Approve all ready/ })
  check(
    'the bulk action says how many it will approve',
    (await bulkBtn.innerText()).includes('(' + passedNow.length + ')'),
    await bulkBtn.innerText()
  )
  await bulkBtn.click()
  await page.waitForSelector('dialog[open]')
  const dlg = await text('dialog[open]')
  check(
    'the dialog says how many before it starts, and says nothing about how the studio does it',
    dlg.includes('Approve ' + passedNow.length + ' creatives?') &&
      dlg.includes('To approve') &&
      !dlg.includes('one by one'),
    dlg.replace(/\s+/g, ' ').slice(0, 100)
  )
  await shot(page, 'review-bulk-dialog')
  approvalPosts.length = 0
  await page
    .locator('dialog[open]')
    .getByRole('button', { name: 'Approve ' + passedNow.length + ' creatives' })
    .click()
  await page.waitForFunction(() => /Approved \d+ of \d+ creatives?/.test(document.body.innerText), null, {
    timeout: 60000
  })
  check(
    'it approved one by one: one request per creative, none for any other',
    approvalPosts.length === passedNow.length,
    approvalPosts.length + ' requests for ' + passedNow.length
  )
  const after = await approvedKeys()
  check(
    'exactly the passed creatives (and the one approved by hand) are approved',
    sameSet(after, [...passedNow, K]),
    after.length + ' approved'
  )
  const m2 = await matrixNow()
  check(
    'no creative with a warning or something not checked was approved by the bulk action',
    m2.cells.filter((c) => c.approved && c.key !== K).every((c) => c.worst === 'pass' || c.worst === 'info')
  )
  await settled()
  const segAfter = await segments()
  check(
    'the segmented control follows and still adds up',
    segAfter.approved === passedNow.length + 1 &&
      Object.values(segAfter).reduce((a, b) => a + b, 0) + (await needReview()) === 60,
    JSON.stringify(segAfter)
  )
  const approvedN = passedNow.length + 1
  check(
    'the guide strip follows: "' + approvedN + '/60 approved"',
    new RegExp(approvedN + '/60 approved').test(await body())
  )
  check(
    'the result is said once, in the toast: no second notice on the page',
    (await page.locator('.notice').count()) === 0
  )
  await shot(page, 'review-bulk-done')
  // C2: a review run does not take an approval away, so the toast counts approved creatives as approved and never as ready
  await page.waitForFunction(() => !document.querySelector('.toast'), null, { timeout: 15000 }).catch(() => undefined)
  await page.getByRole('button', { name: 'Review all creatives' }).click()
  await page.waitForFunction(() => /Reviewed 60 creatives/.test(document.body.innerText), null, { timeout: 60000 })
  const toastApproved = (
    (await page
      .locator('.toast', { hasText: 'Reviewed 60 creatives' })
      .first()
      .innerText()
      .catch(() => '')) ?? ''
  )
    .replace(/\s+/g, ' ')
    .trim()
  await settled()
  const segApproved = await segments()
  const toastReady = Number(/(\d+) ready/.exec(toastApproved)?.[1] ?? 0)
  check(
    "the toast after a review of approved creatives counts them as approved and never as ready: its ready number is the control's Ready",
    segApproved.approved > 0 &&
      toastApproved.includes(segApproved.approved + ' approved') &&
      toastReady === segApproved.ready,
    toastApproved + ' | control ' + JSON.stringify(segApproved)
  )

  // ---- 11. the export screen: approved creatives only
  await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/export')
  await page.getByRole('radio', { name: /^Approved/ }).waitFor({ timeout: 15000 })
  await page.getByRole('radio', { name: /^Approved/ }).check()
  const choiceText = await page.locator('.ex-choice.on').innerText()
  check('"Approved" counts the approved ones', choiceText.includes(String(approvedN)), choiceText.replace(/\s+/g, ' '))
  const exportsBefore = (await api('GET', camp + '/exports')).json.length
  await page.getByRole('button', { name: 'Export ' + approvedN + ' creatives' }).click()
  await page.waitForSelector('.ex-result', { timeout: 120000 })
  const records = (await api('GET', camp + '/exports')).json
  const rec = records[0]
  check(
    'the export is a new record of the approved creatives only',
    records.length === exportsBefore + 1 &&
      rec.items.length === approvedN &&
      rec.items.every((i) => i.approved === true) &&
      sameSet(
        rec.items.map((i) => i.key),
        after
      ),
    rec.items.length + ' items'
  )
  const zipHref = await page.getByRole('link', { name: 'Download ZIP' }).first().getAttribute('href')
  const zipBytes = await page.evaluate(async (h) => {
    const r = await fetch(h)
    return { status: r.status, bytes: Array.from(new Uint8Array(await r.arrayBuffer())) }
  }, zipHref)
  const names = zipNames(Uint8Array.from(zipBytes.bytes))
  const fileNames = rec.items.map((i) => i.file)
  const images = names.filter((n) => /\.(png|jpe?g)$/i.test(n))
  const others = names.filter((n) => !/\.(png|jpe?g)$/i.test(n))
  check(
    "the ZIP holds exactly the approved files (and the studio's own manifest)",
    zipBytes.status === 200 &&
      images.length === approvedN &&
      sameSet(
        images.map((n) => n.split('/').pop()),
        fileNames.map((n) => n.split('/').pop())
      ) &&
      others.every((n) => n === 'manifest.json'),
    images.length + ' pictures in the ZIP for ' + approvedN + ' approved; also: ' + (others.join(', ') || 'nothing')
  )
  await shot(page, 'export-approved')

  // ---- 12. remove one approval and see the counts follow
  await page.goto(reviewUrl(K))
  await settled()
  await page.locator('.rv-detail').getByRole('button', { name: 'Remove approval' }).click()
  await page.waitForFunction(
    (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') !== 'approved',
    K,
    { timeout: 15000 }
  )
  const afterRemove = await approvedKeys()
  check(
    "removing the approval takes it out of the studio's count",
    afterRemove.length === approvedN - 1 && !afterRemove.includes(K),
    afterRemove.length + ' approved'
  )
  check(
    'the segmented control and the guide strip follow',
    (await segN('approved')) === approvedN - 1 && new RegExp(approvedN - 1 + '/60 approved').test(await body())
  )
  await shot(page, 'review-approval-removed')

  // ---- 13. a creative that changed under an open review is refused as changed
  await page.goto(reviewUrl(Y))
  await settled()
  await page.waitForSelector('.rv-detail .rv-outcomes')
  const yCur = (await api('GET', docUrl(Y))).json.document
  const yEdit = JSON.parse(JSON.stringify(yCur))
  yEdit.layers.find((l) => l.id === 'background').opacity = 0.9
  const yPut = await api('PUT', docUrl(Y), { baseRevision: yCur.revision, document: yEdit })
  check('the creative is changed behind the open screen', yPut.status === 200)
  await page.locator('.rv-detail').getByRole('button', { name: 'Approve', exact: true }).click()
  await page.waitForSelector('.rv-refusal[data-kind="changed"]', { timeout: 10000 })
  await page
    .locator('.rv-appr')
    .getByRole('button', { name: 'Review now' })
    .waitFor({ timeout: 10000 })
    .catch(() => {})
  const changedText = await text('.rv-refusal')
  check(
    'the refusal says it changed, and the footer now offers "Review now" in place of Approve',
    changedText.includes('changed') &&
      (await page.locator('.rv-appr').getByRole('button', { name: 'Review now' }).count()) === 1 &&
      (await page
        .locator('.rv-appr')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0,
    changedText.replace(/\s+/g, ' ').slice(0, 100)
  )
  await shot(page, 'approval-changed')
  await page.locator('.rv-appr').getByRole('button', { name: 'Review now' }).click()
  await page.waitForFunction(() => !document.querySelector('.rv-refusal'), null, { timeout: 15000 })
  await page.waitForFunction(
    (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') !== 'outOfDate',
    Y,
    { timeout: 15000 }
  )
  check(
    'reviewing again clears the refusal and the creative is current again',
    (await rowState(Y)) !== 'outOfDate',
    await rowState(Y)
  )

  // ---- 14. an approval that is out of date is shown, not counted
  X = after.find((k) => k !== K && k !== Y)
  const xCur = (await api('GET', docUrl(X))).json.document
  const xEdit = JSON.parse(JSON.stringify(xCur))
  xEdit.layers.find((l) => l.id === 'background').opacity = 0.9
  await api('PUT', docUrl(X), { baseRevision: xCur.revision, document: xEdit })
  const xCell = (await matrixNow()).cells.find((c) => c.key === X)
  check(
    'an edit after approval makes the approval stale on the server',
    xCell.approvalStale === true && xCell.approved === false && xCell.worst == null,
    JSON.stringify(xCell)
  )
  await page.goto(reviewUrl(X))
  await settled()
  check(
    'the review lists it as Needs review, not as approved',
    (await rowState(X)) === 'outOfDate' &&
      (await page.locator('.rv-row[data-key="' + X + '"] .sbadge').innerText()).trim() === 'Needs review',
    await rowState(X)
  )
  const xDetail = await text('.rv-detail')
  check(
    'its footer says why, once: the creative changed since its review, and that the approval no longer counts',
    (await text('.rv-appr')).includes('Changed since the review. The approval no longer counts.') &&
      xDetail.split('The approval no longer counts').length === 2,
    (await text('.rv-appr')).replace(/\s+/g, ' ').slice(0, 120)
  )
  await shot(page, 'review-stale-creative')
  const xCounts = await countsNow()
  check(
    'the stale approval is not counted by the studio or the segmented control',
    xCounts.approved === approvedN - 2 && (await segN('approved')) === approvedN - 2,
    'server ' + xCounts.approved
  )
  check('the creatives pane reads "Needs review" for it (state outOfDate)', (await paneState(X)) === 'Needs review')

  // ---- 15. a creative of the creatives pane opens in the review, from the menu of its tile
  // ("Review selected" is gone with the selection: a review of some creatives only is the page's own "Review again (N)", checked above)
  const pick = ['hot-cake-mix/story/es-MX', 'maple-style-syrup/story/es-MX']
  {
    const tile = await paneTile(pick[0])
    await tile.getByRole('button', { name: /^More for / }).click()
    await page.getByRole('menuitem', { name: 'Open in review' }).click()
    await page.waitForURL('**/review?creative=*')
    await settled()
    check(
      '"Open in review" in the menu of a tile opens the review on that creative',
      decodeURIComponent(page.url()).includes('creative=' + pick[0]) &&
        (await page.locator('.rv-detail').getAttribute('data-key')) === pick[0],
      page.url().replace(BASE, '')
    )
  }

  // ---- 16. the brand kit changes: every review and approval of the campaign is out of date, and the screens say why
  {
    const brandId = (await api('GET', camp)).json.campaign.brandId
    const brand0 = (await api('GET', BASE + '/api/brands/' + brandId)).json
    // whatever this step changes in the brand kit is put back in the finally block: a failed check cannot leave it changed
    try {
      const approvedBefore = (await countsNow()).approved
      check(
        '(setup) some creatives are approved before the brand kit changes',
        approvedBefore > 0,
        String(approvedBefore)
      )
      await page.goto(BASE + '/brands/' + brandId)
      await page.waitForSelector('.bk > .pagehdr', { timeout: 15000 })
      const bar = page.getByRole('group', { name: 'Unsaved changes' })
      const save = bar.getByRole('button', { name: 'Save', exact: true })
      check(
        'nothing is changed, so there is no save bar and no fixed line about reviews beside a Save',
        (await bar.count()) === 0 && (await page.locator('[data-testid="brand-save-note"]').count()) === 0
      )
      await shot(page, 'brand-kit-line')
      // a change nothing draws or reviews (an approved line) just saves, and every review and approval stands exactly as it was
      const reviewState = async () =>
        JSON.stringify(
          (await api('GET', camp + '/reviews')).json.results
            .map((r) => [r.key, r.stale, r.staleReason ?? '', !!r.approval])
            .sort()
        )
      const reviewsBefore = await reviewState()
      await page.getByLabel('Approved lines').fill('A line added by the drive')
      await page.keyboard.press('Enter')
      await page.waitForTimeout(300)
      check('a change shows the save bar with Save enabled', (await bar.count()) === 1 && (await save.isEnabled()))
      await save.click()
      await page.waitForFunction(() => document.body.innerText.includes('Brand kit saved'), null, { timeout: 15000 })
      await page.waitForTimeout(400)
      check(
        'a line the review and the drawing never read saves without asking, and no approval is taken away',
        (await page.getByRole('dialog', { name: 'Reset approvals?' }).count()) === 0 &&
          (await countsNow()).approved === approvedBefore &&
          (await reviewState()) === reviewsBefore,
        String((await countsNow()).approved) + ' of ' + approvedBefore
      )
      check('the save bar is gone again once it is saved', (await bar.count()) === 0)
      // a change the review reads (a word to avoid) asks first, with the numbers, and then takes the approvals away
      await page.getByLabel('Words to avoid in every language', { exact: true }).fill('worddrive')
      await page.keyboard.press('Enter')
      await save.click()
      await page.getByRole('dialog', { name: 'Reset approvals?' }).waitFor({ timeout: 15000 })
      const ask = await page.getByRole('dialog', { name: 'Reset approvals?' }).innerText()
      check(
        'a change the review reads asks first, with the approved creatives it takes away',
        new RegExp(approvedBefore + ' approved creatives? in 1 campaign will need approving again').test(ask),
        ask.replace(/\s+/g, ' ').slice(0, 160)
      )
      await page
        .getByRole('dialog', { name: 'Reset approvals?' })
        .getByRole('button', { name: 'Save and reset' })
        .click()
      await page.waitForFunction(() => document.body.innerText.includes('Brand kit saved'), null, { timeout: 15000 })
      await page.waitForTimeout(400)
      const after = (await api('GET', camp + '/reviews')).json.results
      check(
        'the studio now calls every review of the campaign out of date because the brand kit changed',
        after.length > 0 &&
          after.every(
            (r) =>
              r.stale === true &&
              (r.staleReason === 'brandKitChanged' || (r.key === X && r.staleReason === 'creativeChanged'))
          ),
        after
          .filter((r) => r.staleReason !== 'brandKitChanged')
          .map((r) => r.key + ':' + r.staleReason)
          .join(', ') + ' (the creative edited earlier keeps its own reason: the creative wins)'
      )
      await page.goto(reviewUrl(K))
      await settled()
      check(
        'the review screen shows none approved and the reason on the open creative',
        (await segN('approved')) === 0 && (await text('.rv-appr')).includes('The brand kit changed since the review.'),
        (await text('.rv-detail')).replace(/\s+/g, ' ').slice(0, 120)
      )
      {
        const cls = (await page.locator('.pagehdr .btn').first().getAttribute('class')) ?? ''
        const needs = await needReview()
        check(
          'W3.4 all of them need a review: the one button is "Review all creatives", filled, and there is no "Review again (N)" beside it',
          (await page.locator('.pagehdr .btn').count()) === 1 &&
            (await page.locator('.pagehdr .btn').first().innerText()).trim() === 'Review all creatives' &&
            /\bprimary\b/.test(cls) &&
            (await page
              .locator('.pagehdr')
              .getByRole('button', { name: /^Review again/ })
              .count()) === 0,
          'need review: ' + needs + ' ' + cls
        )
        await page.locator('.pagehdr').scrollIntoViewIfNeeded()
        await page.waitForTimeout(500)
        await page.screenshot({ path: SHOTS + '/shots/fx-W3.4-review-all-stale.png' })
      }
      await shot(page, 'review-stale-brandkit')
      check(
        'the guide strip counts them in the word of the matrix: the Review step says how many "need review", the studio\'s own count',
        (
          await page
            .locator('.guide .stage', { has: page.locator('b', { hasText: /^Review$/ }) })
            .locator('small')
            .innerText()
        ).trim() ===
          after.length + ' need review',
        (
          await page
            .locator('.guide .stage', { has: page.locator('b', { hasText: /^Review$/ }) })
            .locator('small')
            .innerText()
        ).trim() +
          ' vs ' +
          after.length
      )
      // the top bar's tally says the same as the band: these creatives were reviewed, their reviews are out of date, so they "need review"; "Not reviewed" is for creatives nobody reviewed (W3.3)
      const tallyNow = (await page.locator('.top .tally').innerText()).replace(/\s+/g, ' ').trim()
      check(
        'the top bar\'s tally says "' +
          after.length +
          ' need review" in the band\'s words after the brand kit save, never "Not reviewed", and no "To fix 0" for creatives nobody has current results for',
        new RegExp('^' + after.length + ' creatives \u00b7 ' + after.length + ' need review$').test(tallyNow) &&
          !/Not reviewed/.test(tallyNow),
        tallyNow
      )
      await shot(page, 'review-tally-stale-brandkit')
      const reviewTip =
        (await page
          .locator('.guide .stage', { has: page.locator('b', { hasText: /^Review$/ }) })
          .locator('button')
          .getAttribute('title')) ?? ''
      check(
        "and the step's tooltip gives the studio's reason, in numbers",
        new RegExp('^Review \\u00b7 Needs review: ' + after.length + ' \\(.*brand kit changed').test(reviewTip),
        reviewTip
      )
      check(
        'the band asks for those creatives to be reviewed again, and its tooltip says why',
        /^Now: Review \d+ creatives again$/.test((await text('.guide .g-t')).replace(/\s+/g, ' ').trim()) &&
          /^Needs review: .*brand kit changed/.test((await page.locator('.guide .g-next').getAttribute('title')) ?? ''),
        (await text('.guide .g-t')).replace(/\s+/g, ' ').trim() +
          ' | ' +
          ((await page.locator('.guide .g-next').getAttribute('title')) ?? '')
      )
      await page.goto(BASE + '/campaigns/' + CAMPAIGN)
      await page.waitForSelector('.cr-tile .sbadge')
      const paneWords = await page
        .locator('.cr-tile .sbadge')
        .evaluateAll((els) => els.map((e) => e.textContent.trim()))
      check(
        'no creative of the pane still reads Approved, and every one whose review went out of date says "Needs review"',
        paneWords.length > 0 && paneWords.every((w) => w === 'Needs review'),
        JSON.stringify([...new Set(paneWords)])
      )
      await shot(page, 'pane-stale-brandkit')
      // (the matrix detail card that gave the brand kit reason is gone with the matrix page; the review screen and the editor's Review tab, checked here, give it)
      await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + K)
      await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
      await tab(page, 'Review')
      await page.waitForSelector('.rv-slot .rv-appr[data-kind="needsReview"]', { timeout: 15000 })
      check(
        "the editor's Review tab gives the same reason: the brand kit changed",
        (await text('.rv-slot')).includes('The brand kit changed since the review.'),
        (await text('.rv-slot')).replace(/\s+/g, ' ').slice(0, 100)
      )
      await page.screenshot({ path: SHOTS + '/l9-editor-stale-brandkit.png' })
    } finally {
      // put the brand kit back as it was found
      const now = (await api('GET', BASE + '/api/brands/' + brandId)).json
      const back = await api('PUT', BASE + '/api/brands/' + brandId, {
        baseRevision: now.meta.revision,
        brand: brand0.brand,
        meta: brand0.meta
      })
      check(
        '(teardown) the brand kit is put back as it was found',
        back.status === 200 &&
          JSON.stringify(back.json.meta.approvedMessaging) === JSON.stringify(brand0.meta.approvedMessaging) &&
          JSON.stringify(back.json.brand.prohibitedWords) === JSON.stringify(brand0.brand.prohibitedWords)
      )
    }
  }

  // ---- 17. a campaign whose brand kit is gone: the studio's sentence, where the person is looking (the answers are stubbed: the app cannot remove a kit that a campaign uses, the studio refuses it with 409 brand_in_use)
  await api('POST', camp + '/review', {})
  {
    const brandId = (await api('GET', camp)).json.campaign.brandId
    const KIT = kitGone(brandId)
    await page.goto(reviewUrl())
    await settled()
    let off = await refuse(page, 'POST', /\/campaigns\/[^/]+\/review$/, 409, 'brand_kit_missing', KIT)
    await page.getByRole('button', { name: 'Review all creatives' }).click()
    await page.waitForSelector('.inline-problem', { timeout: 10000 })
    check(
      "Review all, with the kit gone, shows the studio's sentence beside the buttons and the screen stays usable",
      (await text('.inline-problem')).includes(KIT) &&
        (await page.getByRole('button', { name: 'Review all creatives' }).isEnabled()),
      (await text('.inline-problem')).slice(0, 80)
    )
    await shot(page, 'kit-gone-review')
    await off()
    off = await refuse(page, 'POST', /\/approval$/, 409, 'brand_kit_missing', KIT)
    await page.locator('.rv-row[data-state="passed"]').first().click()
    await page.locator('.rv-detail').getByRole('button', { name: 'Approve', exact: true }).click()
    await page.waitForSelector('.rv-detail .rv-refusal', { timeout: 10000 })
    check(
      "Approve, with the kit gone, shows the studio's sentence under the button",
      (await text('.rv-detail .rv-refusal')).includes(KIT),
      (await text('.rv-detail .rv-refusal')).slice(0, 80)
    )
    await shot(page, 'kit-gone-approve')
    await off()
    // C2: the studio refuses an approval for a failed check (409 blocking_issues, stubbed: the footer never offers Approve on a creative that is To fix, so the refusal is
    // made in the browser only): one outcome, then two, in the words of the states
    const failed = (m, layerId) => ({ check: 'legal_prohibited_word', status: 'blocking', message: m, layerId })
    for (const [outs, want] of [
      [
        [failed('The headline uses a prohibited word.', 'headline')],
        'This creative has something to fix, so it cannot be approved yet. Fix it first:'
      ],
      [
        [failed('The headline uses a prohibited word.', 'headline'), failed('The legal line is missing.', 'legal')],
        'This creative has things to fix, so it cannot be approved yet. Fix these first:'
      ]
    ]) {
      const handler = (route) =>
        route.request().method() === 'POST'
          ? route.fulfill({
              status: 409,
              contentType: 'application/json',
              body: JSON.stringify({
                error: { code: 'blocking_issues', message: 'blocked', details: { outcomes: outs } }
              })
            })
          : route.fallback()
      await page.route(/\/approval$/, handler)
      await page.locator('.rv-detail').getByRole('button', { name: 'Approve', exact: true }).click()
      await page
        .waitForFunction((w) => document.querySelector('.rv-detail .rv-refusal p')?.textContent === w, want, {
          timeout: 10000
        })
        .catch(() => undefined)
      const refusalText = await text('.rv-detail .rv-refusal')
      check(
        'a refused approval for ' +
          (outs.length === 1 ? 'one thing' : 'several things') +
          ' to fix says it so, and lists them, never "blocking"',
        refusalText.startsWith(want) &&
          outs.every((o) => refusalText.includes(o.message)) &&
          !/block/i.test(refusalText),
        refusalText.replace(/\s+/g, ' ').slice(0, 160)
      )
      if (outs.length === 2) await page.screenshot({ path: SHOTS + '/shots/fx-C2-approval-refused.png' })
      await page.unroute(/\/approval$/, handler)
    }
    // the editor: its document cannot be opened, and its Review tab cannot review or approve
    off = await refuse(page, 'GET', new RegExp('/documents/' + NP + '$'), 409, 'brand_kit_missing', KIT)
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + NP)
    await page.waitForSelector('text=This creative could not be opened', { timeout: 15000 })
    check(
      "the editor, with the kit gone, says the creative could not be opened, in the studio's sentence (not a blank, not a spinner)",
      (await body()).includes(KIT)
    )
    await page.screenshot({ path: SHOTS + '/l10-kit-gone-editor.png' })
    await off()
    // (setup) the bulk approval earlier approved this creative, and an approved one is offered no Approve: take its approval back so the panel offers it
    await api('DELETE', docUrl(NP) + '/approval')
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + NP)
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    await tab(page, 'Review')
    off = await refuse(page, 'POST', /\/review$/, 409, 'brand_kit_missing', KIT)
    await page
      .locator('.rv-slot')
      .getByRole('button', { name: /^Review (again|now)/ })
      .first()
      .click()
    await page.waitForSelector('.rv-slot .inline-problem', { timeout: 10000 })
    check(
      "the editor's Review tab shows the studio's sentence when Review is refused",
      (await text('.rv-slot .inline-problem')).includes(KIT)
    )
    await off()
    off = await refuse(page, 'POST', /\/approval$/, 409, 'brand_kit_missing', KIT)
    await page.locator('.rv-slot').getByRole('button', { name: 'Approve', exact: true }).click()
    await page.waitForSelector('.rv-slot .rv-refusal', { timeout: 10000 })
    check('and when Approve is refused', (await text('.rv-slot .rv-refusal')).includes(KIT))
    await page.screenshot({ path: SHOTS + '/l10-kit-gone-editor-approve.png' })
    await off()
    check('(nothing reached the studio: no creative was approved)', (await approvedKeys()).length === 0)

    // the editor's footer while a change is not yet saved: the hold, and neither Approve nor Note nor Review now (an approval then would be of the revision the studio has, and the save would undo it)
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + NP + '?layer=headline')
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    const area = page.locator('[data-content-field]')
    await area.click()
    await page.keyboard.press('Control+End')
    await page.keyboard.type('x')
    await tab(page, 'Review')
    await page.waitForSelector('.rv-slot .rv-appr[data-kind="hold"]', { timeout: 4000 })
    const saveWords = ((await page.locator('.ed-save').textContent()) ?? '').trim()
    check(
      "with a change not yet saved, the editor's footer is the hold and offers no Approve",
      saveWords !== 'Saved' &&
        (await page.locator('.rv-slot .rv-appr[data-kind="hold"]').count()) === 1 &&
        (await page
          .locator('.rv-slot')
          .getByRole('button', { name: /^Approve/ })
          .count()) === 0,
      'save: ' + saveWords + '; footer: ' + (await text('.rv-slot .rv-appr')).replace(/\s+/g, ' ').slice(0, 80)
    )
    check(
      'and no Note and no Review now either',
      (await page.locator('.rv-slot .rv-appr').getByLabel('Note').count()) === 0 &&
        (await page.locator('.rv-slot .rv-appr').getByRole('button', { name: 'Review now' }).count()) === 0
    )
    await waitSaved(page, 15000)
    await resetOverrides(docUrl(NP))
    await api('POST', camp + '/review', {})
  }

  // ---- 18. a creative that shows no picture: a warning, the sentence, the sign, and it can still be approved
  {
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + NP)
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    // the picture of a creative is two layers now: both are hidden for it to show no picture
    for (const layer of ['Backdrop', 'Product']) {
      await page.getByRole('button', { name: 'Hide ' + layer }).click()
      await waitSaved(page)
    }
    await tab(page, 'Review')
    await page.waitForSelector('.rv-slot .rv-appr[data-kind="needsReview"]', { timeout: 15000 })
    await page.locator('.rv-slot').getByRole('button', { name: 'Review now' }).first().click()
    await page.waitForSelector('.rv-slot .rv-group[data-status="toLookAt"]', { timeout: 15000 })
    const panel = await text('.rv-slot')
    const server = (await api('GET', docUrl(NP) + '/review')).json
    const noPicture = server.outcomes.find((o) => o.check === 'required_content' && o.status === 'warning')
    check(
      'with the picture hidden the studio warns, and the panel prints its sentence as sent',
      server.worst === 'warning' &&
        !!noPicture &&
        panel.includes(noPicture.message) &&
        /shows no picture/.test(noPicture.message),
      noPicture?.message
    )
    check(
      'the Review tab wears the warning sign',
      (await panelButton(page, 'Review').locator('.ed-tab-sign').getAttribute('data-tone')) === 'warning'
    )
    check(
      'and the creative can still be approved (a warning does not stop it)',
      await page.locator('.rv-slot').getByRole('button', { name: 'Approve', exact: true }).isEnabled()
    )
    await page.screenshot({ path: SHOTS + '/l10-no-picture-warning.png' })
    await tab(page, 'Design')
    for (const layer of ['Backdrop', 'Product']) {
      await page.getByRole('button', { name: 'Show ' + layer }).click()
      await waitSaved(page)
    }
    await resetOverrides(docUrl(NP))
    await api('POST', camp + '/review', {})
  }

  // ---- 19. the legal line marked required: hiding it blocks the creative (the switch is on the brief)
  {
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    const sw = page.getByLabel('Legal line required').first()
    await sw.waitFor({ timeout: 15000 })
    const legalText = await page.locator('body').innerText()
    check(
      'the brief form offers the switch "Legal line required", with the consequence in its own line',
      legalText.includes('A creative without it is marked To fix.') &&
        !/block/i.test(legalText) &&
        legalText.includes('A size with no room for it fails.')
    )
    const before = (await api('GET', camp)).json.campaign
    await sw.click()
    await page.waitForFunction(() => /All changes saved/.test(document.body.innerText), null, { timeout: 15000 })
    const required = (await api('GET', camp)).json.campaign
    check(
      'switching it on is saved, for that language',
      Object.values(required.copy).filter((c) => c.legalRequired).length === 1 && required.revision > before.revision,
      JSON.stringify(Object.fromEntries(Object.entries(required.copy).map(([l, c]) => [l, c.legalRequired])))
    )
    const enRequired = required.copy.en?.legalRequired === true
    await api('POST', camp + '/review', {})
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + NP)
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    await page.getByRole('button', { name: 'Hide Legal line' }).click()
    await waitSaved(page)
    await tab(page, 'Review')
    await page.waitForSelector('.rv-slot .rv-appr[data-kind="needsReview"]', { timeout: 15000 })
    await page.locator('.rv-slot').getByRole('button', { name: 'Review now' }).first().click()
    await page.waitForSelector('.rv-slot .rv-group[data-status="blocking"]', { timeout: 15000 })
    const server = (await api('GET', docUrl(NP) + '/review')).json
    const out = server.outcomes.find((o) => o.check === 'required_content' && o.status === 'blocking')
    check(
      "with the legal line required and hidden the review is To fix, in the studio's sentence naming the layer",
      enRequired &&
        server.worst === 'blocking' &&
        !!out &&
        (await text('.rv-slot')).includes(out.message) &&
        out.layerId === 'legal',
      out?.message
    )
    check(
      'with it blocked the panel offers no Approve, and says why beside the layer to edit',
      (await page
        .locator('.rv-slot')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0 &&
        (await text('.rv-slot .rv-group[data-status="blocking"]')).includes(out.message) &&
        (await page.locator('.rv-slot .rv-appr-fixes').getByRole('button', { name: 'Edit Legal line' }).count()) === 1,
      (await text('.rv-slot .rv-appr')).replace(/\s+/g, ' ').slice(0, 100)
    )
    await page.screenshot({ path: SHOTS + '/l10-legal-required-blocked.png' })
    await tab(page, 'Design')
    await page.getByRole('button', { name: 'Show Legal line' }).click()
    await waitSaved(page)
    await resetOverrides(docUrl(NP))
    await page.goto(BASE + '/campaigns/' + CAMPAIGN)
    await sw.waitFor({ timeout: 15000 })
    await sw.click()
    await page.waitForFunction(() => /All changes saved/.test(document.body.innerText), null, { timeout: 15000 })
    const back = (await api('GET', camp)).json.campaign
    check(
      '(teardown) the switch is off again, as it was found',
      Object.values(back.copy).every((c) => !c.legalRequired)
    )
    await api('POST', camp + '/review', {})
  }

  // A request the browser cancels when the page is left (a stream of job events, a list still loading) is not a failure.
  const real = pageErrors.filter((e) => !/net::ERR_ABORTED/.test(e))
  pageErrors.length = 0
  pageErrors.push(...real)
  check(
    'no page error, failed request or server error during the run (requests cancelled by leaving a page are not counted)',
    pageErrors.length === 0,
    pageErrors.join(' | ').slice(0, 300)
  )
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    String(e?.stack ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' | ')
  )
  try {
    await shot(page, 'failure')
  } catch {
    /* the page is gone */
  }
} finally {
  mark('end')
  await browser.close()
  // ---- undo everything this run changed
  for (const c of (await matrixNow()).cells)
    if (c.approved || c.approvalStale) await api('DELETE', docUrl(c.key) + '/approval')
  for (const key of [K, Y, X, NP].filter(Boolean)) await resetOverrides(docUrl(key))
  for (const key of READY) {
    const rb = await api('POST', docUrl(key) + '/rebuild', { restoreSlots: ['backdrop'] })
    check('(teardown) ' + key + ' gets its backdrop back', rb.status === 200, String(rb.status))
  }
  await api('POST', camp + '/review', {})
  const end = await countsNow()
  console.log('restored: ' + end.approved + ' approved, ' + end.blocking + ' blocking, ' + end.warnings + ' warnings')
}
process.exit(await finish(pageErrors))
