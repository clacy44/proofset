/*
 * Drives the review of made designs in the editor's dialog, in a real browser against the studio with no key: what the studio corrected in a
 * model's answer (one line with a count and a chip for each size family, opening a list grouped by family) and what the check found at the
 * sizes (a panel with a row for each size). The designs are the studio's own drawings of imported plans; the job's events and the proof on
 * each card are wire shapes worded as the studio writes them (dev/fixtures/layouts/design-review.json), so every check that depends on them has "(stubbed)" in its
 * name. No provider is called and none can be: the studio has no key.
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-design-review.mjs
 *
 * It works on a copy of Golden Mornings that it makes and deletes, and deletes every layout it made. Pictures: dr-*.png in SHOTS, at 1440 x 900
 * and at 700 x 900.
 */
import { readFileSync } from 'node:fs'
import { BASE, SHOTS, api, check, finish, openBrowser, stubProviders } from './drive-lib.mjs'

const fixture = (name) => JSON.parse(readFileSync(new URL('./fixtures/layouts/' + name, import.meta.url), 'utf8'))
const GOOD = fixture('good.json')
const REVIEW = fixture('design-review.json')
const EVENTS = fixture('job-events.json').scenarios
const PREFIX = process.env.PREFIX ?? 'dr'

const SEEDED_ID = 'migasol-golden-mornings'
const COPY = 'design-review-drive'
const JOB = 'job_designrev001'
const SIZES = [
  ['wide', { width: 1440, height: 900 }],
  ['narrow', { width: 700, height: 900 }]
]

const { browser, page, pageErrors } = await openBrowser({ allow: [400] })
const A = (m, p, b) => api(m, BASE + p, b)
const settle = (ms = 500) => page.waitForTimeout(ms)
const S = (name, ok, detail = '') => check(name + ' (stubbed)', ok, detail)
const madeLayouts = []

/** The job's events as the studio writes them: the recorded ones, with the corrections of the fixture told before the second design is refused. */
function jobEvents(layoutId) {
  const events = JSON.parse(JSON.stringify(EVENTS.succeeded).replaceAll('__LAYOUT__', layoutId))
  const sentences = REVIEW.mends.map((m) => m.sentence)
  const mended = {
    type: 'layoutMended',
    stage: 'ask',
    at: events[0].at,
    message: 'Layout 2: the studio corrected the answer before judging it. ' + sentences.join(' '),
    data: { index: 2, attempt: 2, sentences, mends: REVIEW.mends }
  }
  const at = events.findIndex((e) => e.type === 'layoutRefused' && e.data?.final === true)
  events.splice(at, 0, mended)
  return events.map((e, i) => ({ ...e, seq: i + 1 }))
}

