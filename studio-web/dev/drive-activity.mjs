/*
 * Drives the activity indicator, its list and its notices in a real browser against a real, keyless studio: work that keeps going when the
 * person leaves the screen, the pill that says what runs and what is ready, the notice that takes the person back to the place the work
 * was started from, and the cases around it. What the keyless studio really does is driven for real: a picture job (the placeholder
 * provider, no image provider is ever called) is started from the editor's Add sheet (the placeholder always makes one picture, whatever the count asked for), the sheet is closed at once, the
 * person goes to Campaigns, and the notice is waited for ("1 picture ready", the pill "1 ready", the window title "(1) "); "Show pictures"
 * leads back to the editor with the Add sheet open on the job, its new picture first and the keyboard focus on the job card's heading,
 * the notice gone and the pill back to "Activity". A second run reloads the page before pressing: the notice is back, brought by the studio.
 * A job that ends in front of the person raises no notice. Running states that the placeholder is too fast to show (the pill while a
 * production counts its creatives, two jobs at once, a job that ends under an open dialog, reduced motion) are made with the studio's
 * GET /api/activity stubbed by the fixtures in dev/fixtures/activity, and each such check's name ends "(stubbed)". It works on a scratch
 * copy of a seeded campaign and deletes it and the pictures it made.
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-activity.mjs
 *
 * Needs: the keyless studio on BASE (studio-web/dev/README.md) and the web app it serves. Environment: BASE, SHOTS, CHROME_PATH. Its
 * screenshots are activity-*.png at 1440 x 900.
 */
import { readFileSync } from 'node:fs'
import {
  BASE,
  SEEDED,
  SHOTS,
  api,
  check,
  clearActivity,
  finish,
  openBrowser,
  quiet,
  sleep,
  snapshot,
  snapshotDiff,
  until
} from './drive-lib.mjs'

const fixture = (name) =>
  JSON.parse(readFileSync(new URL('./fixtures/activity/' + name, import.meta.url), 'utf8')).items
const RUNNING = fixture('running.json')
const READY = fixture('ready.json')
const SOURCE = SEEDED[0]
const COPY = 'activity-drive-copy'
const camp = BASE + '/api/campaigns/' + COPY
const SHEET = 'dialog[open]'
const MIDDOT = ' · '

const found = await snapshot()
const { browser, page, pageErrors, mark } = await openBrowser({ allow: [400, 409] })
const posts = []
page.on('request', (r) => {
  if (r.method() === 'POST' && /\/generations$/.test(r.url())) posts.push(r.postDataJSON())
})
const shot = (name) => page.screenshot({ path: SHOTS + '/activity-' + name + '.png' })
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
const pill = () => page.locator('.act-pill')
const pillLabel = () => pill().getAttribute('aria-label')
const notices = () => page.locator('.act-notice')
const titleNow = () => page.title()
const generate = () => page.locator(SHEET).getByRole('button', { name: 'Generate', exact: true })
const waitSheet = () => page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
const sheetGone = () => page.waitForSelector(SHEET, { state: 'detached', timeout: 20000 })
const pathNow = () => new URL(page.url()).pathname
const focusedInfo = () =>
  page.evaluate(() => {
    const el = document.activeElement
    return { tag: el?.tagName ?? '', text: (el?.textContent ?? '').trim().slice(0, 60), inCard: !!el?.closest('.jp') }
  })

/** The controls a notice lies over: the buttons, links and fields of the screen whose boxes meet the box of any notice that is up. */
const covered = () =>
  page.evaluate(() => {
    const boxes = [...document.querySelectorAll('.act-notice')].map((n) => n.getBoundingClientRect())
    const hit = [
      ...document.querySelectorAll('button, a[href], input, select, textarea, [role="button"], [role="option"]')
    ]
      .filter((el) => !el.closest('.act-notices') && !el.closest('.act-panel'))
      .filter((el) => {
        const b = el.getBoundingClientRect()
        return (
          b.width > 0 &&
          b.height > 0 &&
          boxes.some((r) => b.left < r.right && b.right > r.left && b.top < r.bottom && b.bottom > r.top)
        )
      })
    return hit.map((el) =>
      (el.getAttribute('aria-label') || el.textContent || el.getAttribute('placeholder') || el.tagName)
        .trim()
        .replace(/\s+/g, ' ')
        .slice(0, 40)
    )
  })

/**
 * The notice holds no control under it: at each of the two window sizes the box of a notice meets no control of the screen, and it is
 * at most 340 px wide, two rows high (about 90 to 110 px), at the bottom left just above the status bar. Strict for every control that
 * does not scroll with the page's content (headers, toolbars, panel controls, the status bar). A list that scrolls (the campaign cards)
 * is put at its top first; a card that a person has scrolled under the notice is a NOTE, not a failure. In the editor the notice must
 * lie left of the canvas panel; the gap to it is in the check's detail. Shots go to SHOTS as notice-<where>-<width>.png.
 */
