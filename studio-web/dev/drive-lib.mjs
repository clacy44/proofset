/*
 * Shared parts of the drive scripts: the checks, the API calls, the waits, the stubs and the browser set-up.
 */
import { mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'

export const BASE = process.env.BASE ?? 'http://127.0.0.1:7070'
export const CAMPAIGN = process.env.CAMPAIGN ?? 'migasol-golden-mornings'
export const CREATIVE = process.env.CREATIVE ?? 'hot-cake-mix/social-square/en'
/** Where the screenshots go: SHOTS, else dev/.shots (git ignores it). The folder is made here, so a script may write into it at once. */
export const SHOTS = process.env.SHOTS ?? fileURLToPath(new URL('./.shots', import.meta.url))
mkdirSync(SHOTS, { recursive: true })
/** The browser every script uses: the Chromium that "npx playwright install chromium" fetched. CHROME_PATH may name another executable. */
export const launchBrowser = () =>
  chromium.launch({ headless: true, ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {}) })

export const results = []
export function check(name, ok, detail = '') {
  results.push(ok)
  console.log((ok ? 'PASS ' : 'FAIL ') + name + (detail ? '  [' + detail + ']' : ''))
}
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
/** Calls fn every `step` ms until it returns something truthy, and returns that; undefined once `ms` have passed. */
export async function until(fn, ms = 20000, step = 100) {
  const end = Date.now() + ms
  for (;;) {
    const v = await fn()
    if (v) return v
    if (Date.now() > end) return undefined
    await sleep(step)
  }
}
/** Waits until the page has nothing in flight: a script that moves on while the editor is still reading would cancel those requests. */
export async function quiet(page, ms = 900) {
  await page.waitForTimeout(ms)
  await page.waitForLoadState('networkidle')
}
export const near = (a, b, eps = 0.6) => Math.abs(a - b) <= eps

export const docUrl = BASE + '/api/campaigns/' + CAMPAIGN + '/documents/' + CREATIVE
export const editorUrl = BASE + '/campaigns/' + CAMPAIGN + '/editor/' + CREATIVE

/** The studio refuses a request other than GET or HEAD without this header (it keeps a page from another origin from acting). */
export const GUARD = { 'X-Studio-Request': '1' }
export const requestHeaders = (method, body) => ({
  ...(method === 'GET' || method === 'HEAD' ? {} : GUARD),
  ...(body ? { 'Content-Type': 'application/json' } : {})
})

export async function api(method, url, body) {
  const res = await fetch(url, {
    method,
    headers: requestHeaders(method, body),
    body: body ? JSON.stringify(body) : undefined
  })
  const text = await res.text()
  return { status: res.status, json: text ? JSON.parse(text) : null }
}

/**
 * The same call from a path ("/api/...") on BASE. An answer that is not JSON gives `json: null` instead of throwing, which `api` does.
 */
/**
 * The standard designs the studio lists (GET /api/templates with no campaign: the ones that come with it, no made design). A check that counts
 * cards of standard designs compares with this list's length; no number is held in a script.
 */
export const standardDesigns = async () =>
  ((await apiAt('GET', '/api/templates')).json ?? []).filter((t) => t.source === 'builtIn')

/**
 * The brief draws the standard designs in two rows and keeps the rest behind "Show all N standard designs"; the editor's Design section does
 * the same behind its own control. This presses the control when it is there and the list is folded (nothing when all are drawn), so a count of cards is a count of all.
 */
export async function showAllStandard(page, fold = '.bf-tpl-fold') {
  const control = page.locator(fold + '[aria-expanded="false"]')
  if (await control.count()) {
    await control.click()
    await page.waitForTimeout(200)
  }
}

export async function apiAt(method, path, body) {
  const res = await fetch(BASE + path, {
    method,
    headers: requestHeaders(method, body),
    body: body ? JSON.stringify(body) : undefined
  })
  const text = await res.text()
  let json = null
  try {
    json = text ? JSON.parse(text) : null
  } catch {
    json = null
  }
  return { status: res.status, json }
}
export const serverDoc = async () => (await api('GET', docUrl)).json.document
export const serverLayer = async (id) => (await serverDoc()).layers.find((l) => l.id === id)