try {
  const dup = await A('POST', '/api/campaigns/' + SEEDED_ID + '/duplicate', { id: COPY, name: 'Design review drive' })
  check('a copy of Golden Mornings was made for the drive', dup.status === 201)
  for (const name of Object.keys(REVIEW.proofs)) {
    const r = await A('POST', '/api/campaigns/' + COPY + '/layouts', { plan: { ...GOOD, name } })
    if (r.status === 201) madeLayouts.push(r.json.id)
    check('the plan "' + name + '" was imported', r.status === 201, JSON.stringify(r.json).slice(0, 200))
  }
  await stubProviders(page)
  // The proof on each card is the recorded one of its name.
  await page.route('**/api/layouts?**', async (route) => {
    const res = await route.fetch()
    const list = await res.json()
    for (const item of list.items ?? []) if (REVIEW.proofs[item.name]) item.proof = REVIEW.proofs[item.name]
    await route.fulfill({ response: res, json: list })
  })
  const layoutId = madeLayouts[0]
  const events = jobEvents(layoutId)
  let posted = 0
  await page.route('**/api/campaigns/' + COPY + '/layouts/generate', (route) => {
    if (route.request().method() !== 'POST') return route.fallback()
    posted++
    return route.fulfill({ status: 202, json: { jobId: JOB } })
  })
  await page.route('**/api/jobs/' + JOB + '**', (route) => {
    const parts = new URL(route.request().url()).pathname.split('/')
    if (parts[4] === 'events')
      return route.fulfill({ status: 404, json: { error: { code: 'not_found', message: 'There is no such job.' } } })
    return route.fulfill({
      json: {
        id: JOB,
        kind: 'designLayout',
        campaignId: COPY,
        status: 'succeeded',
        request: { count: 3 },
        createdAt: '2026-12-05T22:01:20.000Z',
        startedAt: '2026-12-05T22:01:21.000Z',
        finishedAt: '2026-12-05T22:01:25.000Z',
        events,
        result: { layoutIds: [layoutId], refused: 1 }
      }
    })
  })

  await page.goto(BASE + '/campaigns/' + COPY + '/editor/hot-cake-mix/social-square/en')
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
  await page.locator('#ed-new-layout').click()
  const dlg = page.locator('.ed-maker-box')
  await dlg.waitFor()
  await dlg.locator('.lm-act button').click()
  await page.waitForSelector('.ed-maker-box .lm-slot[data-state="refused"]', { timeout: 15000 })
  await dlg.locator('.lm-card[data-layout-card]').first().waitFor()
  await page.waitForLoadState('networkidle', { timeout: 8000 }).catch(() => undefined)
  S('the job was asked for once', posted === 1, String(posted))

  const sentences = REVIEW.mends.map((m) => m.sentence)
  const mended = dlg.locator('.lm-mended')
  const toggle = mended.locator('button')
  const cardNamed = (name) =>
    dlg.locator('.lm-card[data-layout-card]').filter({ has: page.locator('.lm-name', { hasText: name }) })
  const shot = (label, what) => page.screenshot({ path: SHOTS + '/' + PREFIX + '-' + label + '-' + what + '.png' })

  for (const [label, size] of SIZES) {
    await page.setViewportSize(size)
    await dlg.evaluate((e) => e.scrollTo(0, 0))
    await settle(600)

    // (a) what the studio corrected: one line, closed
    S(
      label + ': the corrections are one button, closed, named with their count',
      (await mended.count()) === 1 &&
        (await toggle.getAttribute('aria-expanded')) === 'false' &&
        ((await toggle.textContent()) ?? '').startsWith('11 corrections'),
      (await toggle.textContent()) ?? ''
    )
    const chips = await mended.locator('.lm-fam').evaluateAll((els) => els.map((e) => e.textContent))
    S(
      label + ': a chip for each size family, in the order the studio told them, with its count',
      JSON.stringify(chips) ===
        JSON.stringify(['Wide4', 'Strip3', 'Skyscraper1', 'Portrait1', 'Tall1', 'Whole design1']),
      JSON.stringify(chips)
    )
    S(
      label + ': the list is shut to the keyboard and to a screen reader while it is closed',
      await mended.locator('.disc-fold').evaluate((e) => e.inert && e.getAttribute('aria-hidden') === 'true')
    )
    await shot(label, 'closed')
    if (size.width === 1440) {
      const top = await dlg
        .locator('.lm-card[data-layout-card]')
        .first()
        .evaluate((e) => e.getBoundingClientRect().top)
      S(
        label + ': with the line closed, the first design to review starts on the screen',
        top < size.height - 150,
        String(Math.round(top))
      )
    }

    await toggle.click()
    await settle(500)
    const rows = await mended.locator('.lm-mend').evaluateAll((els) => els.map((e) => e.textContent))
    S(
      label + ': opened, every sentence is a row of its own, word for word, in the order told within its family',
      rows.length === sentences.length && sentences.every((s) => rows.includes(s)),
      rows.length + ' rows'
    )
    S(
      label + ': the studio\u2019s first sentence is at the top of the opened list',
      ((await mended.locator('.lm-mended-lead').textContent()) ?? '') ===
        'The studio corrected the answer before judging it.'
    )
    S(
      label + ': opened, the button says so, and no row has a bullet',
      (await toggle.getAttribute('aria-expanded')) === 'true' &&
        (await mended
          .locator('.lm-mend')
          .first()
          .evaluate((e) => getComputedStyle(e).listStyleType)) === 'none'
    )
    await mended.scrollIntoViewIfNeeded()
    await shot(label, 'open')
    await toggle.click()
    await settle(300)
    S(label + ': pressing it again closes the list', (await toggle.getAttribute('aria-expanded')) === 'false')

    // (b) what the check found at the sizes
    for (const name of Object.keys(REVIEW.proofs)) {
      const card = cardNamed(name)
      const tip = card.locator('button.infotip-txt')
      await card.scrollIntoViewIfNeeded()
      S(
        label + ': ' + name + ' says how many sizes were checked in a button',
        ((await tip.textContent()) ?? '') === '17 sizes checked'
      )
      await tip.click()
      const pop = card.locator('.infotip:has(button.infotip-txt) .infotip-pop')
      await pop.waitFor()
      await settle(300)
      const notes = REVIEW.proofs[name].notes
      const found = await pop.locator('.lm-proof-note').evaluateAll((els) => els.map((e) => e.textContent))
      S(
        label +
          ': ' +
          name +
          ' opens a panel with a row for each note, word for word with its size, brackets and colons',
        found.length === notes.length && notes.every((n) => found.includes(n)),
        found.length + ' of ' + notes.length
      )
      S(
        label + ': ' + name + ' says nothing about sizes with nothing to report',
        !((await pop.textContent()) ?? '').includes('nothing to report at') &&
          (await pop.locator('.lm-proof-quiet').count()) === 0
      )
      if (name === 'Harbor Split') {
        const list = pop.locator('.lm-proof-list')
        const fade = () => list.evaluate((e) => getComputedStyle(e, '::after').opacity)
        await list.evaluate((e) => e.scrollTo(0, 0))
        await settle(200)
        const atTop = Number(await fade())
        await list.evaluate((e) => e.scrollTo(0, e.scrollHeight))
        await settle(200)
        const atEnd = Number(await fade())
        S(
          label + ': ' + name + ' list fades at its lower edge while more lies below, and not at its end',
          atTop > 0.5 && atEnd < 0.05,
          atTop + ' / ' + atEnd
        )
        await list.evaluate((e) => e.scrollTo(0, 0))
        await settle(200)
      }
      const inside = await pop.evaluate((e) => {
        const r = e.getBoundingClientRect()
        return r.left >= 0 && r.right <= innerWidth && r.top >= 0 && r.bottom <= innerHeight
      })
      S(label + ': ' + name + ' panel lies inside the window', inside)
      if (name !== 'Harbor Tall') await shot(label, 'proof-' + name.split(' ')[1].toLowerCase())
      if (notes.length > 0) {
        await page.keyboard.press('Tab')
        S(
          label + ': ' + name + ' Tab goes from the button into the list, and the panel stays open',
          (await pop.locator('.lm-proof-list').evaluate((e) => e === document.activeElement)) && (await pop.isVisible())
        )
      }
      await page.keyboard.press('Escape')
      await settle(200)
      S(
        label + ': ' + name + ' Escape closes the panel only: the dialog stays and the focus is back on the button',
        (await pop.isHidden()) &&
          (await dlg.isVisible()) &&
          (await tip.evaluate((e) => e === document.activeElement)) &&
          (await tip.getAttribute('aria-expanded')) === 'false'
      )
      if (notes.length > 0) {
        await tip.click()
        await pop.waitFor()
        await page.keyboard.press('Tab')
        await page.keyboard.press('Tab')
        S(
          label + ': ' + name + ' Tab past the list closes the panel, and the focus is not pulled back',
          (await pop.isHidden()) &&
            (await tip.getAttribute('aria-expanded')) === 'false' &&
            !(await tip.evaluate((e) => e === document.activeElement))
        )
      }
    }
  }
  await page.setViewportSize({ width: 1440, height: 900 })
  await settle(300)
} finally {
  for (const id of madeLayouts) await A('DELETE', '/api/layouts/' + id).catch(() => undefined)
  await A('DELETE', '/api/campaigns/' + COPY).catch(() => undefined)
  await browser.close()
}
process.exit(await finish(pageErrors))