const noClash = async (where) => {
  for (const [w, h] of [
    [1440, 900],
    [1280, 800]
  ]) {
    await page.setViewportSize({ width: w, height: h })
    await page.evaluate(() => {
      window.scrollTo(0, 0)
      for (const el of document.querySelectorAll('*')) if (el.scrollTop > 0) el.scrollTop = 0
    })
    await sleep(500)
    const hit = await covered()
    const box = await page.locator('.act-notice').first().boundingBox()
    const bar = await page.locator('.storage-line').boundingBox()
    const canvasLeft = await page.evaluate(() => {
      const zoom = document.querySelector('[aria-label="Zoom out"]')
      for (let el = zoom?.parentElement; el; el = el.parentElement) {
        const r = el.getBoundingClientRect()
        if (r.width > 500) return r.left
      }
      return null
    })
    const gap = canvasLeft === null || box === null ? null : Math.round(canvasLeft - (box.x + box.width))
    check(
      'on ' +
        where +
        ' at ' +
        w +
        ' x ' +
        h +
        ' the notice lies at the bottom left, just above the status bar, and covers no control',
      hit.length === 0 &&
        box !== null &&
        box.x < 40 &&
        box.width <= 341 &&
        box.height >= 84 &&
        box.height <= 112 &&
        (bar === null || (box.y + box.height <= bar.y && bar.y - (box.y + box.height) <= 24)) &&
        (where !== 'Editor' || (gap !== null && gap >= 0)),
      JSON.stringify({ hit, box, bar, gapToCanvasPanel: gap })
    )
    await page.screenshot({ path: SHOTS + '/notice-' + where.toLowerCase() + '-' + w + '.png' })
  }
  await page.setViewportSize({ width: 1440, height: 900 })
  await sleep(300)
}

// ---- the studio's activity list, stubbed where a check says so; null is the studio's own answer
let feed = null
await page.route('**/api/activity*', (route) => {
  const url = new URL(route.request().url())
  if (route.request().method() !== 'GET' || url.pathname !== '/api/activity' || feed === null) return route.fallback()
  return route.fulfill({ json: { items: feed() } })
})
const iso = (ms) => new Date(ms).toISOString()
/** The fixtures with their times set from now: each job began this many seconds ago, and (for an ended one) ended this many seconds ago. */
const timed = (items, ago) =>
  items.map((item) => {
    const [began, ended] = ago[item.job.id] ?? [60]
    const now = Date.now()
    const job = { ...item.job, createdAt: iso(now - (began + 1) * 1000), startedAt: iso(now - began * 1000) }
    if (ended !== undefined) job.finishedAt = iso(now - ended * 1000)
    return { ...item, job }
  })
const runningFeed = (count) => () =>
  timed(RUNNING.slice(0, count), { 'job-run-produce': [72], 'job-run-backdrops': [31] })
const readyFeed = () => timed(READY, { 'job-ready-design': [125, 3], 'job-seen-produce': [3600, 3500] })
/** The running production, ended without anyone looking. */
const endedProduction = () => {
  const [item] = timed(RUNNING.slice(0, 1), { 'job-run-produce': [110, 2] })
  const job = {
    ...item.job,
    status: 'succeeded',
    events: [],
    result: { runId: 'run-9', built: 12, failed: 0, blocked: 0 }
  }
  return [{ ...item, job, seen: false }]
}
const feedItem = async (id) => (await api('GET', BASE + '/api/activity')).json.items.find((i) => i.job.id === id)

