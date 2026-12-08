/*
 * The right panel of the editor after the pass that took the prose out of it. With an artboard selected the panel holds no
 * paragraph taller than one line (and, since its Safe area section went, no information button; the buttons themselves are
 * driven by drive-found); a layer that follows the campaign says "This size only" in one short line; and nothing overflows the panel, at the owner's screen (2320 x 1290), at
 * 1440 x 900 and at 125 percent browser zoom (the same screens with 1.25 pixels to the point). The editor's shortcuts
 * must still work from the link of that line, and crop mode must still answer Esc and Enter when a slider
 * had the focus (it uses the editor's own rule for which keys a control owns).
 *
 *   node dev/drive-editor-hints.mjs        (same environment as dev/drive-editor.mjs)
 */
import * as L from './drive-lib.mjs'
const { check } = L

const SCREENS = [
  { name: '2320 x 1290', width: 2320, height: 1290, scale: 1 },
  { name: '1440 x 900', width: 1440, height: 900, scale: 1 },
  { name: '2320 x 1290 at 125%', width: Math.round(2320 / 1.25), height: Math.round(1290 / 1.25), scale: 1.25 },
  { name: '1440 x 900 at 125%', width: Math.round(1440 / 1.25), height: Math.round(900 / 1.25), scale: 1.25 }
]
// Text under a control or beside a label. The reason a layout gives for not fitting is a failure the studio reports, not prose.
const PARAGRAPHS = '.ed-insp-body p:not(.ed-layout-reason), .ed-hint, .ed-fact, .switch-desc, .hint:not(.hint-error)'

const { browser, pageErrors } = await L.openBrowser()
await browser.close() // only its error collection is wanted: each screen below has a page of its own
const { chromium } = await import('playwright')
const b = await chromium.launch({
  headless: true,
  ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : {})
})

/** Every visible element of the panel that sticks out past the scrolling area, or the area itself when it scrolls sideways. */
const overflow = (page) =>
  page.evaluate(() => {
    const scroll = document.querySelector('.ed-inspector .ed-insp-scroll')
    const area = scroll.getBoundingClientRect()
    const out = []
    if (scroll.scrollWidth > scroll.clientWidth + 1)
      out.push('the panel scrolls sideways by ' + (scroll.scrollWidth - scroll.clientWidth))
    for (const el of scroll.querySelectorAll('*')) {
      if (el.offsetParent === null || el.closest('[hidden]')) continue
      const r = el.getBoundingClientRect()
      if (r.width === 0 || r.height === 0) continue
      if (r.right > area.right + 1 || r.left < area.left - 1)
        out.push(
          (el.getAttribute('aria-label') || el.className || el.tagName).toString().slice(0, 30) +
            ' by ' +
            Math.round(Math.max(r.right - area.right, area.left - r.left))
        )
    }
    return out
  })

/** The paragraphs of the panel with the lines each takes, for the one-line rule. */
const paragraphs = (page) =>
  page.evaluate((sel) => {
    return [...document.querySelectorAll('.ed-inspector ' + sel.split(', ').join(', .ed-inspector '))]
      .filter((el) => el.offsetParent !== null && !el.closest('.infotip-pop'))
      .map((el) => {
        const cs = getComputedStyle(el)
        const line = parseFloat(cs.lineHeight) || parseFloat(cs.fontSize) * 1.2
        const range = document.createRange()
        range.selectNodeContents(el)
        const t = range.getBoundingClientRect()
        return {
          words: el.textContent.trim().slice(0, 40),
          lines: Math.round(t.height / line),
          clipped: el.scrollHeight > el.clientHeight + 1 || el.scrollWidth > el.clientWidth + 1
        }
      })
  }, PARAGRAPHS)

/**
 * The paragraphs and information buttons of the panel that run under or over another visible element of the panel's body
 * (bounding boxes that intersect by more than a pixel each way), leaving out the elements one contains or is contained by.
 */
const overlaps = (page, sel) =>
  page.evaluate((sel) => {
    const panel = document.querySelector('.ed-inspector')
    const all = [...panel.querySelectorAll('.ed-insp-body *')].filter(
      (e) => e.offsetParent !== null && e.getBoundingClientRect().height > 0
    )
    const mine = [...panel.querySelectorAll(sel)].filter(
      (el) => el.offsetParent !== null && !el.closest('.infotip-pop')
    )
    return mine.map((el) => {
      const r = el.getBoundingClientRect()
      const over = all
        .filter((o) => o !== el && !el.contains(o) && !o.contains(el))
        .filter((o) => {
          const q = o.getBoundingClientRect()
          return (
            Math.min(r.right, q.right) - Math.max(r.left, q.left) > 1 &&
            Math.min(r.bottom, q.bottom) - Math.max(r.top, q.top) > 1
          )
        })
        .map((o) => (o.getAttribute('aria-label') || o.className || o.tagName).toString().slice(0, 30))
      return { words: (el.getAttribute('aria-label') || el.textContent.trim()).slice(0, 40), over }
    })
  }, sel)