/** Back to the template's own values: every override of the creative at this document URL is reset. Returns how many layers were reset. */
export async function resetOverrides(url) {
  const cur = (await api('GET', url)).json
  const edited = cur.document.layers
    .filter((l) => l.overrides.length > 0)
    .map((l) => ({ layerId: l.id, properties: l.overrides }))
  if (edited.length === 0) return 0
  await api('PUT', url, { baseRevision: cur.document.revision, document: cur.document, reset: edited })
  return edited.length
}

/** Puts a text in the headline layer of the creative at this document URL, and returns the studio's answer to the save. */
export async function setHeadline(url, text) {
  const cur = (await api('GET', url)).json.document
  const doc = JSON.parse(JSON.stringify(cur))
  doc.layers.find((l) => l.id === 'headline').text = text
  return api('PUT', url, { baseRevision: cur.revision, document: doc })
}

/** A known start: every override from earlier runs is reset (a rebuild keeps them), then the layout is rebuilt. */
export async function cleanStart(restore = [], url = docUrl) {
  const current = (await api('GET', url)).json
  const reset = await resetOverrides(url)
  const rebuilt = await api('POST', url + '/rebuild', {
    restoreSlots: [...restore, ...(current.document.removedSlots ?? [])]
  })
  const doc = (await api('GET', url)).json.document
  return {
    ok: rebuilt.status === 200 && doc.layers.every((l) => l.overrides.length === 0),
    status: rebuilt.status,
    reset,
    doc
  }
}

/** The two campaigns every script shares. */
export const SEEDED = ['migasol-golden-mornings', 'summer-refresh']

/**
 * Runs the studio's review of every creative of the campaigns. Rebuilding a creative drops its review, so a script
 * that rebuilt creatives ends with this: the data is then as it was found (every creative reviewed, none approved).
 */
export async function reviewAll(campaigns = SEEDED) {
  for (const c of campaigns) await api('POST', BASE + '/api/campaigns/' + c + '/review', {})
}

/**
 * Clears everything that has ended from the studio's activity list (a job that ended with nobody looking is shown as a notice at the top right
 * of the next page, over the screen's own controls). A script that makes jobs calls this before the page that must be free of notices opens.
 */
export async function clearActivity() {
  const items = (await api('GET', BASE + '/api/activity')).json?.items ?? []
  const ids = items.filter((i) => !['queued', 'running'].includes(i.job.status)).map((i) => i.job.id)
  for (let i = 0; i < ids.length; i += 20)
    await api('POST', BASE + '/api/activity/dismiss', { jobIds: ids.slice(i, i + 20) })
}

/** Removes every approval of the campaigns, current or out of date (an approval whose creative was edited stays on record). */
export async function clearApprovals(campaigns = SEEDED) {
  for (const c of campaigns) {
    const m = (await api('GET', BASE + '/api/campaigns/' + c + '/matrix')).json
    for (const cell of m.cells)
      if (cell.approved || cell.approvalStale)
        await api('DELETE', BASE + '/api/campaigns/' + c + '/documents/' + cell.key + '/approval')
  }
}

/**
 * What the two shared campaigns look like, as flat text lines (no timestamps or revision numbers): the campaign's own
 * fields, its counts, every creative's state and layers, and the brand kits' assets. Two snapshots that are equal mean
 * a script left the data as it found it.
 */
