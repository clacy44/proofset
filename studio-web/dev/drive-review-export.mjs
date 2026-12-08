/*
 * Drives the two rebuilt screens, Creative review and Export, in a real browser against a real studio server (no mock),
 * one scope item after another, each USED rather than looked at:
 *   - one segmented control, All / To fix / To look at / Ready / Approved, each with its count, in place of seven tiles; the
 *     counts agree with the studio's own; the sixth state, Needs review, is the badge of a creative that was changed after
 *     its review; every row says its state in the five words; languages are named, never shown as codes;
 *   - the footer of a creative's panel follows its state:
 *       To fix       the reason and the one action that helps (a layer to edit, a picture to replace: one button for each cause),
 *                    and no Approve, no note, and no approval request sent;
 *       Needs review "Changed since the review." and Review now, no Approve;
 *       Ready        a note, "Approve and next" (the one primary action) and Approve; Approve alone only when no other creative waits;
 *       Approved     says so once, with the time and the note, and offers "Remove approval";
 *   - "Approve and next" records the approval, moves to the next creative that waits for a person, and hands it the keyboard focus;
 *   - "Approve all ready" approves the Ready creatives of what is shown, the number on the button is the number approved;
 *   - Export: the choices are Approved / All, with counts; the result lists files by the name of the creative (product,
 *     format, language: no file names, ids or codes), each with its state badge in the same words; the history says "Latest".
 * Every change it makes is undone at the end (approvals removed, headlines reset, reviews run again). It leaves the exports it
 * made in the campaign's history (the studio has no way to delete an export).
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-review-export.mjs
 *
 * BASE serves the app as built and proxies /api to the studio server. Environment: CAMPAIGN, SHOTS, CHROME_PATH (see drive-lib.mjs).
 */
import { BASE, CAMPAIGN, SHOTS, api, check, finish, openBrowser, resetOverrides, setHeadline } from './drive-lib.mjs'

const K1 = 'maple-style-syrup/story/en' // blocked by a prohibited word in its headline
const K2 = 'hot-cake-mix/story/en' // changed after its review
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
const shot = (page, name) => page.screenshot({ path: SHOTS + '/rx-' + name + '.png' })
const reviewUrl = (key) =>
  BASE + '/campaigns/' + CAMPAIGN + '/review' + (key ? '?creative=' + encodeURIComponent(key) : '')
/** The words of the vocabulary, by the state a row of the review is in. */
const WORD = {
  blocked: 'To fix',
  warning: 'To look at',
  notChecked: 'To look at',
  passed: 'Ready',
  approved: 'Approved',
  outOfDate: 'Needs review',
  notReviewed: 'Needs review'
}
const WORDS = ['To fix', 'To look at', 'Ready', 'Approved', 'Needs review']
const LANGUAGE_CODE = /\b(es-MX|es-mx|EN|ES|MX)\b/

// ---------------------------------------------------------------- a known start
const health = await api('GET', BASE + '/api/health')
check("the studio answers through the app's proxy", health.status === 200 && health.json.ok === true, BASE)
for (const key of [K1, K2]) await resetOverrides(docUrl(key))
for (const c of (await matrixNow()).cells)
  if (c.approved || c.approvalStale) await api('DELETE', docUrl(c.key) + '/approval')
await api('POST', camp + '/review', {})
// The seeded creatives all carry a generated backdrop, and a generated picture is "not checked" for lettering, so none of them reads Ready.
// A few are made Ready on purpose, the way a person would: their backdrop layer is deleted (the review then finds nothing to look at).
// finally{} puts the layer back by a rebuild that restores the slot.
const READY = [
  'hot-cake-mix/social-landscape/en',
  'hot-cake-mix/widescreen/en',
  'hot-cake-mix/social-portrait/en',
  'hot-cake-mix/medium-rectangle/en'
]
// The set-up, the review and the opening of the browser share one guard: when any of them fails the four creatives get their backdrop back before the failure goes on.
let start, session
try {
  for (const key of READY) {
    const cur = (await api('GET', docUrl(key))).json.document
    const doc = JSON.parse(JSON.stringify(cur))
    doc.layers = doc.layers.filter((l) => l.id !== 'backdrop')
    doc.removedSlots = [...(cur.removedSlots ?? []), 'backdrop']
    await api('PUT', docUrl(key), { baseRevision: cur.revision, document: doc })
  }
  await api('POST', camp + '/review', {})
  start = await matrixNow()
  session = await openBrowser()
} catch (e) {
  for (const key of READY) await api('POST', docUrl(key) + '/rebuild', { restoreSlots: ['backdrop'] })
  throw e
}
check(
  '(setup) four creatives are made Ready on purpose: the backdrop layer is taken out and the review passes',
  start.cells.filter((c) => READY.includes(c.key)).every((c) => c.worst === 'pass' || c.worst === 'info'),
  JSON.stringify(start.cells.filter((c) => READY.includes(c.key)).map((c) => c.worst))
)
check(
  'starts with 60 creatives, none approved, none edited',
  start.cells.length === 60 && start.cells.every((c) => c.exists && !c.approved && c.worst != null),
  start.cells.length + ' cells'
)
const productName = new Map(start.products.map((p) => [p.id, p.name]))
const formatName = new Map(start.formats.map((f) => [f.id, f.name]))
const LANGUAGE = { en: 'English', 'es-MX': 'Spanish (Mexico)' }
const nameOf = (key) => {
  const [p, f, ...l] = key.split('/')
  return [productName.get(p), formatName.get(f), LANGUAGE[l.join('/')]].join(', ')
}

