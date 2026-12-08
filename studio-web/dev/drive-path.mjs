/*
 * Drives the path through a campaign as a person would use it: the step bar, the "Next" band, the tally in the top
 * bar, the campaign cards and the creatives pane. It makes its own campaigns (copies of the two seeded ones, one with a
 * stand-in hero made by the placeholder provider, which calls no provider) and removes them, and the stand-in picture,
 * at the end, so the data is left as it was found.
 *
 *   1. a brief with a problem (a draft with no creatives: "1 left", never "to fix"): on the brief the band says "Show me" and
 *      takes the keyboard focus to the first problem (the address ?focus=problem, which the brief takes off again), and a
 *      second press does it again; from another screen the band says "Open the brief" and arrives at that address; locked
 *      steps are not clickable and say why on hover and on focus
 *   2. no hero picture: "Add pictures" arrives at Hero pictures; the Assets step is Hero pictures; a long product name is
 *      cut in the name, not in the sentence; the pane says what is missing and links to the same place
 *   3. a stand-in hero: the Assets step reads "1 stand-in" in amber with no tick; the band says "Replace stand-in
 *      picture" and opens that product on Hero pictures
 *   4. creatives nobody reviewed: the tally reads "Not reviewed"; the band sends the person to Review, where it shows the work
 *      and no button; reviewing for real turns the tally into the review screen's own states (To fix, To look at, Ready,
 *      Approved: the same words, order, numbers and colours, a zero for "To fix" shown), and the word "issues" is nowhere
 *   5. "Create creatives" is one flow (ruling G1): from the band of another screen and from the pane of the brief page it
 *      arrives at the matrix with the production card running, exactly one production exists, the brief page's band shows
 *      no second button where the pane has one, a reload, Back and Forward start nothing, a product with no picture is
 *      asked about first, a request that cannot start is dropped; "Create missing" still builds in place; an edit the
 *      autosave has not sent yet is saved before the production starts (also when the save is slow), and a save that does
 *      not work moves nothing and says nothing new; "1 needs review" and "N need review" read the same in the tally, the
 *      Review step and the review screen
 *   6. the creatives pane: the language switch by name, the four state names, the campaign file's link to hero pictures
 *   7. the campaign cards: "English only", "English and Spanish (Mexico)", no locale code
 *   8. the bar and the band fit at 1440 x 900 and at 2320 x 1290, with a very long campaign name; the title of every full-width
 *      screen starts where the product mark in the top bar starts (one left edge)
 *  10. what first-time users tripped over: the Export step follows the Export page (open while something is to fix and
 *      something is approved, and open with creatives and none approved, with the top bar's Export button enabled; locked with
 *      "Create creatives first" only while nothing is created, with the top bar's button disabled too); one word for one state ("to fix", never "blocked",
 *      on the band, the tally and the list pill); the Assets fraction counts a stand-in as a picture; with every product on a
 *      stand-in and no creative the next step is "Create creatives"; the band and the tally say the same after a brief save;
 *      a campaign that does not exist says so once; the search field shows its ring; the list sits on the paper; the joins
 *      between steps are lines a person can see or are not drawn
 *   9. the same words everywhere: sizes read "1080 \u00d7 1080", the empty creatives pane and the new campaign page carry no
 *      eyebrow, a job wears the same pill in the campaign file as on Hero pictures, "History", "No exports yet"
 */
import { api, BASE, check, launchBrowser, results, SHOTS, sleep } from './drive-lib.mjs'

const A = (method, path, body) => api(method, BASE + '/api' + path, body)
const until = async (fn, ms = 30000, step = 150) => {
  const end = Date.now() + ms
  for (;;) {
    const v = await fn()
    if (v) return v
    if (Date.now() > end) return false
    await sleep(step)
  }
}

const P = 'px-path-'
const ids = {
  fresh: P + 'fresh',
  standin: P + 'standin',
  nohero: P + 'nohero',
  long: P + 'long',
  draft: P + 'draft',
  ready: P + 'ready',
  pane: P + 'pane',
  racing: P + 'racing',
  edit: P + 'edit',
  edit2: P + 'edit2',
  mix: P + 'mix',
  edited: P + 'edited'
}
const LONG_NAME = 'Zone Iced Tea Sparkling Water With A Really Long Name'
const made = []
let standInAsset = ''
const extraAssets = []

async function setup() {
  const mig = (await A('GET', '/campaigns/migasol-golden-mornings')).json.campaign
  const dup = async (from, id, name) => {
    const r = await A('POST', '/campaigns/' + from + '/duplicate', { id, name })
    if (r.status === 201) made.push(id)
    return r
  }
  const create = async (id, name, mutate) => {
    const body = {
      id,
      name,
      brandId: mig.brandId,
      brief: JSON.parse(JSON.stringify(mig.brief)),
      templateId: mig.templateId,
      formatIds: mig.formatIds,
      copy: mig.copy,
      media: JSON.parse(JSON.stringify(mig.media))
    }
    mutate(body)
    const r = await A('POST', '/campaigns', body)
    if (r.status === 201) made.push(id)
    return r
  }
  await dup('migasol-golden-mornings', ids.fresh, 'Path test fresh copy')
  await dup('summer-refresh', ids.standin, 'Path test stand-in')
  const view = (await A('GET', '/campaigns/' + ids.standin)).json
  const product = view.campaign.brief.products[0].id
  const gen = await A('POST', '/campaigns/' + ids.standin + '/generations', {
    productId: product,
    shape: '1:1',
    count: 1,
    provider: 'placeholder'
  })
  const job = await until(async () => {
    const j = (await A('GET', '/jobs/' + gen.json.jobId)).json
    return ['succeeded', 'failed', 'cancelled'].includes(j.status) ? j : false
  }, 60000)
  standInAsset = job?.result?.assetIds?.[0] ?? ''
  if (standInAsset)
    await A('POST', '/assets/' + standInAsset + '/accept', { campaignId: ids.standin, useAsHeroFor: product })
  await create(ids.nohero, 'Path test no pictures', (b) => {
    b.media = {}
    b.brief.translations = {}
  })
  await create(ids.long, 'Path test long name', (b) => {
    b.brief.products[0].name = LONG_NAME
    delete b.media[b.brief.products[0].id]
  })
  await create(
    ids.draft,
    'A very long campaign name that keeps going to test how the bar and the band cope with it',
    (b) => {
      b.brief.message = ''
    }
  )
  await create(ids.mix, 'Path test pictures chosen', (b) => {
    b.media = {}
    b.brief.translations = {}
  })
  await dup('summer-refresh', ids.edited, 'Path test brief save')
  await create(ids.ready, 'Path test ready to create', () => undefined)
  await create(ids.pane, 'Path test pane', () => undefined)
  await create(ids.racing, 'Path test racing', () => undefined)
  await create(ids.edit, 'Path test unsaved edit', () => undefined)
  await create(ids.edit2, 'Path test unsaved edit, file tab', () => undefined)
  return { standInProduct: product, longProduct: mig.brief.products[0].id }
}

async function teardown() {
  // a production that is still going is stopped first: a campaign is not deleted under a running job
  for (const id of made) {
    for (const j of (await A('GET', '/campaigns/' + id + '/jobs')).json ?? [])
      if (j.status === 'queued' || j.status === 'running') await A('POST', '/jobs/' + j.id + '/cancel', {})
  }
  await until(
    async () =>
      (
        await Promise.all(
          made.map(async (id) =>
            ((await A('GET', '/campaigns/' + id + '/jobs')).json ?? []).some(
              (j) => j.status === 'queued' || j.status === 'running'
            )
          )
        )
      ).every((busy) => !busy),
    20000
  )
  for (const id of made) await A('DELETE', '/campaigns/' + id)
  if (standInAsset) await A('DELETE', '/assets/' + standInAsset)
  for (const a of extraAssets) await A('DELETE', '/assets/' + a)
}