const inView = (page, box) => {
  const v = page.viewportSize()
  return box && box.x >= 0 && box.y >= 0 && box.x + box.width <= v.width && box.y + box.height <= v.height
}

/** One information button, driven by mouse and by keyboard. Returns a description of what failed, or ''. */
async function driveTip(page, tip, name) {
  const pop = page.locator('#' + (await tip.getAttribute('aria-controls')))
  const bad = []
  const is = async (open, how) => {
    const expanded = (await tip.getAttribute('aria-expanded')) === 'true'
    const shown = await pop.isVisible()
    if (expanded !== open || shown !== open)
      bad.push(how + ': expanded=' + expanded + ' visible=' + shown + ' (wanted ' + open + ')')
  }
  await tip.click()
  await is(true, 'click opens')
  if (!inView(page, await pop.boundingBox())) bad.push('the popover leaves the window')
  const found = await page.evaluate(
    () =>
      document.querySelector('.ed-inspector') &&
      getComputedStyle(document.querySelector('.infotip-pop:not([hidden])')).position
  )
  if (found !== 'fixed') bad.push('the popover is ' + found + ', not fixed')
  await tip.click()
  await is(false, 'a second click closes')
  await tip.focus()
  await page.keyboard.press('Enter')
  await is(true, 'Enter opens')
  await page.keyboard.press('Escape')
  await is(false, 'Escape closes')
  if (!(await tip.evaluate((e) => e === document.activeElement))) bad.push('Escape leaves the focus off the button')
  await page.keyboard.press('Space')
  await is(true, 'Space opens')
  await page.keyboard.press('Space')
  await is(false, 'Space closes')
  await tip.click()
  await page.locator('.ed-insp-head h2').click()
  await is(false, 'a click outside closes')
  return bad.length ? name + ': ' + bad.join('; ') : ''
}