const { browser, page, pageErrors, mark } = session
const approvalPosts = []
const reviewPosts = []
page.on('request', (r) => {
  const u = r.url().replace(BASE, '')
  if (r.method() === 'POST' && u.endsWith('/approval')) approvalPosts.push({ url: u, body: r.postData() ?? '' })
  if (r.method() === 'POST' && u.endsWith('/review')) reviewPosts.push({ url: u, body: r.postData() ?? '' })
})
const text = (sel) => page.locator(sel).first().innerText()
const segN = async (value) =>
  Number(await page.locator('.rv-bar .seg button[data-value="' + value + '"] .seg-count').innerText())
const rowState = (key) => page.locator('.rv-row[data-key="' + key + '"]').getAttribute('data-state')
const rowKeys = () =>
  page.evaluate(() =>
    [...document.querySelectorAll('.rv-row')].map((r) => ({
      key: r.getAttribute('data-key'),
      state: r.getAttribute('data-state')
    }))
  )
const settled = async () => {
  await page.waitForSelector('.rv-bar .seg', { timeout: 20000 })
  await page.waitForFunction(() => !document.body.innerText.includes('Reading the review of'), null, { timeout: 30000 })
}
const openDetail = async (key) => {
  await page.locator('.rv-row[data-key="' + key + '"]').click()
  await page.waitForFunction((k) => document.querySelector('.rv-detail')?.getAttribute('data-key') === k, key, {
    timeout: 10000
  })
  await page.waitForSelector('.rv-appr', { timeout: 10000 })
}
const waitApprovedWhen = () =>
  page
    .locator('.rv-detail [data-testid="approval-when"]')
    .waitFor({ timeout: 10000 })
    .catch(() => {})
const WAITING = ['passed', 'warning', 'notChecked']