export async function snapshot(campaigns = SEEDED) {
  const lines = []
  const brands = new Set()
  for (const c of campaigns) {
    const view = (await api('GET', BASE + '/api/campaigns/' + c)).json
    const { revision, updatedAt, ...campaign } = view.campaign
    brands.add(campaign.brandId)
    lines.push(c + ' campaign ' + JSON.stringify(campaign))
    lines.push(c + ' counts ' + JSON.stringify(view.counts))
    const matrix = (await api('GET', BASE + '/api/campaigns/' + c + '/matrix')).json
    for (const cell of matrix.cells) {
      lines.push(
        c +
          ' cell ' +
          cell.key +
          ' exists=' +
          cell.exists +
          ' worst=' +
          (cell.worst ?? '') +
          ' approved=' +
          cell.approved +
          ' stale=' +
          cell.approvalStale +
          (cell.failure ? ' failure=' + cell.failure.reason : '')
      )
      if (!cell.exists) continue
      const doc = (await api('GET', BASE + '/api/campaigns/' + c + '/documents/' + cell.key)).json.document
      lines.push(
        c +
          ' doc ' +
          cell.key +
          ' template=' +
          (doc.origin?.templateId ?? '') +
          ' removed=' +
          (doc.removedSlots ?? []).join(',') +
          ' layers=' +
          doc.layers
            .map((l) =>
              [
                l.id,
                l.type,
                l.slot ?? '',
                l.text ?? '',
                Math.round(l.x),
                Math.round(l.y),
                Math.round(l.width),
                Math.round(l.height),
                l.overrides.join('+')
              ].join(':')
            )
            .join(' ')
      )
    }
  }
  for (const b of brands) {
    const list = (await api('GET', BASE + '/api/assets?brandId=' + b + '&limit=100')).json
    for (const a of list.items) lines.push(b + ' asset ' + a.id + ' ' + a.status + ' ' + a.kind)
    lines.push(b + ' brand ' + JSON.stringify((await api('GET', BASE + '/api/brands/' + b)).json.brand))
  }
  return lines
}

/** The lines that differ between two snapshots, as "- was" and "+ now". */
export function snapshotDiff(a, b) {
  const was = new Set(a)
  const now = new Set(b)
  return [...a.filter((l) => !now.has(l)).map((l) => '- ' + l), ...b.filter((l) => !was.has(l)).map((l) => '+ ' + l)]
}

/**
 * A layout failure made on purpose: the headline of one creative's language becomes one unbreakable 300-character word,
 * its document is deleted and built again, which cannot fit. The campaign's own copy is the thing changed (through the
 * API), so nothing else is touched. Returns the failure the studio reports for that creative, `restoreCopy()` to put the
 * copy back, and `restore()` to put everything back as it was found: the copy, the creative's document, the reviews.
 * Both are safe to call more than once.
 */
export async function breakLayout(key, campaign = CAMPAIGN) {
  const camp = '/api/campaigns/' + campaign
  const A = (m, p, b) => api(m, BASE + p, b)
  const locale = key.split('/')[2]
  const original = (await A('GET', camp)).json.campaign
  const bad = JSON.parse(JSON.stringify(original))
  const word = 'W'.repeat(300)
  if (locale === 'en') bad.brief.message = word
  else bad.brief.translations[locale] = word
  await A('DELETE', camp + '/documents/' + key)
  const put = await A('PUT', camp, { baseRevision: original.revision, campaign: bad })
  const built = await A('POST', camp + '/documents/build', { keys: [key], mode: 'missing' })
  let copyBack = false
  const restoreCopy = async () => {
    if (copyBack) return
    const now = (await A('GET', camp)).json.campaign
    const back = await A('PUT', camp, { baseRevision: now.revision, campaign: original })
    copyBack = back.status === 200
  }
  let restored = false
  const restore = async () => {
    if (restored) return
    await restoreCopy()
    await A('POST', camp + '/documents/build', { keys: [key], mode: 'missing' })
    await A('POST', camp + '/review', {})
    restored = true
  }
  return {
    ok: put.status === 200 && built.status === 200 && built.json.failed.length === 1,
    failure: built.json.failed[0],
    restoreCopy,
    restore
  }
}

/** The sentence the studio gives when the brand kit of a campaign is gone (a race the app cannot make). */
export const kitGone = (brandId) =>
  'The brand kit "' +
  brandId +
  '" of this campaign no longer exists, so this cannot be done. Make a new campaign with another brand kit, or create a kit with that id again.'

/**
 * Makes the studio's answer to one kind of request a refusal, as the studio would send it (an error envelope), for the
 * rest of the page's life or until the returned function is called. Used where the real refusal cannot be reached through
 * the app (a brand kit that is gone) or would cost a side effect (a busy studio). Nothing reaches the studio meanwhile.
 */
export async function refuse(page, method, pattern, status, code, message) {
  const handler = (route) =>
    route.request().method() === method
      ? route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ error: { code, message } }) })
      : route.fallback()
  await page.route(pattern, handler)
  return () => page.unroute(pattern, handler)
}

/**
 * The provider list as it would be with a key: the page then offers the model (and the tile that makes designs). Everything else is the
 * studio's own answer. Returns the function that puts the real list back.
 */
