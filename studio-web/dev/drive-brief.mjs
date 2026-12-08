/*
 * Drives the creative brief form in a real browser against a real studio server: the words of its problems, when red
 * shows, the products (saved as soon as they can be, removed behind a menu and a sheet that counts), the custom size
 * dialog that must not submit the page, the language control, the part headers, the picture menu, the brand kit row,
 * the approved lines, the import dialog's brand menu and the ?focus= address, each one used the way a person uses it.
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-brief.mjs
 *
 * It makes its own campaigns (a new one through the form, and a copy of a seeded one) and deletes them at the end; the
 * seeded campaigns are only read. No picture is uploaded and no provider is called.
 */
import { BASE, SHOTS, api, check, finish, openBrowser, SEEDED } from './drive-lib.mjs'

const { browser, page, pageErrors } = await openBrowser({ allow: [400] })
const shot = (name) => page.screenshot({ path: SHOTS + '/brief-' + name + '.png' })
const SEEDED_ID = 'summer-refresh'
const made = []
const text = () => page.evaluate(() => document.body.innerText)
/** Chooses a country in the market box: opens its list and presses the option of that name. */
const chooseMarket = async (name) => {
  await page.locator('#bf-market').click()
  await page
    .locator('.bf-opts .bf-opt', { has: page.locator('.bf-opt-l', { hasText: new RegExp('^' + name + '$') }) })
    .click()
  await settle(250)
}
/** Opens the part when it is closed (a part header is a toggle, so a script that does not know its state asks first). */
const openPart = async (k) => {
  if (!(await expanded(k))) await part(k).click()
  await settle(300)
}
const part = (k) => page.locator('.bf-part-' + k + ' > button.disc-head')
const expanded = async (k) => (await part(k).getAttribute('aria-expanded')) === 'true'
const openParts = () =>
  page.evaluate(() =>
    [...document.querySelectorAll('.bf-part > button.disc-head')]
      .filter((b) => b.getAttribute('aria-expanded') === 'true')
      .map((b) => b.closest('.bf-part').className.match(/bf-part-(\w+)/)[1])
  )
const active = () => page.evaluate(() => document.activeElement?.id ?? document.activeElement?.tagName)
const settle = (ms = 700) => page.waitForTimeout(ms)
const saved = async (timeout = 8000) => {
  await page.waitForFunction(
    () => /^(All changes saved|Not saved)$/.test(document.querySelector('.cp-save')?.textContent ?? ''),
    null,
    { timeout }
  )
  // a save makes the page read the campaign's matrix again: let that end, so the next step's navigation does not cancel it
  await page.waitForLoadState('networkidle', { timeout: 5000 }).catch(() => {})
}
const saveWord = () => page.locator('.cp-save').textContent()
const view = async (id) => (await api('GET', BASE + '/api/campaigns/' + id)).json
async function openBrief(id, query = '') {
  await page.goto(BASE + '/campaigns/' + id + query)
  await page.waitForSelector('.cp-brief .bf')
  await page.waitForLoadState('networkidle', { timeout: 5000 }).catch(() => {}) // the page's own reads end before the next step moves on and cancels them
  await settle(500)
}
async function viewport(w, h) {
  await page.setViewportSize({ width: w, height: h })
  await settle(300)
}