try {
  // ---- 1. the segmented control, the words of the states, language names
  await page.goto(reviewUrl())
  await settled()
  const labels = (await page.locator('.rv-bar .seg button').allInnerTexts()).map((t) => t.replace(/\s*\d+$/, '').trim())
  check(
    'one segmented control: All, To fix, To look at, Ready, Approved',
    labels.join('|') === 'All|To fix|To look at|Ready|Approved',
    labels.join('|')
  )
  check('and no tiles (the seven tiles are gone)', (await page.locator('.rv-tile').count()) === 0)
  const counts0 = await countsNow()
  const m0 = await matrixNow()
  const seg0 = {
    toFix: await segN('toFix'),
    toLookAt: await segN('toLookAt'),
    ready: await segN('ready'),
    approved: await segN('approved')
  }
  const needReview0 = await page.locator('.rv-row[data-state="outOfDate"], .rv-row[data-state="notReviewed"]').count()
  check(
    'All is 60, and the four states with Needs review add up to it',
    (await segN('all')) === 60 && seg0.toFix + seg0.toLookAt + seg0.ready + seg0.approved + needReview0 === 60,
    JSON.stringify(seg0)
  )
  check(
    "To fix agrees with the studio's blocking count, To look at with its warnings and what it could not check, Ready with the passes",
    seg0.toFix === counts0.blocking &&
      seg0.toLookAt === counts0.warnings + m0.cells.filter((c) => c.worst === 'notChecked').length &&
      seg0.ready === m0.cells.filter((c) => c.worst === 'pass' || c.worst === 'info').length,
    JSON.stringify(seg0)
  )
  // the top bar's tally says the same: the segmented control's words, order and numbers ("To fix 0" shown, a state nobody is in left out), then how many need review
  const tallyText = async () => (await page.locator('.top .tally').innerText()).replace(/\s+/g, ' ').trim()
  const tallyWords = (s, needs) =>
    [
      '60 creatives',
      'To fix ' + s.toFix,
      ...(s.toLookAt ? ['To look at ' + s.toLookAt] : []),
      ...(s.ready ? ['Ready ' + s.ready] : []),
      ...(s.approved ? ['Approved ' + s.approved] : []),
      ...(needs ? [needs + (needs === 1 ? ' needs review' : ' need review')] : [])
    ].join(' \u00b7 ')
  const tallyShown = await page
    .waitForFunction(
      (want) => document.querySelector('.top .tally')?.innerText.replace(/\s+/g, ' ').trim() === want,
      tallyWords(seg0, needReview0),
      { timeout: 15000 }
    )
    .then(
      () => true,
      () => false
    )
  check(
    'the top bar\'s tally says what the segmented control says: the same states, in its order, with its numbers, and no "issues"',
    tallyShown && !/issue/i.test(await tallyText()),
    (await tallyText()) + ' vs ' + tallyWords(seg0, needReview0)
  )
  const fixColour = await page.locator('.top .tally [data-state="toFix"]').evaluate((e) => getComputedStyle(e).color)
  const plainColour = await page.locator('.top .tally').evaluate((e) => getComputedStyle(e).color)
  check(
    '"To fix" is in the tally even at zero, and is red only when something is to fix',
    counts0.blocking > 0 ? fixColour !== plainColour : /To fix 0/.test(await tallyText()) && fixColour === plainColour,
    (await tallyText()) + ' ' + fixColour + ' / ' + plainColour
  )
  await shot(page, 'tally')
  const rows0 = await rowKeys()
  const words0 = await page.locator('.rv-row .sbadge').allInnerTexts()
  check(
    'every row says its state in one of the five words, the right one for the state it is in',
    rows0.length === 60 && words0.length === 60 && words0.every((w, i) => w.trim() === WORD[rows0[i].state]),
    [...new Set(words0.map((w) => w.trim()))].join(', ')
  )
  const listText = await text('.rv-list')
  check(
    'languages are named, never shown as codes',
    listText.includes('English') && listText.includes('Spanish (Mexico)') && !LANGUAGE_CODE.test(listText)
  )
  await page.getByRole('button', { name: /^All languages, language/ }).click()
  const menu = (await page.getByRole('menuitemradio').allInnerTexts()).map((t) => t.replace(/\s+/g, ' ').trim())
  check(
    'the language menu names the languages, with how many creatives each holds',
    menu.length === 3 &&
      /^All languages \(60\)$/.test(menu[0]) &&
      /^English \(30\)$/.test(menu[1]) &&
      /^Spanish \(Mexico\) \(30\)$/.test(menu[2]),
    menu.join(' | ')
  )
  await shot(page, 'language-menu')
  await page.keyboard.press('Escape')
  for (const [value, expectN, words] of [
    ['toLookAt', seg0.toLookAt, ['To look at']],
    ['ready', seg0.ready, ['Ready']],
    ['approved', 0, []],
    ['all', 60, WORDS]
  ]) {
    await page.locator('.rv-bar .seg button[data-value="' + value + '"]').click()
    const shown = await page.locator('.rv-row').count()
    const wordsShown = (await page.locator('.rv-row .sbadge').allInnerTexts()).map((t) => t.trim())
    check(
      'choosing "' + value + '" shows exactly its creatives, each with that word',
      shown === expectN && wordsShown.every((w) => words.includes(w)),
      shown + ' shown'
    )
  }
  await page.locator('.rv-bar .seg button[data-value="ready"]').click()
  await shot(page, 'review-ready-filter')
  await page.locator('.rv-bar .seg button[data-value="all"]').click()

  // ---- 2. To fix: the reason, the one action that helps, no Approve
  const put1 = await setHeadline(docUrl(K1), HEADLINE_FREE)
  const rev1 = await api('POST', docUrl(K1) + '/review')
  check(
    '(setup) a prohibited word in a headline blocks the creative',
    put1.status === 200 && rev1.json?.worst === 'blocking',
    rev1.json?.worst
  )
  const legal = rev1.json.outcomes.find((o) => o.check === 'legal_prohibited_word')
  await page.goto(reviewUrl(K1))
  await settled()
  await page.waitForSelector('.rv-detail[data-state="blocked"]', { timeout: 15000 })
  approvalPosts.length = 0
  const foot1 = await text('.rv-appr')
  check(
    'its row and its panel say To fix',
    (await page.locator('.rv-row[data-key="' + K1 + '"] .sbadge').innerText()).trim() === 'To fix' &&
      (await page.locator('.rv-detail-title .sbadge').innerText()).trim() === 'To fix'
  )
  // The foot no longer repeats the studio's sentence (the To fix list of the same panel carries it): the foot says it cannot be approved yet and offers the fix.
  check(
    "the footer says it cannot be approved yet, and the studio's reason stands in the To fix list of the same panel",
    foot1.includes("Can't be approved yet") &&
      (await page.locator('.rv-detail .rv-group[data-status="blocking"]').innerText()).includes(legal.message),
    foot1.replace(/\s+/g, ' ').slice(0, 140)
  )
  check(
    'there is no Approve, no Approve and next, and no note field',
    (await page
      .locator('.rv-detail')
      .getByRole('button', { name: /^Approve/ })
      .count()) === 0 && (await page.locator('.rv-detail').getByLabel('Note (optional)').count()) === 0
  )
  check(
    'one cause, one action: "Edit Headline", and it is the only button of the footer',
    (await page.locator('.rv-appr button, .rv-appr a').count()) === 1 &&
      (await page.locator('.rv-appr-fixes').getByRole('button', { name: 'Edit Headline' }).count()) === 1
  )
  check('and nothing was sent to the studio to approve it', approvalPosts.length === 0)
  await shot(page, 'review-to-fix')
  // two causes (the studio's answer for the list is changed in the browser only: the app cannot make a stand-in picture without a generation)
  await page.route(/\/campaigns\/[^/]+\/reviews$/, async (route) => {
    const res = await route.fetch()
    const json = await res.json()
    const r = json.results.find((x) => x.key === K1)
    if (r)
      r.outcomes = [
        ...r.outcomes,
        {
          check: 'placeholder_image',
          status: 'blocking',
          message: 'The hero picture is the stand-in the studio makes without a provider.'
        }
      ]
    await route.fulfill({ response: res, json })
  })
  await page.goto(reviewUrl(K1))
  await settled()
  await page.waitForSelector('.rv-detail[data-state="blocked"]', { timeout: 15000 })
  const fixes = await page.locator('.rv-appr-fixes > *').allInnerTexts()
  check(
    'two causes, two actions, one each: the layer to edit and the picture to replace',
    fixes
      .map((t) => t.trim())
      .sort()
      .join('|') === 'Edit Headline|Replace picture',
    fixes.join('|')
  )
  check(
    '"Replace picture" goes to the pictures of that product',
    ((await page.getByRole('link', { name: 'Replace picture' }).getAttribute('href')) ?? '').includes(
      '/generate?product=maple-style-syrup'
    )
  )
  check(
    'and still no Approve',
    (await page
      .locator('.rv-detail')
      .getByRole('button', { name: /^Approve/ })
      .count()) === 0
  )
  await shot(page, 'review-to-fix-two-causes')
  await page.unroute(/\/campaigns\/[^/]+\/reviews$/)
  // C2: a failed check with nothing to quote (the studio's answer for the list is changed in the browser only) is a "To fix" row whose reason line is "A check failed.", not "blocking"
  await page.route(/\/campaigns\/[^/]+\/reviews$/, async (route) => {
    const res = await route.fetch()
    const json = await res.json()
    const r = json.results.find((x) => x.key === K1)
    if (r) r.outcomes = []
    await route.fulfill({ response: res, json })
  })
  await page.goto(reviewUrl(K1))
  await settled()
  await page.waitForSelector('.rv-detail[data-state="blocked"]', { timeout: 15000 })
  const failedReason = ((await page.locator('.rv-row[data-key="' + K1 + '"] .rv-reason').innerText()) ?? '').trim()
  check(
    'C2 a To fix row with no outcome to quote says "A check failed"',
    failedReason === 'A check failed' && !/block/i.test(failedReason),
    failedReason
  )
  await page.screenshot({ path: SHOTS + '/shots/fx-C2-review-reason-check-failed.png' })
  await page.unroute(/\/campaigns\/[^/]+\/reviews$/)
  // W3.11: the jump to the editor has one name on the review screen. A blocking outcome that names no layer and no picture
  // (the studio's answer for the list is changed in the browser only) leaves the footer's plain way into the editor.
  await page.route(/\/campaigns\/[^/]+\/reviews$/, async (route) => {
    const res = await route.fetch()
    const json = await res.json()
    const r = json.results.find((x) => x.key === K1)
    if (r) r.outcomes = [{ check: 'safe_area', status: 'blocking', message: 'Something sits outside the safe area.' }]
    await route.fulfill({ response: res, json })
  })
  await page.goto(reviewUrl(K1))
  await settled()
  await page.waitForSelector('.rv-detail[data-state="blocked"]', { timeout: 15000 })
  const editorHref = '/campaigns/' + CAMPAIGN + '/editor/' + K1
  const inFooter = page.locator('.rv-appr').getByRole('link', { name: 'Open in editor', exact: true })
  const inHead = page.locator('.rv-detail-title').getByRole('link', { name: 'Open in editor', exact: true })
  check(
    'W3.11 the footer and the head of the panel both say "Open in editor", and both go to the creative in the editor',
    (await inFooter.count()) === 1 &&
      (await inHead.count()) === 1 &&
      (await inFooter.getAttribute('href')) === editorHref &&
      (await inHead.getAttribute('href')) === editorHref,
    (await inFooter.getAttribute('href')) + ' | ' + (await inHead.getAttribute('href'))
  )
  check('W3.11 and the review says "Open editor" nowhere', !/\bOpen editor\b/.test(await body(page)))
  await shot(page, 'review-open-in-editor')
  await page.screenshot({ path: SHOTS + '/shots/fx-W3.11-review-open-in-editor.png' })
  await page.unroute(/\/campaigns\/[^/]+\/reviews$/)
  await page.goto(reviewUrl(K1))
  await settled()
  await page.locator('.rv-appr-fixes').getByRole('button', { name: 'Edit Headline' }).click()
  await page.waitForURL('**/editor/**')
  check(
    '"Edit Headline" opens the editor on that layer',
    page.url().includes('/editor/' + K1) && page.url().includes('layer=headline'),
    page.url().replace(BASE, '')
  )
  await resetOverrides(docUrl(K1))
  await api('POST', docUrl(K1) + '/review')

  // ---- 3. Needs review: the reason, one action
  const put2 = await setHeadline(docUrl(K2), 'Slow mornings, golden')
  check('(setup) a creative is changed after its review', put2.status === 200)
  await page.goto(reviewUrl(K2))
  await settled()
  await page.waitForSelector('.rv-detail[data-state="outOfDate"]', { timeout: 15000 })
  const foot2 = await text('.rv-appr')
  check(
    'its row and its panel say Needs review',
    (await page.locator('.rv-row[data-key="' + K2 + '"] .sbadge').innerText()).trim() === 'Needs review' &&
      (await page.locator('.rv-detail-title .sbadge').innerText()).trim() === 'Needs review'
  )
  check(
    'the footer says why, once, and offers Review now and nothing else',
    foot2.includes('Changed since the review.') &&
      (await page.locator('.rv-appr button, .rv-appr a').count()) === 1 &&
      (await page.locator('.rv-appr').getByRole('button', { name: 'Review now' }).count()) === 1 &&
      (await page
        .locator('.rv-detail')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0,
    foot2.replace(/\s+/g, ' ')
  )
  await shot(page, 'review-needs-review')
  reviewPosts.length = 0
  await page.locator('.rv-appr').getByRole('button', { name: 'Review now' }).click()
  await page.waitForFunction(
    (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') !== 'outOfDate',
    K2,
    { timeout: 30000 }
  )
  await page
    .waitForFunction(() => !document.querySelector('.rv-appr')?.innerText.includes('Changed since the review.'), null, {
      timeout: 15000
    })
    .catch(() => {})
  check(
    'Review now reviews exactly that creative, and the footer follows its new state',
    reviewPosts.length === 1 && reviewPosts[0].url.includes(K2),
    reviewPosts.map((r) => r.url).join(' ')
  )
  check(
    'it no longer says Needs review',
    !(await text('.rv-detail')).includes('Changed since the review.') &&
      (await page.locator('.rv-row[data-key="' + K2 + '"] .sbadge').innerText()).trim() !== 'Needs review'
  )
  await resetOverrides(docUrl(K2))
  await api('POST', docUrl(K2) + '/review')

  // ---- 4. Ready: Approve and next, which moves on to the next creative that waits for a person
  await page.goto(reviewUrl())
  await settled()
  const order = await rowKeys()
  const waiting = order.filter((r) => WAITING.includes(r.state))
  const A = waiting[0].key
  const B = waiting[1].key
  const Z = waiting[waiting.length - 1].key
  await openDetail(A)
  const names = await page.locator('.rv-appr-row button').allInnerTexts()
  check(
    'a creative that can be approved offers a note, "Approve and next" first (the one primary action) and Approve',
    names.map((t) => t.trim()).join('|') === 'Approve and next|Approve' &&
      (await page.locator('.rv-detail').getByLabel('Note (optional)').count()) === 1,
    names.join('|')
  )
  check(
    'the primary one is Approve and next: Approve is the quieter button',
    /\bprimary\b/.test(await page.locator('.rv-appr-row button').first().getAttribute('class')) &&
      !/\bprimary\b/.test(await page.locator('.rv-appr-row button').nth(1).getAttribute('class'))
  )
  await shot(page, 'review-ready')
  approvalPosts.length = 0
  await page.locator('.rv-detail').getByLabel('Note (optional)').fill('Looks right.')
  await page.getByRole('button', { name: 'Approve and next' }).click()
  await page.waitForFunction((k) => document.querySelector('.rv-detail')?.getAttribute('data-key') === k, B, {
    timeout: 15000
  })
  await page.waitForFunction(
    (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') === 'approved',
    A,
    { timeout: 15000 }
  )
  check(
    'Approve and next sends one approval, for that creative, with its note',
    approvalPosts.length === 1 &&
      approvalPosts[0].url.includes('/documents/' + A + '/approval') &&
      JSON.parse(approvalPosts[0].body).note === 'Looks right.',
    approvalPosts.map((p) => p.url).join(' ')
  )
  check(
    'it moved to the next creative that waits, which is the next one of the list that is Ready or To look at',
    decodeURIComponent(page.url()).includes('creative=' + B) && (await rowState(A)) === 'approved',
    page.url().replace(BASE, '')
  )
  check(
    'the creative approved says Approved in the list',
    (await page.locator('.rv-row[data-key="' + A + '"] .sbadge').innerText()).trim() === 'Approved'
  )
  const focus = await page.evaluate(() => ({
    inFooter: !!document.activeElement?.closest('.rv-appr'),
    label: document.activeElement?.textContent?.trim()
  }))
  check(
    'the keyboard focus is on the first button of the new footer (a person can press Enter again)',
    focus.inFooter && /^Approve/.test(focus.label ?? ''),
    JSON.stringify(focus)
  )
  check('the toast says "Approved." (the one thing said)', (await body(page)).includes('Approved.'))
  await shot(page, 'review-approve-and-next')
  approvalPosts.length = 0
  await page.locator('.rv-detail').getByRole('button', { name: 'Approve', exact: true }).click()
  await page.waitForFunction(
    (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') === 'approved',
    B,
    { timeout: 15000 }
  )
  await waitApprovedWhen()
  check(
    'Approve alone approves and stays on the creative',
    approvalPosts.length === 1 &&
      approvalPosts[0].url.includes('/documents/' + B + '/approval') &&
      page.url().includes(encodeURIComponent(B))
  )
  check(
    'an approved creative says so once: one badge, the time, and "Remove approval" in place of Approve',
    (await page.locator('.rv-detail-title .sbadge').count()) === 1 &&
      (await page.locator('.rv-detail-title .sbadge').innerText()).trim() === 'Approved' &&
      (await page.locator('[data-testid="approval-when"]').count()) === 1 &&
      (await page.locator('.rv-appr').getByRole('button', { name: 'Remove approval' }).count()) === 1 &&
      (await page
        .locator('.rv-detail')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0
  )
  await shot(page, 'review-approved')
  await openDetail(A)
  await waitApprovedWhen()
  check('the first one shows its note beside the time', (await text('.rv-appr')).includes('Looks right.'))
  await page.locator('.rv-appr').getByRole('button', { name: 'Remove approval' }).click()
  await page.waitForFunction(
    (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') !== 'approved',
    A,
    { timeout: 15000 }
  )
  check(
    '"Remove approval" takes it out of the studio\'s count and the creative waits for a person again',
    (await approvedKeys()).join() === [B].join() &&
      (await page.locator('.rv-detail').getByRole('button', { name: 'Approve and next' }).count()) === 1
  )
  // the last creative that waits goes on from the top of the list while another waits (Approve alone only when nothing else waits: reviewModel.test.tsx)
  await openDetail(Z)
  check(
    'the last creative waiting still has "Approve and next", which goes on from the top of the list',
    (await page.getByRole('button', { name: 'Approve and next' }).count()) === 1 &&
      (await page.locator('.rv-detail').getByRole('button', { name: 'Approve', exact: true }).count()) === 1
  )

  // ---- 5. Approve all ready: the Ready creatives of what is shown
  await api('DELETE', docUrl(B) + '/approval')
  const m1 = await matrixNow()
  const readyIn = (p, l) =>
    m1.cells.filter(
      (c) => c.productId === p && c.locale === l && (c.worst === 'pass' || c.worst === 'info') && !c.approved
    ).length
  let pick
  for (const p of m1.products)
    for (const l of m1.locales)
      if (!pick && readyIn(p.id, l) > 0 && readyIn(p.id, l) < 25) pick = { product: p, locale: l, n: readyIn(p.id, l) }
  check(
    '(setup) a product and a language with some Ready creatives',
    !!pick,
    pick ? pick.product.name + ', ' + pick.locale + ': ' + pick.n : 'none'
  )
  await page.goto(reviewUrl())
  await settled()
  await page.getByRole('button', { name: /^All products, product/ }).click()
  await page.getByRole('menuitemradio', { name: new RegExp('^' + pick.product.name) }).click()
  await page.getByRole('button', { name: /^All languages, language/ }).click()
  await page
    .getByRole('menuitemradio', { name: new RegExp('^' + LANGUAGE[pick.locale].replace(/[()]/g, '\\$&')) })
    .click()
  const bulkLabel = (await page.getByRole('button', { name: /^Approve all ready/ }).innerText()).trim()
  check(
    '"Approve all ready" counts the Ready creatives of what is shown, not of the whole campaign',
    bulkLabel === 'Approve all ready (' + pick.n + ')' && (await segN('ready')) === pick.n,
    bulkLabel
  )
  await page.getByRole('button', { name: /^Approve all ready/ }).click()
  const dlg = await text('dialog[open]')
  check(
    'the sheet says how many before it starts, in the words of the screen',
    dlg.includes('Approve ' + pick.n + ' creatives?') && dlg.includes('To approve'),
    dlg.replace(/\s+/g, ' ').slice(0, 120)
  )
  check(
    'W3.12 the sheet\'s row says "To approve" with the number, and does not say they are already approved',
    new RegExp('To approve\\s*' + pick.n + '\\b').test(dlg) && !/creatives approved/i.test(dlg),
    dlg.replace(/\s+/g, ' ').slice(0, 120)
  )
  await shot(page, 'review-approve-all-ready')
  await page.screenshot({ path: SHOTS + '/shots/fx-W3.12-approve-all-sheet.png' })
  approvalPosts.length = 0
  await page
    .locator('dialog[open]')
    .getByRole('button', { name: 'Approve ' + pick.n + ' creatives' })
    .click()
  await page.waitForFunction(
    (n) => new RegExp('Approved ' + n + ' of ' + n + ' creatives').test(document.body.innerText),
    pick.n,
    { timeout: 60000 }
  )
  const after5 = await approvedKeys()
  check(
    'it approved exactly those creatives, one request each, and no other',
    approvalPosts.length === pick.n &&
      after5.length === pick.n &&
      after5.every((k) => k.startsWith(pick.product.id + '/') && k.endsWith('/' + pick.locale)),
    after5.length + ' approved'
  )
  await page
    .waitForFunction(
      (n) => Number(document.querySelector('.rv-bar .seg button[data-value="approved"] .seg-count')?.textContent) === n,
      pick.n,
      { timeout: 15000 }
    )
    .catch(() => {})
  check(
    'the segmented control follows: Approved counts them, Ready is empty for what is shown',
    (await segN('approved')) === pick.n && (await segN('ready')) === 0
  )

  // ---- 6. Export: the choices in the words of the review
  await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/export')
  await page.getByRole('radio', { name: /^Approved/ }).waitFor({ timeout: 20000 })
  const radios = (await page.locator('.ex-choice').allInnerTexts()).map((t) => t.replace(/\s+/g, ' ').trim())
  check(
    'the choices are Approved and All (Selected too, when the matrix brings a selection), with their counts',
    radios.length === 2 &&
      radios[0].startsWith('Approved') &&
      radios[0].endsWith(' ' + pick.n) &&
      radios[1].startsWith('All') &&
      radios[1].endsWith(' 60'),
    radios.join(' | ')
  )
  const bodyEx = await body(page)
  check(
    'the old wording is gone',
    !/Approved creatives only|Every created creative|The creatives you selected/.test(bodyEx)
  )
  check(
    'Approved is chosen when something is approved',
    await page.getByRole('radio', { name: /^Approved/ }).isChecked()
  )
  await shot(page, 'export-start')
  await page.getByRole('group', { name: 'File type' }).getByRole('button', { name: 'JPEG' }).click()
  const startBtn = page.getByRole('button', { name: 'Export ' + pick.n + ' creatives' })
  const heightBefore = (await startBtn.boundingBox()).height
  await startBtn.click()
  // W3.7: while the export runs, the button keeps its height (the note is under it, not beside it)
  const sawNote = await page
    .getByText('An export is running.')
    .waitFor({ timeout: 10000 })
    .then(
      () => true,
      () => false
    )
  const heightDuring = (await startBtn.boundingBox()).height
  const noteBox = sawNote ? await page.locator('.ex-start-note').boundingBox() : null
  const btnBox = await startBtn.boundingBox()
  check(
    'W3.7 the Export button keeps its height while an export runs, and the note sits under it, not beside it',
    sawNote &&
      Math.abs(heightDuring - heightBefore) < 0.6 &&
      heightBefore > 30 &&
      noteBox.y >= btnBox.y + btnBox.height - 1,
    heightBefore +
      ' px before, ' +
      heightDuring +
      ' px during, note ' +
      (noteBox ? 'at y=' + Math.round(noteBox.y) : 'not seen')
  )
  if (sawNote) {
    await shot(page, 'export-running')
    await page.screenshot({ path: SHOTS + '/shots/fx-W3.7-export-running.png' })
  }
  await page.waitForSelector('.ex-result', { timeout: 120000 })
  // W3.6: the finished card says it is finished
  const jobTitle = (await text('.jp h3')).trim()
  check(
    'W3.6 the finished card is titled "Exported N creatives as JPEG", not "Exporting"',
    jobTitle === 'Exported ' + pick.n + ' creatives as JPEG' &&
      /^Finished in/.test((await text('.jp .jp-line')).trim()),
    jobTitle
  )
  // W2.7 (the part the chair kept): when an export finishes, the keyboard focus is on its Download ZIP
  const focusOnZip = await page
    .waitForFunction(
      () =>
        document.activeElement?.tagName === 'A' &&
        document.activeElement.textContent?.trim() === 'Download ZIP' &&
        !!document.activeElement.closest('.ex-result'),
      null,
      { timeout: 5000 }
    )
    .then(
      () => true,
      () => false
    )
  check(
    'W2.7 when the export finishes, the keyboard focus is on its Download ZIP',
    focusOnZip,
    await page.evaluate(
      () => document.activeElement?.tagName + ' ' + (document.activeElement?.textContent ?? '').trim().slice(0, 30)
    )
  )
  await page.locator('.ex-result details').evaluate((d) => (d.open = true))
  const files = await page.locator('.ex-result .ex-files li').allInnerTexts()
  // a row is two lines: the product, then "Format · Language"; read back as the one name the check compares
  const fileNames = files.map((f) => {
    const [product = '', detail = ''] = f.split('\n').map((s) => s.trim())
    return product + ', ' + detail.replace(' \u00b7 ', ', ')
  })
  const expected = after5.map(nameOf).sort()
  check(
    'the result lists the files by the name of the creative (product, format, language), as many as were approved',
    files.length === pick.n && JSON.stringify([...fileNames].sort()) === JSON.stringify(expected),
    fileNames[0]
  )
  const fileText = await text('.ex-result .ex-files')
  check(
    'no file name, no id and no language code on it',
    !/\.jpg|\.png|ast_|job_/.test(fileText) && !LANGUAGE_CODE.test(fileText)
  )
  check(
    'each file carries its state in the words of the review: Approved',
    (await page.locator('.ex-result .ex-files .sbadge').allInnerTexts()).every((t) => t.trim() === 'Approved') &&
      (await page.locator('.ex-result .notice').count()) === 0
  )
  await shot(page, 'export-result')
  const zipHref = await page.getByRole('link', { name: 'Download ZIP' }).first().getAttribute('href')
  const zipRes = await page.evaluate(async (h) => {
    const r = await fetch(h)
    const b = new Uint8Array(await r.arrayBuffer())
    return { status: r.status, magic: String.fromCharCode(b[0], b[1]) }
  }, zipHref)
  check(
    'the Download ZIP link answers with a ZIP',
    zipRes.status === 200 && zipRes.magic === 'PK',
    JSON.stringify(zipRes)
  )
  // W3.6: the export shown under "Your export" is not listed again under "Earlier exports"
  const zipLinks = await page
    .locator('a[download]')
    .evaluateAll((as, h) => as.filter((a) => a.getAttribute('href') === h).length, zipHref)
  check(
    'W3.6 one export is listed once: its Download ZIP is on the page once, not again under Earlier exports',
    zipLinks === 1,
    zipLinks + ' links to ' + zipHref
  )
  check(
    'W3.6 no earlier export is called Latest while the newest one is the one shown above',
    (await page.locator('.ex-hrow .ex-latest').count()) === 0
  )
  await shot(page, 'export-done-once')
  await page.screenshot({ path: SHOTS + '/shots/fx-W3.6-export-done.png' })
  // after a reload nothing is shown above, so the same export is listed, as Latest
  await page.reload()
  await page.waitForSelector('.ex-hrow', { timeout: 20000 })
  const hist = await page.locator('.ex-hrow').count()
  check(
    'the history says "Latest" on the newest export only, and plain words',
    (await page.locator('.ex-hrow .ex-latest').count()) === 1 &&
      (await page.locator('.ex-hrow').first().locator('.ex-latest').innerText()).trim() === 'Latest' &&
      hist >= 1
  )
  await page.locator('.ex-hrow').first().getByRole('button', { name: 'Files' }).click()
  check(
    'its files are listed by name too',
    (await page.locator('.ex-hrow').first().locator('.ex-files li').count()) === pick.n &&
      !/\.jpg|\.png/.test(await page.locator('.ex-hrow').first().innerText())
  )
  await shot(page, 'export-history')

  // ---- 7. Export of everything, with some creatives approved and the rest not (the export screen offers Approved and All: the selection from the matrix is gone)
  const row = m1.cells.filter((c) => c.productId === 'hot-cake-mix' && c.locale === 'en')
  const [c0, c1] = [row[0], row[1]]
  for (const c of [c0, c1]) {
    await api('DELETE', docUrl(c.key) + '/approval')
    await api('POST', docUrl(c.key) + '/review')
  }
  const rev0 = (await api('GET', docUrl(c0.key))).json.document.revision
  await api('POST', docUrl(c0.key) + '/approval', { revision: rev0 })
  const approvedNow = await approvedKeys()
  await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/export')
  await page.getByRole('radio', { name: /^Approved/ }).waitFor()
  check(
    'the export screen offers Approved and All only, and opens on Approved with the number the studio counts',
    (await page.locator('.ex-choice').count()) === 2 &&
      (await page.getByRole('radio', { name: /^Selected/ }).count()) === 0 &&
      (await page.getByRole('radio', { name: /^Approved/ }).isChecked()) &&
      (await text('.ex-choice.on .ex-choice-count')) === String(approvedNow.length),
    (await page.locator('.ex-choice').allInnerTexts()).join(' | ').replace(/\s+/g, ' ')
  )
  await page.getByRole('radio', { name: /^All/ }).check()
  await page.getByRole('group', { name: 'File type' }).getByRole('button', { name: 'JPEG' }).click()
  await page.getByRole('button', { name: 'Export 60 creatives' }).click()
  await page.waitForSelector('.ex-result', { timeout: 240000 })
  await page.locator('.ex-result details').evaluate((d) => (d.open = true))
  const sel = await page.locator('.ex-result .ex-files li').count()
  const selWords = (await page.locator('.ex-result .ex-files .sbadge').allInnerTexts()).map((t) => t.trim())
  const approvedWords = selWords.filter((w) => w === 'Approved').length
  const m7 = (await matrixNow()).cells.filter((c) => c.exists)
  const wordOf = (c) =>
    c.approved
      ? 'Approved'
      : c.worst == null
        ? 'Needs review'
        : c.worst === 'blocking'
          ? 'To fix'
          : c.worst === 'warning' || c.worst === 'notChecked'
            ? 'To look at'
            : 'Ready'
  const c1Word = wordOf(m7.find((c) => c.key === c1.key))
  check(
    'every file says the state the studio holds for it, the approved one says Approved and the reviewed one is not "Needs review"',
    sel === 60 &&
      approvedWords === approvedNow.length &&
      JSON.stringify([...selWords].sort()) === JSON.stringify(m7.map(wordOf).sort()) &&
      wordOf(m7.find((c) => c.key === c0.key)) === 'Approved' &&
      ['Ready', 'To look at', 'To fix'].includes(c1Word),
    approvedWords + ' approved of ' + sel + ' files; c1 ' + c1Word
  )
  const noteWanted =
    60 -
    approvedNow.length +
    (60 - approvedNow.length === 1 ? ' creative is not approved.' : ' creatives are not approved.')
  check(
    'the note says how many are not approved, once',
    (await text('.ex-result .notice')).includes(noteWanted) && (await page.locator('.ex-result .notice').count()) === 1,
    (await text('.ex-result .notice')).replace(/\s+/g, ' ')
  )
  await shot(page, 'export-all')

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
  for (const key of [K1, K2]) await resetOverrides(docUrl(key))
  for (const key of READY) {
    const rb = await api('POST', docUrl(key) + '/rebuild', { restoreSlots: ['backdrop'] })
    check('(teardown) ' + key + ' gets its backdrop back', rb.status === 200, String(rb.status))
  }
  await api('POST', camp + '/review', {})
  const end = await countsNow()
  console.log('restored: ' + end.approved + ' approved, ' + end.blocking + ' blocking, ' + end.warnings + ' warnings')
}
process.exit(await finish(pageErrors))

async function body(p) {
  return p.locator('body').innerText()
}