export async function stubProviders(page) {
  const handler = async (route) => {
    const res = await route.fetch()
    const list = await res.json()
    for (const p of list)
      if (p.id === 'gemini') Object.assign(p, { available: true, note: 'Ready', layoutModel: 'gemini-3.8-flash' })
    await route.fulfill({ response: res, json: list })
  }
  await page.route('**/api/providers', handler)
  return () => page.unroute('**/api/providers', handler)
}

/**
 * Whether a failed request is one the page or the browser cancelled on purpose, which is not a fault. Chromium names a client-side
 * cancel "net::ERR_ABORTED"; a failure of another kind has its own name (ERR_CONNECTION_REFUSED, ERR_CONNECTION_RESET, ERR_EMPTY_RESPONSE,
 * ERR_FAILED, ERR_TIMED_OUT ...), so a studio that is down or a connection dropped half way does not read as a cancel, and a refusal that
 * has a status is counted by the response handler of openBrowser. The rule judges only the method, the path and the error text, so it
 * cannot tell an intended cancel from a cancel the page makes by mistake: a load re-run by an unstable dependency, an unintended reload or
 * navigation, or a component remounting also reads net::ERR_ABORTED and is not reported by this rule. The cancels that are expected:
 * - a read (GET under /api/) that the page dropped because a newer one replaced it or the screen was left: useLoad aborts the request of
 *   an overtaken load (src/shared/useLoad.ts line 40, the cleanup of its effect: a reload, or a switch to another creative, ends the one in flight),
 *   the job's event stream is closed when its card goes (src/api/sse.ts), and a picture loaded by an <img> (render.png, preview.png) is
 *   dropped when its address changes or it is removed;
 * - the same reads in flight when the script, or a person, moves to another address: the browser cancels everything the old document
 *   asked for and has not yet received (a script that moves on straight away does this to the reads the page began, more often the
 *   slower the machine; quiet() above exists to wait them out);
 * - a layer's sprite, POST /render/layer, that the editor drops because a newer one replaced it.
 * Not expected, and so reported: a cancelled write (POST, PUT, PATCH or DELETE other than the sprite), a cancelled read of anything outside
 * /api/ (the app's own files), and every failure with another name.
 */
export function cancelledOnPurpose(method, path, errorText) {
  if (!/ERR_ABORTED/.test(errorText ?? '')) return false
  return (method === 'GET' && path.startsWith('/api/')) || (method === 'POST' && /\/render\/layer$/.test(path))
}

export async function openBrowser({ allow = [] } = {}) {
  const browser = await launchBrowser()
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
  const pageErrors = []
  const layerRequests = []
  page.on('pageerror', (e) => pageErrors.push('pageerror: ' + e.message))
  page.on('console', (m) => {
    if (
      m.type() === 'error' &&
      !/the server responded with a status of (404|409|422|429)/.test(m.text()) &&
      !allow.some((s) => m.text().includes('status of ' + s))
    )
      pageErrors.push('console: ' + m.text())
  })
  page.on('requestfailed', (r) => {
    // A request cancelled on purpose is not an error (see cancelledOnPurpose); anything else that failed is reported.
    const path = new URL(r.url()).pathname
    if (!cancelledOnPurpose(r.method(), path, r.failure()?.errorText))
      pageErrors.push(
        'requestfailed: ' + r.method() + ' ' + r.url().replace(BASE, '') + ' ' + (r.failure()?.errorText ?? '')
      )
  })
  page.on('response', (r) => {
    if (r.status() >= 400 && ![404, 409, 422, 429, ...allow].includes(r.status()))
      pageErrors.push(
        'http ' +
          r.status() +
          ': ' +
          r.request().method() +
          ' ' +
          r.url().replace(BASE, '') +
          ' ' +
          (r.request().postData() ?? '').slice(0, 400)
      )
  })
  page.on('request', (r) => {
    if (r.method() === 'POST' && r.url().endsWith('/render/layer')) {
      const b = JSON.parse(r.postData() ?? '{}')
      layerRequests.push({
        id: b.layer?.id,
        scale: b.scale,
        width: b.layer?.width,
        text: b.layer?.text,
        at: Date.now()
      })
    }
  })
  let seen = 0
  const mark = (name) => {
    if (pageErrors.length > seen)
      console.log('     (errors during "' + name + '": ' + pageErrors.slice(seen).join(' | ').slice(0, 300) + ')')
    seen = pageErrors.length
  }
  const shot = (name) => page.screenshot({ path: SHOTS + '/l7-' + name + '.png' })
  return { browser, page, pageErrors, layerRequests, shot, mark }
}

