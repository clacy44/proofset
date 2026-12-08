/*
 * Drives the shared pieces of the deeper screens on the style guide page (/dev/ui) in a real browser, by keyboard:
 * TokenField, GroupedList and ListRow, Disclosure, MoreMenu and MenuButton, SaveBar, the leave guard (useLeaveGuard), ConfirmSheet
 * and the old Dialog that now stands on it.
 * It needs only the built app (vite preview): no studio server, and nothing is written anywhere.
 *
 *   BASE=http://127.0.0.1:4186 node dev/drive-found.mjs
 *
 * Every key it presses and what it expects is in the check names. Environment: BASE, CHROME_PATH (see drive-lib.mjs).
 */
import { BASE, check, launchBrowser, results } from './drive-lib.mjs'

const browser = await launchBrowser()
const pageErrors = []
async function open(part, { reduced = false } = {}) {
  const ctx = await browser.newContext({
    viewport: { width: 1440, height: 1000 },
    reducedMotion: reduced ? 'reduce' : 'no-preference'
  })
  // No studio is needed, and none is reached: the guard demo leaves for /campaigns, which asks for its list, so every /api call is answered here.
  await ctx.route('**/api/**', (route) =>
    route.fulfill({
      status: 404,
      contentType: 'application/json',
      body: JSON.stringify({ error: { code: 'not_found', message: 'There is no studio in this drive.' } })
    })
  )
  const page = await ctx.newPage()
  page.on('pageerror', (e) => pageErrors.push('pageerror: ' + e.message))
  page.on(
    'console',
    (m) => m.type() === 'error' && !/status of 404/.test(m.text()) && pageErrors.push('console: ' + m.text())
  )
  await page.goto(BASE + '/dev/ui?part=' + part, { waitUntil: 'networkidle' })
  await page.evaluate(() => document.fonts.ready)
  return { ctx, page }
}
const matrixOf = (t) =>
  t === 'none' ? [1, 0, 0, 1] : (t.match(/matrix\(([^)]*)\)/)?.[1] ?? '').split(',').slice(0, 4).map(Number)
const near = (a, b) => a.length === 4 && a.every((n, i) => Math.abs(n - b[i]) < 1e-6)
const isNoTurn = (t) => near(matrixOf(t), [1, 0, 0, 1])
const isHalfTurn = (t) => near(matrixOf(t), [-1, 0, 0, -1])
const chips = (field) => field.locator('.tf-chip').evaluateAll((els) => els.map((e) => e.getAttribute('aria-label')))
const said = (field) =>
  field
    .locator('.tf-say')
    .textContent()
    .then((t) => t.replace(/\u200b/g, ''))
const activeChip = (page) =>
  page.evaluate(() =>
    document.activeElement?.classList.contains('tf-chip') ? document.activeElement.getAttribute('aria-label') : null
  )
const activeIsInput = (page) => page.evaluate(() => document.activeElement?.classList.contains('tf-input') === true)