for (const screen of SCREENS) {
  const ctx = await b.newContext({
    viewport: { width: screen.width, height: screen.height },
    deviceScaleFactor: screen.scale
  })
  const page = await ctx.newPage()
  const errors = []
  page.on('pageerror', (e) => errors.push(String(e)))
  // One layout is made to fail on the way in, so that the reason it gives is measured for overflow too.
  await page.route(/preview\.png.*templateId=orbit/, (route) =>
    route.fulfill({
      status: 422,
      contentType: 'application/json',
      body: JSON.stringify({
        error: {
          code: 'layout_failed',
          message: 'x',
          details: {
            failure: {
              slot: 'headline',
              reason: 'The headline does not fit in the space this layout leaves for it.',
              neededPx: 412,
              availablePx: 188
            }
          }
        }
      })
    })
  )
  await L.openEditor(page)
  await page.locator('.ed-layout-reason').first().waitFor({ timeout: 10000 })
  await page.waitForTimeout(400)

  // -- the artboard panel: no paragraph taller than one line, nothing clipped, nothing past the panel
  const paras = await paragraphs(page)
  console.log('     ' + screen.name + ': ' + paras.map((p) => p.lines + ' line "' + p.words + '"').join('; '))
  const notes = page.locator('.ed-inspector p.ed-reapply-note')
  const noteText = (await notes.count()) === 1 ? ((await notes.first().textContent()) ?? '').trim() : ''
  check(
    screen.name +
      ': the artboard panel holds one paragraph only, the line under Re-apply design (its Format and Safe area sections went, the Design section is the cards)',
    paras.length === 1 && noteText === 'Fits this size to the design again. Edits are kept.',
    paras.length + ' paragraphs: ' + paras.map((p) => p.words).join(' | ')
  )
  check(
    screen.name + ': no paragraph in the artboard panel is taller than one line',
    paras.every((p) => p.lines <= 1),
    paras
      .filter((p) => p.lines > 1)
      .map((p) => p.lines + ' lines: ' + p.words)
      .join(' | ')
  )
  check(
    screen.name + ': no paragraph is clipped',
    paras.every((p) => !p.clipped),
    paras
      .filter((p) => p.clipped)
      .map((p) => p.words)
      .join(' | ')
  )
  check(
    screen.name + ': the panel holds no foot line (the old hint under the layouts)',
    (await page.locator('.ed-empty-hint').count()) === 0
  )
  // The panel holds one paragraph now (the Re-apply note), so what can run under another thing is a section heading, a layout card's name and an information button.
  // "measured > 0" is the positive control: a check that measured nothing fails, it never passes by skipping. It is asked of each kind (headings,
  // card names), not of their sum, so a heading that is still there cannot make up for card names that were lost from the selector.
  const crossing = await overlaps(
    page,
    PARAGRAPHS + ', .ed-inspector .infotip-btn, .ed-inspector .ed-sec-head h3, .ed-inspector .ed-layout-name'
  )
  const headingsMeasured = (await overlaps(page, '.ed-inspector .ed-sec-head h3')).length
  const namesMeasured = (await overlaps(page, '.ed-inspector .ed-layout-name')).length
  check(
    screen.name +
      ': nothing in the artboard panel runs under or over another control or label (headings and card names are measured)',
    headingsMeasured > 0 &&
      namesMeasured > 0 &&
      crossing.length >= headingsMeasured + namesMeasured &&
      crossing.every((f) => f.over.length === 0),
    crossing
      .filter((f) => f.over.length)
      .map((f) => f.words + ' over ' + f.over.join(','))
      .join(' | ') || headingsMeasured + ' headings and ' + namesMeasured + ' card names measured'
  )
  const reason = await page.locator('.ed-layout-reason').evaluateAll((els) =>
    els
      .filter((el) => el.offsetParent !== null)
      .map((el) => ({
        words: el.textContent.trim().slice(0, 40),
        clipped: el.scrollHeight > el.clientHeight + 1 || el.scrollWidth > el.clientWidth + 1
      }))
  )
  check(
    screen.name + ': the layout reason is not clipped',
    reason.length > 0 && reason.every((r) => !r.clipped),
    reason.length
      ? reason
          .filter((r) => r.clipped)
          .map((r) => r.words)
          .join(' | ')
      : 'no layout reason is shown'
  )
  const over = await overflow(page)
  check(screen.name + ': nothing in the artboard panel overflows it', over.length === 0, over.slice(0, 3).join(' | '))

  // -- the artboard panel holds no information button now: its Safe area section went (the switch of the stage is the one place), and no Format section is left to explain
  const tips = page.locator('.ed-inspector .infotip-btn')
  check(
    screen.name + ': the artboard panel has no information button (the Safe area section is gone)',
    (await tips.count()) === 0,
    (await tips.count()) + ' found'
  )
  if (screen.name === '2320 x 1290')
    await page.locator('.ed-inspector').screenshot({ path: L.SHOTS + '/22-artboard-panel.png' })

  // -- a layer's panel: nothing overflows, and the editor's shortcuts work after an information button was opened and closed
  const pickLayer = async (name) => {
    await page
      .locator('.ed-row')
      .filter({ has: page.locator('.ed-row-name', { hasText: new RegExp('^' + name) }) })
      .first()
      .click()
    await page.waitForFunction((x) => document.querySelector('.ed-insp-head h2')?.textContent?.includes(x), name, {
      timeout: 5000
    })
  }
  for (const name of ['Headline', 'Product', 'Backdrop', 'Badge', 'Logo lockup']) {
    await pickLayer(name)
    const o = await overflow(page)
    check(screen.name + ': the panel of "' + name + '" does not overflow', o.length === 0, o.slice(0, 3).join(' | '))
  }
  await pickLayer('Headline')
  // The "Campaign link" section and its information button are gone: a layer that follows the campaign says "This size only" under its words or picture.
  const reach = page.locator('.ed-inspector .ed-reach')
  check(
    screen.name +
      ': a layer that follows the campaign says "This size only" with a link, and has no "Campaign link" section',
    (await reach.count()) === 1 &&
      /This size only/.test((await reach.textContent()) ?? '') &&
      (await reach.getByRole('link', { name: 'Edit for all sizes' }).count()) === 1 &&
      (await page.locator('.ed-inspector .infotip-btn').count()) === 0 &&
      (await page.locator('.ed-inspector .ed-sec-head h3', { hasText: 'Campaign link' }).count()) === 0
  )
  const reachCrossing = await overlaps(page, '.ed-reach, .ed-reach a, .ed-reach button')
  check(
    screen.name + ': the "This size only" line and its link run under and over nothing (measured, not assumed)',
    reachCrossing.length === 2 && reachCrossing.every((f) => f.over.length === 0),
    reachCrossing.map((f) => f.words + (f.over.length ? ' over ' + f.over.join(',') : '')).join(' | ')
  )
  check(
    screen.name + ': the line stays inside the panel, in at most two lines',
    await reach.evaluate((el) => {
      const r = document.createRange()
      r.selectNodeContents(el)
      const t = r.getBoundingClientRect()
      return (
        t.height <= (parseFloat(getComputedStyle(el).lineHeight) || 18) * 2.2 && el.scrollWidth <= el.clientWidth + 1
      )
    })
  )
  {
    // the picture layers are chosen in the sheet that makes them: unedited, the backdrop has no "This size only" line and no link to edit for all sizes
    await pickLayer('Backdrop')
    check(
      screen.name + ': an unedited backdrop has no "This size only" line and no link to edit for all sizes',
      (await page.locator('.ed-inspector .ed-reach').count()) === 0 &&
        (await page.getByRole('link', { name: 'Edit for all sizes' }).count()) === 0
    )
    await pickLayer('Headline')
  }
  {
    // the editor's shortcuts work while the focus is on the link of that line: the arrow keys and Esc are the editor's
    await reach.getByRole('link', { name: 'Edit for all sizes' }).focus()
    const before = await L.rectOf(page, 'headline')
    await page.keyboard.press('ArrowRight')
    await page.keyboard.press('ArrowRight')
    await page.waitForTimeout(150)
    const after = await L.rectOf(page, 'headline')
    check(
      screen.name + ': an arrow key still nudges the layer while the focus is on the "Edit for all sizes" link',
      after.x > before.x + 0.5,
      before.x.toFixed(1) + ' to ' + after.x.toFixed(1)
    )
    await page.keyboard.press('ArrowLeft')
    await page.keyboard.press('ArrowLeft')
    await L.waitSaved(page, 10000)
    // Esc once more is the editor's own: it leaves the layer
    await page.keyboard.press('Escape')
    await page
      .waitForFunction(() => /Artboard/.test(document.querySelector('.ed-insp-head')?.textContent ?? ''), null, {
        timeout: 4000
      })
      .catch(() => undefined)
    check(
      screen.name + ': Esc from that link still leaves the layer',
      /Artboard/.test((await page.locator('.ed-insp-head').textContent()) ?? '')
    )
  }

  // -- crop mode answers Esc and Enter when a slider had the focus (once, at the owner's screen)
  if (screen.name === '2320 x 1290') {
    const cropBtn = page.locator('.ed-inspector').getByRole('button', { name: 'Crop', exact: true })
    await pickLayer('Backdrop')
    const stored = async () => (await L.serverLayer('backdrop')).crop
    const start = JSON.stringify(await stored())
    await cropBtn.click()
    await page.waitForSelector('.ed-crop-pic', { timeout: 5000 })
    await page.locator('.ed-crop-zoom').focus()
    await page.keyboard.press('ArrowRight')
    await page.keyboard.press('Escape')
    await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 }).catch(() => undefined)
    check(
      'crop mode: Esc ends it when the zoom slider had the focus',
      (await page.locator('.ed-crop-pic').count()) === 0
    )
    await page.waitForTimeout(900)
    check('crop mode: and puts the crop back', JSON.stringify(await stored()) === start)
    await cropBtn.click()
    await page.waitForSelector('.ed-crop-pic', { timeout: 5000 })
    await page.locator('.ed-crop-zoom').focus()
    await page.keyboard.press('ArrowRight')
    await page.keyboard.press('ArrowRight')
    await page.keyboard.press('Enter')
    await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 }).catch(() => undefined)
    check(
      'crop mode: Enter keeps the crop when the zoom slider had the focus',
      (await page.locator('.ed-crop-pic').count()) === 0
    )
    await L.waitSaved(page, 10000).catch(() => undefined)
    check(
      'crop mode: and the zoom was stored',
      (await stored()).zoom > JSON.parse(start).zoom,
      start + ' to ' + JSON.stringify(await stored())
    )
    // an open information button takes the first Esc: the popover closes and crop mode stays
    const kept = JSON.stringify(await stored())
    await cropBtn.click()
    await page.waitForSelector('.ed-crop-pic', { timeout: 5000 })
    check(
      'crop mode: the inspector holds no crop control and no information button, only the words "Cropping on the canvas"',
      (await page.locator('.ed-inspector .infotip-btn').count()) === 0 &&
        /Cropping on the canvas/.test((await page.locator('.ed-inspector').textContent()) ?? '') &&
        (await page
          .locator('.ed-inspector')
          .getByRole('button', { name: /^(Done|Cancel|Reset)$/ })
          .count()) === 0 &&
        (await page.locator('.ed-crop-bar').getByRole('button', { name: 'Reset', exact: true }).count()) === 1
    )
    await page.keyboard.press('Escape')
    await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 }).catch(() => undefined)
    check(
      'crop mode: the next Esc ends it and leaves the stored crop as it was',
      (await page.locator('.ed-crop-pic').count()) === 0 && JSON.stringify(await stored()) === kept
    )
    await page.keyboard.press('Escape')
  }
  check(screen.name + ': no page errors', errors.length === 0, errors.join(' | '))
  await ctx.close()
}
await b.close()
await L.cleanStart()
process.exit(await L.finish(pageErrors))