export async function rectOf(page, id) {
  return page.evaluate((i) => {
    const el = document.querySelector('[data-layer-id="' + i + '"]')
    if (!el) return null
    const r = el.getBoundingClientRect()
    return { x: r.x, y: r.y, w: r.width, h: r.height }
  }, id)
}
export async function drag(page, from, to, steps = 12, mods = []) {
  for (const m of mods) await page.keyboard.down(m)
  await page.mouse.move(from.x, from.y)
  await page.mouse.down()
  for (let i = 1; i <= steps; i++)
    await page.mouse.move(from.x + ((to.x - from.x) * i) / steps, from.y + ((to.y - from.y) * i) / steps)
  await page.mouse.up()
  for (const m of mods) await page.keyboard.up(m)
}
export const num = async (page, label) => Number(await page.getByLabel(label, { exact: true }).inputValue())
export async function waitSaved(page, timeout = 8000) {
  await page.waitForFunction(() => /^\s*Saved\s*$/.test(document.querySelector('.ed-save')?.textContent ?? ''), null, {
    timeout
  })
}
export const center = (r) => ({ x: r.x + r.w / 2, y: r.y + r.h / 2 })
export const mid = (b) => ({ x: b.x + b.width / 2, y: b.y + b.height / 2 })
export async function openEditor(page, url = editorUrl) {
  await page.goto(url)
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
}
/**
 * The editor's top bar names the open creative with three buttons that each open a menu: Size ("Size: <name>, <W> × <H>", with
 * Previous size and Next size beside it), Product ("Product: <name>") and Language ("Language: <name>").
 */
export const sizeButton = (page) => page.locator('.ed-size-now')
export const productButton = (page) => page.getByRole('button', { name: /^Product: / })
export const languageButton = (page) => page.getByRole('button', { name: /^Language: / })
/** The size, product or language the button names, as the person reads it: the name without its "Size: " prefix and pixels. */
export const sizeNow = async (page) => ((await page.locator('.ed-size-name').textContent()) ?? '').trim()
export const productNow = async (page) =>
  ((await productButton(page).getAttribute('aria-label')) ?? '').replace(/^Product: /, '')
export const languageNow = async (page) =>
  ((await languageButton(page).getAttribute('aria-label')) ?? '').replace(/^Language: /, '')
/** Opens the menu of a top bar button and returns the menu's items as { name, checked }; the menu is left open. */
export async function openMenu(page, trigger) {
  await trigger.click()
  const menu = page.getByRole('menu')
  await menu.first().waitFor({ state: 'visible', timeout: 5000 })
  const items = menu.first().getByRole('menuitemradio')
  const n = await items.count()
  const rows = []
  for (let i = 0; i < n; i++)
    rows.push({
      name: (await items.nth(i).getAttribute('aria-label')) ?? ((await items.nth(i).textContent()) ?? '').trim(),
      checked: (await items.nth(i).getAttribute('aria-checked')) === 'true'
    })
  return rows
}
/** Opens the menu of a top bar button and chooses the item with this name (a string matches the whole name, a RegExp a part of it). */
export async function chooseMenuItem(page, trigger, name) {
  await trigger.click()
  await page.getByRole('menu').first().waitFor({ state: 'visible', timeout: 5000 })
  await page
    .getByRole('menuitemradio', { name, exact: typeof name === 'string' })
    .first()
    .click()
}

export async function finish(pageErrors) {
  check('no console or page errors', pageErrors.length === 0, pageErrors.slice(0, 3).join(' | '))
  await reviewAll() // creatives rebuilt by the run have no review until this: leave the data as it was found
  const failed = results.filter((r) => !r).length
  console.log('\n' + (results.length - failed) + ' passed, ' + failed + ' failed')
  return failed === 0 ? 0 : 1
}