try {
  // ---------------------------------------------------------------- TokenField
  {
    const { ctx, page } = await open('tokenfield')
    const tf = (n) => page.locator('#tokenfield .tf').nth(n)
    const field = tf(0)
    const input = field.locator('input')
    const describedBy = async (f) =>
      f.locator('input').evaluate((el) =>
        el
          .getAttribute('aria-describedby')
          .split(' ')
          .map((i) => document.getElementById(i)?.textContent ?? '')
          .join(' | ')
      )
    check(
      'TokenField: the input is described by the chips already there (first three named, then the count)',
      (await describedBy(tf(1))) === '4 words: garantizado, mejor del mundo, gratis, …and 1 more.',
      await describedBy(tf(1))
    )
    check(
      'TokenField: an empty field describes no chips, and a field with help puts the chips before the help',
      (await describedBy(tf(0))).trim() === '' &&
        /^4 words: .*\| Offered beside the headline\.$/.test(await describedBy(tf(2))),
      await describedBy(tf(2))
    )
    const xbox = await tf(1)
      .locator('.tf-x')
      .first()
      .evaluate((el) => {
        const s = getComputedStyle(el, '::before')
        return { w: parseFloat(s.width), h: parseFloat(s.height), pos: getComputedStyle(el).position }
      })
    check(
      'TokenField: the remove button has a hit area of at least 28 by 28 px (20 px to look at)',
      xbox.w >= 28 && xbox.h >= 28 && xbox.pos === 'relative',
      JSON.stringify(xbox)
    )
    await input.click()
    await page.keyboard.type('alpha')
    await page.keyboard.press('Enter')
    check(
      'TokenField: typing "alpha" and pressing Enter adds a chip and empties the input',
      JSON.stringify(await chips(field)) === '["alpha"]' && (await input.inputValue()) === ''
    )
    check(
      'TokenField: Enter is announced in the polite status region ("Added alpha.")',
      (await said(field)) === 'Added alpha.'
    )
    await page.keyboard.type('beta,')
    check(
      'TokenField: typing "beta" and a comma adds a chip, and the comma is not typed',
      JSON.stringify(await chips(field)) === '["alpha","beta"]' && (await input.inputValue()) === ''
    )
    await page.keyboard.type('  ALPHA  ')
    await page.keyboard.press('Enter')
    check(
      'TokenField: "  ALPHA  " + Enter is not added again (case ignored)',
      JSON.stringify(await chips(field)) === '["alpha","beta"]'
    )
    check(
      'TokenField: the repeat is announced ("alpha is already there.")',
      (await said(field)) === 'alpha is already there.'
    )
    const pulses = await field
      .locator('.tf-chip')
      .first()
      .evaluate((el) => el.getAnimations().length)
    check('TokenField: the existing chip pulses (an animation runs on it)', pulses > 0, pulses + ' running')
    // a paste with commas and line breaks: a synthetic paste event, so the clipboard is never touched
    await input.focus()
    await input.evaluate((el) => {
      const dt = new DataTransfer()
      dt.setData('text', 'one, two\nthree,\r\n  four ,, ')
      el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }))
    })
    check(
      'TokenField: pasting "one, two / three, / four" adds one chip per part, trimmed',
      JSON.stringify(await chips(field)) === '["alpha","beta","one","two","three","four"]',
      JSON.stringify(await chips(field))
    )
    check('TokenField: the paste is announced ("Added 4.")', (await said(field)) === 'Added 4.', await said(field))
    await input.focus()
    await page.keyboard.press('Backspace')
    check(
      'TokenField: Backspace in the empty input selects the last chip (focus on "four")',
      (await activeChip(page)) === 'four'
    )
    check('TokenField: that does not remove it yet', (await chips(field)).length === 6)
    await page.keyboard.press('Backspace')
    check(
      'TokenField: Backspace again removes it, announces it, and the focus goes back to the input',
      JSON.stringify(await chips(field)) === '["alpha","beta","one","two","three"]' &&
        (await said(field)) === 'Removed four.' &&
        (await activeIsInput(page))
    )
    await page.keyboard.press('ArrowLeft')
    check('TokenField: Left from the start of the input goes to the last chip', (await activeChip(page)) === 'three')
    await page.keyboard.press('ArrowLeft')
    check('TokenField: Left again goes to the chip before ("two")', (await activeChip(page)) === 'two')
    await page.keyboard.press('ArrowLeft')
    await page.keyboard.press('ArrowLeft')
    check('TokenField: Left twice more goes to "beta"', (await activeChip(page)) === 'beta')
    await page.keyboard.press('ArrowRight')
    check('TokenField: Right moves to the next chip ("one")', (await activeChip(page)) === 'one')
    await page.keyboard.press('Delete')
    check(
      'TokenField: Delete removes the focused chip and focus lands on the one that took its place ("two")',
      JSON.stringify(await chips(field)) === '["alpha","beta","two","three"]' && (await activeChip(page)) === 'two'
    )
    await page.keyboard.press('End')
    await page.keyboard.press('ArrowRight')
    check('TokenField: Right on the last chip goes back to the input', await activeIsInput(page))
    await page.keyboard.type('xy')
    await page.keyboard.press('ArrowLeft')
    check('TokenField: Left in the middle of typed text moves the caret, not to a chip', await activeIsInput(page))
    await page.keyboard.press('End')
    await page.keyboard.press('Backspace')
    await page.keyboard.press('Backspace')
    check(
      'TokenField: Backspace with text deletes the text first ("xy" gone, no chip selected yet)',
      (await input.inputValue()) === '' && (await activeIsInput(page))
    )
    await page.keyboard.press('Backspace')
    check('TokenField: then the next Backspace selects the last chip', (await activeChip(page)) === 'three')
    await page.keyboard.press('Escape')
    check('TokenField: Escape on a chip goes back to the input', await activeIsInput(page))
    await field.getByRole('button', { name: 'Remove alpha' }).click()
    check(
      'TokenField: the button "Remove alpha" removes that chip, and the focus is in the input',
      JSON.stringify(await chips(field)) === '["beta","two","three"]' && (await activeIsInput(page))
    )
    await input.fill('')
    await page.keyboard.type('half')
    await page.keyboard.press('Home')
    await page.keyboard.press('ArrowLeft')
    check(
      'TokenField: Left at the very start of half-typed text stays in the input (no chip is selected)',
      (await activeIsInput(page)) && (await input.inputValue()) === 'half'
    )
    check(
      'TokenField: and the half-typed text has not become a chip',
      JSON.stringify(await chips(field)) === '["beta","two","three"]',
      JSON.stringify(await chips(field))
    )
    await input.fill('')
    await page.keyboard.type('zeta')
    await page.keyboard.press('Tab')
    check(
      'TokenField: text left in the input when the focus leaves becomes a chip, not lost',
      (await chips(field)).includes('zeta')
    )
    check(
      'TokenField: there is no Add button (only remove buttons)',
      (await field
        .getByRole('button')
        .evaluateAll((bs) => bs.every((b) => /^Remove /.test(b.getAttribute('aria-label') ?? '')))) === true
    )
    check(
      'TokenField: the label names the input',
      (await field.locator('input').getAttribute('id')) === (await field.locator('label').getAttribute('for'))
    )
    // limits
    const lines = tf(2)
    const lin = lines.locator('input')
    await lin.click()
    await page.keyboard.type('a fifth line')
    await page.keyboard.press('Enter')
    check(
      'TokenField: up to the limit of 5 chips it adds, and the count reads 5/5',
      (await chips(lines)).length === 5 && /5\/5/.test(await lines.locator('.cnt').textContent())
    )
    await page.keyboard.type('a sixth')
    await page.keyboard.press('Enter')
    check(
      'TokenField: past the limit it does not add, keeps what was typed, and says so in words',
      (await chips(lines)).length === 5 &&
        (await lin.inputValue()) === 'a sixth' &&
        (await lines.locator('.tf-say-show').textContent()) === 'Only 5 allowed.'
    )
    check('TokenField: the refusal is visible, not only announced', await lines.locator('.tf-say-show').isVisible())
    await lin.fill('')
    check(
      'TokenField: the input has no native maxlength (it would cut typing without a word)',
      (await lin.getAttribute('maxlength')) === null
    )
    const long41 = 'abcdefghij'.repeat(4) + 'k'
    await page.keyboard.type(long41)
    await page.keyboard.press('Enter')
    check(
      'TokenField: 41 characters and Enter is refused in words, visibly: "Too long: 40 characters at most."',
      (await lines.locator('.tf-say-show').textContent()) === 'Too long: 40 characters at most.' &&
        (await lines.locator('.tf-say-show').isVisible())
    )
    check(
      'TokenField: the refused text is kept in the input, all 41 characters, and no chip was added',
      (await lin.inputValue()) === long41 && (await chips(lines)).length === 5
    )
    await lin.fill('')
    check(
      'TokenField: a disabled field has disabled inputs and remove buttons',
      (await tf(4).locator('input').isDisabled()) &&
        (await tf(4).getByRole('button', { name: 'Remove summer' }).isDisabled())
    )
    // in a form
    const form = tf(5)
    const fin = form.locator('input')
    await fin.click()
    await page.keyboard.type('kiwi')
    await page.keyboard.press('Enter')
    check('TokenField: in a form, Enter adds a chip', (await chips(form)).includes('kiwi'))
    check(
      'TokenField: in a form, Enter does not submit it ("Submitted 0 times")',
      (await page.locator('.dev-formfoot .dev-label').textContent()) === 'Submitted 0 times'
    )
    await page.keyboard.press('Enter')
    check(
      'TokenField: in a form, Enter on an empty input does not submit either',
      (await page.locator('.dev-formfoot .dev-label').textContent()) === 'Submitted 0 times'
    )
    await page.getByRole('button', { name: 'Submit the form' }).click()
    check(
      'TokenField: the form does submit from its own button',
      (await page.locator('.dev-formfoot .dev-label').textContent()) === 'Submitted 1 times'
    )
    // narrow
    const narrow = page.locator('#tokenfield [data-narrow] .tf-box')
    const nb = await narrow.boundingBox()
    check(
      'TokenField: in 280 px the chips wrap and the box grows without overflowing sideways',
      nb.width <= 280.5 && (await narrow.evaluate((el) => el.scrollWidth <= el.clientWidth)),
      'box ' + Math.round(nb.width) + ' px wide, ' + Math.round(nb.height) + ' high'
    )
    // a field of sentences: a comma is text
    const sent = tf(7)
    const sin = sent.locator('input')
    await sin.click()
    await page.keyboard.type('Fresh, every day')
    check(
      'TokenField: with splitOnComma false a comma typed is ordinary text (no chip yet)',
      (await sin.inputValue()) === 'Fresh, every day' &&
        JSON.stringify(await chips(sent)) === '["Fresh, every morning.","Ready in minutes, not hours."]',
      await sin.inputValue()
    )
    await page.keyboard.press('Enter')
    check(
      'TokenField: and Enter makes one chip of the whole sentence, comma and all',
      JSON.stringify(await chips(sent)) ===
        '["Fresh, every morning.","Ready in minutes, not hours.","Fresh, every day"]',
      JSON.stringify(await chips(sent))
    )
    await sin.focus()
    await sin.evaluate((el) => {
      const dt = new DataTransfer()
      dt.setData('text', 'One, two\nThree, four')
      el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }))
    })
    check(
      'TokenField: a paste is split at line breaks only',
      JSON.stringify((await chips(sent)).slice(3)) === '["One, two","Three, four"]',
      JSON.stringify(await chips(sent))
    )
    // a parent that answers late: the second add is built on the first
    const slow = tf(8)
    const slin = slow.locator('input')
    await slin.click()
    await page.keyboard.type('one')
    await page.keyboard.press('Enter')
    await page.keyboard.type('two')
    await page.keyboard.press('Enter')
    await page.keyboard.type('three')
    await page.keyboard.press('Enter')
    await page.waitForTimeout(1000)
    check(
      'TokenField: when the parent answers 600 ms late, three quick adds all land (none is dropped)',
      JSON.stringify(await chips(slow)) === '["first","one","two","three"]',
      JSON.stringify(await chips(slow))
    )
    await ctx.close()
  }

  // ---------------------------------------------------------------- GroupedList and ListRow
  {
    const { ctx, page } = await open('groupedlist')
    const rows = await page
      .locator('#groupedlist .lrow')
      .evaluateAll((els) => els.map((e) => e.getBoundingClientRect().height))
    check(
      'ListRow: every row is at least 44 px tall',
      Math.min(...rows) >= 44,
      rows.length + ' rows, shortest ' + Math.min(...rows).toFixed(1) + ' px'
    )
    await page.locator('#groupedlist button.lrow').first().focus()
    await page.keyboard.press('Tab')
    await page.keyboard.press('Shift+Tab')
    const ring = await page.evaluate(() => getComputedStyle(document.activeElement).boxShadow)
    check(
      'ListRow: keyboard focus on a row is an inset ink ring',
      /inset/.test(ring) && /rgb\(25, 22, 19\)/.test(ring),
      ring
    )
    const disabled = page.locator('#groupedlist .lrow-off').first()
    await disabled.focus()
    check(
      'ListRow: a disabled row can still be focused (so its reason can be read)',
      await disabled.evaluate((el) => el === document.activeElement)
    )
    check(
      'ListRow: a disabled row says it is disabled and shows its reason',
      (await disabled.getAttribute('aria-disabled')) === 'true' &&
        /Used in 2 campaigns/.test(await disabled.textContent())
    )
    check(
      'ListRow: a link row is an anchor with its href',
      (await page.locator('#groupedlist a.lrow').first().getAttribute('href')) === '#groupedlist'
    )
    check(
      'ListRow: a link row to a path in the app (href only, no onClick) moves there without loading the page again',
      await (async () => {
        await page.evaluate(() => {
          window.__marker = 'still here'
        })
        await page.locator('#groupedlist a.lrow', { hasText: 'Open Campaigns' }).click()
        await page.waitForURL('**/campaigns', { timeout: 5000 }).catch(() => undefined)
        const kept = await page.evaluate(() => window.__marker)
        return new URL(page.url()).pathname === '/campaigns' && kept === 'still here'
      })(),
      page.url()
    )
    await page.goBack()
    await page.waitForSelector('#groupedlist')
    const modified = await page.evaluate(
      () =>
        new Promise((resolve) => {
          const a = document.querySelector('#groupedlist a.lrow[href="/campaigns"]')
          let prevented
          // on the document, after the application's own handlers: what is left of the click when it gets there
          document.addEventListener(
            'click',
            (e) => {
              prevented = e.defaultPrevented
              e.preventDefault() // no new tab in the drive
            },
            { once: true }
          )
          a.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, ctrlKey: true, button: 0 }))
          setTimeout(() => resolve({ prevented, path: location.pathname }), 150)
        })
    )
    check(
      'ListRow: a link row clicked with Ctrl is left to the browser (the router does not take it)',
      modified.prevented === false && modified.path === '/dev/ui',
      JSON.stringify(modified)
    )
    check(
      'ListRow: a danger row is red',
      (await page
        .locator('#groupedlist .lrow-danger .lrow-title')
        .first()
        .evaluate((el) => getComputedStyle(el).color)) === 'rgb(184, 50, 29)'
    )
    check(
      'GroupedList: rows are items of a named list',
      (await page.locator('#groupedlist [role=list]').first().getAttribute('aria-label')) === 'Languages' &&
        (await page.locator('#groupedlist [role=list]').first().locator('[role=listitem]').count()) === 4
    )
    const nr = await page.locator('#groupedlist [data-narrow] .panel').boundingBox()
    check(
      'GroupedList: in 280 px it keeps its width, with long text wrapped',
      nr.width <= 280.5 &&
        (await page
          .locator('#groupedlist [data-narrow] .panel')
          .evaluate((el) => el.scrollWidth <= el.clientWidth + 1)),
      Math.round(nr.width) + ' px'
    )
    const long = await page
      .locator('#groupedlist .lrow')
      .filter({ hasText: 'Unbreakable' })
      .evaluate((el) => el.scrollWidth <= el.clientWidth + 1)
    check('ListRow: an unbreakable title and a long value do not push the row wider', long)
    await ctx.close()
  }

  // ---------------------------------------------------------------- Disclosure
  {
    const { ctx, page } = await open('disclosure')
    const head = page.locator('#disclosure .disc-head').first()
    check('Disclosure: closed to start, aria-expanded is false', (await head.getAttribute('aria-expanded')) === 'false')
    const closedTf = await head.locator('.disc-chev').evaluate((el) => getComputedStyle(el).transform)
    check(
      'Disclosure: closed, the chevron is not turned (it points down, unlike a row that goes somewhere)',
      isNoTurn(closedTf),
      closedTf
    )
    const fold = page.locator('#disclosure .disc-fold').first()
    check(
      'Disclosure: a closed body is inert and hidden from the page',
      (await fold.evaluate((el) => el.inert && getComputedStyle(el.firstElementChild).visibility === 'hidden')) === true
    )
    await head.focus()
    await page.keyboard.press('Enter')
    check('Disclosure: Enter opens it (aria-expanded true)', (await head.getAttribute('aria-expanded')) === 'true')
    await page.waitForTimeout(260)
    const tfm = await head.locator('.disc-chev').evaluate((el) => getComputedStyle(el).transform)
    check(
      'Disclosure: open, the chevron has turned over to point up (a half turn: matrix -1, 0, 0, -1)',
      isHalfTurn(tfm),
      tfm
    )
    check(
      'Disclosure: the body is a region named by its header button',
      await (async () => {
        const ids = await head.evaluate((h) => ({
          id: h.id,
          labelled: h.parentElement.querySelector('[role=region]').getAttribute('aria-labelledby')
        }))
        return ids.id !== '' && ids.id === ids.labelled
      })()
    )
    check(
      'Disclosure: its body is then visible',
      (await fold.evaluate((el) => !el.inert && getComputedStyle(el.firstElementChild).visibility === 'visible')) ===
        true
    )
    await page.keyboard.press('Space')
    check('Disclosure: Space closes it again', (await head.getAttribute('aria-expanded')) === 'false')
    await page.waitForTimeout(260)
    const backTf = await head.locator('.disc-chev').evaluate((el) => getComputedStyle(el).transform)
    check('Disclosure: closed again, the chevron is back to pointing down', isNoTurn(backTf), backTf)
    const dur = await fold.evaluate(
      (el) => getComputedStyle(el).transitionDuration + ' ' + getComputedStyle(el).transitionProperty
    )
    check(
      'Disclosure: with motion allowed the height is animated (grid-template-rows over 180 ms)',
      /0\.18s/.test(dur) && /grid-template-rows/.test(dur),
      dur
    )
    const nested = page.locator('#disclosure [data-nested]')
    const rules = await nested
      .locator('.disc-body .lrow-body')
      .evaluateAll((els) => els.map((e) => getComputedStyle(e).borderBottomWidth))
    check(
      'Disclosure: in an open, last Disclosure the rows inside keep their rules except the last one',
      JSON.stringify(rules) === '["1px","1px","0px"]',
      JSON.stringify(rules)
    )
    const outer = await nested
      .locator('.lrow-item > .lrow > .lrow-body')
      .first()
      .evaluate((e) => getComputedStyle(e).borderBottomWidth)
    check(
      'Disclosure: the row before the Disclosure keeps its rule, and the last Disclosure has none under it',
      outer === '1px' &&
        (await nested
          .locator('.disc-body')
          .first()
          .evaluate((e) => getComputedStyle(e).borderBottomWidth)) === '0px',
      outer
    )
    await page.locator('#disclosure .disc-plain').first().click()
    check(
      'Disclosure: the plain variant opens by click',
      (await page.locator('#disclosure .disc-plain').first().getAttribute('aria-expanded')) === 'true'
    )
    await ctx.close()
    const quiet = await open('disclosure', { reduced: true })
    const rfold = quiet.page.locator('#disclosure .disc-fold').first()
    const rdur = await rfold.evaluate((el) => getComputedStyle(el).transitionDuration)
    check(
      'Disclosure: with reduced motion nothing is animated',
      /^0(\.0+1)?m?s$/.test(rdur) || parseFloat(rdur) < 0.001,
      rdur
    )
    await quiet.ctx.close()
  }

  // ---------------------------------------------------------------- MoreMenu
  {
    const { ctx, page } = await open('moremenu')
    const trigger = page.getByRole('button', { name: 'More for Larkwell' })
    check('MoreMenu: the button is named from its label prop', (await trigger.count()) === 1)
    await trigger.focus()
    await page.keyboard.press('Enter')
    const menu = page.getByRole('menu', { name: 'More for Larkwell' })
    check(
      'MoreMenu: Enter opens the menu, aria-expanded true, the first item has the focus',
      (await menu.isVisible()) &&
        (await trigger.getAttribute('aria-expanded')) === 'true' &&
        (await page.evaluate(() => document.activeElement?.textContent)) === 'Rename'
    )
    const clipped = await menu.evaluate((el) => {
      const r = el.getBoundingClientRect()
      const hit = document.elementFromPoint(r.left + r.width / 2, r.top + 12)
      return el.contains(hit)
    })
    check('MoreMenu: the menu opens over the list (not clipped by the rounded group)', clipped)
    const items = () => page.locator('[role=menuitem]').allTextContents()
    check(
      'MoreMenu: the items, in order',
      JSON.stringify(await items()) === '["Rename","Duplicate","Download"]',
      JSON.stringify(await items())
    )
    await page.keyboard.press('ArrowDown')
    await page.keyboard.press('ArrowDown')
    check(
      'MoreMenu: ArrowDown twice reaches the third item',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Download'
    )
    await page.keyboard.press('ArrowDown')
    check(
      'MoreMenu: ArrowDown on the last item wraps to the first',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Rename'
    )
    await page.keyboard.press('End')
    check(
      'MoreMenu: End goes to the last item',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Download'
    )
    await page.keyboard.press('Home')
    check(
      'MoreMenu: Home goes to the first item',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Rename'
    )
    await page.keyboard.type('du')
    check(
      'MoreMenu: typing "du" finds "Duplicate"',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Duplicate'
    )
    await page.keyboard.press('Escape')
    check(
      'MoreMenu: Escape closes it and the focus is back on the button',
      !(await menu.isVisible().catch(() => false)) && (await trigger.evaluate((el) => el === document.activeElement))
    )
    await page.keyboard.press('ArrowUp')
    check(
      'MoreMenu: ArrowUp on the button opens it on the last item',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Download'
    )
    await page.keyboard.press('Enter')
    check(
      'MoreMenu: Enter on an item runs it, closes the menu and returns the focus to the button',
      (await page.locator('.dev-said').textContent()) === 'Chose: Download' &&
        (await page.locator('[role=menu]').count()) === 0 &&
        (await trigger.evaluate((el) => el === document.activeElement))
    )
    // the full menu: separator, danger last, disabled with a reason
    const full = page.getByRole('button', { name: 'More for MigaSol' })
    await full.click()
    const labels = await page.locator('[role=menuitem]').allTextContents()
    check(
      'MoreMenu: a click opens it; the danger item is last, whatever the order given, and the disabled one keeps its place before it',
      labels.at(-1)?.startsWith('Delete') === true && labels.length === 5,
      JSON.stringify(labels)
    )
    check(
      'MoreMenu: a separator sits before the danger item',
      (await page.locator('[role=menu] [role=separator]').count()) === 1 &&
        (await page.locator('[role=menu] > *').evaluateAll((els) => els.at(-2)?.getAttribute('role'))) === 'separator'
    )
    check(
      'MoreMenu: the disabled item shows its reason and is marked disabled',
      (await page.getByRole('menuitem', { name: /Archive/ }).getAttribute('aria-disabled')) === 'true' &&
        /Used in 2 campaigns/.test(await page.getByRole('menuitem', { name: /Archive/ }).textContent())
    )
    await page.getByRole('menuitem', { name: /Archive/ }).focus()
    await page.keyboard.press('Enter')
    check(
      'MoreMenu: Enter on the disabled item does nothing and the menu stays',
      (await page.locator('.dev-said').textContent()) === 'Chose: Download' &&
        (await page.locator('[role=menu]').count()) === 1
    )
    check(
      'MoreMenu: the danger item is red',
      (await page.getByRole('menuitem', { name: 'Delete' }).evaluate((el) => getComputedStyle(el).color)) ===
        'rgb(184, 50, 29)'
    )
    await page.mouse.click(700, 20)
    check('MoreMenu: a press elsewhere closes it', (await page.locator('[role=menu]').count()) === 0)
    check(
      'MoreMenu: a disabled menu button cannot be opened',
      await page.getByRole('button', { name: 'More for Sunny Days' }).isDisabled()
    )
    // the row trigger: a row of a grouped list that opens the menu of languages
    const addRow = page.getByRole('button', { name: 'Add language' })
    check(
      'MenuButton: a row trigger is a button named by its label, in a list item, with no chevron',
      (await addRow.count()) === 1 &&
        (await addRow.evaluate(
          (el) =>
            el.classList.contains('lrow') &&
            el.parentElement.getAttribute('role') === 'listitem' &&
            !el.querySelector('.lrow-chev, .mm-chev')
        ))
    )
    await addRow.focus()
    await page.keyboard.press('Enter')
    const langMenu = page.getByRole('menu', { name: 'Add language' })
    // the style guide lists the first six languages the studio knows, by the name a person reads
    const markets = ['Afrikaans', 'Afrikaans (Namibia)', 'Akan', 'Akan (Ghana)', 'Albanian', 'Albanian (Albania)']
    check(
      'MenuButton: Enter on the row opens a menu of languages by name, aria-expanded true, the first item has the focus',
      (await langMenu.isVisible()) &&
        (await addRow.getAttribute('aria-expanded')) === 'true' &&
        JSON.stringify(await page.locator('[role=menuitem]').allTextContents()) === JSON.stringify(markets) &&
        (await page.evaluate(() => document.activeElement?.textContent)) === 'Afrikaans',
      JSON.stringify(await page.locator('[role=menuitem]').allTextContents())
    )
    const rb = await addRow.boundingBox()
    const lb = await langMenu.boundingBox()
    check(
      "MenuButton: the row's menu lines up with the start of the row and sits against it (below, or above when there is no room below)",
      Math.abs(lb.x - rb.x) <= 1 &&
        (Math.abs(lb.y - (rb.y + rb.height)) <= 12 || Math.abs(lb.y + lb.height - rb.y) <= 12),
      'row ' +
        Math.round(rb.x) +
        ',' +
        Math.round(rb.y) +
        '..' +
        Math.round(rb.y + rb.height) +
        ' menu ' +
        Math.round(lb.x) +
        ',' +
        Math.round(lb.y) +
        '..' +
        Math.round(lb.y + lb.height)
    )
    await page.keyboard.press('ArrowDown')
    await page.keyboard.press('Escape')
    check(
      "MenuButton: Escape closes the row's menu and the focus is back on the row",
      !(await langMenu.isVisible().catch(() => false)) && (await addRow.evaluate((el) => el === document.activeElement))
    )
    await page.keyboard.press('ArrowUp')
    check(
      'MenuButton: ArrowUp on the row opens it on the last item',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Albanian (Albania)'
    )
    await page.keyboard.press('Enter')
    check(
      'MenuButton: Enter on an item runs it, closes the menu and returns the focus to the row',
      (await page.locator('.dev-said').textContent()) === 'Added Albanian (Albania)' &&
        (await page.locator('[role=menu]').count()) === 0 &&
        (await addRow.evaluate((el) => el === document.activeElement))
    )
    await addRow.click()
    await page.mouse.click(700, 20)
    check("MenuButton: a press elsewhere closes the row's menu", (await page.locator('[role=menu]').count()) === 0)
    // the labelled button with a choice
    const brandBtn = page.getByRole('button', { name: 'Brand: MigaSol' })
    check(
      'MenuButton: a button trigger is a small secondary button with its words and a chevron',
      (await brandBtn.count()) === 1 &&
        (await brandBtn.evaluate(
          (el) =>
            el.classList.contains('btn') &&
            el.classList.contains('secondary') &&
            el.classList.contains('sm') &&
            el.textContent === 'MigaSol' &&
            !!el.querySelector('.mm-chev')
        ))
    )
    await brandBtn.focus()
    await page.keyboard.press('Enter')
    const radios = page.locator('[role=menuitemradio]')
    check(
      'MenuButton: items with checked are menuitemradio, and only the chosen one is aria-checked, with a check mark',
      (await radios.count()) === 3 &&
        JSON.stringify(await radios.evaluateAll((els) => els.map((e) => e.getAttribute('aria-checked')))) ===
          '["true","false","false"]' &&
        (await page.locator('[role=menuitemradio] svg').count()) === 1
    )
    await page.waitForTimeout(260)
    check(
      'MenuButton: while its menu is open the chevron is turned over',
      isHalfTurn(await brandBtn.locator('.mm-chev').evaluate((el) => getComputedStyle(el).transform))
    )
    await page.keyboard.press('ArrowDown')
    await page.keyboard.press('Enter')
    check(
      'MenuButton: choosing "Larkwell" runs it, closes the menu and returns the focus to the button, now named for it',
      (await page.locator('.dev-said').textContent()) === 'Brand: Larkwell' &&
        (await page.locator('[role=menu]').count()) === 0 &&
        (await page
          .getByRole('button', { name: 'Brand: Larkwell' })
          .evaluate((el) => el === document.activeElement && el.textContent === 'Larkwell'))
    )
    await page.keyboard.press('Enter')
    check(
      'MenuButton: reopened, the choice moved: Larkwell is checked now',
      JSON.stringify(await radios.evaluateAll((els) => els.map((e) => e.getAttribute('aria-checked')))) ===
        '["false","true","false"]'
    )
    await page.keyboard.press('Escape')
    check(
      'MenuButton: Escape closes it and the focus is back on the button',
      (await page.locator('[role=menu]').count()) === 0 &&
        (await page.getByRole('button', { name: 'Brand: Larkwell' }).evaluate((el) => el === document.activeElement))
    )
    // near the foot of the window it opens upward
    await page.setViewportSize({ width: 1440, height: 420 })
    const edge = page.getByRole('button', { name: 'More for Golden Mornings' })
    // scroll so that the button sits near the foot of the window
    await edge.evaluate((el) => window.scrollBy(0, el.getBoundingClientRect().top - 350))
    await page.evaluate(() => document.querySelector('.dev-card-edge') && window.scrollBy(0, 0))
    await edge.click()
    const mb = await page.locator('[role=menu]').boundingBox()
    const eb = await edge.boundingBox()
    check(
      'MoreMenu: with no room below, it opens above the button and stays inside the window',
      mb.y + mb.height <= eb.y && mb.y >= 0,
      'menu ' + Math.round(mb.y) + '..' + Math.round(mb.y + mb.height) + ', button at ' + Math.round(eb.y)
    )
    await page.keyboard.press('Escape')
    // A window too short for the menu on either side: the menu is made no taller than the room, its own list scrolls, and its last
    // item is partly out of view. It must still be chosen: by mouse (the browser first scrolls the list to the item), and by keyboard.
    await page.evaluate(() => (document.body.style.paddingBottom = '3000px')) // the page can scroll, so a scroll can happen
    await page.setViewportSize({ width: 1440, height: 300 })
    await edge.evaluate((el) => window.scrollBy(0, el.getBoundingClientRect().top - 180))
    await page.waitForTimeout(250)
    await edge.click()
    const tall = page.locator('[role=menu]')
    await page.waitForTimeout(300)
    const room = await tall.evaluate((el) => ({
      scrollH: el.scrollHeight,
      clientH: el.clientHeight,
      top: el.getBoundingClientRect().top,
      bottom: el.getBoundingClientRect().bottom,
      view: window.innerHeight
    }))
    check(
      'MoreMenu: in a window too short for it the menu is no taller than the window and its list scrolls (the last item is partly out of view)',
      room.scrollH > room.clientH && room.top >= 0 && room.bottom <= room.view,
      JSON.stringify(room)
    )
    const lastItem = page.locator('[role=menuitem]').last()
    const li = await lastItem.boundingBox()
    check(
      'MoreMenu: the last item starts inside the menu and ends outside it',
      li.y < room.bottom && li.y + li.height > room.bottom,
      'item ' + Math.round(li.y) + '..' + Math.round(li.y + li.height) + ', menu ends ' + Math.round(room.bottom)
    )
    await lastItem.click({ timeout: 4000 }).catch(() => undefined)
    check(
      'MoreMenu: choosing that last item by mouse works: it is chosen and the menu closes',
      (await page.locator('.dev-said').textContent()) === 'Chose: Delete' &&
        (await page.locator('[role=menu]').count()) === 0,
      (await page.locator('.dev-said').textContent()) + ', menus ' + (await page.locator('[role=menu]').count())
    )
    await edge.focus()
    await page.keyboard.press('ArrowUp')
    await page.waitForTimeout(250)
    check(
      'MoreMenu: opened from the keyboard on its last item (partly out of view) the menu stays open with the focus on that item',
      (await page.locator('[role=menu]').count()) === 1 &&
        (await page.evaluate(() => document.activeElement?.textContent)) === 'Delete'
    )
    await page.keyboard.press('ArrowUp')
    await page.keyboard.press('End')
    await page.waitForTimeout(200)
    check(
      'MoreMenu: moving through its items scrolls its own list, and that does not close it',
      (await page.locator('[role=menu]').count()) === 1
    )
    // a scroll that does not move the button leaves it open; one that does (the wheel on the page) closes it
    await page.evaluate(() => {
      const d = document.createElement('div')
      d.id = 'dev-other-scroller'
      d.style.cssText = 'position:fixed;left:0;top:0;width:40px;height:40px;overflow:auto'
      d.innerHTML = '<div style="height:400px"></div>'
      document.body.appendChild(d)
      d.scrollTop = 25
    })
    await page.waitForTimeout(250)
    check(
      'MoreMenu: the scrolling of some other part of the page, which does not move the button, leaves the menu open',
      (await page.locator('[role=menu]').count()) === 1
    )
    await page.evaluate(() => document.getElementById('dev-other-scroller')?.remove())
    await page.mouse.move(60, 150)
    await page.mouse.wheel(0, 120)
    await page.waitForTimeout(400)
    check(
      'MoreMenu: a scroll of the page by the wheel, which moves the button away from its menu, closes the menu (it is never left behind)',
      (await page.locator('[role=menu]').count()) === 0
    )
    await ctx.close()
  }

  // ---------------------------------------------------------------- SaveBar and the leave guard
  {
    const { ctx, page } = await open('savebar')
    const scroller = page.locator('#savebar .dev-scroll').first()
    const bar = scroller.locator('.sbar')
    check(
      'SaveBar: present while there are unsaved changes, with the default words',
      (await bar.count()) === 1 && /Unsaved changes/.test(await bar.textContent())
    )
    check(
      'SaveBar: Discard is quiet and Save is the primary button',
      (await bar.locator('.linkbtn').textContent()) === 'Discard' &&
        (await bar.locator('.btn.primary').textContent()) === 'Save'
    )
    check(
      'SaveBar: the status region carries the message once (one live region on the page section)',
      (await page.locator('#savebar [role=status]').first().textContent()).includes('Unsaved changes')
    )
    const anim = await bar.evaluate(
      (el) => getComputedStyle(el).animationName + ' ' + getComputedStyle(el).animationDuration
    )
    check('SaveBar: it slides in over about 160 ms', /sbar-in 0\.16s/.test(anim), anim)
    await scroller.evaluate((el) => (el.scrollTop = el.scrollHeight))
    await page.waitForTimeout(250)
    const last = await scroller.locator('input').last().boundingBox()
    const bb = await bar.boundingBox()
    check(
      'SaveBar: scrolled to the end, the last field is above the bar, not under it',
      bb.y >= last.y + last.height - 0.5,
      'field ends ' + Math.round(last.y + last.height) + ', bar starts ' + Math.round(bb.y)
    )
    await scroller.evaluate((el) => (el.scrollTop = 0))
    const bottomGap = await page.evaluate(() => {
      const s = document.querySelector('#savebar .dev-scroll'),
        b = s.querySelector('.sbar')
      return Math.round(s.getBoundingClientRect().bottom - b.getBoundingClientRect().bottom)
    })
    check(
      'SaveBar: scrolled to the top it still floats at the bottom edge of its container (12 px up)',
      bottomGap >= 10 && bottomGap <= 14,
      bottomGap + ' px'
    )
    await page.getByRole('button', { name: 'Clear the changes' }).first().click()
    await page.waitForTimeout(40)
    check(
      'SaveBar: when the changes are cleared it leaves (still there, leaving)',
      (await bar.count()) === 1 && (await bar.getAttribute('class')).includes('is-leaving')
    )
    await page.waitForTimeout(260)
    check('SaveBar: and is gone after the slide-out', (await bar.count()) === 0)
    check(
      'SaveBar: the status region is emptied, so nothing is announced on leaving',
      (await page.locator('#savebar [role=status]').first().textContent()) === ''
    )
    await page.getByRole('button', { name: 'Make a change' }).first().click()
    await bar.waitFor()
    check(
      'SaveBar: it comes back at the next change, announcing "Unsaved changes" once',
      (await bar.count()) === 1 &&
        (await page.locator('#savebar [role=status]').first().textContent()) === 'Unsaved changes'
    )
    await bar.getByRole('button', { name: 'Save' }).click()
    check(
      'SaveBar: pressing Save shows the saving state (label "Saving", buttons wait)',
      (await bar.getByRole('button', { name: /Saving/ }).count()) === 1 &&
        (await bar.locator('button:disabled').count()) === 2
    )
    await page.waitForTimeout(1700)
    check('SaveBar: when the save is done the bar is gone', (await bar.count()) === 0)
    check(
      'SaveBar: and the keyboard focus is not dropped to the page: it is back where the person was (the "Make a change" button)',
      (await page.evaluate(
        () => document.activeElement !== document.body && document.activeElement?.textContent === 'Make a change'
      )) === true,
      await page.evaluate(
        () => document.activeElement?.tagName + ' ' + (document.activeElement?.textContent ?? '').slice(0, 30)
      )
    )
    const nb = await page
      .locator('#savebar [data-narrow] .sbar')
      .boundingBox()
      .catch(() => null)
    check(
      'SaveBar: in 280 px the bar keeps its width and wraps its words and actions',
      nb === null || nb.width <= 280.5,
      nb ? Math.round(nb.width) + ' px wide, ' + Math.round(nb.height) + ' high' : 'bar not shown'
    )
    // the leave guard
    const guard = page.locator('.dev-guard')
    const swtch = guard.getByRole('switch', { name: 'This page has unsaved changes' })
    const failSw = guard.getByRole('switch', { name: 'The next save fails' })
    const go = guard.getByRole('button', { name: 'Go to Campaigns' })
    const sheet = page.getByRole('dialog', { name: 'Unsaved changes' })
    await swtch.click()
    await go.click()
    await sheet.waitFor({ state: 'visible' })
    check(
      'Leave guard: with unsaved changes, a programmatic navigate() is held: a sheet titled "Unsaved changes" opens and the page stays',
      (await sheet.isVisible()) && new URL(page.url()).pathname === '/dev/ui'
    )
    check(
      'Leave guard: the sheet offers Keep editing, Discard and Save, in that order',
      JSON.stringify(await sheet.getByRole('button').allTextContents()) === '["Keep editing","Discard","Save"]'
    )
    check(
      'Leave guard: "Keep editing" has the focus (the default)',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Keep editing'
    )
    await page.keyboard.press('Escape')
    await sheet.waitFor({ state: 'hidden' })
    check(
      'Leave guard: Escape keeps editing: sheet closed, still on the page',
      !(await sheet.isVisible()) && new URL(page.url()).pathname === '/dev/ui'
    )
    await go.click()
    await sheet.waitFor({ state: 'visible' })
    await page.keyboard.press('Enter')
    await sheet.waitFor({ state: 'hidden' })
    check(
      'Leave guard: Enter on the default "Keep editing" stays too',
      !(await sheet.isVisible()) && new URL(page.url()).pathname === '/dev/ui'
    )
    // a link row is held by the guard too (it is a move inside the application, not a page load)
    await page.locator('#savebar a.lrow').click()
    await sheet.waitFor({ state: 'visible' })
    check(
      'Leave guard: a link row (href only) is held too: sheet shown, page stays',
      (await sheet.isVisible()) && new URL(page.url()).pathname === '/dev/ui',
      page.url()
    )
    await page.keyboard.press('Escape')
    await sheet.waitFor({ state: 'hidden' })
    // a save that does not work: the sheet stays, says so, and the focus stays inside it
    await failSw.click()
    await go.click()
    await sheet.waitFor({ state: 'visible' })
    await sheet.getByRole('button', { name: /^Save/ }).click()
    await page.waitForTimeout(150)
    check('Leave guard: while saving, all three buttons wait', (await sheet.locator('button:disabled').count()) === 3)
    await page.waitForTimeout(900)
    check(
      'Leave guard: a save that resolves false leaves the sheet open on the same page',
      (await sheet.isVisible()) && new URL(page.url()).pathname === '/dev/ui'
    )
    check(
      'Leave guard: and it says why, in words ("Not saved. Fix what needs fixing, then try again.")',
      (await sheet.locator('.cs-error').textContent()) === 'Not saved. Fix what needs fixing, then try again.' &&
        (await sheet.locator('.cs-error').isVisible())
    )
    check(
      'Leave guard: and the keyboard focus is inside the dialog, on Save, not dropped to the page',
      (await page.evaluate(
        () => document.activeElement?.closest('dialog') !== null && document.activeElement?.textContent === 'Save'
      )) === true,
      await page.evaluate(
        () => document.activeElement?.tagName + ' ' + (document.activeElement?.textContent ?? '').slice(0, 30)
      )
    )
    await page.keyboard.press('Escape')
    await sheet.waitFor({ state: 'hidden' })
    await failSw.click()
    await go.click()
    await sheet.waitFor({ state: 'visible' })
    await page.keyboard.press('Tab')
    check(
      'Leave guard: Tab moves from Keep editing to Discard',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Discard'
    )
    await page.keyboard.press('Tab')
    check('Leave guard: and then to Save', (await page.evaluate(() => document.activeElement?.textContent)) === 'Save')
    await sheet.getByRole('button', { name: 'Save' }).click()
    await page.waitForURL('**/campaigns', { timeout: 5000 }).catch(() => undefined)
    check(
      'Leave guard: Save runs onSave, and the move then goes on (arrived at /campaigns)',
      new URL(page.url()).pathname === '/campaigns',
      page.url()
    )
    await page.goBack()
    await page.waitForSelector('.dev-guard')
    await swtch.click()
    await go.click()
    await sheet.waitFor({ state: 'visible' })
    await sheet.getByRole('button', { name: 'Discard' }).click()
    await page.waitForURL('**/campaigns', { timeout: 5000 }).catch(() => undefined)
    check('Leave guard: Discard runs onDiscard and the move goes on', new URL(page.url()).pathname === '/campaigns')
    await page.goBack()
    await page.waitForSelector('.dev-guard')
    await go.click()
    await page.waitForURL('**/campaigns', { timeout: 5000 }).catch(() => undefined)
    check('Leave guard: with nothing unsaved, leaving is free', new URL(page.url()).pathname === '/campaigns')
    await ctx.close()

    const second = await open('savebar')
    const g2 = second.page.locator('.dev-guard')
    await g2.getByRole('button', { name: 'Go to Campaigns' }).click()
    await second.page.waitForURL('**/campaigns')
    await second.page.goBack()
    await second.page.waitForSelector('.dev-guard')
    await g2.getByRole('switch', { name: 'This page has unsaved changes' }).click()
    await second.page.goForward()
    await second.page
      .getByRole('dialog', { name: 'Unsaved changes' })
      .waitFor({ state: 'visible', timeout: 5000 })
      .catch(() => undefined)
    check(
      "Leave guard: the browser's Forward button is held too: sheet shown, and the address is put back",
      (await second.page.getByRole('dialog', { name: 'Unsaved changes' }).isVisible()) &&
        new URL(second.page.url()).pathname === '/dev/ui',
      second.page.url()
    )
    await second.ctx.close()

    // the browser's own warning for closing the tab
    const third = await open('savebar')
    const types = []
    third.page.on('dialog', (d) => {
      types.push(d.type())
      void d.dismiss()
    })
    await third.page.locator('.dev-guard').getByRole('switch', { name: 'This page has unsaved changes' }).click()
    await third.page.close({ runBeforeUnload: true })
    await new Promise((r) => setTimeout(r, 300))
    check(
      'Leave guard: closing the tab while dirty raises the browser\'s own "beforeunload" warning',
      types.includes('beforeunload'),
      JSON.stringify(types)
    )
    await third.ctx.close()

    const quiet = await open('savebar', { reduced: true })
    const qa = await quiet.page
      .locator('#savebar .dev-scroll .sbar')
      .first()
      .evaluate((el) => getComputedStyle(el).animationName)
    check('SaveBar: with reduced motion it does not slide', qa === 'none', qa)
    await quiet.page.getByRole('button', { name: 'Clear the changes' }).first().click()
    await quiet.page.waitForTimeout(100)
    check(
      'SaveBar: with reduced motion it leaves at once',
      (await quiet.page.locator('#savebar .dev-scroll').first().locator('.sbar').count()) === 0
    )
    await quiet.ctx.close()
  }

  // ---------------------------------------------------------------- ConfirmSheet
  {
    const { ctx, page } = await open('confirmsheet')
    await page.getByRole('button', { name: 'Open the real sheet' }).click()
    const sheet = page.getByRole('dialog', { name: 'Delete this picture?' })
    check('ConfirmSheet: opens as a modal dialog', await sheet.isVisible())
    check(
      'ConfirmSheet: the safe action ("Keep it") has the focus',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Keep it'
    )
    check(
      'ConfirmSheet: the destructive action is in the danger tone',
      (await sheet.getByRole('button', { name: 'Delete picture' }).evaluate((el) => getComputedStyle(el).color)) ===
        'rgb(184, 50, 29)'
    )
    await page.keyboard.press('Escape')
    await sheet.waitFor({ state: 'hidden' })
    check('ConfirmSheet: Escape does the safe thing and closes it', !(await sheet.isVisible()))
    await page.getByRole('button', { name: 'Open the real sheet' }).click()
    await sheet.getByRole('button', { name: 'Delete picture' }).click()
    await page.waitForTimeout(150)
    check(
      'ConfirmSheet: while the destructive action runs, every button waits',
      (await sheet.locator('button:disabled').count()) === 2
    )
    await sheet.waitFor({ state: 'hidden' })
    check(
      'ConfirmSheet: when it is done the sheet closes and the focus is back on the button that opened it, not the page',
      (await page.evaluate(() => document.activeElement?.textContent)) === 'Open the real sheet'
    )
    const stacked = await page.locator('#confirmsheet [data-narrow] .dlg-a').evaluate((el) => ({
      dir: getComputedStyle(el).flexDirection,
      w: [...el.querySelectorAll('.btn')].map((b) => Math.round(b.getBoundingClientRect().width)),
      box: Math.round(el.getBoundingClientRect().width)
    }))
    check(
      'ConfirmSheet: in a 280 px column the actions stack at full width, so none is left alone on a line',
      stacked.dir === 'column' && stacked.w.every((w) => Math.abs(w - stacked.box) <= 1),
      JSON.stringify(stacked)
    )
    const wide = await page
      .locator('#confirmsheet .cs')
      .first()
      .locator('.dlg-a')
      .evaluate((el) => getComputedStyle(el).flexDirection)
    check('ConfirmSheet: in a wide sheet the actions stay in a row', wide === 'row', wide)
    await ctx.close()
  }

  // ---------------------------------------------------------------- Dialog (the old name, now a wrapper over the sheet)
  {
    const { ctx, page } = await open('feedback')
    await page.getByRole('button', { name: 'Open the real dialog' }).click()
    const dlg = page.getByRole('dialog', { name: 'Remove this creative?' })
    check(
      'Dialog: opens as a modal dialog, with Cancel (the safe one) focused',
      (await dlg.isVisible()) && (await page.evaluate(() => document.activeElement?.textContent)) === 'Cancel'
    )
    check(
      'Dialog: its confirm button is the danger tone, after Cancel',
      JSON.stringify(await dlg.getByRole('button').allTextContents()) === '["Cancel","Remove creative"]' &&
        (await dlg.getByRole('button', { name: 'Remove creative' }).evaluate((el) => getComputedStyle(el).color)) ===
          'rgb(184, 50, 29)'
    )
    await dlg.getByRole('button', { name: 'Remove creative' }).click()
    await page.waitForTimeout(150)
    check(
      'Dialog: while it runs, Cancel waits and the confirm button spins',
      (await dlg.getByRole('button', { name: 'Cancel' }).isDisabled()) &&
        (await dlg.getByRole('button', { name: 'Remove creative' }).getAttribute('aria-busy')) === 'true'
    )
    await dlg.waitFor({ state: 'hidden', timeout: 5000 }).catch(() => undefined)
    await page.getByRole('button', { name: 'Open the real dialog' }).click()
    await page.keyboard.press('Escape')
    await dlg.waitFor({ state: 'hidden' })
    check('Dialog: Escape cancels it', !(await dlg.isVisible()))
    await ctx.close()
  }
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    String(e?.stack ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' | ')
  )
} finally {
  await browser.close()
}
check('no console or page errors', pageErrors.length === 0, pageErrors.slice(0, 3).join(' | '))
const failed = results.filter((r) => !r).length
console.log('\n' + (results.length - failed) + ' passed, ' + failed + ' failed')
process.exit(failed === 0 ? 0 : 1)