try {
  // ---------------------------------------------------------------- the seeded campaign, read only
  await openBrief(SEEDED_ID)
  check(
    'an existing campaign opens with Copy open and the other parts closed',
    JSON.stringify(await openParts()) === '["copy"]',
    JSON.stringify(await openParts())
  )
  const ownDiv = await page.evaluate(() => ({
    form: document.querySelectorAll('.cp-brief form').length,
    root: document.querySelector('.cp-brief .bf')?.tagName
  }))
  check(
    'the brief is not a form: nothing in it can submit the page',
    ownDiv.form === 0 && ownDiv.root === 'DIV',
    JSON.stringify(ownDiv)
  )
  const headers = await page.evaluate(() =>
    [...document.querySelectorAll('.bf-part > button.disc-head')].map((b) => ({
      title: b.querySelector('.bf-ttl')?.textContent,
      summary: b.querySelector('.lrow-value')?.textContent,
      open: b.getAttribute('aria-expanded'),
      chevron: getComputedStyle(b.querySelector('.disc-chev')).transform
    }))
  )
  check(
    'every part header carries a one-line summary',
    headers.length === 4 && headers.every((h) => h.summary && h.summary.length > 0),
    JSON.stringify(headers.map((h) => h.title + ': ' + h.summary))
  )
  check(
    'the summaries say what is inside, in words',
    headers[0].summary === 'Mexico · Spanish' &&
      headers[1].summary === '2 products' &&
      /Refresh/.test(headers[2].summary) &&
      /Diagonal · 15 sizes/.test(headers[3].summary),
    JSON.stringify(headers.map((h) => h.summary))
  )
  const closed = headers.find((h) => h.open === 'false')
  const open = headers.find((h) => h.open === 'true')
  check(
    'the chevron points down when a part is closed and up when it is open',
    closed.chevron === 'none' && /matrix\(-1/.test(open.chevron),
    'closed ' + closed.chevron + ', open ' + open.chevron
  )
  check('no part of a complete campaign shows a red dot', (await page.locator('.bf-dot').count()) === 0)

  // The market is a box that takes any text and lists every country as you type: each option is a country with the language it most likely speaks.
  await part('campaign').click()
  await page.locator('#bf-market').click()
  await page.waitForSelector('.bf-opts .bf-opt')
  const marketOptions = await page
    .locator('.bf-opts .bf-opt')
    .evaluateAll((els) =>
      els.map(
        (e) =>
          (e.querySelector('.bf-opt-l')?.textContent ?? '') + ' · ' + (e.querySelector('.bf-opt-n')?.textContent ?? '')
      )
    )
  check(
    'the market options read "Mexico · Spanish" and "United States · English"',
    marketOptions.includes('Mexico · Spanish') && marketOptions.includes('United States · English'),
    marketOptions.slice(0, 6).join(' | ')
  )
  // the language of a country is told in a word (the note after the name): a locale code is never the word
  const withCode = marketOptions.filter((o) => /[a-z]{2,3}-[A-Z]{2}/.test(o.split(' · ').pop()))
  check('no market option shows a locale code', withCode.length === 0, withCode.join(' | '))
  await page.keyboard.press('Escape')
  await part('campaign').click()
  await settle(300)
  const brandRow = page.locator('.bf-brandrow')
  check(
    'the brand kit of an existing campaign is one row with "Open", and no kit is offered to change to',
    (await brandRow.count()) === 1 &&
      (await brandRow.textContent()).includes('Larkwell') &&
      (await brandRow.textContent()).includes('Open') &&
      (await page.locator('.bf-brand, .bf-brands').count()) === 0 &&
      (await page.locator('.bf-brandrow').evaluate((e) => e.tagName)) === 'A',
    await brandRow.textContent()
  )
  check(
    'the brand kit row opens the brand kit',
    (await brandRow.getAttribute('href')) === '/brands/larkwell',
    await brandRow.getAttribute('href')
  )
  check(
    'no identifier is shown anywhere in the brief',
    !/identifier|summer-refresh|citrus-sparkling-water/i.test(await page.locator('.cp-brief').innerText())
  )
  check(
    'there is no "Approved lines" menu while the brand kit has none',
    (await page.getByRole('button', { name: 'Approved lines' }).count()) === 0
  )
  check(
    'the Copy part names the language and has no promise of a fallback',
    !/leave it empty|empty uses|fall back|falls back/i.test(await page.locator('.cp-brief').innerText())
  )

  // ---------------------------------------------------------------- ?focus= on a campaign that is complete
  const FOCUS = {
    headline: 'bf-headline',
    supporting: 'bf-supporting',
    eyebrow: 'bf-eyebrow',
    button: 'bf-button',
    badge: 'bf-badge',
    legal: 'bf-legal'
  }
  for (const [key, id] of Object.entries(FOCUS)) {
    // A reload opens Copy by itself on an existing campaign, so this variant proves the focus and the clean address after a load; the in-app loop below proves that the address opens a part that is closed.
    await openBrief(SEEDED_ID)
    await page.evaluate(() => document.activeElement?.blur())
    const lenBefore = await page.evaluate(() => history.length)
    await page.goto(BASE + '/campaigns/' + SEEDED_ID + '?focus=' + key)
    await page.waitForSelector('.cp-brief .bf')
    await page.waitForFunction((i) => document.activeElement?.id === i, id, { timeout: 8000 }).catch(() => {})
    await settle(500)
    const where = await page.evaluate(() => ({
      search: location.search,
      len: history.length,
      id: document.activeElement?.id,
      inView: (() => {
        const e = document.activeElement
        if (!e) return false
        const r = e.getBoundingClientRect()
        const c = document.querySelector('.cp-brief').getBoundingClientRect()
        return r.top >= c.top - 1 && r.bottom <= c.bottom + 1
      })()
    }))
    check(
      '?focus=' + key + ' opens Copy and puts the focus in its field, in view',
      where.id === id && (await expanded('copy')) && where.inView,
      JSON.stringify(where)
    )
    check(
      '?focus=' + key + ' is taken off the address with no history entry',
      where.search === '' && where.len === lenBefore + 1,
      JSON.stringify(where) + ' before ' + lenBefore
    )
  }
  // The same address, reached the way the step band and the editor reach it: the brief is already on the screen with Copy closed, and the address gains ?focus= without a reload (history.pushState and a popstate, which the router follows as it follows a link).
  for (const [key, id] of Object.entries(FOCUS)) {
    await openBrief(SEEDED_ID)
    await part('copy').click()
    await page.evaluate(() => document.activeElement?.blur())
    const closedFirst = !(await expanded('copy'))
    await page.evaluate(() => (window.__alive = 'yes'))
    const lenBefore = await page.evaluate(() => history.length)
    await page.evaluate((k) => {
      history.pushState({}, '', location.pathname + '?focus=' + k)
      dispatchEvent(new PopStateEvent('popstate'))
    }, key)
    await page.waitForFunction((i) => document.activeElement?.id === i, id, { timeout: 8000 }).catch(() => {})
    await settle(500)
    const where = await page.evaluate(() => ({
      search: location.search,
      len: history.length,
      alive: window.__alive,
      id: document.activeElement?.id,
      inView: (() => {
        const e = document.activeElement
        if (!e) return false
        const r = e.getBoundingClientRect()
        const c = document.querySelector('.cp-brief').getBoundingClientRect()
        return r.top >= c.top - 1 && r.bottom <= c.bottom + 1
      })()
    }))
    check(
      'in the app, ?focus=' + key + ' opens a closed Copy and puts the focus in its field, in view',
      closedFirst && where.id === id && (await expanded('copy')) && where.inView && where.alive === 'yes',
      JSON.stringify({ closedFirst, ...where })
    )
    check(
      'in the app, ?focus=' + key + ' is taken off the address with no entry of its own',
      where.search === '' && where.len === lenBefore + 1,
      JSON.stringify(where) + ' before ' + lenBefore
    )
  }
  await page.goto(BASE + '/campaigns/' + SEEDED_ID + '?focus=headline&lang=es-MX')
  await page.waitForSelector('.cp-brief .bf')
  await settle(700)
  const es = await page.evaluate(() => ({
    id: document.activeElement?.id,
    value: document.activeElement?.value,
    pressed: [...document.querySelectorAll('.bf-copy .seg button[aria-pressed="true"]')].map((b) => b.textContent),
    search: location.search
  }))
  check(
    '?focus=headline&lang=es-MX selects the Spanish language and focuses its headline',
    es.id === 'bf-headline' &&
      /Refresca/.test(es.value) &&
      es.pressed.join() === 'Spanish (Mexico)' &&
      es.search === '',
    JSON.stringify(es)
  )
  await page.goto(BASE + '/campaigns/' + SEEDED_ID + '?focus=legal&lang=fr-FR')
  await page.waitForSelector('.cp-brief .bf')
  await settle(500)
  check(
    "a language that is not the campaign's is ignored",
    (await active()) === 'bf-legal' &&
      (await page.evaluate(() => document.querySelector('.bf-copy .seg button[aria-pressed="true"]').textContent)) ===
        'English'
  )
  await page.goto(BASE + '/campaigns/' + SEEDED_ID + '?focus=products')
  await page.waitForSelector('.cp-brief .bf')
  await settle(700)
  const prodFocus = await page.evaluate(() => ({
    id: document.activeElement?.id ?? '',
    label: document.activeElement?.labels?.[0]?.textContent ?? ''
  }))
  check(
    "?focus=products opens Products and focuses the first product's name",
    (await expanded('products')) && /^bf-p-.+-name$/.test(prodFocus.id) && prodFocus.label.startsWith('Product name'),
    JSON.stringify(prodFocus)
  )
  await page.goto(BASE + '/campaigns/' + SEEDED_ID + '?focus=problem')
  await page.waitForSelector('.cp-brief .bf')
  await settle(500)
  check(
    '?focus=problem on a campaign with none goes nowhere and leaves the address clean',
    (await page.evaluate(() => location.search)) === '' && JSON.stringify(await openParts()) === '["copy"]'
  )
  await page.goto(BASE + '/campaigns/' + SEEDED_ID + '?focus=nonsense&lang=x')
  await page.waitForSelector('.cp-brief .bf')
  await settle(500)
  check('a key the form does not know is dropped from the address', (await page.evaluate(() => location.search)) === '')

  // ---------------------------------------------------------------- the new campaign page
  await viewport(2320, 1290)
  await page.goto(BASE + '/campaigns/new')
  await page.waitForSelector('.bf')
  await settle(500)
  await shot('01-new-2320')
  check(
    'a new campaign shows no problem at all',
    (await page.locator('.hint-error, .field-error, .bf-dot').count()) === 0
  )
  // the brief is the screen of a campaign nobody has made creatives for: the form gets two fifths of the window, the empty card what is left
  const widths = await page.evaluate(() => ({
    form: document.querySelector('.np-form').getBoundingClientRect().width,
    right: document.querySelector('.np-right').getBoundingClientRect().width,
    vw: innerWidth
  }))
  check(
    'on the new-campaign page at 2320 the brief is 640 wide and the empty card takes the rest',
    Math.abs(widths.form - 640) <= 1 && widths.right > 1500,
    JSON.stringify(widths)
  )
  await viewport(1440, 900)
  const widths14 = await page.evaluate(() => ({
    form: document.querySelector('.np-form').getBoundingClientRect().width,
    right: document.querySelector('.np-right').getBoundingClientRect().width
  }))
  check(
    'at 1440 it is about two fifths of the window (605 wide), not a 400 px strip',
    Math.abs(widths14.form - 605) <= 2 && widths14.right > 700,
    JSON.stringify(widths14)
  )
  // a new brief opens filled in: a name, a brand kit, a market, products, words, a design and sizes, so Create works as it stands
  const create = page.getByRole('button', { name: 'Create campaign' })
  const opened = await page.evaluate(() => ({
    name: document.querySelector('#bf-name').value,
    brand: document.querySelector('#bf-brand').value,
    meter: document.querySelector('.bf-meter')?.getAttribute('aria-label'),
    from: document.querySelector('.np-from')?.textContent ?? ''
  }))
  check(
    'a new campaign opens filled in: a name, a brand kit chosen, every part done, and where it starts from',
    opened.name !== '' &&
      opened.brand !== '' &&
      opened.meter === '5 of 5 parts done' &&
      /^Starts from .+\. Change what differs\.$/.test(opened.from) &&
      (await create.isEnabled()),
    JSON.stringify(opened)
  )
  await chooseMarket('United States')
  const summary = await page
    .locator('.bf-part-campaign .lrow-value')
    .evaluate((e) => ({ text: e.textContent, clipped: e.scrollWidth > e.clientWidth + 1 }))
  check(
    'the campaign summary is not cut short at 1440 (the market and its language in full)',
    /^United States · .+/.test(summary.text) && !summary.clipped,
    JSON.stringify(summary)
  )
  await chooseMarket('Mexico')
  await shot('12-new-1440')
  await viewport(2320, 1290)
  // the hints name no seeded campaign, product or market, and match one another
  const hints = await page.evaluate(() => ({
    name: document.querySelector('#bf-name').placeholder,
    objective: document.querySelector('#bf-objective').placeholder,
    audience: document.querySelector('#bf-audience')?.placeholder
  }))
  check(
    'the campaign name and objective hints are neutral: "Spring launch" and one that names no seeded campaign',
    hints.name === 'Spring launch' &&
      hints.objective === 'Make our new range the first one people reach for' &&
      !/Golden|Mornings|Maple|pancake|Mexico/.test(JSON.stringify(hints)),
    JSON.stringify(hints)
  )
  // a new brief starts from a brand kit and a name of the studio's own ("<Brand> campaign"), so there is no unchosen kit to start with
  check(
    'a new brief starts with the brand kit chosen and its name in the campaign name',
    (await page.locator('#bf-brand').inputValue()) !== '' && /^.+ campaign( \d+)?$/.test(opened.name),
    opened.name
  )
  await part('brand').click()
  await settle(300)
  check(
    'the brand kit menu offers every kit, and "Choose a brand kit" is no option to go back to',
    (await page.locator('#bf-brand option:not([disabled])').count()) >= 2 &&
      (await page.locator('#bf-brand option[disabled]').count()) === 1
  )
  check(
    'the part header names the kit that is chosen, without red',
    (await part('brand').locator('.lrow-value').textContent()) ===
      (await page.locator('#bf-brand option:checked').textContent())
  )
  check('the new page has no identifier line', !/identifier/i.test(await text()))
  await page.getByLabel('Campaign name').fill('')
  check(
    'with the name cleared, Create is unavailable, and says what it needs',
    (await create.isDisabled()) && /Add a name\./.test(await text())
  )
  await page.getByLabel('Campaign name').fill('Brief drive')
  await page.locator('#bf-brand').selectOption({ label: 'Larkwell' })
  await settle(300)
  check('with a name and a kit, Create is available', await create.isEnabled())
  check(
    "choosing another kit starts from that kit's own earlier campaign and leaves the name that was typed",
    /^Starts from .+\. Change what differs\.$/.test(
      (await page
        .locator('.np-from')
        .textContent()
        .catch(() => '')) ?? ''
    ) && (await page.getByLabel('Campaign name').inputValue()) === 'Brief drive',
    (await page
      .locator('.np-from')
      .textContent()
      .catch(() => '')) ?? ''
  )
  // a product added here, and the Generate item of its picture menu says why it cannot be used
  // the other parts fold away so the products sit high in the window and the picture menu opens beside its tile, not over it
  for (const k of ['campaign', 'brand']) if (await expanded(k)) await part(k).click()
  await part('products').click()
  await settle(400)
  // the brief opens with the products of the kit's earlier campaign: take them away (a product the server never saw goes at once) so the draft made here has one
  const startProducts = await page.locator('.bf-product').count()
  while ((await page.locator('.bf-product').count()) > 0) {
    await page
      .locator('.bf-product')
      .first()
      .getByRole('button', { name: /^More for/ })
      .click()
    await page.getByRole('menuitem', { name: 'Remove product' }).click()
    await settle(200)
  }
  check(
    'the products the brief started with can be removed from it, and the part says none yet',
    startProducts >= 2 && (await part('products').locator('.lrow-value').textContent()) === 'None yet',
    startProducts + ' / ' + (await part('products').locator('.lrow-value').textContent())
  )
  await page.getByRole('button', { name: 'Add a product' }).click()
  await settle(300)
  const added = await page
    .locator('.bf-product')
    .last()
    .evaluate((c) => ({
      name: c.querySelector('input[id$="-name"]').value,
      description: c.querySelector('textarea[id$="-description"]').value
    }))
  check(
    'a product added opens with a name and a sentence to replace, from the brand kit',
    /^New product/.test(added.name) && /^A new product from /.test(added.description),
    JSON.stringify(added)
  )
  check('a product added takes the focus in its name field', /^bf-p-.+-name$/.test(await active()), await active())
  const productHints = await page
    .locator('.bf-product')
    .last()
    .evaluate((c) => ({
      name: c.querySelector('input[id$="-name"]').placeholder,
      description: c.querySelector('textarea[id$="-description"]').placeholder
    }))
  check(
    'a product\'s hints match: "Oat milk" with "Barista oat milk, 1 litre"',
    productHints.name === 'Oat milk' && productHints.description === 'Barista oat milk, 1 litre',
    JSON.stringify(productHints)
  )
  await page.getByRole('button', { name: /^Add picture for/ }).click()
  const items = await page.getByRole('menuitem').allTextContents()
  check(
    'the picture slot opens a menu: From library, Upload, Generate',
    items.join('|').replace(/\s+/g, ' ').startsWith('From library|Upload|Generate'),
    items.join('|')
  )
  const gen = page.getByRole('menuitem', { name: /Generate/ })
  check(
    'Generate is unavailable on a campaign that is not created yet, with its reason',
    (await gen.getAttribute('aria-disabled')) === 'true' && /Create the campaign first/.test(await gen.textContent()),
    await gen.textContent()
  )
  await page.keyboard.press('Escape')
  await page.locator('.bf-product').first().locator('.bf-tile').click()
  const tileItems = await page.getByRole('menuitem').allTextContents()
  check(
    'clicking the picture tile opens the same menu: From library, Upload, Generate',
    tileItems.join('|').replace(/\s+/g, ' ').startsWith('From library|Upload|Generate'),
    tileItems.join('|')
  )
  check(
    'the tile is no second stop for the keyboard and no second name for a screen reader',
    (await page.locator('.bf-tile-btn').getAttribute('tabindex')) === '-1' &&
      (await page.locator('.bf-tile-btn').getAttribute('aria-hidden')) === 'true' &&
      (await page.getByRole('button', { name: /^Add picture for/ }).count()) === 1
  )
  await page.locator('.bf-product').first().locator('.bf-tile').click()
  await settle(200)
  check('clicking the tile again closes the menu', (await page.getByRole('menuitem').count()) === 0)
  await part('products').click()
  // a refused create: the sizes are cleared, the server refuses, and the red goes as soon as a size is chosen
  await part('template').click()
  const newClears = page.locator('.bf-sizes').getByRole('button', { name: 'Clear' })
  while ((await newClears.count()) > 0) await newClears.first().click()
  await create.click()
  await page
    .waitForFunction(() => /Choose at least one size\./.test(document.body.innerText), null, { timeout: 8000 })
    .catch(() => {})
  check(
    'a create the server refuses shows its problem under the sizes',
    /Choose at least one size\./.test(await text()) && /\/campaigns\/new$/.test(page.url()),
    page.url()
  )
  await page.locator('.bf-sizes input[type=checkbox]').first().check()
  await settle(200)
  check(
    'choosing a size takes that red away at once, without another Create',
    !/Choose at least one size\./.test(await text())
  )
  const selectAll = page.locator('.bf-sizes').getByRole('button', { name: 'Select all' })
  while ((await selectAll.count()) > 0) await selectAll.first().click()
  await part('template').click()
  // the brief is made as a draft with nothing said yet: no audience, no headline, and a second language with no words in it
  await openPart('campaign')
  await page.locator('#bf-audience').fill('')
  await page.getByRole('button', { name: 'Remove Spanish (Mexico)' }).click()
  await page.waitForSelector('dialog[open]')
  check(
    'removing a language that holds words asks first, and says its words go with it',
    /Remove Spanish \(Mexico\)\?/.test(await page.locator('dialog[open]').innerText()) &&
      /Its headline and copy are removed with it\./.test(await page.locator('dialog[open]').innerText())
  )
  await page.getByRole('button', { name: 'Remove language' }).click()
  await settle(300)
  check(
    'then the language is gone from the brief, and so is the language control of the copy',
    (await page.locator('.bf-lang-x').count()) === 0 && (await page.locator('.bf-copy .seg').count()) === 0
  )
  await page.getByRole('button', { name: 'Add language' }).click()
  await page.getByLabel('Search languages').fill('Spanish')
  await page.getByRole('option', { name: /Spanish \(Mexico\)/ }).click()
  await settle(300)
  check(
    '"Add language" finds Spanish (Mexico) by its name and adds it, with no words yet',
    (await page.locator('.bf-lang-name', { hasText: 'Spanish (Mexico)' }).count()) === 1 &&
      (await page.locator('.bf-lang-x').count()) === 1
  )
  await openPart('copy')
  await page.locator('#bf-headline').fill('')
  // create it: while the request is on its way the large button keeps its height, with its label and spinner inside it (W2.5)
  const createLook = () =>
    create.evaluate((b) => {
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
        height: Math.round(r.height),
        direction: cs.flexDirection,
        busy: b.getAttribute('aria-busy'),
        partsInside: parts.length > 0 && parts.every(inside),
        parts: parts.length
      }
    })
  const createRest = await createLook()
  await page.route(
    (u) => u.pathname === '/api/campaigns',
    async (route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      await new Promise((r) => setTimeout(r, 1500))
      return route.fallback()
    }
  )
  await create.click()
  await page.waitForTimeout(500)
  const createBusy = await createLook()
  check(
    'while "Create campaign" starts, the large button keeps its height and its label and spinner stay inside it',
    createBusy.busy === 'true' &&
      createBusy.height === createRest.height &&
      createBusy.direction === 'row' &&
      createBusy.partsInside &&
      createBusy.parts >= 2,
    JSON.stringify(createBusy) + ' vs rest height ' + createRest.height
  )
  await page.screenshot({ path: SHOTS + '/fx-w25-create-busy.png' })
  await page.waitForURL(/\/campaigns\/(?!new)[^/]+$/)
  await page.unroute((u) => u.pathname === '/api/campaigns').catch(() => undefined)
  const mine = decodeURIComponent(page.url().split('/').pop())
  made.push(mine)
  await page.waitForSelector('.cp-brief .bf')
  await settle(1200)
  await shot('02-created-2320')
  const draftWidth = await page.locator('.cp-brief').evaluate((e) => e.getBoundingClientRect().width)
  check(
    'a campaign with no creatives opens its brief wide too: 640 at 2320',
    Math.abs(draftWidth - 640) <= 1,
    String(draftWidth)
  )
  const eyebrowHint = await page.locator('#bf-eyebrow').getAttribute('placeholder')
  check(
    'the Eyebrow hint names no market: "New this season"',
    eyebrowHint === 'New this season' && !/Mexico|France|French/.test(eyebrowHint),
    String(eyebrowHint)
  )

  // ---------------------------------------------------------------- an empty draft: no red until a field was left or the person asked
  check(
    'a campaign made empty shows no red sentence and no red dot',
    (await page.locator('.hint-error, .field-error, .bf-dot').count()) === 0,
    (await page.locator('.hint-error').allTextContents()).join(' | ')
  )
  check(
    'it opens with Copy open and nothing else',
    JSON.stringify(await openParts()) === '["copy"]',
    JSON.stringify(await openParts())
  )
  const draftView = await view(mine)
  check(
    'the server does hold the problems (the form simply does not shout them yet)',
    draftView.briefIssues.length >= 3,
    draftView.briefIssues.map((i) => i.field + '/' + i.kind).join(', ')
  )
  const head = page.locator('#bf-headline')
  await head.focus()
  await head.blur()
  await settle(200)
  const headErr = await page
    .locator('#bf-headline-note')
    .textContent()
    .catch(() => '')
  check(
    'leaving the Headline empty words its problem under it: "Add a headline."',
    headErr === 'Add a headline.',
    headErr
  )
  check(
    'and puts a red dot on the Copy part',
    (await part('copy').locator('.bf-dot').count()) === 1 && (await page.locator('.bf-dot').count()) === 1
  )
  check(
    'the other parts stay quiet (a field not left shows nothing)',
    (await part('campaign').locator('.bf-dot').count()) === 0 &&
      (await part('products').locator('.bf-dot').count()) === 0
  )
  const bodyNow = await text()
  check(
    'no raw sentence of the pipeline is on the screen',
    !/must not be blank|but is ""|at least two products are required|but the brief has/.test(bodyNow)
  )
  check(
    'nothing red sits at the top of the brief',
    (await page.locator('.cp-brief > .hint-error, .cp-brief > .problem-list').count()) === 0
  )
  await shot('03-headline-left-2320')
  await head.fill('Golden mornings')
  await settle(150)
  check(
    'typing in the field takes its red away at once',
    (await page.locator('#bf-headline-note').count()) === 0 &&
      (await page.locator('.bf-part-copy .bf-dot').count()) === 0
  )
  await saved()
  await head.fill('')
  await head.blur()
  await saved()
  check(
    'cleared again and saved: the problem comes back in words under the field',
    (await page
      .locator('#bf-headline-note')
      .textContent()
      .catch(() => '')) === 'Add a headline.'
  )
  await head.fill('Golden mornings')
  await saved()

  // "the next step": the address asks for the first problem
  await openBrief(mine)
  const lenBeforeProblem = await page.evaluate(() => history.length)
  await page.goto(BASE + '/campaigns/' + mine + '?focus=problem')
  await page.waitForSelector('.cp-brief .bf')
  await settle(700)
  const prob = await page.evaluate(() => ({
    id: document.activeElement?.id,
    errors: [...document.querySelectorAll('.cp-brief .hint-error')].map((e) => e.textContent),
    dots: document.querySelectorAll('.bf-dot').length,
    search: location.search,
    len: history.length
  }))
  check(
    '?focus=problem shows every problem now, in words',
    prob.errors.includes('Describe the audience.') &&
      prob.errors.includes('Add at least two products.') &&
      prob.dots >= 2,
    JSON.stringify(prob)
  )
  check(
    '?focus=problem focuses the first field with a problem (the audience) and opens its part',
    prob.id === 'bf-audience' && (await expanded('campaign')),
    JSON.stringify(prob)
  )
  check(
    'the parameter leaves the address without a history entry',
    prob.search === '' && prob.len === lenBeforeProblem + 1,
    JSON.stringify(prob) + ' before ' + lenBeforeProblem
  )
  await shot('04-problems-shown-2320')
  await page.locator('#bf-audience').fill('Adults 25 to 45')
  await saved()

  // ---------------------------------------------------------------- products: saved as soon as they can be
  await part('products')
    .click()
    .catch(() => {})
  if (!(await expanded('products'))) await part('products').click()
  await page.getByRole('button', { name: 'Add a product' }).click()
  await settle(300)
  const cards = page.locator('.bf-product')
  const n = await cards.count()
  const card = cards.nth(n - 1)
  const idOf = async () => (await view(mine)).campaign.brief.products.length
  const before = await idOf()
  await card.getByLabel('Product name').fill('') // a product added opens with a name of its own; this one is left without
  await card.getByLabel('Description').fill('Only a description')
  await settle(2200)
  check(
    'a product with no name is not saved, and the header says so: "Not saved yet"',
    (await saveWord()) === 'Not saved yet' && (await idOf()) === before,
    (await saveWord()) + ' / ' + (await idOf()) + ' vs ' + before
  )
  check('its card says what it needs: "Name it to save it."', /Name it to save it\./.test(await card.innerText()))
  check(
    'the products are not called too few while one waits for its name',
    !/Add at least two products/.test(await page.locator('.bf-part-products').innerText())
  )
  await shot('05-not-saved-yet-2320')
  await card.getByLabel('Product name').fill('Zone Iced Tea')
  await saved()
  const afterSave = await view(mine)
  check(
    'named, it is saved at once (no blur needed), with an identifier made from the name',
    (await saveWord()) === 'All changes saved' &&
      afterSave.campaign.brief.products.some((p) => p.id === 'zone-iced-tea' && p.description === 'Only a description'),
    (await saveWord()) + ' ' + JSON.stringify(afterSave.campaign.brief.products.map((p) => p.id))
  )
  check(
    'the identifier line under each product is gone',
    !(await page.locator('.bf-pfoot').count()) && !/zone-iced-tea/.test(await page.locator('.cp-brief').innerText())
  )
  await openBrief(mine)
  await part('products').click()
  check(
    'after a reload the product is still there',
    await page.getByLabel('Product name').evaluateAll((els) => els.some((e) => e.value === 'Zone Iced Tea'))
  )
  check(
    'the products part header counts them',
    /products/.test(await part('products').locator('.lrow-value').textContent())
  )
  // the name typed after the first save does not move the identifier
  const nameBox = page.locator('.bf-product').last().getByLabel('Product name')
  await nameBox.fill('Zone Iced Tea Peach')
  await saved()
  check(
    'renaming a saved product keeps its identifier',
    (await view(mine)).campaign.brief.products.some((p) => p.id === 'zone-iced-tea' && p.name === 'Zone Iced Tea Peach')
  )

  // a campaign name cleared is refused by the server and said so, not quietly kept as the old one
  if (!(await expanded('campaign'))) await part('campaign').click()
  const nameBox2 = page.locator('#bf-name')
  const nameWas = await nameBox2.inputValue()
  await nameBox2.fill('')
  await nameBox2.blur()
  await page
    .waitForFunction(() => document.querySelector('.cp-save')?.textContent === 'Not saved', null, { timeout: 8000 })
    .catch(() => {})
  await settle(300)
  check(
    'a cleared campaign name says "Add a name." under the field while the header reads "Not saved"',
    (await page
      .locator('#bf-name-note')
      .textContent()
      .catch(() => '')) === 'Add a name.' && (await saveWord()) === 'Not saved',
    (await page
      .locator('#bf-name-note')
      .textContent()
      .catch(() => '')) +
      ' / ' +
      (await saveWord())
  )
  check(
    'the server still holds the name it had (nothing blank was written)',
    (await view(mine)).campaign.name === nameWas,
    (await view(mine)).campaign.name
  )
  await nameBox2.fill(nameWas)
  await saved()
  check(
    'typing the name back saves it and the red goes',
    (await saveWord()) === 'All changes saved' && (await page.locator('#bf-name-note').count()) === 0,
    await saveWord()
  )
  await part('campaign').click()
  await settle(600) // the part folds away; a menu opened while the column still moves is closed by the scroll

  // ---------------------------------------------------------------- the picture menu and Generate
  const tea = page.locator('.bf-product').last()
  await tea.getByRole('button', { name: /^Add picture for/ }).click()
  const gen2 = page.getByRole('menuitem', { name: /Generate/ })
  check('on a saved product Generate is available', (await gen2.getAttribute('aria-disabled')) !== 'true')
  await gen2.click()
  await page.waitForURL(/\/generate\?product=/)
  check(
    'Generate goes to the hero pictures address for that product',
    new URL(page.url()).pathname === '/campaigns/' + mine + '/generate' &&
      new URL(page.url()).searchParams.get('product') === 'zone-iced-tea',
    page.url().replace(BASE, '')
  )
  await page.waitForLoadState('networkidle', { timeout: 5000 }).catch(() => {}) // the screen asks for its own data: going back must not cancel that
  await page.goBack()
  await page.waitForSelector('.cp-brief .bf')
  await settle(500)
  // the unsaved card cannot generate
  await part('products')
    .click()
    .catch(() => {})
  if (!(await expanded('products'))) await part('products').click()
  const cardsNow = await page.locator('.bf-product').count()
  await page.getByRole('button', { name: 'Add a product' }).click()
  await page.waitForFunction((n) => document.querySelectorAll('.bf-product').length === n + 1, cardsNow, {
    timeout: 5000
  })
  await settle(300)
  await page.locator('.bf-product').last().getByLabel('Product name').fill('') // a product added opens with a name of its own; this one is left without
  await page
    .locator('.bf-product')
    .last()
    .getByRole('button', { name: /^Add picture for/ })
    .click()
  const gen3 = page.getByRole('menuitem', { name: /Generate/ })
  check(
    'on a product with no name yet Generate is unavailable, with its reason',
    (await gen3.getAttribute('aria-disabled')) === 'true' && /Name this product first/.test(await gen3.textContent()),
    await gen3.textContent()
  )
  await page.keyboard.press('Escape')
  // a product the server never saw goes at once, from its menu, with no sheet
  const cardsBefore = await page.locator('.bf-product').count()
  await page
    .locator('.bf-product')
    .last()
    .getByRole('button', { name: /^More for/ })
    .click()
  await page.getByRole('menuitem', { name: 'Remove product' }).click()
  await settle(300)
  check(
    'a product the server never saw is removed at once, with no sheet',
    (await page.locator('.bf-product').count()) === cardsBefore - 1 &&
      (await page.locator('dialog[open]').count()) === 0
  )
  await saved()
  check(
    'with nothing left unsaved the header says so again',
    (await saveWord()) === 'All changes saved',
    await saveWord()
  )
  // Upload opens a file chooser (nothing is uploaded)
  await page
    .locator('.bf-product')
    .first()
    .getByRole('button', { name: /^Add picture for/ })
    .click()
  const [chooser] = await Promise.all([
    page.waitForEvent('filechooser', { timeout: 5000 }).catch(() => null),
    page.getByRole('menuitem', { name: 'Upload' }).click()
  ])
  check('Upload opens the file chooser for the picture', chooser !== null)
  // From library chooses a picture
  await page
    .locator('.bf-product')
    .first()
    .getByRole('button', { name: /^Add picture for/ })
    .click()
  await page.getByRole('menuitem', { name: 'From library' }).click()
  await page.waitForSelector('dialog[open] .pick')
  check(
    "From library opens the picker of the brand kit's pictures",
    (await page.locator('dialog[open] .pick').count()) > 0 &&
      /Choose a picture/.test(await page.locator('dialog[open]').innerText())
  )
  await page.locator('dialog[open] .pick').first().click()
  await saved()
  const heroSet = (await view(mine)).campaign.media
  check(
    'the chosen picture is saved for the product',
    Object.values(heroSet).some((m) => m.heroAssetId),
    JSON.stringify(heroSet)
  )
  check(
    'the slot then offers "Change", and no provenance label is shown',
    (await page
      .locator('.bf-product')
      .first()
      .getByRole('button', { name: /^Change picture for/ })
      .count()) === 1 && !/Generated|Stand-in|Demo hero/.test(await page.locator('.bf-part-products').innerText())
  )
  // a picture the library no longer has: the answer for that one asset is "not found", the card says so in one line and keeps "Change"
  const goneId = Object.values(heroSet).find((m) => m.heroAssetId).heroAssetId
  const gone = (r) =>
    r.fulfill({
      status: 404,
      contentType: 'application/json',
      body: JSON.stringify({ error: { code: 'not_found', message: 'No such asset.' } })
    })
  await page.route('**/api/assets/' + goneId, gone)
  await openBrief(mine)
  await part('products').click()
  await settle(500)
  const goneCard = page.locator('.bf-product').first()
  check(
    'a picture no longer in the library says "No longer in the library." under the tile, and the button still reads "Change"',
    (await goneCard
      .locator('.bf-gone')
      .textContent()
      .catch(() => '')) === 'No longer in the library.' &&
      (await goneCard.getByRole('button', { name: /^Change picture for/ }).count()) === 1,
    (await goneCard.locator('.bf-pic').innerText()).replace(/\s+/g, ' ')
  )
  const goneBox = await goneCard.evaluate((c) => {
    const a = c.querySelector('.bf-gone').getBoundingClientRect()
    return [...c.querySelectorAll('input, textarea, .bf-tile')].some((e) => {
      const b = e.getBoundingClientRect()
      return a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
    })
  })
  check('and the line overlaps neither the tile nor a field of the card', goneBox === false)
  await page.unroute('**/api/assets/' + goneId, gone)
  await openBrief(mine)
  await part('products').click()
  await settle(500) // the part is still opening: a menu opened while it moves is closed by the scroll
  check('with the library answering again the line is gone', (await page.locator('.bf-gone').count()) === 0)
  await page
    .locator('.bf-product')
    .first()
    .getByRole('button', { name: /^Change picture for/ })
    .click()
  check(
    '"Remove picture" is the last item, apart from the rest',
    (await page.getByRole('menuitem').last().textContent()).trim() === 'Remove picture' &&
      (await page.locator('.mm-sep').count()) === 1
  )
  await page.getByRole('menuitem', { name: 'Remove picture' }).click()
  await saved()
  check(
    'removing the picture is saved',
    Object.values((await view(mine)).campaign.media).every((m) => !m.heroAssetId)
  )
  // the reference photo is a row
  const refRow = page.locator('.bf-product').first().locator('.bf-ref')
  check(
    'the reference photo is a row: "Reference" with its own button',
    /Reference/.test(await refRow.textContent()) &&
      (await refRow.getByRole('button', { name: 'Add photo' }).count()) === 1
  )

  // ---------------------------------------------------------------- the custom size dialog must not submit the brief
  await part('template')
    .click()
    .catch(() => {})
  if (!(await expanded('template'))) await part('template').click()
  await page.evaluate(() => (window.__alive = 'yes'))
  const writes = []
  const onReq = (r) => {
    if (/\/api\/campaigns/.test(r.url()) && r.method() !== 'GET') writes.push(r.method() + ' ' + r.url())
    if (/\/api\/campaigns\/[^/]+$/.test(r.url()) && r.method() === 'GET') writes.push('GET ' + r.url())
  }
  page.on('request', onReq)
  await page.getByRole('button', { name: 'Add a custom size' }).click()
  const dlgInForm = await page.evaluate(() => !!document.querySelector('dialog[open]')?.closest('form'))
  check('the dialog is not inside any form of the brief', dlgInForm === false)
  await page.getByRole('button', { name: 'Add size' }).click()
  await settle(700)
  check(
    '"Add size" with no name asks for one, in the dialog',
    /Give the size a name/.test(
      await page
        .locator('dialog[open]')
        .innerText()
        .catch(() => '')
    ) || /Give the size a name/.test(await text())
  )
  await page.locator('dialog[open]').getByLabel('Name').fill('Drive banner')
  await page.locator('dialog[open]').getByLabel('Height (px)').fill('99999')
  await page.getByRole('button', { name: 'Add size' }).click()
  await settle(700)
  const afterAdd = await page.evaluate(() => ({
    alive: window.__alive,
    open: !!document.querySelector('dialog[open]'),
    top: document.querySelector('.cp-brief').scrollTop,
    text: document.querySelector('dialog[open]')?.innerText ?? ''
  }))
  check(
    'a size out of range is refused in the dialog, which stays open',
    afterAdd.open && /between 16 and 8192/.test(afterAdd.text),
    JSON.stringify(afterAdd).slice(0, 200)
  )
  check(
    'the page did not reload (a marker set before is still there) and did not jump to the top',
    afterAdd.alive === 'yes' && afterAdd.top > 0,
    JSON.stringify({ alive: afterAdd.alive, top: afterAdd.top })
  )
  check('the brief was neither saved nor read again by adding a size', writes.length === 0, writes.join(' | '))
  check(
    'the header still says the brief is saved',
    (await saveWord()) === 'All changes saved' || /^Not saved yet$/.test(await saveWord()),
    await saveWord()
  )
  page.off('request', onReq)
  await page.getByRole('button', { name: 'Cancel' }).click()
  await settle(300)

  // ---------------------------------------------------------------- a save the server refuses sits under its field
  const clears = page.locator('.bf-sizes').getByRole('button', { name: 'Clear' })
  while ((await clears.count()) > 0) await clears.first().click()
  await page.waitForFunction(() => document.querySelector('.cp-save')?.textContent === 'Not saved', null, {
    timeout: 8000
  })
  await settle(300)
  check('clearing every size: the header says "Not saved"', (await saveWord()) === 'Not saved')
  check(
    'its problem is worded under the sizes: "Choose at least one size."',
    (await page.locator('.bf-part-template .hint-error').allTextContents()).join('|') === 'Choose at least one size.',
    (await page.locator('.bf-part-template .hint-error').allTextContents()).join('|')
  )
  check(
    "the server's sentence is not shown, and nothing red is at the top of the brief",
    !/needs at least one format/.test(await text()) && (await page.locator('.cp-brief > .hint-error').count()) === 0
  )
  check('the template part carries the red dot', (await part('template').locator('.bf-dot').count()) === 1)
  await shot('06-size-refused-2320')
  await page.locator('.bf-sizes input[type=checkbox]').first().check()
  await saved()
  check(
    'choosing a size again saves',
    (await saveWord()) === 'All changes saved' && (await view(mine)).campaign.formatIds.length === 1
  )

  // ---------------------------------------------------------------- the language control and the approved lines
  await part('copy')
    .click()
    .catch(() => {})
  if (!(await expanded('copy'))) await part('copy').click()
  const seg = () => page.locator('.bf-copy .seg button').allTextContents()
  await page.locator('#bf-headline').fill('Golden mornings')
  check(
    "the language control names the languages and the market language's state",
    (await seg()).join('|') === 'English|Spanish (Mexico) · not\u00a0made',
    (await seg()).join('|')
  )
  await page.locator('.bf-copy .seg button', { hasText: 'Spanish' }).click()
  await page.locator('#bf-headline').fill('Mananas doradas')
  check(
    'the state follows the Spanish headline: "not made" goes once it exists',
    (await seg()).join('|') === 'English|Spanish (Mexico)',
    (await seg()).join('|')
  )
  check(
    'the help that promised a fallback to English is gone',
    !/Empty uses the English headline|Copy is written in English/.test(await text())
  )
  await page.locator('#bf-headline').fill('')
  check(
    'emptied again, it says "not made" again, and "not made" never breaks across two lines',
    (await seg()).join('|') === 'English|Spanish (Mexico) · not\u00a0made'
  )
  await page.locator('#bf-headline').fill('Mananas doradas')
  await saved()
  // a market in English drops the control
  // the market and the languages are separate: a language stays (it holds words) when the market changes, and goes when it is taken away
  await openPart('campaign')
  await chooseMarket('United States')
  check(
    'a market in English leaves the languages as they are: the Spanish headline is still there',
    (await seg()).join('|') === 'English|Spanish (Mexico)',
    (await seg()).join('|')
  )
  await page.getByRole('button', { name: 'Remove Spanish (Mexico)' }).click()
  await page.getByRole('button', { name: 'Remove language' }).click()
  await settle(300)
  check(
    'with the language taken away (it asked first, for it held words) the copy has no language control',
    (await page.locator('.bf-copy .seg').count()) === 0 && (await page.locator('.bf-lang-x').count()) === 0
  )
  await chooseMarket('Mexico')
  check(
    'choosing Mexico again, with no other language, proposes Spanish (Mexico) as its language, with no words yet',
    (await seg()).join('|') === 'English|Spanish (Mexico) \u00b7 not\u00a0made',
    (await seg()).join('|')
  )
  await saved()
  await part('campaign').click()

  // approved lines: the brand kit's own are put into the answer on its way to the page, so nothing is written to the kit
  const LINES = ['Always fresh', 'Made for mornings']
  const route = async (r) => {
    const res = await r.fetch()
    const brands = await res.json()
    for (const b of brands) b.meta.approvedMessaging = LINES
    await r.fulfill({ response: res, json: brands })
  }
  await page.route('**/api/brands', route)
  await openBrief(mine)
  await part('copy')
    .click()
    .catch(() => {})
  if (!(await expanded('copy'))) await part('copy').click()
  await settle(500) // the part is still opening: a menu opened while it moves is closed by the scroll
  const menu = page.getByRole('button', { name: 'Approved lines' })
  check('"Approved lines" shows beside the Headline when the brand kit has any', (await menu.count()) === 1)
  await page.locator('#bf-headline').fill('First draft')
  await menu.click()
  check("it lists the kit's lines", (await page.getByRole('menuitem').allTextContents()).join('|') === LINES.join('|'))
  await page.getByRole('menuitem', { name: LINES[1] }).click()
  await settle(200)
  check(
    'choosing a line fills the headline of the language being edited',
    (await page.locator('#bf-headline').inputValue()) === LINES[1] && (await active()) === 'bf-headline'
  )
  await page.keyboard.press('Control+z')
  await settle(200)
  check(
    "the field's own undo takes the line back",
    (await page.locator('#bf-headline').inputValue()) === 'First draft',
    await page.locator('#bf-headline').inputValue()
  )
  await page.locator('.bf-copy .seg button', { hasText: 'Spanish' }).click()
  await page.getByRole('button', { name: 'Approved lines' }).click()
  await page.getByRole('menuitem', { name: LINES[0] }).click()
  await settle(200)
  check(
    'with Spanish selected it fills the Spanish headline and leaves the English one',
    (await page.locator('#bf-headline').inputValue()) === LINES[0] &&
      (await page
        .locator('.bf-copy .seg button', { hasText: 'English' })
        .click()
        .then(() => page.locator('#bf-headline').inputValue())) === 'First draft'
  )
  await saved()
  await shot('07-approved-lines-2320')
  await page.unroute('**/api/brands', route)

  // ---------------------------------------------------------------- a copy of a seeded campaign: removing a product that has creatives
  const dup = await api('POST', BASE + '/api/campaigns/' + SEEDED_ID + '/duplicate', {
    id: 'brief-drive-copy',
    name: 'Brief drive copy'
  })
  check(
    'a copy of a seeded campaign was made for the removal checks',
    dup.status === 201 || dup.status === 200,
    String(dup.status)
  )
  made.push('brief-drive-copy')
  const copyId = 'brief-drive-copy'
  let m = (await api('GET', BASE + '/api/campaigns/' + copyId + '/matrix')).json
  if (m.cells.filter((c) => c.exists).length === 0) {
    await api('POST', BASE + '/api/campaigns/' + copyId + '/documents/build', { mode: 'missing' })
    m = (await api('GET', BASE + '/api/campaigns/' + copyId + '/matrix')).json
  }
  await api('POST', BASE + '/api/campaigns/' + copyId + '/review', {})
  m = (await api('GET', BASE + '/api/campaigns/' + copyId + '/matrix')).json
  const first = m.products[0].id
  const mine2 = m.cells.filter((c) => c.productId === first && c.exists)
  for (const c of mine2.slice(0, 2))
    await api('POST', BASE + '/api/campaigns/' + copyId + '/documents/' + c.key + '/approval', { revision: c.revision })
  m = (await api('GET', BASE + '/api/campaigns/' + copyId + '/matrix')).json
  const wantCreatives = m.cells.filter((c) => c.productId === first && c.exists).length
  const wantApprovals = m.cells.filter((c) => c.productId === first && c.exists && c.approved).length
  await openBrief(copyId)
  await part('products').click()
  await viewport(1440, 900)
  const firstCard = page.locator('.bf-product').first()
  check(
    '"Remove product" is not on the card: it sits behind the card\'s menu',
    (await page.getByRole('button', { name: 'Remove product' }).count()) === 0
  )
  await firstCard.getByRole('button', { name: /^More for/ }).click()
  const rem = page.getByRole('menuitem', { name: 'Remove product' })
  check(
    'the menu holds it, last and in the danger tone',
    (await rem.count()) === 1 && (await page.locator('.mm-danger').count()) === 1
  )
  await rem.click()
  await page.waitForSelector('dialog[open] .cs')
  const sheet = await page.locator('dialog[open]').innerText()
  const sheetWords = sheet.replace(/\s+/g, ' ')
  check(
    'the sheet states how many creatives and approvals leave with it, and says nothing it cannot keep to',
    sheetWords.includes('Creatives ' + wantCreatives) &&
      sheetWords.includes('Approvals ' + wantApprovals) &&
      sheetWords.includes('Its creatives and approvals leave the campaign.') &&
      !/deleted|brought back|lost/i.test(sheetWords) &&
      wantCreatives > 0,
    sheetWords.slice(0, 220) + ' wanted ' + wantCreatives + '/' + wantApprovals
  )
  check(
    'its safe answer has the focus and is called "Keep it"',
    (await page.evaluate(() => document.activeElement?.textContent)) === 'Keep it'
  )
  await shot('08-remove-sheet-1440')
  await page.keyboard.press('Escape')
  await settle(300)
  check(
    'Escape keeps the product: nothing was removed or saved',
    (await page.locator('.bf-product').count()) === 2 &&
      (await view(copyId)).campaign.brief.products.length === 2 &&
      (await api('GET', BASE + '/api/campaigns/' + copyId + '/matrix')).json.cells.filter((c) => c.exists).length ===
        m.cells.filter((c) => c.exists).length
  )
  await firstCard.getByRole('button', { name: /^More for/ }).focus()
  await page.keyboard.press('Enter')
  await page.keyboard.press('Enter')
  await page.waitForSelector('dialog[open] .cs')
  check(
    'the menu and the sheet work from the keyboard alone',
    /Remove "/.test(await page.locator('dialog[open] h3').innerText())
  )
  await page.getByRole('button', { name: 'Remove product' }).click()
  await saved()
  await settle(500)
  const after = await view(copyId)
  const mAfter = (await api('GET', BASE + '/api/campaigns/' + copyId + '/matrix')).json
  check(
    "confirming removes the product and its creatives leave the campaign's matrix",
    after.campaign.brief.products.length === 1 && mAfter.cells.every((c) => c.productId !== first || !c.exists),
    JSON.stringify({
      products: after.campaign.brief.products.length,
      left: mAfter.cells.filter((c) => c.productId === first && c.exists).length
    })
  )
  await shot('09-after-remove-1440')

  // ---------------------------------------------------------------- leaving with an edit waiting saves it first
  await openBrief(mine)
  await part('copy')
    .click()
    .catch(() => {})
  if (!(await expanded('copy'))) await part('copy').click()
  await page.locator('#bf-headline').fill('Saved on leaving')
  await page.locator('.bf-brandrow').click()
  await page.waitForURL(/\/brands\//)
  await settle(1500)
  check(
    'an edit still waiting when the person leaves is saved',
    (await view(mine)).campaign.brief.message === 'Saved on leaving'
  )

  // ---------------------------------------------------------------- keyboard
  await openBrief(mine)
  await part('copy').focus()
  await page.keyboard.press('Enter')
  await settle(300)
  const closedByKey = !(await expanded('copy'))
  await page.keyboard.press('Space')
  await settle(300)
  check(
    'a part opens and closes from the keyboard, and shows its focus',
    closedByKey &&
      (await expanded('copy')) &&
      (await part('copy').evaluate((b) => getComputedStyle(b).boxShadow)) !== 'none'
  )

  // ---------------------------------------------------------------- the status keeps its place while the person types (narrowest column)
  await page.evaluate(() => localStorage.setItem('proofset.brief.width', '320'))
  await viewport(1440, 900)
  await openBrief(mine)
  if (!(await expanded('copy'))) await part('copy').click()
  await settle(400)
  const geometry = () =>
    page.evaluate(() => ({
      form: document.querySelector('.bf').getBoundingClientRect().top,
      status: document.querySelector('.cp-save').getBoundingClientRect().toJSON(),
      title: document.querySelector('.cp-brief h1').getBoundingClientRect().toJSON(),
      col: document.querySelector('.cp-brief').getBoundingClientRect().width,
      clipped: document.querySelector('.cp-save').scrollWidth > document.querySelector('.cp-save').clientWidth + 1
    }))
  const g0 = await geometry()
  await page.locator('#bf-headline').fill('Golden mornings, again')
  const g1 = await geometry()
  const word1 = await saveWord()
  await shot('13-status-dirty-320')
  await saved()
  const g2 = await geometry()
  check(
    'at the narrowest column (' +
      Math.round(g0.col) +
      ' px) the form does not move when the status changes from saved to unsaved and back',
    g0.form === g1.form &&
      g1.form === g2.form &&
      g0.status.height === g1.status.height &&
      g1.status.height === g2.status.height,
    JSON.stringify([g0.form, g1.form, g2.form, g0.status.height, g1.status.height])
  )
  check(
    'the status stays on one line under the title, never clipped, in the same place',
    word1 === 'Changes not saved yet' &&
      g1.status.top === g0.status.top &&
      g1.status.left === g0.status.left &&
      g1.status.top >= g1.title.bottom - 1 &&
      !g1.clipped &&
      g0.title.top === g1.title.top,
    word1 + ' ' + JSON.stringify([g0.status.top, g1.status.top, g1.title.bottom])
  )
  await page.evaluate(() => localStorage.removeItem('proofset.brief.width'))
  await viewport(2320, 1290)

  // ---------------------------------------------------------------- words the brand kit prohibits: a warning, not help
  await openBrief(mine)
  if (!(await expanded('copy'))) await part('copy').click()
  await settle(400)
  const mineKit = (await view(mine)).campaign.brandId
  const kitWords = (await api('GET', BASE + '/api/brands')).json.find((b) => b.id === mineKit).brand.prohibitedWords
  check(
    '(setup) the brand kit prohibits "guaranteed" and "free"',
    kitWords.includes('guaranteed') && kitWords.includes('free'),
    JSON.stringify(kitWords)
  )
  await page.locator('#bf-headline').fill('Guaranteed calm, free tonight')
  await settle(200)
  const avoid = await page.evaluate(() => {
    const line = document.querySelector('#bf-headline-note')
    const box = document.querySelector('#bf-headline')
    const dot = document.querySelector('.bf-part-copy .bf-dot')
    return {
      text: line?.textContent,
      icon: !!line?.querySelector('svg'),
      color: line ? getComputedStyle(line.querySelector('.bf-avoid')).color : '',
      border: getComputedStyle(box).borderColor,
      warnColor: getComputedStyle(document.documentElement).getPropertyValue('--warn').trim(),
      field: box.closest('.field').className,
      dot: dot?.className,
      dotLabel: dot?.getAttribute('aria-label'),
      summary: document.querySelector('.bf-part-copy .lrow-value')?.textContent,
      red: document.querySelectorAll('.field-error, .hint-error, .bf-dot:not(.bf-dot-warn)').length,
      bandLead: document.querySelector('.guide')?.textContent ?? ''
    }
  })
  const rgbOfWarn = await page.evaluate(() => {
    const s = document.createElement('i')
    s.style.color = 'var(--warn)'
    document.body.appendChild(s)
    const c = getComputedStyle(s).color
    s.remove()
    return c
  })
  check(
    'a headline with prohibited words says "Words to avoid: guaranteed, free" under the field',
    avoid.text === 'Words to avoid: guaranteed, free',
    String(avoid.text)
  )
  check(
    'the line is a warning: the warning icon and the amber of the stand-in badge, not grey help',
    avoid.icon && avoid.color === rgbOfWarn,
    avoid.color + ' vs ' + rgbOfWarn
  )
  check(
    'the field itself is marked: an amber border (never red)',
    avoid.border === rgbOfWarn && /field-warn/.test(avoid.field) && avoid.red === 0,
    avoid.border + ' ' + avoid.field
  )
  check(
    'the Copy part is marked too: an amber dot named "Words to avoid", and its summary says so',
    /bf-dot-warn/.test(avoid.dot ?? '') && avoid.dotLabel === 'Words to avoid' && avoid.summary === 'Words to avoid',
    JSON.stringify([avoid.dot, avoid.dotLabel, avoid.summary])
  )
  await saved()
  check(
    'it is advice, not a refusal: the brief still saves, with those words',
    (await view(mine)).campaign.brief.message === 'Guaranteed calm, free tonight' &&
      (await saveWord()) === 'All changes saved'
  )
  await shot('14-words-to-avoid-2320')
  await part('copy').click()
  await settle(400)
  check(
    'with the part closed the row still shows the mark and the words',
    (await part('copy').locator('.bf-dot-warn').count()) === 1 &&
      (await part('copy').locator('.lrow-value').textContent()) === 'Words to avoid'
  )
  await part('copy').click()
  await page.locator('#bf-headline').fill('Calm tonight')
  await settle(200)
  check(
    'reworded, the line, the amber box and the dot all go, and the summary is the headline again',
    (await page.locator('#bf-headline-note').count()) === 0 &&
      (await page.locator('.field-warn').count()) === 0 &&
      (await page.locator('.bf-part-copy .bf-dot').count()) === 0 &&
      (await part('copy').locator('.lrow-value').textContent()) === 'Calm tonight'
  )
  await saved()

  // ---------------------------------------------------------------- a save that took approvals away says so afterwards, in the studio's own numbers
  {
    const ID2 = 'brief-drive-copy-2'
    const dup2 = await api('POST', BASE + '/api/campaigns/' + SEEDED_ID + '/duplicate', {
      id: ID2,
      name: 'Brief drive copy 2'
    })
    made.push(ID2)
    check(
      '(setup) a second copy of a seeded campaign, for the approvals',
      dup2.status === 201 || dup2.status === 200,
      String(dup2.status)
    )
    await api('POST', BASE + '/api/campaigns/' + ID2 + '/review', {})
    const m2 = (await api('GET', BASE + '/api/campaigns/' + ID2 + '/matrix')).json
    let n2 = 0
    for (const c of m2.cells.filter((c) => c.exists && c.worst !== 'blocking')) {
      if (n2 >= 6) break
      const r = await api('POST', BASE + '/api/campaigns/' + ID2 + '/documents/' + c.key + '/approval', {
        revision: c.revision
      })
      if (r.status === 200 || r.status === 201) n2++
    }
    const approvedBefore = (await view(ID2)).counts.approved
    check('(setup) some creatives are approved', approvedBefore > 0, String(approvedBefore))
    await openBrief(ID2)
    if (!(await expanded('copy'))) await part('copy').click()
    await settle(400)
    check('no toast stands before the edit', (await page.locator('.toast').count()) === 0)
    await page.locator('#bf-headline').fill((await page.locator('#bf-headline').inputValue()) + ' now')
    await saved()
    const approvedAfter = (await view(ID2)).counts.approved
    await page.waitForSelector('.toast', { timeout: 5000 }).catch(() => {})
    const toastText = (
      (await page
        .locator('.toast')
        .first()
        .textContent()
        .catch(() => '')) ?? ''
    ).trim()
    const lost = approvedBefore - approvedAfter
    check(
      'the studio dropped approvals with that save (its own counts, before and after)',
      lost > 0,
      approvedBefore + ' to ' + approvedAfter
    )
    check(
      'a toast says "' + lost + ' approvals reset": the studio\'s own difference, no number of ours',
      toastText === lost + (lost === 1 ? ' approval reset' : ' approvals reset'),
      toastText
    )
    await shot('15-approvals-reset-1440')
    await page
      .waitForFunction(() => document.querySelectorAll('.toast').length === 0, null, { timeout: 9000 })
      .catch(() => {})
    await page.locator('#bf-headline').fill((await page.locator('#bf-headline').inputValue()) + '!')
    await saved()
    await settle(600)
    check(
      'a save that takes nothing away says nothing',
      (await page.locator('.toast').count()) === 0,
      String(await page.locator('.toast').count())
    )
  }

  // ---------------------------------------------------------------- the import dialog
  await page.goto(BASE + '/campaigns')
  await page.waitForSelector('input[type=file]', { state: 'attached' })
  const brief = (await api('GET', BASE + '/api/campaigns/' + SEEDED_ID + '/brief.json')).json
  const bad = { ...brief, campaignId: 'brief-drive-import', message: '', products: [brief.products[0]] }
  await page
    .locator('input[type=file]')
    .setInputFiles({ name: 'brief.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(bad)) })
  await page.waitForSelector('dialog[open]')
  const imp = page.locator('dialog[open]')
  check(
    "the import dialog's brand menu starts unchosen",
    (await imp.locator('select').inputValue()) === '' && /Choose a brand kit/.test(await imp.innerText())
  )
  check(
    'and Import is unavailable until one is chosen',
    await imp.getByRole('button', { name: 'Import the brief' }).isDisabled()
  )
  check(
    'the file name is set in the body face, not a code face',
    (await imp.locator('.imp-file').evaluate((e) => getComputedStyle(e).fontFamily)).includes('Instrument')
  )
  await imp.locator('select').selectOption({ label: 'Larkwell' })
  check('choosing a kit makes it available', await imp.getByRole('button', { name: 'Import the brief' }).isEnabled())
  await imp.getByRole('button', { name: 'Import the brief' }).click()
  await settle(900)
  const impText = (await imp.innerText()).replace(/\s+/g, ' ')
  check(
    "a brief with problems lists them in words, not the pipeline's sentences",
    /Add a headline\./.test(impText) &&
      /Add at least two products\./.test(impText) &&
      !/must not be blank|but is ""|are required/.test(impText),
    impText.slice(0, 300)
  )
  check(
    'each line says what it concerns: "Headline: Add a headline." and "Products: Add at least two products."',
    /Headline: Add a headline\./.test(impText) && /Products: Add at least two products\./.test(impText),
    impText.slice(0, 300)
  )
  check('and nothing was imported', (await api('GET', BASE + '/api/campaigns/brief-drive-import')).status === 404)
  await shot('10-import-2320')
  await page.keyboard.press('Escape')
  // two products with no description: two lines, each naming its product
  const twoBlank = {
    ...brief,
    campaignId: 'brief-drive-import',
    products: brief.products.slice(0, 2).map((p) => ({ ...p, description: '' }))
  }
  await page
    .locator('input[type=file]')
    .setInputFiles({ name: 'two.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(twoBlank)) })
  await page.waitForSelector('dialog[open]')
  await imp.locator('select').selectOption({ label: 'Larkwell' })
  await imp.getByRole('button', { name: 'Import the brief' }).click()
  await settle(900)
  const impLines = await imp.locator('.problem-list li').allTextContents()
  check(
    'two products with no description are two lines, each naming its product',
    impLines.includes('Product 1: Add a description.') && impLines.includes('Product 2: Add a description.'),
    impLines.join(' | ')
  )
  await page.keyboard.press('Escape')

  // ---------------------------------------------------------------- widths
  for (const [w, h] of [
    [1440, 900],
    [2320, 1290]
  ]) {
    await viewport(w, h)
    await openBrief(SEEDED_ID)
    for (const k of ['campaign', 'products', 'template']) if (!(await expanded(k))) await part(k).click()
    await settle(500)
    const over = await page.evaluate(() => {
      const c = document.querySelector('.cp-brief')
      const box = c.getBoundingClientRect()
      const wide = [...c.querySelectorAll('*')].filter(
        (e) =>
          e.getBoundingClientRect().right > box.right + 1 &&
          e.getBoundingClientRect().width > 0 &&
          !e.closest('[inert]') &&
          getComputedStyle(e).visibility !== 'hidden'
      ).length
      return { scroll: c.scrollWidth - c.clientWidth, wide }
    })
    check(
      'at ' + w + 'x' + h + ' nothing in the brief reaches past its column or scrolls sideways',
      over.scroll <= 0 && over.wide === 0,
      JSON.stringify(over)
    )
    await shot('11-brief-open-' + w)
    // a campaign with creatives keeps the width it always had; one with none opens wider; a width the person dragged is kept as it is
    const usual = await page.locator('.cp-brief').evaluate((e) => e.getBoundingClientRect().width)
    const wantUsual = Math.min(450, Math.max(360, Math.round(w * 0.28)))
    const wantEarly = Math.min(640, Math.max(360, Math.round(w * 0.42)))
    await openBrief(mine)
    const early = await page.locator('.cp-brief').evaluate((e) => e.getBoundingClientRect().width)
    check(
      'at ' +
        w +
        ' a campaign with creatives keeps its ' +
        wantUsual +
        ' px brief and one with none opens at ' +
        wantEarly,
      Math.abs(usual - wantUsual) <= 1 && Math.abs(early - wantEarly) <= 1,
      usual + ' / ' + early
    )
    await shot('12-brief-draft-' + w)
    // each layout has its own key (ruling W1.9): the width dragged for a campaign with creatives is not touched by the draft's, and the reverse
    const widthOf = () => page.locator('.cp-brief').evaluate((e) => e.getBoundingClientRect().width)
    await page.evaluate(() => localStorage.setItem('proofset.brief.width', '520'))
    await openBrief(SEEDED_ID)
    const dragged = await widthOf()
    await openBrief(mine)
    const draggedEarly = await widthOf()
    check(
      'at ' +
        w +
        ' a width dragged for a campaign with creatives is kept there and leaves the draft at its wider default',
      Math.abs(dragged - 520) <= 1 && Math.abs(draggedEarly - wantEarly) <= 1,
      dragged + ' / ' + draggedEarly + ', wanted 520 / ' + wantEarly
    )
    await page.evaluate(() => localStorage.setItem('proofset.brief.width.early', '500'))
    await openBrief(mine)
    const earlyKept = await widthOf()
    await openBrief(SEEDED_ID)
    const withKept = await widthOf()
    await page.evaluate(() => {
      localStorage.removeItem('proofset.brief.width')
      localStorage.removeItem('proofset.brief.width.early')
    })
    check(
      'at ' + w + ' a width dragged for the draft is kept there and the campaign with creatives stays at its own',
      Math.abs(earlyKept - 500) <= 1 && Math.abs(withKept - 520) <= 1,
      earlyKept + ' / ' + withKept + ', wanted 500 / 520'
    )
  }
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    String(e?.stack ?? e)
      .split('\n')
      .slice(0, 4)
      .join(' | ')
  )
  try {
    await shot('failure')
  } catch {
    /* the page is gone */
  }
} finally {
  for (const id of made) await api('DELETE', BASE + '/api/campaigns/' + id)
  await browser.close()
}
process.exit(await finish(pageErrors))