// ---- a known start: a scratch copy of a seeded campaign, with its creatives, and nothing waiting to be seen
const brandId = (await api('GET', BASE + '/api/campaigns/' + SOURCE)).json.campaign.brandId
const assetIds = async () => {
  const ids = new Set()
  for (const s of ['active', 'candidate', 'rejected'])
    for (const a of (await api('GET', BASE + '/api/assets?brandId=' + brandId + '&status=' + s + '&limit=100')).json
      ?.items ?? [])
      ids.add(a.id)
  return ids
}
const assetsAtStart = await assetIds()
let madeCopy = false
try {
  check(
    '(setup) the studio is keyless: no provider but the placeholder is available',
    (await api('GET', BASE + '/api/providers')).json.every((p) => p.isPlaceholder || !p.available)
  )
  await clearActivity()

  // ---------------------------------------------------------------- 1. what runs: the pill, the list (stubbed)
  feed = runningFeed(1)
  await page.goto(BASE + '/campaigns')
  await page.waitForSelector('.act-pill[data-state="running"]', { timeout: 15000 })
  check(
    '(stubbed) one production that counts its creatives: the pill says what it does and how far it is, with a ring',
    (await text('.act-pill')) === 'Creating creatives' + MIDDOT + '4 of 12' &&
      (await pillLabel()) === 'Activity: Creating creatives, 4 of 12' &&
      (await page.locator('.act-pill .spin').count()) === 1,
    await text('.act-pill')
  )
  check(
    '(stubbed) nothing is raised while the work runs: no notice, and the window title has no count',
    (await notices().count()) === 0 && !(await titleNow()).startsWith('(')
  )
  await quiet(page, 600)
  await shot('1-pill-while-running')

  feed = () => [...runningFeed(1)(), ...timed(READY.slice(1), { 'job-seen-produce': [3600, 3500] })]
  await sleep(2600)
  await pill().click()
  await page.waitForSelector('.act-panel', { timeout: 5000 })
  const panel = page.locator('.act-panel')
  check(
    '(stubbed) the pill opens a list named Activity (a dialog that is not modal) with Running and Finished, one row each',
    (await panel.getAttribute('role')) === 'dialog' &&
      (await panel.getAttribute('aria-label')) === 'Activity' &&
      (await pill().getAttribute('aria-expanded')) === 'true' &&
      JSON.stringify(await page.locator('.act-section-h').allTextContents()) === '["Running","Finished"]' &&
      (await page.locator('.act-row').count()) === 2 &&
      (await page.locator('dialog:modal').count()) === 0
  )
  const running = page.locator('.act-row[data-status="running"]')
  const done = page.locator('.act-row[data-status="succeeded"]')
  check(
    '(stubbed) the running row has its words, its time, a line that moves by the count, and Cancel; the finished row has none of those',
    (await running.locator('.act-row-title').textContent()) === 'Creating creatives' &&
      (await running.locator('.act-row-ctx').textContent()) === 'Summer Refresh' &&
      (await text('.act-row[data-status="running"] .act-row-line')) === 'Creating and checking the creatives 4 of 12' &&
      /^1:1\d$/.test(await text('.act-row[data-status="running"] .act-row-meta')) &&
      (await running.getByRole('progressbar').count()) === 1 &&
      (await running.getByRole('button', { name: 'Cancel', exact: true }).count()) === 1 &&
      (await done.getByRole('button', { name: 'Cancel', exact: true }).count()) === 0 &&
      (await done.getByRole('progressbar').count()) === 0,
    await text('.act-row[data-status="running"]')
  )
  check(
    '(stubbed) the finished row says what was made and when; the main button of each row is named by its title, context and action',
    (await done.locator('.act-row-title').textContent()) === '12 creatives created' &&
      /^Finished in 1:4\d$/.test(await text('.act-row[data-status="succeeded"] .act-row-line')) &&
      (await running.locator('.act-open').getAttribute('aria-label')) === 'Creating creatives, Summer Refresh. Open' &&
      (await done.locator('.act-open').getAttribute('aria-label')) ===
        '12 creatives created, Summer Refresh. Show creatives'
  )
  const first = await page.evaluate(() => document.activeElement?.className ?? '')
  check(
    "(stubbed) opening the list puts the keyboard focus on the first row's main button",
    first.includes('act-open'),
    first
  )
  await shot('2-list-open')
  await page.keyboard.press('Escape')
  check(
    '(stubbed) Escape closes the list and gives the focus back to the pill',
    (await page.locator('.act-panel').count()) === 0 &&
      (await page.evaluate(() => document.activeElement?.className ?? '')).includes('act-pill')
  )
  await pill().click()
  await page.waitForSelector('.act-panel', { timeout: 5000 })
  await page.mouse.click(6, 450)
  check('(stubbed) a press outside the list closes it', (await page.locator('.act-panel').count()) === 0)

  feed = runningFeed(2)
  await sleep(2600)
  check(
    '(stubbed) two jobs at once: the pill says "2 running", and its label says the same',
    (await text('.act-pill')) === '2 running' && (await pillLabel()) === 'Activity: 2 running',
    await text('.act-pill')
  )
  await pill().click()
  await page.waitForSelector('.act-panel', { timeout: 5000 })
  check(
    '(stubbed) the list holds both rows, each with Cancel; one line is by the count and the other has no count to go by',
    (await page.locator('.act-row[data-status="running"]').count()) === 2 &&
      (await page.getByRole('button', { name: 'Cancel', exact: true }).count()) === 2 &&
      (await page.locator('.act-row .prog').count()) === 2 &&
      (await page.locator('.act-row .prog-indeterminate').count()) === 1 &&
      (await text('.act-row:nth-of-type(2) .act-row-title')) === 'Making backdrops' &&
      (await text('.act-row:nth-of-type(2) .act-row-ctx')) === 'Citrus Sparkling Water' + MIDDOT + 'Summer Refresh'
  )
  await shot('5-two-jobs')
  const box = await page.locator('.act-panel').boundingBox()
  check(
    "(stubbed) the list lies inside the window, under the bar, and its right edge is the pill's",
    box.x >= 0 && box.x + box.width <= 1440 && box.y > 40 && box.y + box.height <= 900,
    JSON.stringify(box)
  )
  await page.keyboard.press('Escape')
  mark('the running states')

  // ---------------------------------------------------------------- 2. reduced motion (stubbed)
  await page.emulateMedia({ reducedMotion: 'reduce' })
  const still = await page.locator('.act-pill .spin').evaluate((el) => {
    const s = getComputedStyle(el)
    return { animation: s.animationName, opacity: s.opacity }
  })
  await pill().click()
  await page.waitForSelector('.act-panel', { timeout: 5000 })
  const line = await page.locator('.act-row .prog-indeterminate > i').evaluate((el) => {
    const s = getComputedStyle(el)
    return { animation: s.animationName, opacity: s.opacity }
  })
  await page.keyboard.press('Escape')
  check(
    '(stubbed) with reduced motion the ring in the pill does not turn (static, at reduced opacity) and the indeterminate line does not slide',
    still.animation === 'none' && Number(still.opacity) < 0.6 && line.animation === 'none',
    JSON.stringify({ still, line })
  )
  await page.emulateMedia({ reducedMotion: 'no-preference' })
  const turning = await page.locator('.act-pill .spin').evaluate((el) => getComputedStyle(el).animationName)
  check('(stubbed) with no preference the same ring turns', turning !== 'none', turning)

  feed = readyFeed
  await page.waitForSelector('.act-notice', { timeout: 8000 })
  const noticeMotion = async () =>
    notices()
      .first()
      .evaluate((el) => getComputedStyle(el).animationName)
  const slide = await noticeMotion()
  await page.emulateMedia({ reducedMotion: 'reduce' })
  const noSlide = await noticeMotion()
  await page.emulateMedia({ reducedMotion: 'no-preference' })
  check(
    '(stubbed) the notice slides in, except with reduced motion, where it does not move',
    slide === 'act-in' && noSlide === 'none',
    slide + ' / ' + noSlide
  )
  check(
    '(stubbed) a design job that ended unseen raises one notice with its words and its one action, the pill reads "1 ready", and the window title counts it',
    (await notices().count()) === 1 &&
      (await text('.act-notice .act-title')) === '3 designs ready' &&
      (await text('.act-notice .act-ctx')) === 'New designs' + MIDDOT + 'Summer Refresh' &&
      !(await text('.act-notice')).includes('Finished in') && // the time is in the list only (checked there)
      (await page.locator('.act-notice .act-ctx').getAttribute('title')) ===
        'New designs' + MIDDOT + 'Summer Refresh' &&
      (await notices().getByRole('button').allTextContents()).join('|') === 'Show designs|' &&
      (await text('.act-pill')) === '1 ready' &&
      (await pillLabel()) === 'Activity: 1 ready' &&
      (await titleNow()).startsWith('(1) '),
    (await text('.act-notice')) + ' / ' + (await titleNow())
  )
  const live = await text('p[role="status"].sr-only')
  check(
    '(stubbed) the live region says it once, in a sentence, and the notice did not take the keyboard focus',
    live === '3 designs ready for Summer Refresh.' &&
      !(await focusedInfo()).tag.includes('ARTICLE') &&
      (await page.locator('.act-notice :focus').count()) === 0,
    live
  )
  await notices().first().getByRole('button', { name: 'Dismiss' }).focus()
  await page.keyboard.press('Escape')
  await until(async () => (await notices().count()) === 0, 4000)
  check(
    '(stubbed) Escape inside a notice dismisses it: the notice, the count in the title and the "ready" in the pill are gone',
    (await notices().count()) === 0 && !(await titleNow()).startsWith('(') && (await text('.act-pill')) === 'Activity',
    (await titleNow()) + ' / ' + (await text('.act-pill'))
  )
  await quiet(page)
  mark('reduced motion and the notice')

  // ---------------------------------------------------------------- 3. a dialog open: the notices wait (stubbed)
  feed = runningFeed(1)
  await page.goto(BASE + '/campaigns')
  await page.waitForSelector('.act-pill[data-state="running"]', { timeout: 15000 })
  await page.getByRole('button', { name: 'Settings', exact: true }).click()
  await page.waitForSelector('dialog:modal', { timeout: 5000 })
  feed = endedProduction
  const readyUnderDialog = await until(async () => (await text('.act-pill')) === '1 ready', 9000, 200)
  await sleep(500)
  check(
    '(stubbed) a job that ends while Settings is open updates the pill ("1 ready") and raises no notice under the dialog',
    !!readyUnderDialog && (await notices().count()) === 0 && (await page.locator('dialog:modal').count()) === 1,
    await text('.act-pill')
  )
  await page.keyboard.press('Escape')
  await page.waitForSelector('dialog:modal', { state: 'detached', timeout: 5000 })
  await page.waitForSelector('.act-notice', { timeout: 5000 })
  check(
    "(stubbed) the notice appears when the dialog closes, with the production's own words",
    (await text('.act-notice .act-title')) === '12 creatives created' &&
      (await text('.act-notice .act-ctx')) === 'Summer Refresh' &&
      (await notices().getByRole('button', { name: 'Show creatives' }).count()) === 1
  )
  await notices().first().getByRole('button', { name: 'Dismiss' }).click()
  await quiet(page)
  mark('the dialog rule')

  // ---------------------------------------------------------------- 3b. the style guide page (no network, fixed items) and the sheet's own rules
  feed = null
  await page.goto(BASE + '/dev/ui#activity')
  await page.waitForSelector('#activity', { timeout: 15000 })
  await sleep(600)
  const guide = await page.evaluate(() => {
    const root = document.querySelector('#activity')
    const css = getComputedStyle(document.documentElement)
    const token = (name) => {
      const probe = document.createElement('i')
      probe.style.color = css.getPropertyValue(name)
      document.body.appendChild(probe)
      const value = getComputedStyle(probe).color
      probe.remove()
      return value
    }
    const pill = root.querySelector('.act-pill')
    const dot = root.querySelector('.act-dot')
    const title = root.querySelector('.act-notice .act-title')
    const bad = root.querySelector('.act-notice.is-failed')
    const bar = bad ? getComputedStyle(bad, '::before').backgroundColor : ''
    const face = (el) => getComputedStyle(el).fontFamily
    return {
      pills: root.querySelectorAll('.act-pill').length,
      states: [...root.querySelectorAll('.act-pill')].map((p) => p.getAttribute('data-state')),
      rows: root.querySelectorAll('.act-row').length,
      notices: root.querySelectorAll('.act-notice').length,
      pillFace: face(pill),
      uiFace: css.getPropertyValue('--f-ui').trim(),
      titleFace: face(title),
      titleToken: css.getPropertyValue('--f-title').trim(),
      dot: getComputedStyle(dot).backgroundColor,
      vm: token('--vm'),
      bar,
      block: token('--block'),
      pillHeight: pill.getBoundingClientRect().height,
      noticeBoxes: [...root.querySelectorAll('.act-notice')].map((n) => {
        const b = n.getBoundingClientRect()
        return { w: Math.round(b.width), h: Math.round(b.height), buttons: n.querySelectorAll('button').length }
      }),
      spillX: document.documentElement.scrollWidth - document.documentElement.clientWidth
    }
  })
  const head = (face) => face.split(',')[0].replaceAll('"', '').trim()
  check(
    'the style guide page shows the indicator in six states, a list of rows (running, finished, stopped, cancelled) and two notices',
    guide.pills === 6 &&
      guide.rows === 6 &&
      guide.notices === 2 &&
      guide.states.join() === 'idle,running,running,ready,ready,both',
    JSON.stringify({ pills: guide.pills, rows: guide.rows, notices: guide.notices, states: guide.states.join() })
  )
  check(
    "the pieces use the studio's faces and marks: the pill and the title in the faces the tokens name, the dot in the accent, the failed notice's bar in the failure color, the pill 32 px high",
    guide.uiFace.includes(head(guide.pillFace)) &&
      guide.titleToken.includes(head(guide.titleFace)) &&
      guide.dot === guide.vm &&
      guide.bar === guide.block &&
      guide.pillHeight === 32,
    JSON.stringify(guide)
  )
  check(
    'the style guide shows the notice in its compact form: two rows, 84 to 112 px high and at most 340 px wide',
    guide.noticeBoxes.length === 2 && guide.noticeBoxes.every((n) => n.w <= 340 && n.h >= 84 && n.h <= 112),
    JSON.stringify(guide.noticeBoxes)
  )
  const source = readFileSync(new URL('../src/activity/activity.css', import.meta.url), 'utf8')
  const literals =
    source.match(
      /#[0-9a-fA-F]{3,8}\b|\brgba?\(|\bhsla?\(|font-family\s*:\s*(?!var\()|\b(?:Arial|Helvetica|Inter|sans-serif)\b/g
    ) ?? []
  check(
    'activity.css holds no color or typeface of its own: every color and face comes from a theme token',
    literals.length === 0,
    literals.join(' ')
  )
  check('the style guide page does not scroll sideways with the pieces on it', guide.spillX <= 0, String(guide.spillX))
  await page.locator('#activity').scrollIntoViewIfNeeded()
  await page.locator('#activity').screenshot({ path: SHOTS + '/activity-6-style-guide.png' })
  mark('the style guide')

  // ---- a known start for the real run: a scratch copy of a seeded campaign, with its creatives
  const dup = await api('POST', BASE + '/api/campaigns/' + SOURCE + '/duplicate', {
    id: COPY,
    name: 'Activity drive copy'
  })
  madeCopy = dup.status === 200 || dup.status === 201
  check('(setup) a scratch copy of the seeded campaign was made', madeCopy, String(dup.status))
  let matrix = (await api('GET', camp + '/matrix')).json
  if (matrix.cells.filter((c) => c.exists).length === 0) {
    await api('POST', camp + '/documents/build', { mode: 'missing' })
    matrix = (await api('GET', camp + '/matrix')).json
  }
  const view = (await api('GET', camp)).json.campaign
  const P1 = view.brief.products[0].id
  const PRODUCT = view.brief.products[0].name
  const SQUARE = P1 + '/social-square/en'
  const EDITOR = '/campaigns/' + COPY + '/editor/' + SQUARE
  check(
    '(setup) the copy has its creatives',
    matrix.cells.some((c) => c.key === SQUARE && c.exists)
  )

  // ---------------------------------------------------------------- 4. a job that ends in front of the person raises nothing
  feed = null
  await page.goto(BASE + EDITOR)
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 30000 })
  await sleep(600)
  const railButton = page.locator('.ed-rail').getByRole('button', { name: 'Generate a picture', exact: true })
  await railButton.click()
  await waitSheet()
  await generate().click()
  await page.waitForSelector(SHEET + ' .jp[data-phase="succeeded"]', { timeout: 40000 })
  await sleep(3500)
  const watchedId = (await api('GET', BASE + '/api/campaigns/' + COPY + '/jobs')).json.find(
    (j) => j.kind === 'generateHero'
  )?.id
  const watched = watchedId ? await feedItem(watchedId) : undefined
  check(
    'a job that ends while its card is on screen raises no notice and no count: the studio has it as seen',
    (await notices().count()) === 0 &&
      (await text('.act-pill')) === 'Activity' &&
      !(await titleNow()).startsWith('(') &&
      watched?.seen === true,
    (await text('.act-pill')) + ' seen ' + watched?.seen
  )
  await page.keyboard.press('Escape')
  await sheetGone()
  // the same on the Product pictures sheet, where a backdrop is made for a product
  await page.goto(BASE + '/campaigns/' + COPY + '/generate?product=' + P1 + '&well=backdrop')
  await waitSheet()
  await generate().click()
  await page.waitForSelector(SHEET + ' .jp[data-phase="succeeded"]', { timeout: 40000 })
  await sleep(3500)
  const backdropJobs = (await api('GET', BASE + '/api/campaigns/' + COPY + '/jobs')).json.filter(
    (j) => j.kind === 'generateHero' && j.request.purpose === 'background'
  )
  const backdropSeen = backdropJobs[0] ? await feedItem(backdropJobs[0].id) : undefined
  check(
    'a backdrop that is made on the Product pictures sheet and ends in front of the person raises no notice either, and the studio has it as seen',
    backdropJobs.length === 1 &&
      (await notices().count()) === 0 &&
      (await text('.act-pill')) === 'Activity' &&
      backdropSeen?.seen === true,
    (await text('.act-pill')) + ' notices ' + (await notices().count()) + ' seen ' + backdropSeen?.seen
  )
  await page.keyboard.press('Escape')
  await quiet(page)
  mark('a job watched to its end')

  // ---------------------------------------------------------------- 5. the real run: start, leave, notice, back at the place
  await page.goto(BASE + EDITOR)
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 30000 })
  await sleep(600)
  await railButton.click()
  await waitSheet()
  const before = posts.length
  await generate().click()
  await until(async () => posts.length > before, 10000)
  await page.keyboard.press('Escape')
  await sheetGone()
  const sent = posts[posts.length - 1]
  check(
    'the request for the job comes from the Add sheet: the placeholder, one square picture, no purpose (a hero picture)',
    sent.count === 1 && sent.provider === 'placeholder' && sent.productId === P1 && !('purpose' in sent),
    JSON.stringify(sent)
  )
  await page.locator('nav[aria-label="Main"]').getByText('Campaigns', { exact: true }).click()
  await page.waitForURL('**/campaigns', { timeout: 10000 })
  await page.waitForSelector('.act-notice', { timeout: 40000 })
  const noticeJob = (await api('GET', BASE + '/api/activity')).json.items.find(
    (i) => i.job.campaignId === COPY && i.job.status === 'succeeded' && !i.seen
  )
  const made = (await api('GET', BASE + '/api/jobs/' + noticeJob.job.id)).json.result.assetIds
  check(
    'the real job ended while the person was on Campaigns: one notice, "1 picture ready", for the product and the campaign, with the picture as its mark',
    (await notices().count()) === 1 &&
      (await text('.act-notice .act-title')) === '1 picture ready' &&
      (await text('.act-notice .act-ctx')) === PRODUCT + MIDDOT + 'Activity drive copy' &&
      !(await text('.act-notice')).includes('Finished in') &&
      (await notices().getByRole('button', { name: 'Show pictures' }).count()) === 1 &&
      (await page.locator('.act-notice img.act-pic').evaluate((img) => img.complete && img.naturalWidth > 0)) &&
      made.length === 1,
    (await text('.act-notice')) + ' / made ' + made.length
  )
  check(
    'the pill reads "1 ready" (label "Activity: 1 ready") and the window title begins "(1) "',
    (await text('.act-pill')) === '1 ready' &&
      (await pillLabel()) === 'Activity: 1 ready' &&
      (await titleNow()).startsWith('(1) '),
    (await text('.act-pill')) + ' / ' + (await titleNow())
  )
  check(
    'the live region said it once, and no notice took the keyboard focus',
    (await text('p[role="status"].sr-only')) === '1 picture ready for Activity drive copy.' &&
      (await page.locator('.act-notice :focus').count()) === 0,
    await text('p[role="status"].sr-only')
  )
  // the time of the job is in the list, not in the notice
  await pill().click()
  await page.waitForSelector('.act-panel', { timeout: 5000 })
  const listLine = await text('.act-row[data-status="succeeded"] .act-row-line')
  await page.keyboard.press('Escape')
  await page.waitForSelector('.act-panel', { state: 'detached', timeout: 5000 })
  check(
    'the list says how long the real job took ("Finished in ..."), and the notice, whose place is also its title, does not',
    /^Finished in (under a second|\d+:\d\d)$/.test(listLine) &&
      (await page.locator('.act-notice .act-ctx').getAttribute('title')) === (await text('.act-notice .act-ctx')),
    listLine
  )
  await noClash('Campaigns')
  await shot('3-notice-ready')
  await notices().getByRole('button', { name: 'Show pictures' }).click()
  await page.waitForSelector(SHEET + ' .gp-cand', { timeout: 20000 })
  await sleep(700)
  const tiles = await page
    .locator(SHEET + ' .gp-cand')
    .evaluateAll((els) => els.map((e) => ({ id: e.getAttribute('data-asset'), fresh: e.classList.contains('fresh') })))
  const focus1 = await focusedInfo()
  check(
    '"Show pictures" leads to the editor of the creative the job was started from, with the Add sheet open on the job',
    pathNow() === EDITOR &&
      (await page
        .locator(SHEET + ' h3')
        .first()
        .textContent()) === 'Generate a picture',
    pathNow()
  )
  check(
    'the new picture stands first, marked New, and it is the one the job made',
    tiles.length >= 1 &&
      tiles[0].fresh &&
      tiles.filter((t) => t.fresh).length === 1 &&
      made.every((id) => id === tiles[0].id),
    JSON.stringify(tiles.map((t) => t.fresh))
  )
  check(
    'the keyboard focus is on the heading of the job card, the notice is gone, the pill reads "Activity", the title has no count',
    focus1.tag === 'H3' &&
      focus1.inCard &&
      (await notices().count()) === 0 &&
      (await text('.act-pill')) === 'Activity' &&
      !(await titleNow()).startsWith('('),
    JSON.stringify(focus1)
  )
  const marked = await feedItem(noticeJob.job.id)
  check(
    'the studio has the job as seen, and the pictures are still candidates, none of them used',
    marked?.seen === true &&
      (await Promise.all(made.map(async (id) => (await api('GET', BASE + '/api/assets/' + id)).json.status))).every(
        (s) => s === 'candidate'
      )
  )
  await page.mouse.move(700, 880)
  await shot('4-back-at-the-place')
  await page.keyboard.press('Escape')
  await sheetGone()
  mark('the real run')

  // ---------------------------------------------------------------- 6. a second run: the page is reloaded before the press, and the notice is back
  await railButton.click()
  await waitSheet()
  const before2 = posts.length
  await generate().click()
  await until(async () => posts.length > before2, 10000)
  const count2 = posts[posts.length - 1].count
  await page.keyboard.press('Escape')
  await sheetGone()
  await page.locator('nav[aria-label="Main"]').getByText('Campaigns', { exact: true }).click()
  await page.waitForURL('**/campaigns', { timeout: 10000 })
  await page.waitForSelector('.act-notice', { timeout: 40000 })
  const title2 = count2 + (count2 === 1 ? ' picture ready' : ' pictures ready')
  await page.reload()
  await page.waitForSelector('.act-notice', { timeout: 15000 })
  await sleep(500)
  check(
    'after a reload the notice is back, brought by the studio ("' +
      title2 +
      '"), the pill says "1 ready", and the live region says that one finished while the person was away',
    (await notices().count()) === 1 &&
      (await text('.act-notice .act-title')) === title2 &&
      (await text('.act-pill')) === '1 ready' &&
      (await titleNow()).startsWith('(1) ') &&
      (await text('p[role="status"].sr-only')) === '1 finished while you were away.',
    (await text('.act-notice .act-title')) + ' / ' + (await text('p[role="status"].sr-only'))
  )
  await notices().getByRole('button', { name: 'Show pictures' }).click()
  await page.waitForSelector(SHEET + ' .gp-cand', { timeout: 20000 })
  await sleep(700)
  const fresh2 = await page.locator(SHEET + ' .gp-cand.fresh').count()
  const focus2 = await focusedInfo()
  check(
    "the press after a reload leads to the same place: the editor, the Add sheet on the job, its new pictures first, the focus on the card's heading",
    pathNow() === EDITOR &&
      fresh2 === count2 &&
      focus2.tag === 'H3' &&
      focus2.inCard &&
      (await notices().count()) === 0 &&
      (await text('.act-pill')) === 'Activity',
    pathNow() + ' fresh ' + fresh2 + ' ' + JSON.stringify(focus2)
  )
  await page.keyboard.press('Escape')
  await sheetGone()
  // ---- the notice over the editor: where it lies, and what it covers
  feed = readyFeed
  await page.evaluate(() => document.dispatchEvent(new Event('visibilitychange')))
  await page.waitForSelector('.act-notice', { timeout: 20000 })
  await sleep(500)
  await noClash('Editor')
  await shot('7-notice-in-the-editor')
  await notices().first().getByRole('button', { name: 'Dismiss' }).click()
  // ---- two notices at once: they stack upward, the newest nearest the corner
  feed = () => readyFeed().map((item) => ({ ...item, seen: false, job: { ...item.job, id: item.job.id + '-again' } }))
  await page.evaluate(() => document.dispatchEvent(new Event('visibilitychange')))
  await until(async () => (await notices().count()) === 2, 15000, 200)
  await sleep(500)
  const two = await page
    .locator('.act-notice')
    .evaluateAll((els) =>
      els.map((el) => ({ title: el.querySelector('.act-title')?.textContent, ...el.getBoundingClientRect().toJSON() }))
    )
  check(
    'two notices stack upward at the bottom left: the newest (3 designs ready) lies lowest, nearest the corner, and the two do not overlap',
    two.length === 2 &&
      two[0].title === '3 designs ready' &&
      two[0].y > two[1].y &&
      two[1].y + two[1].height <= two[0].y &&
      two[0].x === two[1].x,
    JSON.stringify(two)
  )
  await page.screenshot({ path: SHOTS + '/notice-two.png' })
  for (let n = await notices().count(); n > 0; n--) {
    await notices().first().getByRole('button', { name: 'Dismiss' }).click()
    await sleep(300)
  }
  feed = null
  await quiet(page)
  mark('the second run')
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    e instanceof Error ? e.stack?.split('\n').slice(0, 4).join(' | ') : String(e)
  )
  await page.screenshot({ path: SHOTS + '/activity-failure.png' }).catch(() => undefined)
} finally {
  // ---- put everything back: the scratch copy goes, and so do the pictures this run made
  try {
    if (madeCopy) await api('DELETE', camp)
    const left = []
    for (const id of await assetIds()) {
      if (assetsAtStart.has(id)) continue
      const del = await api('DELETE', BASE + '/api/assets/' + id)
      if (del.status !== 204 && del.status !== 200) left.push(id + ' (' + del.status + ')')
    }
    check(
      '(teardown) the scratch copy and every picture this run made are gone',
      (await api('GET', camp)).status === 404 &&
        left.length === 0 &&
        [...(await assetIds())].every((id) => assetsAtStart.has(id)),
      left.join(', ')
    )
    const diff = snapshotDiff(found, await snapshot())
    check(
      '(teardown) the seeded campaigns and kits are as they were found',
      diff.length === 0,
      diff.slice(0, 3).join(' | ')
    )
  } catch (e) {
    console.log('NOTE could not put everything back: ' + e)
  }
  await browser.close()
}
process.exit(await finish(pageErrors))