const fx = await setup().catch((e) => ({ error: e }))
const browser = await launchBrowser()
try {
  if (fx.error) throw fx.error
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 })
  const page = await ctx.newPage()
  const errors = []
  page.on('pageerror', (e) => errors.push('pageerror: ' + e.message))
  const go = async (path) => {
    await page.goto(BASE + path)
    await page.waitForSelector('.guide .stage', { timeout: 30000 })
    await page.waitForLoadState('networkidle')
  }
  const shot = (name) => page.screenshot({ path: SHOTS + '/path-' + name + '.png' })
  // the same state at 2320 x 1290, then back to 1440 x 900
  const shotWide = async (name) => {
    await page.setViewportSize({ width: 2320, height: 1290 })
    await page.waitForTimeout(500)
    await page.screenshot({ path: SHOTS + '/path-' + name + '-2320.png' })
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.waitForTimeout(250)
  }
  const band = async () => ({
    kicker: (
      await page
        .locator('.guide .g-k')
        .first()
        .innerText()
        .catch(() => '')
    ).trim(),
    text: (
      await page
        .locator('.guide .g-t')
        .first()
        .innerText()
        .catch(() => '')
    )
      .replace(/\s+/g, ' ')
      .trim(),
    // read in one step: the band drops its button when the screen it points at opens, and a count followed by a read can land on either side of that
    button: await page.evaluate(() => document.querySelector('.guide .g-next button')?.innerText.trim() ?? null)
  })
  const stage = (label) =>
    page.locator('.guide .stage', { has: page.locator('b', { hasText: new RegExp('^' + label + '$') }) })
  const stageText = async (label) => (await stage(label).locator('small').innerText()).trim()
  const tally = async () =>
    (
      await page
        .locator('.top .tally')
        .innerText()
        .catch(() => '')
    )
      .replace(/\s+/g, ' ')
      .trim()
  // What the top bar's tally must say, worked out from the studio's own matrix: the review screen's states (To fix always, the others when a creative is in them), then how many need a review.
  const tallyWanted = async (id) => {
    const cells = (await A('GET', '/campaigns/' + id + '/matrix')).json.cells.filter((c) => c.exists)
    const n = { toFix: 0, toLookAt: 0, ready: 0, approved: 0, needs: 0 }
    for (const c of cells) {
      if (c.approved) n.approved++
      else if (c.worst == null) n.needs++
      else if (c.worst === 'blocking') n.toFix++
      else if (c.worst === 'warning' || c.worst === 'notChecked') n.toLookAt++
      else n.ready++
    }
    return [
      cells.length + (cells.length === 1 ? ' creative' : ' creatives'),
      'To fix ' + n.toFix,
      ...(n.toLookAt ? ['To look at ' + n.toLookAt] : []),
      ...(n.ready ? ['Ready ' + n.ready] : []),
      ...(n.approved ? ['Approved ' + n.approved] : []),
      ...(n.needs ? [n.needs + (n.needs === 1 ? ' needs review' : ' need review')] : [])
    ].join(' \u00b7 ')
  }
  const here = () => new URL(page.url()).pathname + new URL(page.url()).search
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
  // every address the app moved to, even one it moves away from again at once (the brief takes its ?focus off after using it),
  // with the state it carried: the router state of a push is where the request to start a production travels
  const watchAddresses = async () => {
    await page.evaluate(() => {
      window.__addresses = []
      window.__moves = []
      for (const m of ['pushState', 'replaceState']) {
        const orig = history[m].bind(history)
        history[m] = (s, t, u) => {
          window.__addresses.push(String(u))
          window.__moves.push({ how: m, to: String(u), usr: s && typeof s === 'object' ? (s.usr ?? null) : null })
          return orig(s, t, u)
        }
      }
    })
  }
  const addresses = () => page.evaluate(() => window.__addresses ?? [])
  const moves = () => page.evaluate(() => window.__moves ?? [])

  // ------------------------------------------------------------ 1. a brief with a problem
  {
    const id = ids.draft
    await go('/campaigns/' + id)
    const b = await band()
    check(
      'a brief with a problem: the band says what to do now, with "Show me" on the brief itself',
      b.kicker === 'Now:' && /Complete the brief/.test(b.text) && b.button === 'Show me',
      JSON.stringify(b)
    )
    check(
      'a draft with no creatives: the Brief step says how many things are left, never "to fix", and is not ticked',
      (await stageText('Brief')) === '1 left' && (await stage('Brief').locator('.stage-dot svg').count()) === 0,
      await stageText('Brief')
    )
    check(
      'and its tooltip says the same in full',
      (await stage('Brief').locator('button').getAttribute('title')) === 'Brief \u00b7 1 thing left in the brief',
      (await stage('Brief').locator('button').getAttribute('title')) ?? ''
    )
    check(
      'the tally says nothing about review when nothing is created',
      (await tally()) === '0 creatives',
      await tally()
    )
    // locked steps: not clickable, a reason on hover and on focus
    const locked = ['Design', 'Review', 'Export']
    const reasons = {
      Design: 'Finish the brief first',
      Review: 'Create creatives first',
      Export: 'Create creatives first'
    }
    const before = here()
    for (const label of locked) {
      const btn = stage(label).locator('button')
      check(
        label + ' is locked: marked unavailable to assistive technology, with its reason attached',
        (await btn.getAttribute('aria-disabled')) === 'true' && !!(await btn.getAttribute('aria-describedby'))
      )
      await btn.click({ force: true })
      await page.waitForTimeout(200)
      check(
        label + ' does not open when it is clicked, and no toast appears',
        here() === before && (await page.locator('.toast').count()) === 0,
        here()
      )
      await btn.hover()
      const tip = stage(label).locator('.stage-tip')
      await until(async () => (await tip.evaluate((el) => getComputedStyle(el).opacity)) === '1', 3000, 50)
      check(
        label + ' says why on hover',
        (await tip.innerText()) === reasons[label] &&
          (await tip.evaluate((el) => getComputedStyle(el).visibility)) === 'visible',
        await tip.innerText()
      )
      await page.mouse.move(700, 600)
      await until(async () => (await tip.evaluate((el) => getComputedStyle(el).visibility)) === 'hidden', 3000, 50)
      check(
        label + "'s reason goes away when the pointer leaves",
        (await tip.evaluate((el) => getComputedStyle(el).visibility)) === 'hidden'
      )
    }
    // by keyboard: tab onto the Design step and read its reason
    await page
      .locator('.guide .stage', { has: page.locator('b', { hasText: /^Assets$/ }) })
      .locator('button')
      .focus()
    await page.keyboard.press('Tab')
    check(
      'the keyboard reaches a locked step',
      (await page.evaluate(() => document.activeElement?.closest('.stage')?.querySelector('b')?.textContent)) ===
        'Design'
    )
    const kbTip = stage('Design').locator('.stage-tip')
    await until(async () => (await kbTip.evaluate((el) => getComputedStyle(el).opacity)) === '1', 3000, 50)
    check(
      'on keyboard focus a locked step shows its reason too',
      (await kbTip.evaluate((el) => getComputedStyle(el).visibility)) === 'visible' &&
        (await kbTip.innerText()) === 'Finish the brief first'
    )
    await shot('locked-focus')
    await page.keyboard.press('Enter')
    await page.waitForTimeout(200)
    check('Enter on a locked step does not open it', here() === before, here())

    // "Show me": takes the keyboard focus to the first problem of the brief, and a second press does it again
    await watchAddresses()
    const len0 = await page.evaluate(() => history.length)
    await page.locator('.guide .g-next button').click()
    const seen = await addresses()
    check(
      '"Show me" goes to the address that opens the brief at its first problem (contract A4)',
      seen.includes('/campaigns/' + id + '?focus=problem'),
      JSON.stringify(seen)
    )
    const moved = await until(
      async () =>
        page.evaluate(
          () =>
            !new URL(location.href).searchParams.has('focus') &&
            !!document.activeElement?.closest('#cp-brief') &&
            document.activeElement.id.startsWith('bf-')
        ),
      5000,
      100
    )
    check('after "Show me" the focus is in the brief and the address no longer carries ?focus', !!moved)
    await shot('show-me')
    await shotWide('show-me')
    await page.evaluate(() => document.activeElement?.blur())
    await page.locator('.guide .g-next button').click()
    const again = await until(
      async () =>
        page.evaluate(
          () => !!document.activeElement?.closest('#cp-brief') && document.activeElement.id.startsWith('bf-')
        ),
      5000,
      100
    )
    check('a second "Show me" moves the focus there again', !!again)
    const len1 = await page.evaluate(() => history.length)
    check(
      '"Show me" adds no history entry on the brief page, so Back still leaves it (ruling G2)',
      len1 === len0,
      len0 + ' before the first press, ' + len1 + ' after the second'
    )

    // from another screen the same button reads "Open the brief" and arrives at the same address
    await go('/campaigns/' + id + '/generate')
    const away = await band()
    check(
      'from another screen the band says "Next", with "Open the brief"',
      away.kicker === 'Next:' && away.button === 'Open the brief',
      JSON.stringify(away)
    )
    await watchAddresses()
    await page.locator('.guide .g-next button').click()
    await page.waitForSelector('.cp')
    const seen2 = await addresses()
    check(
      'it arrives at the brief at its problem',
      seen2.includes('/campaigns/' + id + '?focus=problem') && new URL(page.url()).pathname === '/campaigns/' + id,
      JSON.stringify(seen2)
    )
    await page.locator('.cp-side').getByRole('button', { name: 'Create creatives' }).waitFor({ timeout: 20000 })
    const paneText = await page.locator('.cp-side').innerText()
    check(
      'the pane waits: "Create creatives" is disabled, and the line beside it says what is left',
      (await page.locator('.cp-side').getByRole('button', { name: 'Create creatives' }).isDisabled()) &&
        /Finish the brief first: 1 thing left\./.test(paneText),
      paneText.replace(/\s+/g, ' ').slice(0, 140)
    )
    check(
      'no sentence says the problems are shown beside the fields, and none says "to fix", while nothing is shown',
      !/beside the fields|to fix/i.test(paneText + ' ' + (await page.locator('.guide').innerText())),
      ''
    )
    await shot('brief-problem')
    await shotWide('brief-problem')
  }

  // ------------------------------------------------------------ 2. no hero picture
  {
    const id = ids.nohero
    await go('/campaigns/' + id)
    check(
      'no hero pictures: the Assets step reads "0/2 pictures", not ticked',
      (await stageText('Assets')) === '0/2 pictures' && (await stage('Assets').locator('.stage-dot svg').count()) === 0
    )
    let b = await band()
    check(
      'the band asks for pictures and is a button to Hero pictures',
      b.text === 'Next: Add pictures for 2 products' && b.button === 'Add pictures',
      JSON.stringify(b)
    )
    const pane = await page.locator('.cp-side').innerText()
    check(
      'the pane says what is missing, in one line, and points the same way',
      /Add a picture for each product first\./.test(pane) &&
        (await page.locator('.cp-side').getByRole('link', { name: 'Add pictures' }).getAttribute('href')) ===
          '/campaigns/' + id + '/generate',
      pane.replace(/\s+/g, ' ').slice(0, 160)
    )
    check(
      'the pane no longer tells the person to choose a hero picture in the brief',
      !/Choose a hero (image|picture)/.test(pane)
    )
    await page.locator('.guide .g-next button').click()
    await page.waitForURL('**/campaigns/' + id + '/generate')
    check('"Add pictures" arrives at Hero pictures', here() === '/campaigns/' + id + '/generate', here())
    await go('/campaigns/' + id)
    await stage('Assets').locator('button').click()
    await page.waitForURL('**/generate')
    check(
      'the Assets step itself opens Hero pictures, not the asset library',
      here() === '/campaigns/' + id + '/generate',
      here()
    )
    await until(async () => (await band()).kicker === 'Now:', 15000)
    check(
      'on that screen the band shows where the work stands and no button',
      (await band()).button === null && (await band()).kicker === 'Now:',
      JSON.stringify(await band())
    )

    // a long product name is cut in the name, with the sentence whole around it, and the button opens that product
    await go('/campaigns/' + ids.long)
    b = await band()
    check(
      'a long product name is cut with an ellipsis inside the sentence',
      /^Next: Add a picture for .{1,23}\u2026$/.test(b.text) && b.button === 'Add picture',
      b.text
    )
    await page.locator('.guide .g-next button').click()
    await page.waitForURL('**/generate?product=*')
    check(
      '"Add picture" opens Hero pictures at that product',
      here() === '/campaigns/' + ids.long + '/generate?product=' + fx.longProduct,
      here()
    )
  }

  // ------------------------------------------------------------ 3. a stand-in is not a finished hero
  {
    const id = ids.standin
    await go('/campaigns/' + id)
    const text = await stageText('Assets')
    const color = await stage('Assets')
      .locator('small')
      .evaluate((el) => getComputedStyle(el).color)
    const amber = await page.evaluate(() => {
      const probe = document.createElement('i')
      probe.style.color = 'var(--warn)'
      document.body.append(probe)
      const c = getComputedStyle(probe).color
      probe.remove()
      return c
    })
    check('a stand-in hero: the Assets step reads "1 stand-in"', text === '1 stand-in', text)
    check('it is amber (the warning colour), not the red of the next step', color === amber, color + ' vs ' + amber)
    check('it has no tick', (await stage('Assets').locator('.stage-dot svg').count()) === 0)
    const b = await band()
    check(
      'the band says "Replace stand-in picture" for that product',
      /^Next: Replace stand-in picture for /.test(b.text) && b.button === 'Replace picture',
      JSON.stringify(b)
    )
    await shot('standin-band')
    await page.locator('.guide .g-next button').click()
    await page.waitForURL('**/generate?product=*')
    check(
      '"Replace picture" opens that product on Hero pictures',
      here() === '/campaigns/' + id + '/generate?product=' + fx.standInProduct,
      here()
    )
    await go('/campaigns/' + id + '/review')
    check(
      'even on Review, the Assets step does not call the stand-in done',
      (await stageText('Assets')) === '1 stand-in'
    )
  }

  // ------------------------------------------------------------ 4. creatives nobody reviewed
  {
    const id = ids.fresh
    await go('/campaigns/' + id)
    check(
      'unreviewed creatives: the tally reads "Not reviewed", with no state and never "0 issues"',
      (await tally()) === '60 creatives \u00b7 Not reviewed' && !/issue|To fix|Ready/.test(await tally()),
      await tally()
    )
    check(
      'the Review step reads "Not reviewed"',
      (await stageText('Review')) === 'Not reviewed',
      await stageText('Review')
    )
    let b = await band()
    check(
      'the band sends the person to Review',
      b.text === 'Next: Review the 60 creatives' && b.button === 'Review creatives',
      JSON.stringify(b)
    )
    await page.locator('.guide .g-next button').click()
    await page.waitForURL('**/review')
    await until(async () => (await band()).kicker === 'Now:', 15000)
    b = await band()
    check(
      'on Review the band shows the work and no button, and says "Now"',
      b.kicker === 'Now:' && b.text === 'Now: Review the 60 creatives' && b.button === null,
      JSON.stringify(b)
    )
    check('the tally still says "Not reviewed" there', /Not reviewed/.test(await tally()))
    await shot('review-unreviewed')
    await page.getByRole('button', { name: 'Review all creatives' }).click()
    const reviewed = await until(
      async () => !/Not reviewed/.test(await tally()) && /To fix \d/.test(await tally()),
      90000,
      300
    )
    const wantTally = await tallyWanted(id)
    const shownTally = await until(async () => ((await tally()) === wantTally ? wantTally : false), 20000, 300)
    check(
      'after a real review the tally reads the review screen\'s own states with its own numbers: "To fix" first (a zero shown), then the others in its order',
      !!reviewed && !!shownTally,
      (await tally()) + ' vs ' + wantTally
    )
    check('and the word "issues" is nowhere in it', !/issue/i.test(await tally()), await tally())
    // the same colours as the state badges of the review screen: a state with creatives in it wears its badge's colour, a zero wears none
    const worn = await page.evaluate(() =>
      [...document.querySelectorAll('.top .tally [data-state]')].map((e) => ({
        state: e.getAttribute('data-state'),
        text: (e.textContent ?? '').trim(),
        color: getComputedStyle(e).color
      }))
    )
    const badges = await page.evaluate(() =>
      Object.fromEntries(
        [...document.querySelectorAll('.rv .sbadge')].map((e) => [
          [...e.classList].find((c) => /^st-[a-zA-Z]/.test(c) && !/^st-(block|warn|ok|quiet)$/.test(c))?.slice(3),
          getComputedStyle(e).color
        ])
      )
    )
    const plain = await page.evaluate(() => getComputedStyle(document.querySelector('.top .tally')).color)
    const coloured = worn.filter((w) => w.state !== 'needsReview')
    check(
      'and each state wears the colour of its badge on the review screen, and a zero wears none',
      coloured.length > 0 &&
        coloured.every((w) =>
          / 0$/.test(w.text) ? w.color === plain : badges[w.state] === undefined || badges[w.state] === w.color
        ),
      JSON.stringify(coloured) + ' / ' + JSON.stringify(badges) + ' / plain ' + plain
    )
    await shot('tally-states')
    await shotWide('tally-states')
    b = await band()
    check(
      'and the band moves on to approval, still with no button on Review',
      /Approve/.test(b.text) && b.button === null,
      JSON.stringify(b)
    )
    // on another screen the same next step is a button that arrives at Review
    await go('/campaigns/' + id)
    b = await band()
    check(
      'on the campaign page the band is a button to Review',
      b.kicker === 'Next:' && b.button === 'Approve creatives',
      JSON.stringify(b)
    )
    await page.locator('.guide .g-next button').click()
    await page.waitForURL('**/review')
    check('it arrives at Review', here() === '/campaigns/' + id + '/review', here())
  }

  // ------------------------------------------------------------ 5. "Create creatives" is one flow, run by the creatives pane
  {
    const produceCalls = []
    page.on('request', (r) => {
      if (r.method() === 'POST' && /\/produce$/.test(r.url())) produceCalls.push(new URL(r.url()).pathname)
    })
    const callsFor = (id) => produceCalls.filter((p) => p === '/api/campaigns/' + id + '/produce').length
    const produceJobs = async (id) =>
      ((await A('GET', '/campaigns/' + id + '/jobs')).json ?? []).filter((j) => j.kind === 'produce')
    const card = '.mx-production .jp'
    const cardPhase = () =>
      page
        .locator(card)
        .first()
        .getAttribute('data-phase')
        .catch(() => null)
    const wait = (id) =>
      until(async () => (await A('GET', '/campaigns/' + id)).json.counts.documents === 60, 180000, 500)
    /** The campaign page has opened with a request to start: the card is there, the request is gone from the address and from the history entry. */
    const arrived = async (id) => {
      await page.waitForURL('**/campaigns/' + id, { timeout: 20000 })
      await page.waitForSelector(card, { timeout: 30000 })
      return until(async () => (await page.evaluate(() => history.state?.usr ?? null)) === null, 5000, 100)
    }

    // --- from the band of another screen
    {
      const id = ids.ready
      await go('/campaigns/' + id)
      let b = await band()
      check(
        'nothing created yet: the band names the step, and on the campaign page it has no button where the pane has one',
        b.text === 'Now: Create the 60 creatives' && b.button === null && (await tally()) === '0 creatives',
        JSON.stringify(b) + ' ' + (await tally())
      )
      check(
        'the pane has the one "Create creatives" button of the page',
        (await page.locator('.cp-side').getByRole('button', { name: 'Create creatives' }).count()) === 1 &&
          (await page.getByRole('button', { name: 'Create creatives' }).count()) === 1
      )
      await shot('create-brief-page')
      await shotWide('create-brief-page')
      // the Campaign file tab does not offer the button, so the band does: the person is never left without one
      await page.getByRole('tab', { name: /Campaign file/ }).click()
      b = await band()
      check(
        'with the pane\'s tab not showing, the band offers "Create creatives" itself',
        b.button === 'Create creatives',
        JSON.stringify(b)
      )
      await page.getByRole('tab', { name: /Creatives/ }).click()
      check('and with the pane showing again, the band has none', (await band()).button === null)

      await go('/campaigns/' + id + '/generate')
      b = await band()
      check(
        'on Hero pictures the band offers "Create creatives"',
        b.kicker === 'Next:' && b.text === 'Next: Create the 60 creatives' && b.button === 'Create creatives',
        JSON.stringify(b)
      )
      await shot('create-band')
      await shotWide('create-band')
      await watchAddresses()
      await page.locator('.guide .g-next button').click()
      check(
        'it arrives at the campaign page, the production card is there, and nothing of the request is left in the entry',
        !!(await arrived(id))
      )
      check(
        'and the keyboard focus is in the card, not lost on the page that is gone (ruling G1)',
        await page.evaluate(() => !!document.activeElement?.closest('.mx-production')),
        await page.evaluate(() => document.activeElement?.tagName + '.' + document.activeElement?.className)
      )
      const mv = (await moves()).filter((m) => m.how === 'pushState')
      check(
        'the request travelled in the router state, not in the address',
        mv.length === 1 && mv[0].to === '/campaigns/' + id && mv[0].usr?.startProduction === true,
        JSON.stringify(mv)
      )
      check(
        'the card says what it is doing while it runs',
        (await text(card + ' h3')) === 'Creating creatives' || (await cardPhase()) === 'succeeded',
        await text(card + ' h3')
      )
      await shot('create-running')
      await shotWide('create-running')
      check(
        'exactly one production was asked for, and the studio holds exactly one',
        callsFor(id) === 1 && (await produceJobs(id)).length === 1,
        callsFor(id) + ' calls, ' + (await produceJobs(id)).length + ' jobs'
      )
      const made60 = await wait(id)
      check('it makes the 60 creatives', !!made60, String((await A('GET', '/campaigns/' + id)).json.counts.documents))
      await until(async () => (await cardPhase()) === 'succeeded', 60000, 300)
      const onScreen = await until(
        async () => /^60 creatives/.test(await tally()) && (await page.locator('.cr-tile img').count()) > 0,
        30000,
        300
      )
      check(
        'the screen says the 60 creatives are made: the tally reads "60 creatives" and the pane shows its pictures',
        !!onScreen,
        (await tally()) + ' / ' + (await page.locator('.cr-tile img').count()) + ' pictures'
      )
      await page.waitForSelector('.mx-production .jp-outs', { timeout: 30000 }).catch(() => undefined)
      const outs = await page
        .locator('.mx-production [data-outcome]')
        .evaluateAll((els) => els.map((e) => e.getAttribute('data-outcome')))
      check(
        'the card ends with its outcome and no "Open matrix" (the creatives are on this very screen), put away with Dismiss',
        outs.includes('created') &&
          (await page.locator(card).getByRole('button', { name: 'Open matrix' }).count()) === 0 &&
          (await page.locator('.mx-production .jp-head').getByRole('button', { name: 'Dismiss' }).count()) === 1,
        JSON.stringify(outs)
      )
      check(
        'the card is titled "Creatives created" when it created some',
        (await text(card + ' h3')) === 'Creatives created',
        await text(card + ' h3')
      )
      await shot('create-done')
      await shotWide('create-done')
      // a reload does not start another
      await page.reload()
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.waitForTimeout(1500)
      check(
        'reloading the campaign page starts no production',
        callsFor(id) === 1 && (await produceJobs(id)).length === 1,
        callsFor(id) + ' calls, ' + (await produceJobs(id)).length + ' jobs'
      )
      // Back to the page before it, Forward to the matrix again: no production either
      await page.goBack()
      await page.waitForSelector('.guide .stage', { timeout: 20000 })
      await page.goForward()
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.waitForTimeout(1500)
      check(
        'Back and then Forward start no production',
        callsFor(id) === 1 && (await produceJobs(id)).length === 1,
        callsFor(id) + ' calls, ' + (await produceJobs(id)).length + ' jobs'
      )

      // a request that cannot start is taken away and starts nothing: creatives exist by now (a stale request is made by hand)
      await page.evaluate(() => history.replaceState({ ...history.state, usr: { startProduction: true } }, ''))
      await page.reload()
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.waitForTimeout(1500)
      check(
        'a request that arrives when creatives exist starts nothing, and is taken away',
        callsFor(id) === 1 &&
          (await produceJobs(id)).length === 1 &&
          (await page.evaluate(() => history.state?.usr ?? null)) === null,
        callsFor(id) + ' calls'
      )
      check(
        'and the pane shows what it shows to a person who opened the page by hand: no refusal, no sheet',
        (await page.locator('.cr').count()) === 1 &&
          (await page.locator('dialog[open]').count()) === 0 &&
          (await page.getByText('The studio is busy').count()) === 0
      )
    }

    // --- from the pane of the brief page
    {
      const id = ids.pane
      await go('/campaigns/' + id)
      const pane = page.locator('.cp-side').getByRole('button', { name: 'Create creatives' })
      check(
        'the pane says "No creatives yet" and offers "Create creatives"',
        (await pane.count()) === 1 && /No creatives yet/.test(await page.locator('.cp-side').innerText())
      )
      await watchAddresses()
      const puts = []
      const onRequest = (r) => {
        if (r.method() === 'PUT' && r.url().endsWith('/api/campaigns/' + id)) puts.push(r.url())
      }
      page.on('request', onRequest)
      await pane.click()
      check('from the pane the production card appears in place on the campaign page', !!(await arrived(id)))
      page.off('request', onRequest)
      check(
        'with nothing unsaved the pane makes no save of its own before it goes on',
        puts.length === 0,
        puts.length + ' saves'
      )
      check(
        'and the keyboard focus is in the card here too (ruling G1)',
        await page.evaluate(() => !!document.activeElement?.closest('.mx-production')),
        await page.evaluate(() => document.activeElement?.tagName + '.' + document.activeElement?.className)
      )
      const mv = (await moves()).filter((m) => m.how === 'pushState')
      check(
        'the pane starts it in place: no address is pushed and the page stays where it is',
        mv.length === 0 && here() === '/campaigns/' + id,
        JSON.stringify(mv) + ' ' + here()
      )
      check(
        'exactly one production was asked for, and the studio holds exactly one',
        callsFor(id) === 1 && (await produceJobs(id)).length === 1,
        callsFor(id) + ' calls, ' + (await produceJobs(id)).length + ' jobs'
      )
      await shot('create-pane-running')
      check('and the band, on the campaign page, shows the work and no button', (await band()).button === null)
      await wait(id)
      await until(async () => (await cardPhase()) === 'succeeded', 60000, 300)
      const paneOnScreen = await until(
        async () => /^60 creatives/.test(await tally()) && (await page.locator('.cr-tile img').count()) > 0,
        30000,
        300
      )
      check(
        'the screen says the 60 creatives are made here too: the tally and the pictures',
        !!paneOnScreen,
        (await tally()) + ' / ' + (await page.locator('.cr-tile img').count()) + ' pictures'
      )
      await page.reload()
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.waitForTimeout(1500)
      check('reloading starts no production', callsFor(id) === 1 && (await produceJobs(id)).length === 1)
    }

    // --- an edit the autosave has not sent yet is saved before the production starts (P1)
    {
      const id = ids.edit
      await go('/campaigns/' + id)
      const typed = 'Typed before the save ' + Date.now()
      const heldAtProduce = []
      const order = []
      let slow = 0
      let refuse = false
      await page.route('**/api/campaigns/' + id, async (route) => {
        if (route.request().method() !== 'PUT') return route.fallback()
        order.push('put')
        if (refuse)
          return route.fulfill({
            status: 503,
            contentType: 'application/json',
            body: JSON.stringify({ error: { code: 'unavailable', message: 'The studio could not save just now.' } })
          })
        if (slow) await sleep(slow)
        const res = await route.fetch()
        order.push('put answered')
        return route.fulfill({ response: res })
      })
      await page.route('**/api/campaigns/' + id + '/produce', async (route) => {
        order.push('produce')
        heldAtProduce.push(JSON.stringify((await A('GET', '/campaigns/' + id)).json.campaign.brief).includes(typed))
        return route.continue()
      })
      const pane = page.locator('.cp-side').getByRole('button', { name: 'Create creatives' })
      const toasts = () => page.locator('.toast').count()
      // (a) the save does not work: nothing moves, nothing new is said, and the form shows its own problem
      refuse = true
      await page.locator('.cp-brief').getByLabel('Headline').first().fill(typed)
      await pane.click()
      await until(async () => (await page.locator('.cp-brief [role="alert"]').count()) > 0, 8000, 100)
      await page.waitForTimeout(1200)
      check(
        'a save that does not work: nothing is navigated, no production is asked for, and no toast says anything new',
        here() === '/campaigns/' + id && callsFor(id) === 0 && !order.includes('produce') && (await toasts()) === 0,
        here() + ' ' + JSON.stringify(order)
      )
      check(
        "the form shows its own problem, at the top, in the studio's words",
        /could not save just now/.test(await text('.cp-brief [role="alert"]')) &&
          (await text('.cp-brief .cp-save')) !== 'Saved',
        await text('.cp-brief [role="alert"]')
      )
      check(
        'and the button is not left stuck: it is still there to press again',
        (await pane.count()) === 1 && (await pane.isEnabled())
      )
      await shot('create-save-failed')
      // (b) the save is slow (it works, later): the production is asked for after the studio holds the edit, not before
      refuse = false
      slow = 1500
      order.length = 0
      await pane.click()
      await until(async () => heldAtProduce.length > 0, 20000, 100)
      check(
        'a slow save: the production is asked for only after the save has been answered',
        order.join(' > ') === 'put > put answered > produce',
        order.join(' > ')
      )
      check(
        'and the studio held the typed words when the production was asked for',
        heldAtProduce[0] === true,
        JSON.stringify(heldAtProduce)
      )
      // the request has been seen on its way out; the job is in the studio's list once the studio has answered it
      await until(async () => (await produceJobs(id)).length > 0, 10000, 100)
      check(
        'and the production was asked for once',
        callsFor(id) === 1 && (await produceJobs(id)).length === 1,
        callsFor(id) + ' calls, ' + (await produceJobs(id)).length + ' jobs'
      )
      for (const j of await produceJobs(id)) await A('POST', '/jobs/' + j.id + '/cancel', {})
      await page.unroute('**/api/campaigns/' + id)
      await page.unroute('**/api/campaigns/' + id + '/produce')
    }

    // --- the same from the Campaign file tab, where the pane is not mounted and the band's own "Create creatives" is the one on screen (P1 c)
    // The brief stays open and editable beside that tab, so the band saves a pending edit before it starts, as the pane does.
    {
      const id = ids.edit2
      const heldAtProduce = []
      const order = []
      let slow = 0
      let refuse = false
      await page.route('**/api/campaigns/' + id, async (route) => {
        if (route.request().method() !== 'PUT') return route.fallback()
        order.push('put')
        if (refuse)
          return route.fulfill({
            status: 503,
            contentType: 'application/json',
            body: JSON.stringify({ error: { code: 'unavailable', message: 'The studio could not save just now.' } })
          })
        if (slow) await sleep(slow)
        const res = await route.fetch()
        order.push('put answered')
        return route.fulfill({ response: res })
      })
      let typed = ''
      await page.route('**/api/campaigns/' + id + '/produce', async (route) => {
        order.push('produce')
        heldAtProduce.push(JSON.stringify((await A('GET', '/campaigns/' + id)).json.campaign.brief).includes(typed))
        return route.continue()
      })
      const bandButton = page.locator('.guide .g-next button')
      const toasts = () => page.locator('.toast').count()
      // type in the brief, then open the Campaign file tab: the band's button is the only "Create creatives" on screen
      const typeThenOpenFile = async (words) => {
        typed = words
        await go('/campaigns/' + id)
        await page.locator('.cp-brief').getByLabel('Headline').first().fill(words)
        await page.getByRole('tab', { name: /Campaign file/ }).click()
        await until(async () => (await bandButton.count()) === 1, 8000, 100)
      }
      // (c) a slow save that works: the production is asked for after the studio holds the edit
      slow = 1500
      await typeThenOpenFile('Typed on the file tab ' + Date.now())
      check(
        'on the Campaign file tab the band offers Create creatives, and the pane offers none',
        (await bandButton.innerText()).trim() === 'Create creatives' &&
          (await page.locator('.cp-side').getByRole('button', { name: 'Create creatives' }).count()) === 0,
        (await bandButton.innerText()).trim()
      )
      await bandButton.click()
      await until(async () => heldAtProduce.length > 0, 20000, 100)
      check(
        'from the Campaign file tab, a slow save: the production is asked for only after the save has been answered',
        order.join(' > ') === 'put > put answered > produce',
        order.join(' > ')
      )
      check(
        'and the studio held the typed words when the production was asked for',
        heldAtProduce[0] === true,
        JSON.stringify(heldAtProduce)
      )
      check(
        'and exactly one production was asked for',
        callsFor(id) === 1 && (await produceJobs(id)).length === 1,
        callsFor(id) + ' calls, ' + (await produceJobs(id)).length + ' jobs'
      )
      for (const j of await produceJobs(id)) await A('POST', '/jobs/' + j.id + '/cancel', {})
      // (c) the save does not work: nothing moves, nothing is asked for, no toast, and the brief shows its own problem
      refuse = true
      slow = 0
      order.length = 0
      const before = callsFor(id)
      await typeThenOpenFile('Typed again, not saved ' + Date.now())
      await bandButton.click()
      await until(async () => (await page.locator('.cp-brief [role="alert"]').count()) > 0, 8000, 100)
      await page.waitForTimeout(1200)
      check(
        'from the Campaign file tab, a save that does not work: the address is unchanged and no production is asked for',
        here() === '/campaigns/' + id && callsFor(id) === before && !order.includes('produce'),
        here() + ' ' + JSON.stringify(order)
      )
      check(
        'and no toast says anything new, and the brief shows its own problem',
        (await toasts()) === 0 && /could not save just now/.test(await text('.cp-brief [role="alert"]')),
        (await toasts()) + ' toasts / ' + (await text('.cp-brief [role="alert"]'))
      )
      check('and the band button is not left stuck', (await bandButton.count()) === 1 && (await bandButton.isEnabled()))
      for (const j of await produceJobs(id)) await A('POST', '/jobs/' + j.id + '/cancel', {})
      await page.unroute('**/api/campaigns/' + id)
      await page.unroute('**/api/campaigns/' + id + '/produce')
    }

    // --- a request that arrives while a production is already running starts nothing
    {
      const id = ids.racing
      const asked = await A('POST', '/campaigns/' + id + '/produce', {})
      await page.goto(BASE + '/campaigns/' + id)
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.evaluate(() => history.replaceState({ ...history.state, usr: { startProduction: true } }, ''))
      const before = callsFor(id)
      await page.reload()
      await page.waitForSelector(card, { timeout: 30000 })
      await page.waitForTimeout(1500)
      check(
        'a request that arrives while a production runs follows that one: nothing new is started',
        asked.status === 202 &&
          callsFor(id) === before &&
          (await produceJobs(id)).length === 1 &&
          (await page.getByText('The studio is busy').count()) === 0 &&
          (await page.evaluate(() => history.state?.usr ?? null)) === null,
        'jobs ' + (await produceJobs(id)).length
      )
      for (const j of await produceJobs(id)) await A('POST', '/jobs/' + j.id + '/cancel', {})
    }

    // --- a request that arrives with problems in the brief starts nothing
    {
      const id = ids.draft
      await page.goto(BASE + '/campaigns/' + id)
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.evaluate(() => history.replaceState({ ...history.state, usr: { startProduction: true } }, ''))
      const before = callsFor(id)
      await page.reload()
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.waitForTimeout(1500)
      check(
        'a request that arrives while the brief has problems starts nothing and is taken away',
        callsFor(id) === before &&
          (await produceJobs(id)).length === 0 &&
          (await page.evaluate(() => history.state?.usr ?? null)) === null &&
          /Finish the brief first/.test(await page.locator('.cr').innerText())
      )
    }

    // --- a product with no picture is asked about first, and asking changes nothing until it is answered
    {
      const id = ids.long
      await go('/campaigns/' + id)
      const pane = page.locator('.cp-side').getByRole('button', { name: 'Create creatives' })
      check(
        'with one product lacking a picture the pane still offers "Create creatives" and says what is missing',
        (await pane.count()) === 1 && /1 product has no picture yet\./.test(await page.locator('.cp-side').innerText()),
        (await page.locator('.cp-side').innerText()).replace(/\s+/g, ' ').slice(0, 120)
      )
      const before = callsFor(id)
      await pane.click()
      await page.getByRole('button', { name: 'Use stand-in' }).waitFor({ timeout: 20000 })
      const asked = await text('dialog[open]')
      check(
        'the sheet asks first: "1 product has no picture", its name, Use stand-in, Choose picture; nothing is started',
        asked.includes('1 product has no picture') &&
          asked.includes('Choose picture') &&
          callsFor(id) === before &&
          (await produceJobs(id)).length === 0,
        asked.slice(0, 140)
      )
      await shot('create-no-picture')
      await shotWide('create-no-picture')
      await page.getByRole('button', { name: 'Cancel' }).last().click()
      await page.waitForSelector('dialog[open]', { state: 'detached', timeout: 5000 }).catch(() => undefined)
      check(
        'Cancel starts nothing',
        callsFor(id) === before &&
          (await produceJobs(id)).length === 0 &&
          (await page.getByText('No creatives yet').isVisible())
      )
      // the question is not asked again by a reload, or by Back and Forward: the pane asks only when the button is pressed
      await page.reload()
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.waitForTimeout(1500)
      check(
        'a reload does not ask again',
        (await page.locator('dialog[open]').count()) === 0 && callsFor(id) === before
      )
      await go('/campaigns/' + id + '/generate')
      await page.goBack()
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.goForward()
      await page.waitForSelector('.pb', { timeout: 30000 })
      await page.goBack()
      await page.waitForSelector('.cr', { timeout: 30000 })
      await page.waitForTimeout(1500)
      check(
        'Back and Forward do not ask again, and start nothing',
        (await page.locator('dialog[open]').count()) === 0 &&
          callsFor(id) === before &&
          (await produceJobs(id)).length === 0
      )
    }

    // --- "Create missing" is still the plain build of the missing ones, in place
    {
      const id = ids.ready
      await go('/campaigns/' + id)
      const matrix = (await A('GET', '/campaigns/' + id + '/matrix')).json
      const victim = matrix.cells.find((c) => c.exists).key
      await A('DELETE', '/campaigns/' + id + '/documents/' + victim)
      await go('/campaigns/' + id)
      const b = await band()
      check(
        'with one creative missing the band names it, and the pane offers "Create missing" in its place',
        b.text === 'Now: Create the 1 missing creative' &&
          b.button === null &&
          (await page.locator('.cr').getByRole('button', { name: 'Create missing' }).count()) === 1,
        JSON.stringify(b)
      )
      const calls = callsFor(id)
      await go('/campaigns/' + id + '/generate')
      const bg = await band()
      check(
        'on a page without the pane, the band offers "Create missing" for the one missing creative',
        bg.text === 'Next: Create the 1 missing creative' && bg.button === 'Create missing',
        JSON.stringify(bg)
      )
      await page.locator('.guide .g-next button').click()
      const back = await until(
        async () =>
          (await A('GET', '/campaigns/' + id)).json.counts.documents === 60 && /^60 creatives/.test(await tally()),
        60000,
        300
      )
      check(
        'and the band\'s "Create missing" makes the missing one, in place: the same page, no production asked for',
        !!back && here() === '/campaigns/' + id + '/generate' && callsFor(id) === calls,
        (await tally()) + ' ' + here()
      )

      // the one sentence for how many need a review: "1 needs review", then "3 need review" (the tally, the Review step and the review screen)
      const needWords = (n) => n + (n === 1 ? ' needs review' : ' need review')
      const unreviewed = async () => {
        const c = (await A('GET', '/campaigns/' + id)).json.counts
        return c.documents - c.reviewed
      }
      const sameTally = await until(
        async () => (await unreviewed()) === 1 && (await tally()) === (await tallyWanted(id)),
        30000,
        300
      )
      check(
        'one creative with no review: the tally says "1 needs review", not "1 need review"',
        !!sameTally && /\u00b7 1 needs review$/.test(await tally()),
        await tally()
      )
      check(
        'the Review step says it in the same words',
        (await stageText('Review')) === needWords(1),
        await stageText('Review')
      )
      await go('/campaigns/' + id + '/review')
      check(
        "and so does the review screen's list",
        /1 needs review/.test(await text('.rv-main')) && !/1 need review\b/.test(await text('.rv-main')),
        (await text('.rv-main')).slice(0, 160)
      )
      const more = (await A('GET', '/campaigns/' + id + '/matrix')).json.cells
        .filter((c) => c.exists && c.worst != null && c.key !== victim)
        .slice(0, 2)
        .map((c) => c.key)
      for (const k of more) await A('DELETE', '/campaigns/' + id + '/documents/' + k)
      await go('/campaigns/' + id)
      await page.locator('.cr').getByRole('button', { name: 'Create missing' }).click()
      await until(
        async () => (await A('GET', '/campaigns/' + id)).json.counts.documents === 60 && (await unreviewed()) === 3,
        60000,
        300
      )
      await until(async () => (await tally()) === (await tallyWanted(id)), 20000, 300)
      check(
        'three with no review: "3 need review" in the tally and in the Review step',
        /\u00b7 3 need review$/.test(await tally()) && (await stageText('Review')) === needWords(3),
        (await tally()) + ' / ' + (await stageText('Review'))
      )
      await go('/campaigns/' + id + '/review')
      check(
        "and in the review screen's list",
        /3 need review/.test(await text('.rv-main')),
        (await text('.rv-main')).slice(0, 160)
      )
    }
  }

  // ------------------------------------------------------------ 6. the creatives pane and the campaign file
  {
    const id = 'migasol-golden-mornings'
    await go('/campaigns/' + id)
    const seg = page.locator('.cp-side').getByRole('group', { name: 'Language' })
    check(
      'the language switch names the languages, with no code',
      JSON.stringify(await seg.getByRole('button').allInnerTexts()) === JSON.stringify(['English', 'Spanish (Mexico)']),
      JSON.stringify(await seg.getByRole('button').allInnerTexts())
    )
    await seg.getByRole('button', { name: 'Spanish (Mexico)' }).click()
    check(
      'choosing Spanish (Mexico) switches the previews and says so',
      /in Spanish \(Mexico\)/.test(await page.locator('.cr-lead').innerText()),
      await page.locator('.cr-lead').innerText()
    )
    const words = [...new Set(await page.locator('.cr-tile .sbadge').allInnerTexts())].sort()
    check(
      'every tile says one of the five state names, and nothing else',
      words.length > 0 &&
        words.every((w) => ['Approved', 'Needs review', 'Ready', 'To fix', 'To look at'].includes(w.trim())),
      JSON.stringify(words)
    )
    const sizes = (await page.locator('.cr-tile .cr-cap i.mono').allInnerTexts()).map((s) => s.trim())
    check(
      'every tile gives its size as every other screen does: "1080 \u00d7 1080", spaces around the sign',
      sizes.length > 0 && sizes.every((s) => /^\d+ \u00d7 \d+$/.test(s)),
      JSON.stringify(sizes.slice(0, 3))
    )
    // A creative that exists is a link to its editor, named by its size, with its own menu beside it (the selected-creative bar is gone).
    const open = page.locator('.cr-tile').first().locator('a.cr-open')
    const openName = (await open.getAttribute('aria-label')) ?? ''
    check(
      'a creative that exists is a link to its editor, named by its size, and the tile still gives the size and the state',
      /^Open .+ in the editor$/.test(openName) &&
        /^\/campaigns\/[^/]+\/editor\/[^/]+\/[^/]+\/es-MX$/.test((await open.getAttribute('href')) ?? '') &&
        (await page.locator('.cr-tile').first().locator('.cr-cap i.mono').innerText())
          .trim()
          .match(/^\d+ \u00d7 \d+$/) !== null &&
        ['Approved', 'Needs review', 'Ready', 'To fix', 'To look at'].includes(
          ((await page.locator('.cr-tile').first().locator('.sbadge').innerText()) ?? '').trim()
        ),
      openName + ' ' + (await open.getAttribute('href'))
    )
    await page.getByRole('tab', { name: /Campaign file/ }).click()
    const link = page.locator('.cp-side').getByRole('link', { name: 'Open product pictures' })
    check(
      'the link at the end of the campaign file is called "Open product pictures" and points at the Hero pictures address',
      (await link.count()) === 1 &&
        (await link.getAttribute('href')) === '/campaigns/' + id + '/generate' &&
        (await page
          .locator('.cp-side')
          .getByRole('link', { name: /Open generation/ })
          .count()) === 0
    )
    const review = await page.locator('.cp-side .cf-facts').first().innerText()
    // a state with no creatives in it has no row, so which rows show depends on the data: every row is "Creatives" or one of the five state names
    const factNames = await page.locator('.cp-side .cf-facts').first().locator('dt').allInnerTexts()
    const stateNames = ['Approved', 'Needs review', 'Ready', 'To fix', 'To look at']
    check(
      'the review facts use the state names',
      factNames[0] === 'Creatives' &&
        factNames.length > 1 &&
        factNames.slice(1).every((w) => stateNames.includes(w.trim())) &&
        !/Blocking issues|Warnings/.test(review),
      review.replace(/\s+/g, ' ')
    )
    // the counts are the creatives' own states: "To look at" is the warnings and the creatives that could not be checked
    const wanted = (await A('GET', '/campaigns/' + id + '/matrix')).json.cells.filter(
      (c) => c.exists && !c.approved && (c.worst === 'warning' || c.worst === 'notChecked')
    ).length
    const shownLookAt = await page
      .locator('.cp-side .cf-facts')
      .first()
      .locator('div', { has: page.locator('dt', { hasText: /^To look at$/ }) })
      .locator('dd')
      .innerText()
      .catch(() => '0')
    check(
      'the number after "To look at" is the count of creatives with a warning or not checked, from the matrix',
      Number(shownLookAt) === wanted,
      'shown ' + shownLookAt + ', matrix ' + wanted
    )
    await link.click()
    await page.waitForURL('**/generate')
    check('the link arrives at Hero pictures', here() === '/campaigns/' + id + '/generate', here())
    // creatives nobody reviewed do not show a false zero on the campaign file
    await go('/campaigns/' + ids.standin)
    await page.getByRole('tab', { name: /Campaign file/ }).click()
    const unreviewed = await page.locator('.cp-side .cf-facts').first().innerText()
    check(
      'on the campaign file, unreviewed creatives are not "0 to fix"',
      /Needs review\s*60/.test(unreviewed.replace(/\n/g, '')) && !/To fix/.test(unreviewed),
      unreviewed.replace(/\s+/g, ' ')
    )
  }

  // ------------------------------------------------------------ 7. the campaign cards
  {
    await page.goto(BASE + '/campaigns')
    await page.waitForSelector('.lg-row')
    await until(
      async () =>
        (await page.locator('.lg-meta').allInnerTexts()).every((t) => t.includes('only') || t.includes(' and ')),
      20000
    )
    const card = (name) => page.locator('article.lg-row', { has: page.locator('h2', { hasText: name }) })
    const meta = async (name) => (await card(name).locator('.lg-meta').innerText()).replace(/\s+/g, ' ').trim()
    check(
      'a card says "English only" for an English campaign',
      /English only/.test(await meta('Path test no pictures')),
      await meta('Path test no pictures')
    )
    check(
      'and "English and Spanish (Mexico)" for two languages',
      /English and Spanish \(Mexico\)/.test(await meta('Golden Mornings')),
      await meta('Golden Mornings')
    )
    const all = (await page.locator('.lg-meta').allInnerTexts()).join(' ')
    check('no card shows a locale code', !/\b(EN|ES-MX|es-MX)\b/.test(all), all.replace(/\s+/g, ' ').slice(0, 200))
    const note = async (name) => (await card(name).locator('.lg-note').innerText()).replace(/\s+/g, ' ').trim()
    check(
      'a card with a stand-in says so, and where to go',
      /Replace stand-in picture for /.test(await note('Path test stand-in')),
      await note('Path test stand-in')
    )
    check(
      'a card with no pictures asks for them',
      /Add pictures for 2 products/.test(await note('Path test no pictures')),
      await note('Path test no pictures')
    )
    await card('Path test stand-in').getByRole('button', { name: 'Open' }).click()
    await page.waitForURL('**/campaigns/' + ids.standin)
    check('Open on a card opens that campaign', here() === '/campaigns/' + ids.standin, here())
  }

  // ------------------------------------------------------------ 8. fit
  {
    for (const [w, h] of [
      [1440, 900],
      [2320, 1290]
    ]) {
      await page.setViewportSize({ width: w, height: h })
      for (const path of [
        '/campaigns/' + ids.draft,
        '/campaigns/' + ids.standin,
        '/campaigns/' + ids.long,
        '/campaigns/migasol-golden-mornings/review'
      ]) {
        await go(path)
        const m = await page.evaluate(() => {
          const g = document.querySelector('.guide')
          const r = g.getBoundingClientRect()
          const btn = g.querySelector('.g-next button')?.getBoundingClientRect()
          const tx = g.querySelector('.g-t')
          return {
            fits: g.scrollWidth <= g.clientWidth + 1 && r.right <= window.innerWidth,
            page: document.documentElement.scrollWidth - document.documentElement.clientWidth,
            btnInside: btn ? btn.right <= r.right && btn.left >= r.left : true,
            titleOverflow: tx ? tx.scrollWidth - tx.clientWidth : 0
          }
        })
        check(
          w +
            'x' +
            h +
            ' ' +
            path.replace('/campaigns/', '') +
            ': the bar and the band fit, the button is inside the band, the page does not scroll sideways',
          m.fits && m.page <= 0 && m.btnInside,
          JSON.stringify(m)
        )
      }
      await shot('fit-' + w)
    }
  }
  // ------------------------------------------------------------ 8b. one left edge for the title of every full-width screen
  {
    const edges = {}
    for (const [w, h] of [
      [1440, 900],
      [2320, 1290]
    ]) {
      await page.setViewportSize({ width: w, height: h })
      for (const path of [
        '/campaigns',
        '/campaigns/new',
        '/campaigns/' + ids.ready,
        '/campaigns/' + ids.ready + '/matrix',
        '/campaigns/migasol-golden-mornings/review',
        '/campaigns/migasol-golden-mornings/export',
        '/campaigns/migasol-golden-mornings/assets'
      ]) {
        await page.goto(BASE + path)
        await page.waitForSelector('.top .brand', { timeout: 30000 })
        await page.waitForSelector('h1', { timeout: 30000 })
        await page.waitForLoadState('networkidle')
        await page.waitForTimeout(400)
        edges[w + ' ' + path.replace('/campaigns/', '').replace(ids.ready, 'brief')] = await page.evaluate(() => {
          const x = (el) => Math.round(el.getBoundingClientRect().left * 10) / 10
          const h1 = [...document.querySelectorAll('h1')].find(
            (h) => !h.closest('.top') && h.getBoundingClientRect().width > 0
          )
          return {
            mark: x(document.querySelector('.top .brand svg') ?? document.querySelector('.top .brand')),
            title: h1 ? x(h1) : null
          }
        })
      }
    }
    const off = Object.entries(edges).filter(([, e]) => e.title !== e.mark)
    check(
      'the title of every full-width screen starts where the product mark of the top bar starts, at 1440 x 900 and at 2320 x 1290',
      off.length === 0 && Object.keys(edges).length === 14,
      JSON.stringify(
        off.length
          ? off
          : Object.fromEntries(
              Object.entries(edges)
                .slice(0, 7)
                .map(([k, e]) => [k, e.title])
            )
      )
    )
    await page.setViewportSize({ width: 1440, height: 900 })
  }

  // ------------------------------------------------------------ 9. the same words everywhere
  {
    await go('/campaigns/' + ids.nohero)
    check(
      'the empty creatives pane says "No creatives yet" with no eyebrow above it',
      /No creatives yet/.test(await page.locator('.cp-side').innerText()) &&
        (await page.locator('.cp-side .empty-eyebrow').count()) === 0
    )
    await shot('empty-pane')
    await page.goto(BASE + '/campaigns/new')
    await page.waitForSelector('.np-right .empty', { timeout: 20000 }).catch(() => undefined)
    check(
      "and so does the new campaign page's empty state",
      /Your creatives will appear here/.test(await page.locator('.np-right').innerText()) &&
        (await page.locator('.np-right .empty-eyebrow').count()) === 0,
      (await page.locator('.np-right').innerText()).replace(/\s+/g, ' ').slice(0, 80)
    )
    await go('/campaigns/' + ids.nohero + '/matrix')
    check(
      'the old matrix address lands on the campaign page, whose empty state carries none either',
      here() === '/campaigns/' + ids.nohero &&
        /No creatives yet/.test(await page.locator('.cr').innerText()) &&
        (await page.locator('.cr .empty-eyebrow').count()) === 0,
      here()
    )

    // a job wears the same pill on the campaign file as on Hero pictures, and the history is called "History"
    await go('/campaigns/' + ids.pane)
    await page.getByRole('tab', { name: /Campaign file/ }).click()
    await page.waitForSelector('.cf-list li[data-job]', { timeout: 15000 })
    const fileJobs = await page.locator('.cf-list li[data-job]').evaluateAll((els) =>
      els.map((e) => ({
        job: e.getAttribute('data-job'),
        cls:
          e
            .querySelector('.cf-st')
            ?.className.replace(/\s*cf-st\s*/, ' ')
            .trim() ?? '',
        word: (e.querySelector('.cf-st')?.textContent ?? '').trim()
      }))
    )
    check(
      'every job of the campaign file ends in a pill, not in plain words',
      fileJobs.length > 0 && fileJobs.every((j) => /\bsbadge\b/.test(j.cls) && j.word !== ''),
      JSON.stringify(fileJobs)
    )
    check(
      'a job that ended well says "Finished", never "Done"',
      fileJobs.some((j) => j.word === 'Finished') &&
        !fileJobs.some((j) => j.word === 'Done') &&
        !/\bDone\b/.test(await page.locator('.cp-side').innerText()),
      JSON.stringify(fileJobs.map((j) => j.word))
    )
    check(
      'the history is called "History", never "Generation history"',
      (await page.locator('.cp-side').getByText('History', { exact: true }).count()) === 1 &&
        !/Generation history/.test(await page.locator('.cp-side').innerText())
    )
    await shot('file-history')
    await page.screenshot({ path: SHOTS + '/left-l3-campaign-file-history.png' })
    await go('/campaigns/' + ids.pane + '/generate')
    await page.waitForSelector('.gn-hrow[data-job]', { timeout: 15000 })
    const heroJobs = await page.locator('.gn-hrow[data-job]').evaluateAll((els) =>
      els.map((e) => ({
        job: e.getAttribute('data-job'),
        cls: e.querySelector('.sbadge')?.className ?? '',
        word: (e.querySelector('.sbadge')?.textContent ?? '').trim()
      }))
    )
    const same = fileJobs
      .filter((f) => heroJobs.some((h) => h.job === f.job))
      .every((f) => {
        const h = heroJobs.find((x) => x.job === f.job)
        return (
          h.word === f.word &&
          h.cls
            .split(/\s+/)
            .filter((c) => c.startsWith('sb-'))
            .join() ===
            f.cls
              .split(/\s+/)
              .filter((c) => c.startsWith('sb-'))
              .join()
        )
      })
    check(
      'and Hero pictures gives the same job the same pill, word and colour',
      fileJobs.some((f) => heroJobs.some((h) => h.job === f.job)) && same,
      JSON.stringify({ fileJobs, heroJobs })
    )
    await page.locator('.hp-history').scrollIntoViewIfNeeded()
    await page.screenshot({ path: SHOTS + '/left-l3-hero-pictures-history.png' })
    check(
      'its history is called "History" there too',
      (await page.locator('.hp-history').getByText('History', { exact: true }).count()) >= 1
    )

    // a campaign nobody exported
    await go('/campaigns/' + ids.nohero)
    await page.getByRole('tab', { name: /Campaign file/ }).click()
    await page
      .locator('.cp-side')
      .getByText('No exports yet')
      .waitFor({ timeout: 15000 })
      .catch(() => undefined)
    const cfText = await page.locator('.cp-side').innerText()
    check(
      'with nothing exported the campaign file says "No exports yet"',
      /No exports yet/.test(cfText) && !/Nothing exported yet/.test(cfText),
      cfText.replace(/\s+/g, ' ').slice(0, 200)
    )
    const empties = await page.locator('.cp-side .cf-stack > p').allInnerTexts()
    check(
      "the campaign file's three empty lines are one shape, none with a full stop: Nothing to review yet, Nothing generated yet, No exports yet",
      JSON.stringify(empties.filter((t) => /\byet\.?$/.test(t))) ===
        JSON.stringify(['Nothing to review yet', 'Nothing generated yet', 'No exports yet']),
      JSON.stringify(empties)
    )
    await page.screenshot({ path: SHOTS + '/left-l5-campaign-file-empty.png' })
  }

  // ------------------------------------------------------------ 10. what first-time users tripped over
  {
    const cssColor = (token) =>
      page.evaluate((t) => {
        const probe = document.createElement('i')
        probe.style.color = 'var(' + t + ')'
        document.body.append(probe)
        const c = getComputedStyle(probe).color
        probe.remove()
        return c
      }, token)
    const PAPER = await cssColor('--paper')
    const AMBER = await cssColor('--warn')
    const INK = await cssColor('--ink')
    const tipOf = (label) => stage(label).locator('.stage-tip')
    const titleOf = async (label) => (await stage(label).locator('button').getAttribute('title')) ?? ''
    const approve = async (id, key) => {
      const doc = (await A('GET', '/campaigns/' + id + '/documents/' + key)).json.document
      return A('POST', '/campaigns/' + id + '/documents/' + key + '/approval', { revision: doc.revision })
    }
    /** A stand-in picture from the placeholder provider (no provider is called), kept as the hero of the product. */
    const standInFor = async (id, productId) => {
      const gen = await A('POST', '/campaigns/' + id + '/generations', {
        productId,
        shape: '1:1',
        count: 1,
        provider: 'placeholder'
      })
      const job = await until(async () => {
        const j = (await A('GET', '/jobs/' + gen.json.jobId)).json
        return ['succeeded', 'failed', 'cancelled'].includes(j.status) ? j : false
      }, 60000)
      const asset = job?.result?.assetIds?.[0] ?? ''
      if (asset) {
        extraAssets.push(asset)
        await A('POST', '/assets/' + asset + '/accept', { campaignId: id, useAsHeroFor: productId })
      }
      return asset
    }
    const effectiveBg = (sel) =>
      page.evaluate((s) => {
        let el = document.querySelector(s)
        while (el) {
          const c = getComputedStyle(el).backgroundColor
          if (c !== 'rgba(0, 0, 0, 0)' && c !== 'transparent') return c
          el = el.parentElement
        }
        return null
      }, sel)

    // --- W3.1 and W2.4: something to fix and something approved: the Export step follows the Export page, and the state has one name
    {
      const id = ids.standin
      await A('POST', '/campaigns/' + id + '/review', {})
      const cells = (await A('GET', '/campaigns/' + id + '/matrix')).json.cells.filter((c) => c.exists)
      const readyCells = cells.filter((c) => c.worst != null && c.worst !== 'blocking').slice(0, 3)
      for (const c of readyCells) await approve(id, c.key)
      const counts = (await A('GET', '/campaigns/' + id)).json.counts
      check(
        '(setup) the campaign has creatives to fix and creatives approved',
        counts.blocking > 0 && counts.approved === readyCells.length && readyCells.length > 0,
        JSON.stringify(counts)
      )
      await go('/campaigns/' + id + '/matrix')
      const exp = stage('Export')
      check(
        'with some to fix and some approved the Export step is open, not locked',
        (await exp.locator('button').getAttribute('aria-disabled')) === null &&
          !((await exp.getAttribute('class')) ?? '').split(/\s+/).includes('lock'),
        (await exp.getAttribute('class')) ?? ''
      )
      check(
        'it says how many are approved, not "Waiting"',
        (await stageText('Export')) === counts.approved + ' approved',
        await stageText('Export')
      )
      check(
        'its tooltip is the plain one of an open step',
        (await titleOf('Export')) === 'Export \u00b7 ' + counts.approved + ' approved',
        await titleOf('Export')
      )
      await exp.locator('button').hover()
      await page.waitForTimeout(450)
      check(
        'hovering it shows no refusal',
        (await tipOf('Export').count()) === 0,
        String(await tipOf('Export').count())
      )
      check(
        'the Review step names the state "to fix", the review screen\'s word',
        (await stageText('Review')) === counts.blocking + ' to fix',
        await stageText('Review')
      )
      const barText = (await page.locator('.top').innerText()).replace(/\s+/g, ' ')
      check(
        'no word of the band or the tally says "blocked" or "blocking"',
        !/block/i.test(barText),
        barText.slice(0, 300)
      )
      check(
        'the tally says "To fix ' + counts.blocking + '" in the same word',
        new RegExp('To fix ' + counts.blocking + '\\b').test(await tally()),
        await tally()
      )
      await page.mouse.move(700, 600)
      await shot('export-open-while-to-fix')
      await exp.locator('button').click()
      await page.waitForURL('**/export')
      const pageButton = page.getByRole('button', { name: /^Export \d+ creatives?$/ })
      await pageButton.waitFor({ timeout: 20000 })
      check(
        'the step opened the Export page, where the same creatives can be exported',
        (await pageButton.isEnabled()) && here() === '/campaigns/' + id + '/export',
        (await pageButton.innerText()) + ' ' + here()
      )
      await shot('export-page-while-to-fix')
      await go('/campaigns/' + id + '/matrix')
      await page.locator('.top-r').getByRole('button', { name: 'Export', exact: true }).click()
      await page.waitForURL('**/export')
      check(
        "the top bar's Export button agrees: it opens the same page",
        here() === '/campaigns/' + id + '/export',
        here()
      )
      // the list pill of the same campaign
      await page.goto(BASE + '/campaigns')
      await page.waitForSelector('.lg-row')
      const row = page.locator('article.lg-row', { has: page.locator('h2', { hasText: 'Path test stand-in' }) })
      const pill = await until(
        async () =>
          (
            await row
              .locator('.sbadge')
              .first()
              .innerText()
              .catch(() => '')
          ).trim() === 'To fix'
            ? 'To fix'
            : false,
        15000,
        200
      )
      check(
        'the campaign list pill of a campaign with creatives to fix says "To fix", not "Blocked"',
        pill === 'To fix',
        String(pill)
      )
      check(
        'and no card of the list says "blocked" or "blocking"',
        !/block/i.test(await page.locator('.lg-main').innerText()),
        (await page.locator('.lg-main').innerText()).replace(/\s+/g, ' ').slice(0, 200)
      )
      await shot('list-pill-to-fix')
    }

    // --- C1: the band and the top bar agree about export. The Export page offers "All", "Selected" and "Approved", so the step is
    // locked only while nothing is created; with creatives and none approved it is open and reads "0 approved".
    {
      const id = ids.fresh
      const topExport = page.locator('.top-r').getByRole('button', { name: 'Export', exact: true })
      await go('/campaigns/' + id)
      const exp = stage('Export')
      const counts = (await A('GET', '/campaigns/' + id)).json.counts
      check(
        '(setup) the campaign has creatives and none approved',
        counts.documents > 0 && counts.approved === 0,
        JSON.stringify(counts)
      )
      check(
        'creatives and none approved: the Export step has no lock and says "0 approved"',
        (await exp.locator('button').getAttribute('aria-disabled')) === null &&
          !((await exp.getAttribute('class')) ?? '').split(/\s+/).includes('lock') &&
          (await stageText('Export')) === '0 approved',
        (await exp.getAttribute('class')) + ' / ' + (await stageText('Export'))
      )
      check(
        "and the top bar's Export button is enabled: the two parts of the screen agree",
        await topExport.isEnabled()
      )
      await exp.locator('button').hover()
      await page.waitForTimeout(450)
      check(
        'hovering the step shows no refusal',
        (await tipOf('Export').count()) === 0,
        String(await tipOf('Export').count())
      )
      await page.mouse.move(700, 600)
      await shot('export-open-none-approved')
      await page.screenshot({ path: SHOTS + '/shots/fx-C1-export-step-open-none-approved.png' })
      await exp.locator('button').click()
      await page.waitForURL('**/export')
      await page
        .getByRole('button', { name: /^Export( \d+ creatives?)?$/ })
        .first()
        .waitFor({ timeout: 20000 })
      check('a click on the step opens the Export page', here() === '/campaigns/' + id + '/export', here())
      await shot('export-page-none-approved')
      await go('/campaigns/' + id)
      await topExport.click()
      await page.waitForURL('**/export')
      check("and the top bar's Export button opens the same page", here() === '/campaigns/' + id + '/export', here())
    }

    // --- C1: nothing created: the step is locked with its reason, and the top bar's Export button is unavailable too
    {
      const id = ids.nohero
      const topExport = page.locator('.top-r').getByRole('button', { name: 'Export', exact: true })
      await go('/campaigns/' + id)
      const exp = stage('Export')
      check('(setup) the campaign has no creative', (await A('GET', '/campaigns/' + id)).json.counts.documents === 0)
      check(
        'no creative: the Export step is locked and says "Waiting"',
        (await exp.locator('button').getAttribute('aria-disabled')) === 'true' &&
          (await stageText('Export')) === 'Waiting',
        await stageText('Export')
      )
      await exp.locator('button').hover()
      await until(async () => (await tipOf('Export').evaluate((el) => getComputedStyle(el).opacity)) === '1', 3000, 50)
      check(
        'and its reason is "Create creatives first"',
        (await tipOf('Export').innerText()) === 'Create creatives first',
        await tipOf('Export').innerText()
      )
      await page.screenshot({ path: SHOTS + '/shots/fx-C1-export-step-locked-no-creative.png' })
      const before = here()
      await exp.locator('button').click({ force: true })
      await page.waitForTimeout(250)
      check('a click on it goes nowhere', here() === before, here())
      check("and the top bar's Export button is disabled too", await topExport.isDisabled())
      await shot('export-locked-no-creative')
    }

    // --- W2.9 and W2.3: pictures the person chose, stand-ins included
    {
      const id = ids.mix
      const [p1, p2] = (await A('GET', '/campaigns/' + id)).json.campaign.brief.products
      check(
        '(setup) the campaign starts with no picture and no creative',
        (await A('GET', '/campaigns/' + id)).json.counts.documents === 0
      )
      await standInFor(id, p1.id)
      await go('/campaigns/' + id)
      const color = await stage('Assets')
        .locator('small')
        .evaluate((el) => getComputedStyle(el).color)
      check(
        'one stand-in and one missing picture: the Assets step counts the stand-in as a picture, "1/2 pictures"',
        (await stageText('Assets')) === '1/2 pictures',
        await stageText('Assets')
      )
      check(
        'it is amber while a stand-in is among them, and has no tick',
        color === AMBER && (await stage('Assets').locator('.stage-dot svg').count()) === 0,
        color + ' vs ' + AMBER
      )
      check(
        'and its tooltip says so in words',
        /^Assets \u00b7 1 of 2 products have a picture, 1 stand-in among them$/.test(await titleOf('Assets')),
        await titleOf('Assets')
      )
      const b1 = await band()
      check(
        'the band asks for the missing picture, as the fraction implies',
        /^Next: Add a picture for /.test(b1.text) && b1.button === 'Add picture',
        JSON.stringify(b1)
      )
      await shot('assets-fraction')
      await standInFor(id, p2.id)
      await go('/campaigns/' + id + '/generate')
      check(
        'every product on a stand-in: the Assets step says "2 stand-ins", amber',
        (await stageText('Assets')) === '2 stand-ins' &&
          (await stage('Assets')
            .locator('small')
            .evaluate((el) => getComputedStyle(el).color)) === AMBER,
        await stageText('Assets')
      )
      const b2 = await band()
      check(
        'and with no creative yet the next step is "Create creatives", not "Replace pictures"',
        /^Next: Create the \d+ creatives$/.test(b2.text) &&
          b2.button === 'Create creatives' &&
          !/Replace/.test(JSON.stringify(b2)),
        JSON.stringify(b2)
      )
      await shot('band-standins-create')
      await shotWide('band-standins-create')
      await go('/campaigns/' + id)
      const b3 = await band()
      check(
        'on the brief page the pane has the button and the band has none, and no "Replace" is asked for',
        !/Replace/.test(b3.text) &&
          (await page.locator('.cp-side').getByRole('button', { name: 'Create creatives' }).count()) === 1,
        JSON.stringify(b3)
      )
      await go('/campaigns/' + id + '/generate')
      await page.locator('.guide .g-next button').click()
      await page.waitForURL('**/campaigns/' + id, { timeout: 20000 })
      // every product is on a stand-in the person chose, so the pane asks nothing: the studio's refusal of stand-ins is answered by starting with them (W2.3)
      await page.waitForSelector('.mx-production, dialog[open]', { timeout: 30000 })
      check(
        'the band\'s "Create creatives" arrives at the campaign page and the production starts with no question: the stand-ins were the person\'s own choice',
        here() === '/campaigns/' + id &&
          (await page.locator('.mx-production').count()) === 1 &&
          (await page.locator('dialog[open]').count()) === 0,
        here() +
          ' card ' +
          (await page.locator('.mx-production').count()) +
          ' dialog ' +
          (await page.locator('dialog[open]').count())
      )
      await shot('band-standins-campaign')
    }

    // --- W1.4: a brief save that rebuilds creatives: the band and the tally say the same, and the same after a reload
    {
      const id = ids.edited
      await A('POST', '/campaigns/' + id + '/review', {})
      await go('/campaigns/' + id)
      await shot('brief-save-before')
      const word = ' edited ' + (Date.now() % 1000)
      const field = page.locator('#bf-headline')
      await field.click()
      await page.keyboard.press('End')
      await page.keyboard.type(word)
      const putDone = await until(
        async () => (await A('GET', '/campaigns/' + id)).json.counts.reviewed < 60,
        20000,
        200
      )
      check(
        '(setup) the brief save went through and the studio counts fewer current reviews',
        !!putDone,
        JSON.stringify((await A('GET', '/campaigns/' + id)).json.counts)
      )
      const want = await until(
        async () => ((await tally()) === (await tallyWanted(id)) ? await tallyWanted(id) : false),
        20000,
        300
      )
      const server = (await A('GET', '/campaigns/' + id)).json.counts
      const need = server.documents - server.reviewed
      check(
        'after the save the tally says what the studio holds, from fresh reviews and a fresh matrix',
        !!want && /\d+ needs? review/.test(await tally()),
        (await tally()) + ' vs ' + (await tallyWanted(id))
      )
      const reviewText = await stageText('Review')
      check(
        'and the Review step says the same number of creatives need review: one number for one thing',
        reviewText === need + ' need review' && (await tally()).includes(need + ' need review'),
        reviewText + ' | ' + (await tally()) + ' | ' + need
      )
      const bandNow = await band()
      check(
        'and the band asks for exactly those',
        bandNow.text === 'Next: Review ' + need + ' creatives again',
        bandNow.text
      )
      await shot('brief-save-after')
      const tallyBefore = await tally()
      const stageBefore = await stageText('Review')
      await page.reload()
      await page.waitForSelector('.guide .stage', { timeout: 30000 })
      await page.waitForLoadState('networkidle')
      await until(async () => (await tally()) === (await tallyWanted(id)), 20000, 300)
      check(
        'after a reload the tally and the step read exactly as they did before it',
        (await tally()) === tallyBefore && (await stageText('Review')) === stageBefore,
        tallyBefore + ' | ' + (await tally()) + ' | ' + stageBefore + ' | ' + (await stageText('Review'))
      )
    }

    // --- W2.6: a campaign that does not exist
    {
      await page.goto(BASE + '/campaigns/no-such-campaign')
      await page.waitForSelector('.stub .empty', { timeout: 20000 })
      const stubText = (await page.locator('.stub').innerText()).replace(/\s+/g, ' ').trim()
      check(
        'a campaign that does not exist says "Not found", "This campaign does not exist" and "It may have been deleted."',
        /Not found/i.test(stubText) &&
          /This campaign does not exist/.test(stubText) &&
          /It may have been deleted\./.test(stubText),
        stubText
      )
      check(
        'with the one action "All campaigns", no "Try again", and not the id from the address anywhere on the page',
        (await page.locator('.stub').getByRole('button').count()) === 1 &&
          (await page.locator('.stub').getByRole('button', { name: 'All campaigns' }).count()) === 1 &&
          !/Try again/.test(await page.locator('body').innerText()) &&
          !/no-such-campaign/.test(await page.locator('body').innerText()),
        (await page.locator('body').innerText()).replace(/\s+/g, ' ').slice(0, 200)
      )
      check(
        'the stub sits on the paper, like every other screen',
        (await effectiveBg('.stub')) === PAPER,
        String(await effectiveBg('.stub')) + ' vs ' + PAPER
      )
      await shot('not-found-campaign')
      await page.locator('.stub').getByRole('button', { name: 'All campaigns' }).click()
      await page.waitForURL('**/campaigns')
      check('"All campaigns" goes to the list', here() === '/campaigns', here())
      // any other failure of the read keeps "could not be opened" with "Try again"
      await page.route('**/api/campaigns/' + ids.ready, (route) =>
        route.request().method() === 'GET'
          ? route.fulfill({
              status: 500,
              contentType: 'application/json',
              body: JSON.stringify({ error: { code: 'internal', message: 'The studio failed to read the campaign.' } })
            })
          : route.fallback()
      )
      await page.goto(BASE + '/campaigns/' + ids.ready)
      await page.waitForSelector('.stub .empty', { timeout: 20000 })
      const failText = (await page.locator('.stub').innerText()).replace(/\s+/g, ' ').trim()
      check(
        'another failure of the read still says "could not be opened", with "Try again" and "All campaigns"',
        /This campaign could not be opened/.test(failText) &&
          (await page.locator('.stub').getByRole('button', { name: 'Try again' }).count()) === 1 &&
          (await page.locator('.stub').getByRole('button', { name: 'All campaigns' }).count()) === 1,
        failText
      )
      await shot('could-not-open-campaign')
      await page.unroute('**/api/campaigns/' + ids.ready)
      // an address that is no page at all sits on the paper too, not on the stone ground
      await page.goto(BASE + '/no-such-page')
      await page.waitForSelector('.stub .empty', { timeout: 20000 })
      check(
        'an unknown address sits on the paper too, like every other screen',
        (await effectiveBg('.stub')) === PAPER,
        String(await effectiveBg('.stub')) + ' vs ' + PAPER
      )
    }

    // --- W2.16, W2.15: the list sits on the paper, and the search field shows where the keyboard is
    {
      await page.goto(BASE + '/campaigns')
      await page.waitForSelector('.lg-row')
      const listBg = await effectiveBg('.lg-page')
      await go('/campaigns/' + ids.ready)
      const briefBg = await effectiveBg('.cp')
      check(
        'the campaign list sits on the same paper as the brief page',
        listBg === PAPER && briefBg === PAPER,
        listBg + ' / ' + briefBg + ' vs ' + PAPER
      )
      await page.goto(BASE + '/campaigns')
      await page.waitForSelector('.lg-row')
      const idle = await page.locator('.lg-search').evaluate((el) => getComputedStyle(el).boxShadow)
      let reached = false
      for (let i = 0; i < 20 && !reached; i++) {
        await page.keyboard.press('Tab')
        reached = await page.evaluate(
          () => document.activeElement?.closest('.lg-search') !== null && document.activeElement?.tagName === 'INPUT'
        )
      }
      const ring = await page.locator('.lg-search').evaluate((el) => getComputedStyle(el).boxShadow)
      check(
        'the keyboard reaches the search field, and with it there the pill shows the focus ring (it shows none at rest)',
        reached && idle === 'none' && ring !== 'none' && ring.includes(INK),
        'rest ' + idle + ' / focused ' + ring
      )
      await shot('list-search-focus')
    }

    // --- W1.10: the joins between steps are lines a person can see, or are not drawn
    {
      const joins = () =>
        page.evaluate(() =>
          [...document.querySelectorAll('.guide .stage-line')].map((line) => {
            const cs = getComputedStyle(line)
            const r = line.getBoundingClientRect()
            const prev = line.closest('.stage').querySelector('button').getBoundingClientRect()
            return {
              shown: cs.display !== 'none',
              width: Math.round(r.width),
              gapBefore: Math.round(r.left - prev.right)
            }
          })
        )
      for (const [w, h] of [
        [1440, 900],
        [2320, 1290]
      ]) {
        await page.setViewportSize({ width: w, height: h })
        for (const path of [
          '/campaigns/' + ids.standin,
          '/campaigns/' + ids.draft,
          '/campaigns/migasol-golden-mornings/review'
        ]) {
          await go(path)
          const j = await joins()
          const bad = j.filter((x) => x.shown && (x.width < 16 || x.gapBefore < 8))
          check(
            w +
              'x' +
              h +
              ' ' +
              path.replace('/campaigns/', '') +
              ': no join between steps is a stub beside a label (each is 16 px or longer and 8 px from its text, or is not drawn)',
            j.length === 4 && bad.length === 0,
            JSON.stringify(j)
          )
        }
        await go('/campaigns/' + ids.standin)
        await shot('band-joins-' + w)
      }
      await page.setViewportSize({ width: 1440, height: 900 })
    }
  }

  check('no page error in the whole walk', errors.length === 0, errors.join(' | ').slice(0, 300))
} catch (e) {
  check(
    'the walk ran to its end',
    false,
    String(e?.stack ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' | ')
  )
} finally {
  await browser.close()
  await teardown()
}
const left = (await A('GET', '/campaigns')).json.filter((c) => c.id.startsWith(P)).length
check('(teardown) every campaign this script made is gone', left === 0, left + ' left')
const passed = results.filter(Boolean).length
console.log('\n' + passed + ' passed, ' + (results.length - passed) + ' failed')
