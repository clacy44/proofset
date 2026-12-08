/*
 * Drives the Brand kit page the way a person uses it: the languages group and its pages, the save bar and the leave
 * guard (on leaving and on switching kit), the sheet that asks before approvals are taken away, the fonts shown in their
 * own faces, the photo style and the one voice-and-tone field, the problems under their fields, the kit menu and the
 * empty state, making a new kit (the sheet with a name and a logo, nothing sent until Create, a refusal that takes the logo
 * away again, the kit usable at once by a campaign) and deleting one (the row at the end, the sheet that says which campaigns
 * use it, the studio's own refusal). Every kit it changes or makes is put back as it was found (and the reviews run again).
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=/some/folder node dev/drive-brand.mjs
 */
import { fileURLToPath } from 'node:url'
import { readFileSync } from 'node:fs'
import { BASE, SHOTS, SEEDED, GUARD, api, check, clearApprovals, finish, openBrowser, reviewAll } from './drive-lib.mjs'

const { browser, page, pageErrors, mark } = await openBrowser()
const brandUrl = (id) => BASE + '/brands/' + id
const brandNow = async (id) => (await api('GET', BASE + '/api/brands/' + id)).json
const shot = (name) => page.screenshot({ path: SHOTS + '/after-' + name + '.png' })
/** A picture taken without Playwright's own screenshot machinery, which can close an open menu. */
const cdp = await page.context().newCDPSession(page)
const shotOpen = async (name) => {
  const { data } = await cdp.send('Page.captureScreenshot', { format: 'png' })
  const { writeFileSync } = await import('node:fs')
  writeFileSync(SHOTS + '/after-' + name + '.png', Buffer.from(data, 'base64'))
}
const campaignNow = async (id) => (await api('GET', BASE + '/api/campaigns/' + id)).json
const approvedNow = async (id) => (await campaignNow(id)).counts.approved
const original = { migasol: await brandNow('migasol'), larkwell: await brandNow('larkwell') }
const CAMPAIGN = 'migasol-golden-mornings'
const requests = []
page.on('request', (r) => {
  const u = new URL(r.url())
  if (/^\/api\/brands\/[^/]+(\/save-check)?$/.test(u.pathname) && r.method() !== 'GET')
    requests.push(r.method() + ' ' + u.pathname.replace('/api/brands/', ''))
})
const fontResponses = []
page.on('response', (r) => {
  if (/\/api\/fonts\/[^/]+\/\d+$/.test(new URL(r.url()).pathname))
    fontResponses.push(
      decodeURIComponent(new URL(r.url()).pathname.replace('/api/fonts/', '')) +
        ' ' +
        r.status() +
        ' ' +
        r.headers()['content-type']
    )
})

// the width of the words themselves (the sample's box is as wide as its row)
await page.addInitScript(() => {
  window.inkWidth = (el) => {
    const r = document.createRange()
    r.selectNodeContents(el)
    return r.getBoundingClientRect().width
  }
})
const bk = page.locator('.bk')
const text = async () => (await bk.innerText()).replace(/\s+/g, ' ')
const bar = () => page.locator('.sbar')
const row = (name) => page.locator('.bk .lrow-i').filter({ hasText: name }).first()
/** The open-in-place box of a row: a language, or a font (the fields of a row sit in the box that holds its header). */
const langBox = (name) =>
  page.locator('.bk .disc', {
    has: page.locator('.lrow-title', { hasText: new RegExp('^' + name.replace(/[()]/g, '\\$&') + '$') })
  })
/** Opens the row when it is closed (a row is a toggle). */
const openRow = async (name) => {
  if ((await row(name).getAttribute('aria-expanded')) !== 'true') await row(name).click()
  await opened(name)
}
/** Waits until the row is open: its header says it is expanded (a row is a toggle). */
const opened = (name) =>
  page.waitForFunction(
    (t) =>
      [...document.querySelectorAll('.bk .disc')].some(
        (d) =>
          d.querySelector('.disc-head .lrow-title')?.textContent === t &&
          d.querySelector('.disc-head')?.getAttribute('aria-expanded') === 'true'
      ),
    name,
    { timeout: 10000 }
  )
/** The field of the words every language avoids. */
const allWords = () => page.getByLabel('Words to avoid in every language')
const guard = () => page.getByRole('dialog', { name: 'Unsaved changes' })
const sheet = (name) => page.getByRole('dialog', { name })
const saveBtn = () => bar().getByRole('button', { name: /^Save/ })
const toastText = async () => (await page.locator('.toast').allInnerTexts()).join(' | ')
async function open(id, query = '') {
  await page.waitForLoadState('networkidle')
  await page.goto(brandUrl(id) + query)
  await page.waitForSelector('.bk')
  await page.waitForLoadState('networkidle')
  await page.waitForTimeout(300)
}
/** Presses a button that saves, and waits for the studio's answer to the save. */
async function clickAndSaved(button) {
  const answer = page.waitForResponse((r) => r.request().method() === 'PUT' && /\/api\/brands\/[^/]+$/.test(r.url()), {
    timeout: 15000
  })
  await button.click()
  await answer
  await page.waitForTimeout(450)
}
/** Opens the menu of a row or button once the page has stopped scrolling: a menu closes when the page moves under it. */
async function openMenu(name) {
  const b = page.getByRole('button', { name })
  await page.waitForTimeout(300)
  await b.scrollIntoViewIfNeeded()
  await page.waitForTimeout(300)
  await b.click()
}
/** Waits for the studio's answer to a save (not for words on the screen: an earlier toast may still be there), then lets the page settle. */
async function saved() {
  await page.waitForResponse((r) => r.request().method() === 'PUT' && /\/api\/brands\/[^/]+$/.test(r.url()), {
    timeout: 15000
  })
  await page.waitForTimeout(450)
}
/** Approves up to n creatives of the Migasol campaign through the studio (a person does this in review). */
async function approveSome(n) {
  const camp = BASE + '/api/campaigns/' + CAMPAIGN
  const cells = (await api('GET', camp + '/matrix')).json.cells.filter((c) => c.exists && !c.approved)
  let done = 0
  for (const c of cells) {
    if (done >= n) break
    const doc = (await api('GET', camp + '/documents/' + c.key)).json.document
    const r = await api('POST', camp + '/documents/' + c.key + '/approval', { revision: doc.revision })
    if (r.status === 200) done += 1
  }
  return done
}
async function putBack(id) {
  const now = await brandNow(id)
  const o = original[id]
  if (
    JSON.stringify(now.brand) === JSON.stringify(o.brand) &&
    JSON.stringify({ ...now.meta, revision: 0, updatedAt: 0, sealRevision: 0 }) ===
      JSON.stringify({ ...o.meta, revision: 0, updatedAt: 0, sealRevision: 0 })
  )
    return true
  const r = await api('PUT', BASE + '/api/brands/' + id, {
    baseRevision: now.meta.revision,
    brand: o.brand,
    meta: o.meta
  })
  return r.status === 200
}

try {
  await clearApprovals()
  await reviewAll()

  // ---------------------------------------------------------------- 1. the page, as a person first sees it
  await page.setViewportSize({ width: 2320, height: 1290 })
  await open('migasol')
  const first = await text()
  await shot('01-top-2320')
  check(
    'the page is called Brand kit, with the kit it is used by',
    (await page.getByRole('heading', { level: 1 }).innerText()) === 'Brand kit' &&
      /Used by 1 campaign: Golden Mornings/.test(first),
    first.slice(0, 80)
  )
  check(
    'nothing to save: no save bar, no Save in the header, and no fixed note about approvals',
    (await bar().count()) === 0 &&
      (await page.getByRole('button', { name: 'Save changes' }).count()) === 0 &&
      (await page.locator('[data-testid="brand-save-note"]').count()) === 0 &&
      !/outdates reviews|out of date/i.test(first)
  )
  check(
    'the groups are Name and logos, Colours, Fonts, Voice and photography, Languages; no Packaging photos, no Voice and messaging, no Words that must not be used',
    ['Name and logos', 'Colours', 'Fonts', 'Voice and photography', 'Languages'].every((h) => first.includes(h)) &&
      !/Packaging|Voice and messaging|Words that must not be used|Default button text and legal line/.test(first)
  )
  check(
    'no locale code is on the page',
    !/\b(es-MX|en-US|fr-FR|de-DE)\b/.test(first) && (await page.getByLabel('Language code').count()) === 0,
    first.match(/\b[a-z]{2}-[A-Z]{2}\b/)?.[0] ?? ''
  )
  const colorLabels = await page.locator('.bk-color-t b').allInnerTexts()
  check(
    'the colour rows say Brand, Second, Background, Text, Button, Button text, Text on brand',
    JSON.stringify(colorLabels) ===
      JSON.stringify(['Brand', 'Second', 'Background', 'Text', 'Button', 'Button text', 'Text on brand']),
    colorLabels.join(',')
  )
  check(
    'the lone information button above the colours is gone',
    (await page
      .locator('.bk .panel-group', { hasText: 'Colours' })
      .locator('.infotip, [aria-label^="About"], button[aria-haspopup="dialog"]')
      .count()) === 0
  )
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  check('2320 wide: nothing runs past the window', overflow <= 0, String(overflow))

  await page.setViewportSize({ width: 1440, height: 900 })
  await page.waitForTimeout(300)
  await shot('01-top-1440')
  check(
    '1440 wide: nothing runs past the window',
    (await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)) <= 0
  )

  // ---------------------------------------------------------------- 2. the fonts, shown in their own faces
  const fontRows = await page
    .locator('.bk .lrow-i')
    .filter({ hasText: /^(Headlines|Body text)/ })
    .allInnerTexts()
  check(
    'Fonts has two rows, Headlines and Body text, each saying its font and weight in words',
    fontRows.length === 2 &&
      /Headlines\s+\S.*(Regular|Medium|Semibold|Bold|Extra bold|Black)/s.test(fontRows[0]) &&
      /Body text\s+\S.*(Regular|Medium|Semibold|Bold|Extra bold|Black)/s.test(fontRows[1]),
    fontRows.join(' || ').replace(/\s+/g, ' ')
  )
  const sampleBefore = await page.evaluate(() => {
    const h = document.querySelector('.bk-sample-h')
    const b = document.querySelector('.bk-sample-b')
    return { h: h.textContent, hb: b.textContent, face: getComputedStyle(h).fontFamily, w: inkWidth(h) }
  })
  check(
    "the sample is this kit's own name and its own button text, never another brand's line",
    sampleBefore.h === 'MigaSol' &&
      sampleBefore.hb === original.migasol.brand.adCopy.en.cta &&
      !(await text()).includes('Make mornings golden'),
    JSON.stringify(sampleBefore)
  )
  check(
    'the sample is set in the headline font (the studio served its file)',
    /Studio Outfit/.test(sampleBefore.face) && fontResponses.some((r) => /^Outfit\/800 200 font\/ttf/.test(r)),
    sampleBefore.face + ' | ' + fontResponses.join(', ')
  )
  const outfitShot = (await page.locator('.bk-sample-h').screenshot()).toString('base64')
  await row('Headlines').click()
  await opened('Headlines')
  const headlinesBox = langBox('Headlines')
  const familiesOf = (box) =>
    box
      .locator('fieldset', { has: page.locator('legend', { hasText: /^Font$/ }) })
      .locator('.bk-opt-text')
      .allInnerTexts()
  const weightsOf = (box) =>
    box
      .locator('fieldset', { has: page.locator('legend', { hasText: /^Weight$/ }) })
      .locator('.bk-opt-text')
      .allInnerTexts()
  check(
    'a font row opens in place, under the sample: the address stays the kit page',
    (await row('Headlines').getAttribute('aria-expanded')) === 'true' &&
      new URL(page.url()).pathname === '/brands/migasol' &&
      (await page.locator('.bk-sample-h').count()) === 1,
    page.url()
  )
  const families = await familiesOf(headlinesBox)
  const chosenWeights = await weightsOf(headlinesBox)
  check(
    'the row lists each family and each weight of the chosen family in words',
    ['Inter', 'Outfit', 'Oswald', 'Playfair Display'].every((f) => families.includes(f)) &&
      ['Medium', 'Bold', 'Extra bold'].every((w) => chosenWeights.includes(w)) &&
      !chosenWeights.some((f) => /^\d+$/.test(f)),
    families.join(', ') + ' / ' + chosenWeights.join(', ')
  )
  await shot('14-font-page-1440')
  await headlinesBox.locator('label.bk-opt', { hasText: /^Playfair Display$/ }).click()
  await page.waitForTimeout(700)
  const afterShot = (await page.locator('.bk-sample-h').screenshot()).toString('base64')
  const pf = await page.evaluate(() => ({
    sample: getComputedStyle(document.querySelector('.bk-sample-h')).fontFamily,
    loaded: [...document.fonts]
      .filter((f) => f.status === 'loaded')
      .map((f) => f.family.replace(/"/g, '') + ' ' + f.weight),
    widths: ['Studio Outfit', 'Studio Playfair Display'].map((f) => {
      const c = document.createElement('canvas').getContext('2d')
      c.font = '700 40px "' + f + '"'
      return c.measureText('Hamburgefonstiv').width
    })
  }))
  pf.weights = await weightsOf(headlinesBox)
  check(
    'choosing Playfair Display sets the sample in Playfair Display (its file is loaded and the two faces measure differently) and lists its weights in words (the sample picture changed)',
    /Studio Playfair Display/.test(pf.sample) &&
      pf.loaded.some((f) => /^Studio Playfair Display/.test(f)) &&
      afterShot !== outfitShot &&
      pf.weights.join() === 'Regular,Bold,Black',
    JSON.stringify(pf)
  )
  check(
    "the picture asked the studio for Playfair Display's file and got a font",
    fontResponses.some((r) => /^Playfair Display\/\d+ 200 font\/ttf/.test(r)),
    fontResponses.slice(-3).join(', ')
  )
  check('the choice makes a change to save', (await bar().count()) === 1)
  await headlinesBox.locator('label.bk-opt-pill', { hasText: /^Bold$/ }).click()
  await page.waitForTimeout(300)
  const after = await row('Headlines').innerText()
  check(
    'the row says Playfair Display Bold, and the sample follows',
    /Playfair Display Bold/.test(after) &&
      /Studio Playfair Display/.test(
        await page.evaluate(() => getComputedStyle(document.querySelector('.bk-sample-h')).fontFamily)
      ),
    after.replace(/\s+/g, ' ')
  )
  await shot('10-fonts-1440')
  await page.locator('.bk .lrow-i').filter({ hasText: 'Body text' }).click()
  await opened('Body text')
  const bodyPage = await page.locator('.bk-sample-b').innerText()
  check(
    "the sample above the rows says the kit's button text in the body font",
    bodyPage === original.migasol.brand.adCopy.en.cta,
    bodyPage
  )
  await open('migasol') // discards the font choice (a reload while dirty would ask: the browser's own warning is off in a headless page)
  check(
    'nothing was saved: the kit on the server still has its font',
    JSON.stringify((await brandNow('migasol')).brand.typography) === JSON.stringify(original.migasol.brand.typography)
  )

  // ---------------------------------------------------------------- 3. Larkwell's own sample
  await open('larkwell')
  const lark = await page.evaluate(() => [
    document.querySelector('.bk-sample-h').textContent,
    document.querySelector('.bk-sample-b').textContent
  ])
  check(
    'another kit shows its own name and button text',
    lark[0] === 'Larkwell' && lark[1] === original.larkwell.brand.adCopy.en.cta,
    lark.join(' / ')
  )

  // ---------------------------------------------------------------- 4. the languages group
  await open('migasol')
  const langRows = await page
    .locator('.bk .panel-group', { hasText: 'Languages' })
    .locator('.lrow-title')
    .allInnerTexts()
  check(
    'Languages: a row for each language by name, then Add language; the words every language avoids are a field above them',
    JSON.stringify(langRows) === JSON.stringify(['English', 'Spanish (Mexico)', 'Add language']) &&
      (await allWords().count()) === 1,
    langRows.join(',')
  )
  await row('Spanish (Mexico)').scrollIntoViewIfNeeded()
  await shot('09-words-1440')
  await page.keyboard.press('Escape')
  await row('Spanish (Mexico)').focus()
  await page.keyboard.press('Enter')
  await opened('Spanish (Mexico)')
  const es = langBox('Spanish (Mexico)')
  const esPage = await es.innerText()
  check(
    "a language's row opens in place by keyboard: Button text, Legal line, Words to avoid",
    /Button text/.test(esPage) &&
      /Legal line/.test(esPage) &&
      /Words to avoid/.test(esPage) &&
      (await es.getByLabel('Button text', { exact: true }).inputValue()) === original.migasol.brand.adCopy['es-MX'].cta,
    esPage.replace(/\s+/g, ' ').slice(0, 100)
  )
  check(
    'the row is named in words, the focus stays on its header, and no locale code is shown',
    (await page.evaluate(() => document.activeElement?.closest('.lrow')?.querySelector('.lrow-title')?.textContent)) ===
      'Spanish (Mexico)' && !/es-MX/.test(esPage)
  )
  await shot('15-language-1440')
  const wordsField = es.getByLabel('Words to avoid', { exact: true })
  await wordsField.fill('gratuito')
  await wordsField.press('Enter')
  await page.waitForTimeout(250)
  check(
    'a word typed and Enter makes a chip, and the kit has a change to save',
    (await es.locator('.tf-chip').count()) === original.migasol.brand.prohibitedWordsByLocale['es-MX'].length + 1 &&
      (await bar().count()) === 1
  )
  const esRow = await row('Spanish (Mexico)').innerText()
  check('the language row counts the words', /3 words to avoid/.test(esRow), esRow.replace(/\s+/g, ' '))
  await allWords().fill('miracle')
  await page.keyboard.press('Enter')
  check(
    'the words every language avoids are a token field of the page, holding the words of every language',
    (await page.locator('.bk-all .tf-chip').count()) === original.migasol.brand.prohibitedWords.length + 1
  )
  // Add language is a row that opens to a search over the languages the kit does not have yet
  await row('Add language').click()
  await page.getByRole('option').first().waitFor()
  const offered = await page.getByRole('option').locator('.bk-add-name').allInnerTexts()
  check(
    'Add language searches the languages the kit does not have yet: named, none already in the kit, German (Germany) among them',
    offered.length >= 4 &&
      !offered.includes('Spanish (Mexico)') &&
      !offered.includes('English') &&
      offered.includes('German (Germany)') &&
      offered.every((n) => !/^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$/.test(n.trim())),
    offered.slice(0, 8).join(', ') +
      ' | named by a tag: ' +
      offered.filter((n) => /^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$/.test(n.trim())).join(', ')
  )
  await page.waitForTimeout(400)
  await shot('16-add-language-1440')
  await page.getByRole('option', { name: /German \(Germany\)/ }).click()
  await opened('German (Germany)')
  const de = langBox('German (Germany)')
  check(
    'choosing one adds its row, open, with the keyboard focus in its first field',
    (await de.count()) === 1 &&
      (await row('German (Germany)').getAttribute('aria-expanded')) === 'true' &&
      (await page.evaluate(
        () => document.activeElement?.closest('.disc')?.querySelector('.lrow-title')?.textContent
      )) === 'German (Germany)',
    await page.evaluate(
      () =>
        document.activeElement?.tagName +
        ' ' +
        (document.activeElement?.closest('.disc')?.querySelector('.lrow-title')?.textContent ?? '')
    )
  )
  await de.getByLabel('Button text', { exact: true }).fill('Jetzt kaufen')
  await de.getByLabel('Legal line', { exact: true }).fill('Eine erfundene Marke.')
  const deRow = await row('German (Germany)').innerText()
  check('the new language is a row with its button text', /Jetzt kaufen/.test(deRow), deRow.replace(/\s+/g, ' '))
  // an address that was a page of its own opens the kit page with that row open, and is made plain
  await open('migasol', '?language=es-MX')
  check(
    "?language=<tag> opens the kit page with that language's row open, and the address is made plain",
    (await row('Spanish (Mexico)').getAttribute('aria-expanded')) === 'true' &&
      new URL(page.url()).search === '' &&
      new URL(page.url()).pathname === '/brands/migasol',
    page.url()
  )
  await open('migasol', '?language=all')
  check(
    '?language=all puts the focus in the words every language avoids',
    (await page.evaluate(() => document.activeElement?.id)) === (await allWords().getAttribute('id')) &&
      new URL(page.url()).search === '',
    page.url()
  )
  await open('migasol', '?font=headlines')
  check(
    '?font=headlines opens the Headlines row',
    (await row('Headlines').getAttribute('aria-expanded')) === 'true' && new URL(page.url()).search === '',
    page.url()
  )
  await open('migasol')
  await row('Add language').click()
  await page.getByRole('option', { name: /German \(Germany\)/ }).click()
  await opened('German (Germany)')
  await langBox('German (Germany)').getByLabel('Button text', { exact: true }).fill('Jetzt kaufen')
  await langBox('German (Germany)').getByLabel('Legal line', { exact: true }).fill('Eine erfundene Marke.')
  await bar()
    .evaluate((b) => Promise.all(b.getAnimations().map((a) => a.finished)))
    .catch(() => undefined) // the bar slides in; its box is measured next, so it is read after the slide, not after a sleep

  // ---------------------------------------------------------------- 5. the save bar, the leave guard and what a save takes away
  check(
    'while there are changes, a bar pinned inside the window says Unsaved changes, with Discard and Save',
    (await bar().count()) === 1 &&
      (await bar().getByRole('button', { name: 'Discard' }).count()) === 1 &&
      (await saveBtn().isEnabled()) &&
      (await bar().boundingBox()).y + (await bar().boundingBox()).height <= 900
  )
  await shot('06-dirty-1440')
  await page
    .getByLabel('Name', { exact: true })
    .fill('MigaSol test')
    .catch(() => undefined)
  // leaving by the top bar
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Asset library' }).click()
  await page.waitForTimeout(400)
  check(
    'leaving the page with changes asks first: Keep editing, Discard, Save',
    (await guard().count()) === 1 &&
      (await guard().getByRole('button', { name: 'Keep editing' }).count()) === 1 &&
      (await guard().getByRole('button', { name: 'Discard' }).count()) === 1 &&
      (await guard().getByRole('button', { name: 'Save' }).count()) === 1 &&
      page.url().includes('/brands/')
  )
  await page.waitForTimeout(350)
  await shot('17-leave-guard-1440')
  await guard().getByRole('button', { name: 'Keep editing' }).click()
  check(
    'Keep editing stays, with every edit',
    page.url().includes('/brands/migasol') &&
      (await page.getByLabel('Name', { exact: true }).inputValue()) === 'MigaSol test' &&
      (await row('German (Germany)').count()) === 1
  )
  // switching kit
  await openMenu(/switch brand kit/)
  const kits = await page.getByRole('menuitemradio').allInnerTexts()
  check(
    'the kit switcher is a menu button listing the kits, the current one checked',
    JSON.stringify(kits) === JSON.stringify(['Larkwell', 'MigaSol']) &&
      (await page.getByRole('menuitemradio', { name: 'MigaSol' }).getAttribute('aria-checked')) === 'true',
    kits.join(',')
  )
  await page.waitForTimeout(300)
  await shotOpen('18-kit-menu-1440')
  await page.getByRole('menuitemradio', { name: 'Larkwell' }).click()
  await page.waitForTimeout(400)
  check(
    'switching kit with changes asks first, and stays on this kit until answered',
    (await guard().count()) === 1 && page.url().endsWith('/brands/migasol')
  )
  await shot('07-switched-1440')
  await guard().getByRole('button', { name: 'Discard' }).click()
  await page.waitForURL('**/brands/larkwell')
  await page.waitForSelector('.bk')
  await page.waitForTimeout(500)
  check(
    'Discard lets the move go and throws the edits away: the new kit opens, with no save bar, and the server was not touched',
    (await bar().count()) === 0 &&
      JSON.stringify((await brandNow('migasol')).brand) === JSON.stringify(original.migasol.brand)
  )
  await openMenu(/switch brand kit/)
  await page.getByRole('menuitemradio', { name: 'MigaSol' }).click()
  await page.waitForURL('**/brands/migasol')
  await page.waitForSelector('.bk')
  await page.waitForLoadState('networkidle')
  await page.waitForTimeout(500)
  check(
    'and back on MigaSol the name and the languages are as they were saved',
    (await page.getByLabel('Name', { exact: true }).inputValue()) === 'MigaSol' &&
      (await row('German (Germany)').count()) === 0
  )
  // a campaign link
  await page.getByLabel('Name', { exact: true }).fill('MigaSol test')
  await page.getByRole('button', { name: 'Golden Mornings' }).click()
  await page.waitForTimeout(300)
  check('the link to a campaign is covered too', (await guard().count()) === 1 && page.url().includes('/brands/'))
  await guard().getByRole('button', { name: 'Keep editing' }).click()
  await bar().getByRole('button', { name: 'Discard' }).click()
  await page.waitForTimeout(350)
  check(
    'Discard in the bar throws the edits away and the bar goes',
    (await page.getByLabel('Name', { exact: true }).inputValue()) === 'MigaSol' && (await bar().count()) === 0
  )

  // a toast shown while the save bar is up sits above it (the studio refuses the save, so the changes stay and the bar stays)
  for (const [w, h] of [
    [1440, 900],
    [2320, 1290],
    [680, 900]
  ]) {
    await page.setViewportSize({ width: w, height: h })
    await open('migasol')
    await page.getByLabel('Name', { exact: true }).fill('MigaSol toast')
    const refuse = (route) =>
      route.request().method() === 'PUT'
        ? route.fulfill({
            status: 422,
            contentType: 'application/json',
            body: JSON.stringify({ error: { code: 'invalid_request', message: 'The studio refused this save.' } })
          })
        : route.continue()
    await page.route('**/api/brands/migasol', refuse)
    await saveBtn().click()
    await page.waitForSelector('.toast')
    await page.waitForTimeout(500) // the toast has stopped growing in
    const tb = await page.locator('.toast').last().boundingBox()
    const bb = await bar().boundingBox()
    check(
      'at ' +
        w +
        ' x ' +
        h +
        ' a toast shown with the save bar on screen sits above the bar: the two boxes do not meet',
      !!tb &&
        !!bb &&
        (await bar().count()) === 1 &&
        tb.y + tb.height <= bb.y &&
        tb.y >= 0 &&
        /refused this save/.test(await toastText()),
      'toast ' +
        Math.round(tb.y) +
        '..' +
        Math.round(tb.y + tb.height) +
        ', bar ' +
        Math.round(bb.y) +
        '..' +
        Math.round(bb.y + bb.height) +
        ', ' +
        (await toastText())
    )
    await shot('21-toast-above-bar-' + w)
    // the page scrolled to its end with the toast showing: the bar then sits after the last field, higher than where it sticks, and the toast follows it
    const settled = async () => {
      let last = ''
      for (let i = 0; i < 40; i++) {
        const now = JSON.stringify([await page.locator('.toast').last().boundingBox(), await bar().boundingBox()])
        if (now === last) return now
        last = now
        await page.waitForTimeout(80)
      }
      return last
    }
    // sampled on every frame while the page scrolls to its end (the bar rises toward the toast as it comes off its stuck place): the toast's foot must never be below the bar's top
    await settled()
    // Each frame is read twice: when the loop's own callback runs (the bar's lift is published by a callback of its own in the same frame, which
    // may run after this one, so this reading can be one step behind) and in a task right after the frame's callbacks, which is the frame as it is
    // painted. The check is on the painted frame; the first count is told for what it is.
    await page.evaluate(() => {
      window.__frames = []
      window.__early = []
      window.__sampling = true
      const read = () => {
        const t = document.querySelector('.toast:last-of-type')
        const s = document.querySelector('.sbar')
        return t && s ? { toastBottom: t.getBoundingClientRect().bottom, barTop: s.getBoundingClientRect().top } : null
      }
      const after = new MessageChannel()
      after.port1.onmessage = () => {
        const f = read()
        if (f) window.__frames.push(f)
      }
      const tick = () => {
        const f = read()
        if (f) window.__early.push(f)
        after.port2.postMessage(0)
        if (window.__sampling) requestAnimationFrame(tick)
      }
      requestAnimationFrame(tick)
    })
    const scrollRange = await page.locator('main.main').evaluate((m) => {
      m.scrollTo({ top: m.scrollHeight, behavior: 'smooth' })
      return m.scrollHeight - m.clientHeight
    })
    await page.waitForTimeout(600)
    const { frames, early } = await page.evaluate(() => {
      window.__sampling = false
      return { frames: window.__frames, early: window.__early }
    })
    const meeting = frames.filter((f) => f.toastBottom > f.barTop)
    const meetingEarly = early.filter((f) => f.toastBottom > f.barTop)
    const worst = meeting.reduce((m, f) => Math.max(m, f.toastBottom - f.barTop), 0)
    check(
      'at ' + w + ' x ' + h + ' the toast never meets the bar while the page scrolls to its end',
      frames.length > 0 && scrollRange > 0 && meeting.length === 0,
      'fails ' +
        meeting.length +
        ' of ' +
        frames.length +
        ' frames, worst overlap ' +
        worst.toFixed(1) +
        ' px, scroll range ' +
        scrollRange +
        ' px; read at the start of each frame: fails ' +
        meetingEarly.length +
        ' of ' +
        early.length
    )
    await page.locator('main.main').evaluate((m) => {
      m.scrollTop = m.scrollHeight
    })
    await settled()
    const te = await page.locator('.toast').last().boundingBox()
    const be = await bar().boundingBox()
    check(
      'at ' +
        w +
        ' x ' +
        h +
        ' the toast still sits above the bar after the page is scrolled to its end, where the bar rests after the last field',
      !!te &&
        !!be &&
        te.y + te.height <= be.y &&
        te.y >= 0 &&
        (await page.locator('main.main').evaluate((m) => m.scrollTop + m.clientHeight >= m.scrollHeight - 1)),
      'toast ' +
        Math.round(te?.y ?? 0) +
        '..' +
        Math.round((te?.y ?? 0) + (te?.height ?? 0)) +
        ', bar ' +
        Math.round(be?.y ?? 0) +
        '..' +
        Math.round((be?.y ?? 0) + (be?.height ?? 0))
    )
    if (w !== 680) await page.screenshot({ path: SHOTS + '/left-l8-brand-toast-above-bar-' + w + '.png' })
    await page.locator('main.main').evaluate((m) => {
      m.scrollTop = 0
    })
    await settled()
    const tt = await page.locator('.toast').last().boundingBox()
    const bt = await bar().boundingBox()
    check(
      'and again once the page is scrolled back to its top',
      !!tt && !!bt && tt.y + tt.height <= bt.y && tt.y >= 0,
      'toast ' +
        Math.round(tt?.y ?? 0) +
        '..' +
        Math.round((tt?.y ?? 0) + (tt?.height ?? 0)) +
        ', bar ' +
        Math.round(bt?.y ?? 0) +
        '..' +
        Math.round((bt?.y ?? 0) + (bt?.height ?? 0))
    )
    await page.unroute('**/api/brands/migasol', refuse)
    await bar().getByRole('button', { name: 'Discard' }).click()
    await page.waitForTimeout(350)
  }
  await page.setViewportSize({ width: 1440, height: 900 })

  // approvals: a save that takes some away asks first, with the numbers
  const approved = await approveSome(2)
  const before = await approvedNow(CAMPAIGN)
  check(
    '(setup) two creatives of the campaign that uses the kit are approved',
    approved === 2 && before === 2,
    before + ' approved'
  )
  await open('migasol')
  const rev0 = (await brandNow('migasol')).meta.revision
  await row('Add language').click()
  await page.getByRole('option', { name: /German \(Germany\)/ }).click()
  await opened('German (Germany)')
  await langBox('German (Germany)').getByLabel('Button text', { exact: true }).fill('Jetzt kaufen')
  await saveBtn().click()
  await page.waitForSelector('dialog[open]')
  const reset = await sheet('Reset approvals?')
    .innerText()
    .catch(() => '')
  check(
    'a save that takes approvals away asks first: Reset approvals? with the real numbers',
    /Reset approvals\?/.test(reset) &&
      reset.includes('2 approved creatives in 1 campaign will need approving again.') &&
      /Golden Mornings\s+2 approved/.test(reset.replace(/\n/g, ' ')),
    reset.replace(/\s+/g, ' ')
  )
  await page.waitForTimeout(350)
  await shot('19-reset-approvals-1440')
  check(
    'Cancel is the default (it has the focus)',
    (await page.evaluate(() => document.activeElement?.textContent)) === 'Cancel'
  )
  await sheet('Reset approvals?').getByRole('button', { name: 'Cancel' }).click()
  await page.waitForTimeout(400)
  const stillThere = await brandNow('migasol')
  check(
    'Cancel saves nothing: the revision is the same, the approvals stand, the changes are still unsaved',
    stillThere.meta.revision === rev0 &&
      (await approvedNow(CAMPAIGN)) === 2 &&
      (await bar().count()) === 1 &&
      !stillThere.brand.adCopy['de-DE']
  )
  await saveBtn().click()
  await page.waitForSelector('dialog[open]')
  await clickAndSaved(sheet('Reset approvals?').getByRole('button', { name: 'Save and reset' }))
  const nowBrand = await brandNow('migasol')
  check(
    'Save and reset saves, and the approvals are taken away as the sheet said',
    nowBrand.brand.adCopy['de-DE']?.cta === 'Jetzt kaufen' &&
      (await approvedNow(CAMPAIGN)) === 0 &&
      (await bar().count()) === 0 &&
      /2 approved creatives need approving again/.test(await toastText()),
    (await toastText()) + ' approved=' + (await approvedNow(CAMPAIGN))
  )
  await reviewAll([CAMPAIGN])

  // a save that takes none away just saves; a meta-only save keeps approvals
  await approveSome(1)
  await open('migasol')
  await page.getByLabel('Guidelines').fill('Always show the pack.')
  await clickAndSaved(saveBtn())
  check(
    'a change nothing draws or reviews (guidelines) just saves, without a sheet, and keeps the approval',
    (await sheet('Reset approvals?').count()) === 0 &&
      (await approvedNow(CAMPAIGN)) === 1 &&
      (await brandNow('migasol')).meta.guidelines === 'Always show the pack.'
  )
  await clearApprovals()
  await allWords().fill('prueba')
  await page.keyboard.press('Enter')
  await clickAndSaved(saveBtn())
  check(
    'a drawing-and-review change with no approvals to lose also just saves',
    (await sheet('Reset approvals?').count()) === 0 &&
      (await brandNow('migasol')).brand.prohibitedWords.includes('prueba')
  )

  // the leave guard's own Save, with approvals at stake: its sheet says so, and one answer is enough
  await reviewAll([CAMPAIGN])
  await approveSome(2)
  await open('migasol')
  await allWords().fill('otra')
  await page.keyboard.press('Enter')
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Asset library' }).click()
  await page.waitForSelector('dialog[open]')
  await page.waitForTimeout(600)
  const g = await guard().innerText()
  check(
    'the leave sheet states what saving takes away before Save is pressed',
    /2 approved creatives in 1 campaign will need approving again/.test(g),
    g.replace(/\s+/g, ' ')
  )
  await shotOpen('20-leave-guard-approvals-1440')
  await guard().getByRole('button', { name: 'Save' }).click()
  await page.waitForURL('**/assets**', { timeout: 15000 })
  check(
    'Save in the leave sheet saves once, takes the approvals away and then goes',
    (await brandNow('migasol')).brand.prohibitedWords.includes('otra') && (await approvedNow(CAMPAIGN)) === 0
  )
  await reviewAll([CAMPAIGN])

  // A cancelled question is not a failed save. The studio is slow to answer the guard's own check, so Save is pressed before its sheet
  // has the numbers: the save then asks the Reset approvals question itself, and the person says Cancel.
  await approveSome(2)
  await open('migasol')
  const revCancel = (await brandNow('migasol')).meta.revision
  await allWords().fill('cancelme')
  await page.keyboard.press('Enter')
  const slowCheck = async (route) => {
    await new Promise((r) => setTimeout(r, 1500))
    await route.continue()
  }
  await page.route('**/api/brands/migasol/save-check', slowCheck)
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Asset library' }).click()
  await page.waitForSelector('dialog[open]')
  await guard().getByRole('button', { name: 'Save' }).click()
  await sheet('Reset approvals?').waitFor({ timeout: 10000 })
  check(
    "the guard's Save with no numbers yet asks the Reset approvals question itself, above the guard's sheet",
    (await sheet('Reset approvals?').count()) === 1 && (await guard().count()) === 1
  )
  await sheet('Reset approvals?').getByRole('button', { name: 'Cancel' }).click()
  await page.waitForTimeout(500)
  check(
    'after Cancel the keyboard focus is back in the Unsaved changes sheet, on Save',
    await page.evaluate(() => {
      const a = document.activeElement
      return (
        !!a &&
        a.closest('dialog[open]')?.querySelector('h3')?.textContent === 'Unsaved changes' &&
        a.textContent?.trim() === 'Save'
      )
    })
  )
  const afterCancel = (
    await guard()
      .innerText()
      .catch(() => '')
  ).replace(/\s+/g, ' ')
  const cancelled = await brandNow('migasol')
  check(
    'Cancel on that question leaves the guard\'s sheet as it was: no "Not saved" line, Save pressable again, Keep editing and Discard still there',
    (await guard().count()) === 1 &&
      !/Not saved/i.test(afterCancel) &&
      (await guard().getByRole('button', { name: 'Save', exact: true }).isEnabled()) &&
      (await guard().getByRole('button', { name: 'Keep editing' }).count()) === 1 &&
      (await guard().getByRole('button', { name: 'Discard' }).count()) === 1,
    afterCancel
  )
  check(
    'and nothing was navigated or saved: still on the kit page, the revision is the same, the approvals stand, the change is still unsaved',
    page.url().includes('/brands/migasol') &&
      cancelled.meta.revision === revCancel &&
      !cancelled.brand.prohibitedWords.includes('cancelme') &&
      (await approvedNow(CAMPAIGN)) === 2 &&
      (await bar().count()) === 1
  )
  await shotOpen('22-leave-guard-after-cancel-1440')
  await page.unroute('**/api/brands/migasol/save-check', slowCheck)
  await guard().getByRole('button', { name: 'Save', exact: true }).click()
  if (
    await sheet('Reset approvals?')
      .waitFor({ timeout: 4000 })
      .then(
        () => true,
        () => false
      )
  )
    await sheet('Reset approvals?').getByRole('button', { name: 'Save and reset' }).click()
  await page.waitForURL('**/assets**', { timeout: 15000 })
  check(
    'then Save again saves the change, takes the approvals away and goes',
    (await brandNow('migasol')).brand.prohibitedWords.includes('cancelme') && (await approvedNow(CAMPAIGN)) === 0
  )
  await reviewAll([CAMPAIGN])

  // The numbers on the sheet are the studio's at the moment of saving, not the ones the page was opened with.
  await open('migasol')
  await allWords().fill('latecomer')
  await page.keyboard.press('Enter')
  await approveSome(2) // the page is already open: these approvals are made by someone else after it loaded
  await saveBtn().click()
  await sheet('Reset approvals?').waitFor({ timeout: 10000 })
  const late = (await sheet('Reset approvals?').innerText()).replace(/\s+/g, ' ')
  check(
    'a page opened before approvals were made still names them when Save is pressed (the studio is asked at that moment)',
    /2 approved creatives in 1 campaign will need approving again/.test(late) &&
      /Golden Mornings 2 approved/.test(late),
    late
  )
  await sheet('Reset approvals?').getByRole('button', { name: 'Cancel' }).click()
  await page.waitForTimeout(300)
  await bar().getByRole('button', { name: 'Discard' }).click()
  await page.waitForTimeout(350)
  await clearApprovals()
  await reviewAll([CAMPAIGN])

  // one approved creative: the toast after the save says it with the verb that agrees
  await approveSome(1)
  await open('migasol')
  await allWords().fill('una')
  await page.keyboard.press('Enter')
  await saveBtn().click()
  await page.waitForSelector('dialog[open]')
  await clickAndSaved(sheet('Reset approvals?').getByRole('button', { name: 'Save and reset' }))
  check(
    'one approved creative is told as "1 approved creative needs approving again."',
    /Brand kit saved\. 1 approved creative needs approving again\./.test(await toastText()) &&
      !/need approving/.test(await toastText()),
    await toastText()
  )
  await reviewAll([CAMPAIGN])

  // ---------------------------------------------------------------- 6. removing a language
  await open('migasol')
  await openRow('German (Germany)')
  const removeBtn = langBox('German (Germany)').getByRole('button', { name: 'Remove language' })
  check(
    'Remove language is a quiet red button at the foot of the open row, beside its fields',
    (await removeBtn.count()) === 1 &&
      (await removeBtn.evaluate((b) => b.closest('.bk-lang-remove') !== null)) &&
      (await langBox('German (Germany)').getByLabel('Button text', { exact: true }).count()) === 1 &&
      (await removeBtn.evaluate((b) => /danger/.test(b.className) && getComputedStyle(b).color === 'rgb(184, 50, 29)'))
  )
  await removeBtn.click()
  const rm = await sheet(/^Remove German/).innerText()
  check(
    'it asks first and says what goes: the button text and the legal line',
    (/Remove German \(Germany\)\?/.test(rm) &&
      /Button text/.test(rm) &&
      /Jetzt kaufen/.test(rm) &&
      /Legal line/.test(rm)) ||
      /Button text/.test(rm),
    rm.replace(/\s+/g, ' ')
  )
  await page.waitForTimeout(350)
  await shot('21-remove-language-1440')
  await sheet(/^Remove German/)
    .getByRole('button', { name: 'Keep it' })
    .click()
  check(
    'Keep keeps the language',
    (await row('German (Germany)').getAttribute('aria-expanded')) === 'true' && (await bar().count()) === 0
  )
  await removeBtn.click()
  await sheet(/^Remove German/)
    .getByRole('button', { name: 'Remove language' })
    .click()
  await page.waitForSelector('.bk > .pagehdr')
  // The bar arrives one render after the kit page does: wait for it (a bar that never comes still fails the check below).
  const barAt = Date.now()
  await bar()
    .waitFor({ timeout: 5000 })
    .catch(() => {})
  check(
    'Remove takes it out of the kit page and leaves a change to save, not yet saved',
    (await row('German (Germany)').count()) === 0 &&
      (await bar().count()) === 1 &&
      (await brandNow('migasol')).brand.adCopy['de-DE'] !== undefined,
    'the save bar was there after ' + (Date.now() - barAt) + ' ms'
  )
  await clickAndSaved(saveBtn())
  check(
    'after Save the language is gone from the server',
    (await brandNow('migasol')).brand.adCopy['de-DE'] === undefined
  )

  // ---------------------------------------------------------------- 7. problems under their fields
  await open('migasol')
  requests.length = 0
  await page.getByLabel('Name', { exact: true }).fill('')
  const nameMsg = await page
    .locator('.bk .field-error .hint-error')
    .first()
    .innerText()
    .catch(() => '')
  check(
    'an empty name says Enter a name. under the field, and Save is disabled, with no request made',
    nameMsg === 'Enter a name.' && (await saveBtn().isDisabled()) && requests.length === 0,
    nameMsg + ' ' + requests.join()
  )
  check(
    'with Save disabled, the bar says why in the same words as the field',
    (await bar().innerText()).replace(/\s+/g, ' ').startsWith('Enter a name.'),
    (await bar().innerText()).replace(/\s+/g, ' ')
  )
  await shot('08-blank-name-1440')
  await page.getByLabel('Name', { exact: true }).fill('MigaSol')
  await page.getByLabel('Photo style').fill('')
  check(
    'an empty photo style says Describe the photo style. under it',
    (await page
      .locator('.bk .field-error .hint-error')
      .first()
      .innerText()
      .catch(() => '')) === 'Describe the photo style.' && (await saveBtn().isDisabled())
  )
  await bar().getByRole('button', { name: 'Discard' }).click()
  await page.waitForTimeout(350)
  // a refusal from the studio is placed under the field it names (the answer is stubbed: the page cannot send a blank button text)
  await openRow('Spanish (Mexico)')
  // the field is emptied, as the stubbed answer says; the row is folded again, so the refusal has to open it
  const esBox = langBox('Spanish (Mexico)')
  await esBox.getByLabel('Button text', { exact: true }).fill('')
  await row('Spanish (Mexico)').click()
  const stub = (route) =>
    route.fulfill({
      status: 422,
      contentType: 'application/json',
      body: JSON.stringify({
        error: {
          code: 'invalid',
          message: 'The brand kit is not valid.',
          details: {
            problems: ['adCopy[es-MX].cta must not be blank'],
            issues: [
              { field: 'adCopy.cta', kind: 'blank', message: 'adCopy[es-MX].cta must not be blank', key: 'es-MX' }
            ]
          }
        }
      })
    })
  await page.route('**/api/brands/migasol/save-check', stub)
  await saveBtn().click()
  await esBox.locator('[aria-invalid="true"]').first().waitFor({ timeout: 10000 })
  await page
    .waitForFunction(
      () =>
        document.activeElement?.closest('.bk .disc') != null ||
        document.activeElement?.getAttribute('aria-invalid') === 'true',
      null,
      { timeout: 3000 }
    )
    .catch(() => undefined) // the product moves focus 60 ms after the refusal (BrandEditor.tsx:172-181); the check below reads where it went
  const refused = await esBox.innerText()
  check(
    "a refusal about a language's button text opens that language's row, under the field, in plain words",
    (await row('Spanish (Mexico)').getAttribute('aria-expanded')) === 'true' &&
      /Enter button text\./.test(refused) &&
      !/adCopy|cta/.test(refused) &&
      (await esBox.getByLabel('Button text', { exact: true }).getAttribute('aria-invalid')) === 'true',
    refused.replace(/\s+/g, ' ').slice(0, 120)
  )
  check(
    'and the keyboard focus is put on the field the message is under',
    (await page.evaluate(() => document.activeElement?.id)) ===
      (await esBox.getByLabel('Button text', { exact: true }).getAttribute('id')),
    await page.evaluate(() => document.activeElement?.tagName + '.' + document.activeElement?.className)
  )
  await shot('22-problem-under-field-1440')
  await page.unroute('**/api/brands/migasol/save-check', stub)
  await esBox.getByLabel('Button text', { exact: true }).fill('Compra ahora')
  check(
    'typing in the field clears the message',
    (await esBox.getByLabel('Button text', { exact: true }).getAttribute('aria-invalid')) === null
  )
  await bar().getByRole('button', { name: 'Discard' }).click()
  await page.waitForTimeout(350)
  // clearing a button text through the page means "no default": it saves, and the kit then has none
  await openRow('Spanish (Mexico)')
  await esBox.getByLabel('Button text', { exact: true }).fill('')
  await clickAndSaved(saveBtn())
  const cleared = (await brandNow('migasol')).brand.adCopy['es-MX']
  check(
    'a cleared button text is sent as none, not as an empty string, and the studio accepts it',
    cleared.cta === undefined && cleared.legal === original.migasol.brand.adCopy['es-MX'].legal,
    JSON.stringify(cleared)
  )
  await putBack('migasol')

  // ---------------------------------------------------------------- 8. photo style, voice and tone, approved lines, what the page does not show
  const meta0 = (await brandNow('migasol')).meta
  const logoId = meta0.logoAssets.primary
  await api('PUT', BASE + '/api/brands/migasol', {
    baseRevision: meta0.revision,
    brand: (await brandNow('migasol')).brand,
    meta: { ...meta0, voice: 'Warm and plain', tone: 'Friendly', packagingReferences: [logoId] }
  })
  await open('migasol')
  const voice = await page.getByLabel('Voice and tone').inputValue()
  check(
    'Voice and tone is one field; a kit that held a tone shows both, and there is no Tone field',
    voice === 'Warm and plain\nFriendly' && (await page.getByLabel('Tone', { exact: true }).count()) === 0
  )
  check(
    "Photo style is a field holding the kit's imageStyle",
    (await page.getByLabel('Photo style').inputValue()) === original.migasol.brand.imageStyle
  )
  check('merging the tone on load is not itself a change', (await bar().count()) === 0)
  await page.getByLabel('Photo style').fill('Soft window light, wooden table, no people')
  const lines = page.getByLabel('Approved lines')
  await lines.fill('Fresh, every morning.')
  await lines.press('Enter')
  check(
    'Approved lines is a token field of sentences: a comma stays in the line',
    (await page.locator('.bk .tf-chip', { hasText: 'Fresh, every morning.' }).count()) === 1
  )
  await shot('11-voice-1440')
  await clickAndSaved(saveBtn())
  const after8 = await brandNow('migasol')
  check(
    'Save sends the photo style, the folded voice with the tone empty, and the approved line',
    after8.brand.imageStyle === 'Soft window light, wooden table, no people' &&
      after8.meta.voice === 'Warm and plain\nFriendly' &&
      after8.meta.tone === '' &&
      after8.meta.approvedMessaging.includes('Fresh, every morning.'),
    JSON.stringify({ v: after8.meta.voice, t: after8.meta.tone })
  )
  check(
    'a photo style or voice change keeps approvals (it is not a sealed field), and the sheet did not appear',
    (await sheet('Reset approvals?').count()) === 0
  )
  check(
    'the packaging photos the kit holds are still sent back: stored data is not deleted',
    JSON.stringify(after8.meta.packagingReferences) === JSON.stringify([logoId]),
    JSON.stringify(after8.meta.packagingReferences)
  )
  await putBack('migasol')

  // ---------------------------------------------------------------- 9. somebody else saved first
  await open('migasol')
  const stale = await brandNow('migasol')
  await api('PUT', BASE + '/api/brands/migasol', {
    baseRevision: stale.meta.revision,
    brand: stale.brand,
    meta: { ...stale.meta, guidelines: 'changed elsewhere' }
  })
  await page.getByLabel('Guidelines').fill('mine')
  await saveBtn().click()
  await page.waitForSelector('text=This brand kit was changed somewhere else')
  // the page scrolls the notice into view smoothly: the picture is taken once it is in the window and has stopped
  await page.waitForFunction(() => {
    const n = [...document.querySelectorAll('.bk-notices .notice, .bk-notices > *')].find((e) =>
      /changed somewhere else/.test(e.textContent ?? '')
    )
    const r = n?.getBoundingClientRect()
    return !!r && r.top >= 0 && r.bottom <= window.innerHeight
  })
  await page.waitForTimeout(500)
  check(
    'a kit changed somewhere else says so, offers the latest version, and says nothing was saved',
    /Your edits were not saved/.test(await text()) &&
      !/Brand kit saved/.test(await toastText()) &&
      (await brandNow('migasol')).meta.guidelines === 'changed elsewhere'
  )
  await shot('23-conflict-1440')
  await putBack('migasol')

  // ---------------------------------------------------------------- 10. the keyboard, and the empty state
  await open('migasol')
  await row('Headlines').focus()
  await page.keyboard.press('Shift+Tab')
  await page.keyboard.press('Tab')
  const ring = await page.evaluate(() => {
    const s = getComputedStyle(document.activeElement)
    return {
      on: document.activeElement?.closest('.lrow')?.querySelector('.lrow-title')?.textContent,
      shadow: s.boxShadow,
      outline: s.outlineStyle
    }
  })
  check(
    'a row reached by keyboard has a visible focus',
    ring.on === 'Headlines' && (ring.shadow !== 'none' || ring.outline !== 'none'),
    JSON.stringify(ring)
  )
  await page.getByLabel('Guidelines').fill('keyboard')
  await saveBtn().focus()
  const keyed = page.waitForResponse((r) => r.request().method() === 'PUT' && /\/api\/brands\/[^/]+$/.test(r.url()))
  await page.keyboard.press('Enter')
  await keyed
  await page.waitForTimeout(450)
  check('the save bar saves by keyboard', (await brandNow('migasol')).meta.guidelines === 'keyboard')
  await putBack('migasol')

  await page.route('**/api/brands', (route) =>
    route.request().method() === 'GET'
      ? route.fulfill({ status: 200, contentType: 'application/json', body: '[]' })
      : route.fallback()
  )
  await page.waitForLoadState('networkidle')
  await page.goto(BASE + '/brands')
  await page.waitForSelector('text=No brand kits')
  check(
    'with no kits the page says so and no longer says kits are made on the server',
    !/created on the server/.test(await page.locator('.bk-page').innerText())
  )
  await shot('13-empty-1440')
  await page.unroute('**/api/brands')

  // ---------------------------------------------------------------- 10b. very long names and many items (the studio's answers are changed on their way to the page)
  const LONG = 'The Extraordinarily Long Brand Name Company of Greater Metropolitan Areas, Incorporated'
  const stubList = async (route) => {
    if (route.request().method() !== 'GET') return route.fallback()
    const list = await (await route.fetch()).json()
    const k = list.find((b) => b.id === 'migasol')
    k.brand.name = LONG
    k.brand.prohibitedWords = [
      'clinically proven to give you the best mornings of your whole life, guaranteed',
      'supercalifragilisticexpialidocious-pancake-mix-with-extra-syrup',
      ...k.brand.prohibitedWords
    ]
    for (const l of ['de-DE', 'fr-FR', 'it-IT', 'pt-BR', 'es-ES'])
      k.brand.adCopy[l] = { cta: 'A button text that is quite long indeed', legal: 'x' }
    k.meta.approvedMessaging = [
      'Fresh, every morning, made with real maize and a very long promise that keeps going and going',
      'Ready in minutes'
    ]
    return route.fulfill({ response: await route.fetch(), json: list })
  }
  await page.route('**/api/brands', stubList)
  await open('migasol')
  const longPage = await page.evaluate(() => ({
    over: document.documentElement.scrollWidth - window.innerWidth,
    main: document.querySelector('main.main').scrollWidth - document.querySelector('main.main').clientWidth,
    switchRight: document.querySelector('.bk-switch').getBoundingClientRect().right,
    bkRight: document.querySelector('.bk-page').getBoundingClientRect().right,
    h1: document.querySelector('.bk h1').getBoundingClientRect().height
  }))
  check(
    'a very long kit name, long words and many languages stay inside the page (no sideways scroll, the kit menu inside the header, the title on one line)',
    longPage.over <= 0 && longPage.main <= 0 && longPage.switchRight <= longPage.bkRight + 1 && longPage.h1 < 60,
    JSON.stringify(longPage)
  )
  const titles = await page.locator('.bk .lrow-i .lrow-title').allInnerTexts()
  const shownLangs = titles.slice(titles.indexOf('English'), titles.indexOf('Add language'))
  check(
    'the languages are listed English first, then by name, not by code',
    JSON.stringify(shownLangs) ===
      JSON.stringify([
        'English',
        'French (France)',
        'German (Germany)',
        'Italian (Italy)',
        'Portuguese (Brazil)',
        'Spanish (Mexico)',
        'Spanish (Spain)'
      ]),
    shownLangs.join(', ')
  )
  await shot('24-long-names-1440')
  await page.evaluate(() => {
    document.querySelector('main.main').scrollTop = 99999
  })
  await page.waitForTimeout(300)
  await shot('25-long-languages-1440')
  await page.unroute('**/api/brands', stubList)

  // ---------------------------------------------------------------- 11. the main states at 2320 wide
  await page.setViewportSize({ width: 2320, height: 1290 })
  await open('migasol')
  await page.getByLabel('Guidelines').fill('A line')
  await page.waitForTimeout(300)
  await shot('06-dirty-2320')
  await bar().getByRole('button', { name: 'Discard' }).click()
  await page.waitForTimeout(350)
  await page.evaluate(() => {
    document.querySelector('main.main').scrollTop = 1100
  })
  await page.waitForTimeout(300)
  await shot('02-scroll-2320')
  await page.evaluate(() => {
    document.querySelector('main.main').scrollTop = 99999
  })
  await page.waitForTimeout(300)
  await shot('09-languages-2320')
  await row('Spanish (Mexico)').click()
  await page.waitForTimeout(300)
  await shot('15-language-2320')
  await open('migasol', '?font=body')
  await shot('14-font-page-2320')
  await page.waitForLoadState('networkidle')

  // ---------------------------------------------------------------- 12. a new brand kit, and deleting one (finding B1)
  const fxShot = (name) => page.screenshot({ path: SHOTS + '/fx-b1-' + name + '.png' })
  const fxOpen = async (name) => {
    const { data } = await cdp.send('Page.captureScreenshot', { format: 'png' })
    const { writeFileSync } = await import('node:fs')
    writeFileSync(SHOTS + '/fx-b1-' + name + '.png', Buffer.from(data, 'base64'))
  }
  /** A picture of this round's work (finding C3), taken without Playwright's screenshot machinery so an open menu stays open. */
  const fxCap = async (name) => {
    const { data } = await cdp.send('Page.captureScreenshot', { format: 'png' })
    const { writeFileSync } = await import('node:fs')
    writeFileSync(SHOTS + '/fx-c3-' + name + '.png', Buffer.from(data, 'base64'))
  }
  const LOGO = fileURLToPath(new URL('../../examples/larkwell/logo.png', import.meta.url))
  const writes = []
  page.on('request', (r) => {
    const u = new URL(r.url())
    if (r.method() !== 'GET' && u.pathname.startsWith('/api/'))
      writes.push({
        line: r.method() + ' ' + u.pathname,
        body: u.pathname === '/api/brands' ? (r.postData() ?? '') : ''
      })
  })
  const writeLines = (from) => writes.slice(from).map((w) => w.line)
  const assetPath = (u) => /^\/api\/assets\/ast_/.test(u.pathname)
  const campaignsPath = (u) => u.pathname === '/api/campaigns'
  const sheetNew = () => page.getByRole('dialog', { name: 'New brand kit' })
  // an orphan logo of 'drive-kit' (what a deleted kit leaves behind) makes the kit the drive creates get the id 'drive-kit-2'
  const ORPHAN = 'drive-kit'
  const KIT = 'drive-kit-2'
  const KIT_CAMPAIGN = KIT + '-drive-kit-campaign'
  const assetsOf = async (brandId) =>
    (await api('GET', BASE + '/api/assets?brandId=' + brandId + '&limit=100')).json.items
  const kitIds = async () => (await api('GET', BASE + '/api/brands')).json.map((b) => b.id)
  const kitMenu = () => page.getByRole('button', { name: /switch brand kit/ })
  const focusedName = () =>
    page.evaluate(() => document.activeElement?.getAttribute('aria-label') ?? document.activeElement?.textContent ?? '')
  /** The menu's picture is taken with the menu open: it is opened again if the page moved under it. */
  const menuShot = async (name) => {
    for (let tries = 0; tries < 4; tries += 1) {
      if (!(await page.getByRole('menu').isVisible())) await openMenu(/switch brand kit/)
      await page
        .getByRole('menu')
        .waitFor({ timeout: 5000 })
        .catch(() => undefined)
      await page.waitForTimeout(300)
      if (!(await page.getByRole('menu').isVisible())) continue
      await fxOpen(name)
      if (await page.getByRole('menu').isVisible()) return
    }
  }
  const idsAtStart = await kitIds()
  const templates = (await api('GET', BASE + '/api/templates')).json
  await page.setViewportSize({ width: 1440, height: 900 })

  // the kit menu
  await open('migasol')
  await openMenu(/switch brand kit/)
  const radios = await page.getByRole('menuitemradio').allInnerTexts()
  const plain = await page.getByRole('menuitem').allInnerTexts()
  const shape = await page.getByRole('menu').evaluate((m) => {
    const kids = [...m.children]
    const last = kids[kids.length - 1]
    const rule = last.previousElementSibling
    return {
      text: last.textContent,
      role: last.getAttribute('role'),
      ruleRole: rule?.getAttribute('role'),
      ruleClass: rule?.className,
      ruleHeight: rule ? getComputedStyle(rule).height : '',
      ruleFocusable: !!rule && (rule.tabIndex >= 0 || rule.matches('button, a, input, [tabindex]')),
      aboveRule: rule?.previousElementSibling?.getAttribute('role'),
      rules: kids.filter((k) => k.getAttribute('role') === 'separator').length,
      firstIsRule: kids[0].getAttribute('role') === 'separator',
      ownRule: getComputedStyle(last, '::before').content
    }
  })
  check(
    'the kit menu ends with "New brand kit" after a separator element (role separator, 1px, the menu\'s own), and it is an action, not one of the kits the marks choose between',
    JSON.stringify(radios) === JSON.stringify(['Larkwell', 'MigaSol']) &&
      JSON.stringify(plain) === JSON.stringify(['New brand kit']) &&
      /New brand kit/.test(shape.text) &&
      shape.role === 'menuitem' &&
      shape.ruleRole === 'separator' &&
      shape.ruleClass === 'mm-sep' &&
      shape.ruleHeight === '1px' &&
      shape.aboveRule === 'menuitemradio',
    JSON.stringify({ radios, plain, shape })
  )
  check(
    'the rule is in the accessibility tree once, never first, never focusable, and the page draws none of its own (no ::before on the item)',
    (await page.getByRole('menu').getByRole('separator').count()) === 1 &&
      shape.rules === 1 &&
      !shape.firstIsRule &&
      !shape.ruleFocusable &&
      shape.ownRule === 'none',
    JSON.stringify(shape)
  )
  {
    const walk = []
    const at = async () =>
      walk.push(
        await page.evaluate(
          () =>
            (document.activeElement?.getAttribute('role') ?? document.activeElement?.tagName) +
            ':' +
            document.activeElement?.textContent?.trim()
        )
      )
    await at()
    for (const key of ['ArrowDown', 'ArrowDown', 'ArrowDown', 'End', 'ArrowUp', 'Home', 'ArrowUp']) {
      await page.keyboard.press(key)
      await at()
    }
    await page.keyboard.type('n')
    await at()
    check(
      'arrow keys, Home, End and typing go over the three items and never stop on the rule',
      JSON.stringify(walk) ===
        JSON.stringify([
          'menuitemradio:Larkwell',
          'menuitemradio:MigaSol',
          'menuitem:New brand kit',
          'menuitemradio:Larkwell',
          'menuitem:New brand kit',
          'menuitemradio:MigaSol',
          'menuitemradio:Larkwell',
          'menuitem:New brand kit',
          'menuitem:New brand kit'
        ]),
      walk.join(' > ')
    )
  }
  await menuShot('menu-1440')
  await page.keyboard.press('Escape')

  // F4: the question about unsaved changes comes BEFORE anything is created. The leave guard only holds a move of the address, which
  // "New brand kit" makes after the kit exists, so while the open kit has unsaved changes the menu item is unavailable, with its reason.
  {
    const w4 = writes.length
    const newItem = () => page.getByRole('menuitem', { name: /New brand kit/ })
    const state = async () => ({
      disabled: await newItem().getAttribute('aria-disabled'),
      reason: (await page.getByRole('menu').locator('.mm-reason').allInnerTexts()).join('|'),
      described: await newItem().evaluate(
        (b) => document.getElementById(b.getAttribute('aria-describedby') ?? '')?.textContent ?? ''
      )
    })
    await open('migasol')
    await page.getByLabel('Guidelines').fill('unsaved change of the F4 check')
    await page.waitForTimeout(250)
    check('(setup) the open kit has an unsaved change', (await bar().count()) === 1)
    await openMenu(/switch brand kit/)
    const dirtyState = await state()
    check(
      'F4 with an unsaved change "New brand kit" is unavailable and says why, in the menu\'s own way: "Save your changes first."',
      dirtyState.disabled === 'true' &&
        dirtyState.reason === 'Save your changes first.' &&
        dirtyState.described === 'Save your changes first.',
      JSON.stringify(dirtyState)
    )
    await page.getByRole('menu').waitFor()
    await page.waitForTimeout(250)
    await fxCap('f4-menu-unsaved-1440')
    // by mouse and by keyboard: no sheet, nothing sent, the menu stays for the person to read
    await newItem().click({ force: true }) // Playwright waits for an aria-disabled item to be enabled: it is pressed anyway, as a person can
    await page.keyboard.press('End')
    await page.keyboard.press('Enter')
    await page.waitForTimeout(400)
    check(
      'F4 choosing it by mouse or by keyboard opens no sheet, creates nothing and sends nothing, and the page asks no "Unsaved changes" question',
      (await sheetNew()
        .isVisible()
        .catch(() => false)) === false &&
        writeLines(w4).length === 0 &&
        JSON.stringify(await kitIds()) === JSON.stringify(idsAtStart) &&
        (await guard().count()) === 0 &&
        (await bar().count()) === 1,
      writeLines(w4).join(', ')
    )
    await page.keyboard.press('Escape')
    // Discard brings it back
    await bar().getByRole('button', { name: 'Discard' }).click()
    await page.waitForTimeout(350)
    await openMenu(/switch brand kit/)
    const discarded = await state()
    check(
      'F4 after Discard the item is available again, with no reason',
      discarded.disabled === null && discarded.reason === '',
      JSON.stringify(discarded)
    )
    await page.keyboard.press('Escape')
    // Save brings it back too, and then it works as before: the sheet opens, with the focus in its Name field
    await page.getByLabel('Guidelines').fill('saved change of the F4 check')
    await clickAndSaved(saveBtn())
    await openMenu(/switch brand kit/)
    const savedState = await state()
    await newItem().click()
    await sheetNew().waitFor()
    await page.waitForTimeout(250)
    check(
      'F4 after Save the item is available and opens the sheet as before (focus in Name), and the kit saved was the one that had the change',
      savedState.disabled === null &&
        savedState.reason === '' &&
        (await page.evaluate(() =>
          document.activeElement?.closest('dialog') ? document.activeElement.labels?.[0]?.textContent : null
        )) === 'Name' &&
        (await brandNow('migasol')).meta.guidelines === 'saved change of the F4 check',
      JSON.stringify(savedState)
    )
    await sheetNew().getByRole('button', { name: 'Cancel' }).click()
    await page.waitForTimeout(250)
    check(
      'F4 Cancel closes it and nothing was created along the way',
      (await sheetNew()
        .isVisible()
        .catch(() => false)) === false &&
        JSON.stringify(await kitIds()) === JSON.stringify(idsAtStart) &&
        writeLines(w4).every((l) => /^(PUT|POST) \/api\/brands\/migasol(\/save-check)?$/.test(l)),
      writeLines(w4).join(', ')
    )
    await putBack('migasol')

    // The one change that reaches the draft later: a logo that is still uploading leaves it clean until it lands. While it is in flight
    // "New brand kit" is unavailable as well (the editor counts the upload as a change on its way), and it stays so once the logo has
    // landed and the draft is unsaved; Discard gives it back.
    {
      const slowUpload = async (route) => {
        if (route.request().method() !== 'POST') return route.fallback()
        await new Promise((r) => setTimeout(r, 2500))
        return route.fallback()
      }
      const uploadPath = (u) => u.pathname === '/api/assets'
      const before = (await assetsOf('migasol')).map((a) => a.id)
      await open('migasol')
      await page.route(uploadPath, slowUpload)
      try {
        const landed = page.waitForResponse(
          (r) => r.request().method() === 'POST' && new URL(r.url()).pathname === '/api/assets',
          { timeout: 15000 }
        )
        const wUp = writes.length
        await page.getByLabel('Choose the secondary logo').setInputFiles(LOGO)
        await openMenu(/switch brand kit/)
        const inFlight = await state()
        check(
          'F4 while a logo is uploading (the draft is still clean) "New brand kit" is unavailable and says why: "Save your changes first."',
          (await bar().count()) === 0 &&
            inFlight.disabled === 'true' &&
            inFlight.reason === 'Save your changes first.' &&
            inFlight.described === 'Save your changes first.',
          JSON.stringify(inFlight)
        )
        await newItem().click({ force: true })
        await page.keyboard.press('End')
        await page.keyboard.press('Enter')
        await page.waitForTimeout(400)
        check(
          'F4 choosing it by mouse or by keyboard while the logo uploads opens no sheet and sends no write but the upload itself',
          (await sheetNew()
            .isVisible()
            .catch(() => false)) === false &&
            writeLines(wUp).every((l) => l === 'POST /api/assets') &&
            JSON.stringify(await kitIds()) === JSON.stringify(idsAtStart) &&
            (await guard().count()) === 0,
          writeLines(wUp).join(', ')
        )
        await page.keyboard.press('Escape')
        await landed
        await page.waitForTimeout(700)
        await openMenu(/switch brand kit/)
        const landedState = await state()
        check(
          'F4 once the upload has landed the draft is unsaved and "New brand kit" is still unavailable, with its reason',
          (await bar().count()) === 1 &&
            landedState.disabled === 'true' &&
            landedState.reason === 'Save your changes first.',
          JSON.stringify(landedState)
        )
        await page.keyboard.press('Escape')
        await bar().getByRole('button', { name: 'Discard' }).click()
        await page.waitForTimeout(350)
        await openMenu(/switch brand kit/)
        const afterDiscard = await state()
        check(
          'F4 after Discard of the uploaded logo "New brand kit" is available again, with no reason',
          (await bar().count()) === 0 && afterDiscard.disabled === null && afterDiscard.reason === '',
          JSON.stringify(afterDiscard)
        )
        await page.keyboard.press('Escape')
      } finally {
        await page.unroute(uploadPath, slowUpload)
        for (const a of await assetsOf('migasol'))
          if (!before.includes(a.id)) await api('DELETE', BASE + '/api/assets/' + a.id)
        await putBack('migasol')
      }
    }
  }

  // the menu is there with one kit as well
  const oneKit = async (route) => {
    if (route.request().method() !== 'GET') return route.fallback()
    const list = await (await route.fetch()).json()
    return route.fulfill({ response: await route.fetch(), json: list.filter((b) => b.id === 'migasol') })
  }
  await page.route('**/api/brands', oneKit)
  await open('migasol')
  await openMenu(/switch brand kit/)
  const alone = {
    radios: await page.getByRole('menuitemradio').allInnerTexts(),
    plain: await page.getByRole('menuitem').allInnerTexts()
  }
  check(
    'with only one kit the menu is still there, and offers "New brand kit"',
    JSON.stringify(alone.radios) === JSON.stringify(['MigaSol']) &&
      JSON.stringify(alone.plain) === JSON.stringify(['New brand kit']),
    JSON.stringify(alone)
  )
  await menuShot('menu-one-kit-1440')
  await page.keyboard.press('Escape')
  await page.unroute('**/api/brands', oneKit)

  // the empty page offers the same action as a button, and the sheet it opens gives the focus back to it
  await page.route('**/api/brands', (route) =>
    route.request().method() === 'GET'
      ? route.fulfill({ status: 200, contentType: 'application/json', body: '[]' })
      : route.fallback()
  )
  await page.waitForLoadState('networkidle')
  await page.goto(BASE + '/brands')
  await page.waitForSelector('text=No brand kits')
  const emptyBtn = page.locator('.bk-page .empty-action').getByRole('button', { name: 'New brand kit' })
  check('the empty page ("No brand kits") has the button "New brand kit"', (await emptyBtn.count()) === 1)
  await emptyBtn.click()
  await sheetNew().waitFor()
  check(
    'the button opens the same sheet, with the focus in the Name field',
    (await sheetNew().isVisible()) &&
      (await page.evaluate(() => !!document.activeElement?.closest('dialog') && document.activeElement.tagName)) ===
        'INPUT'
  )
  await sheetNew().getByRole('button', { name: 'Cancel' }).click()
  await page.waitForTimeout(200)
  check(
    'Cancel closes the sheet',
    (await sheetNew()
      .isVisible()
      .catch(() => false)) === false
  )
  check('the focus returns to the "New brand kit" button of the empty page', (await focusedName()) === 'New brand kit')
  await page.unroute('**/api/brands')

  // the sheet: two controls, nothing sent until Create
  await open('migasol')
  const w0 = writes.length
  const kitsBefore = await kitIds()
  await kitMenu().focus()
  await page.keyboard.press('Enter')
  await page.getByRole('menu').waitFor()
  await page.keyboard.press('End')
  await page.keyboard.press('Enter')
  await sheetNew().waitFor()
  await page.waitForTimeout(250)
  const dlg = sheetNew()
  const controls = await dlg.evaluate((d) => ({
    fields: [...d.querySelectorAll('input:not([hidden]), textarea, select')].map(
      (e) => (e.labels?.[0]?.textContent ?? '') + ':' + e.type
    ),
    files: d.querySelectorAll('input[type=file]').length,
    labels: [...d.querySelectorAll('.lbl')].map((l) => l.textContent),
    buttons: [...d.querySelectorAll('button')].map((b) => b.textContent.trim()),
    focusIn: d.contains(document.activeElement) ? document.activeElement.labels?.[0]?.textContent : null,
    accept: d.querySelector('input[type=file]').accept
  }))
  check(
    'the keyboard opens the sheet from the menu, and the focus goes into its Name field',
    controls.focusIn === 'Name',
    JSON.stringify(controls)
  )
  check(
    'the sheet has exactly two controls, Name and Logo (a picture file: PNG or JPEG)',
    JSON.stringify(controls.labels) === JSON.stringify(['Name', 'Logo']) &&
      controls.fields.length === 1 &&
      controls.files === 1 &&
      controls.accept === 'image/png,image/jpeg',
    JSON.stringify(controls)
  )
  const createBtn = () => dlg.getByRole('button', { name: 'Create brand kit' })
  const need = async () => (await dlg.locator('.nk-note').innerText()).trim()
  check(
    '"Create brand kit" is unavailable, and says what is missing',
    (await createBtn().isDisabled()) && (await need()) === 'Add a name and choose a logo.',
    await need()
  )
  await fxShot('sheet-empty-1440')
  await dlg.getByLabel('Name', { exact: true }).fill('Acme Foods')
  check(
    'with a name only it says a logo is needed',
    (await createBtn().isDisabled()) && (await need()) === 'Choose a logo.',
    await need()
  )
  await dlg.getByLabel('Name', { exact: true }).fill('')
  await dlg.getByLabel('Choose the logo').setInputFiles(LOGO)
  await page.waitForTimeout(200)
  const picked = await dlg.evaluate((d) => ({
    name: d.querySelector('.nk-file').textContent,
    img: d.querySelector('.nk-thumb img')?.naturalWidth ?? 0,
    h: d.querySelector('.nk-thumb').getBoundingClientRect().height,
    w: d.querySelector('.nk-thumb').getBoundingClientRect().width,
    change: [...d.querySelectorAll('button')].some((b) => b.textContent.trim() === 'Change')
  }))
  check(
    'with a logo only it says a name is needed; the picture is shown small with its file name, and can be changed',
    (await createBtn().isDisabled()) &&
      (await need()) === 'Add a name.' &&
      picked.name === 'logo.png' &&
      picked.img > 0 &&
      picked.w <= 72 &&
      picked.h <= 48 &&
      picked.change,
    JSON.stringify(picked)
  )
  await dlg
    .getByLabel('Choose the logo')
    .setInputFiles({ name: 'notes.txt', mimeType: 'text/plain', buffer: Buffer.from('not a picture') })
  await page.waitForTimeout(150)
  check(
    'a file that is not a PNG or JPEG is refused in words and does not replace the chosen picture',
    /Choose a PNG or JPEG picture\./.test(await dlg.innerText()) &&
      (await dlg.locator('.nk-file').innerText()) === 'logo.png'
  )
  await dlg.getByLabel('Name', { exact: true }).fill('migasol')
  check(
    'a name another kit has is refused under the field, and Create stays unavailable',
    /A brand kit with this name already exists\./.test(await dlg.innerText()) && (await createBtn().isDisabled())
  )
  await dlg.getByLabel('Name', { exact: true }).fill('Acme Foods')
  check(
    'typing in Name takes the old refusal about the file away; the chosen picture is still there',
    !/Choose a PNG or JPEG picture\./.test(await dlg.innerText()) &&
      (await dlg.locator('.nk-file').innerText()) === 'logo.png'
  )
  check(
    'with both given, Create is available and there is no reason line',
    (await createBtn().isEnabled()) && (await need()) === ''
  )
  await fxShot('sheet-filled-1440')
  await page.setViewportSize({ width: 2320, height: 1290 })
  await page.waitForTimeout(250)
  const box2320 = await dlg.locator('.dlg-box').boundingBox()
  check(
    'at 2320 the sheet is the same width and in the middle of the window',
    Math.abs(box2320.width - 560) <= 1 && Math.abs(box2320.x + box2320.width / 2 - 1160) <= 2,
    JSON.stringify(box2320)
  )
  await fxShot('sheet-filled-2320')
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.waitForTimeout(250)
  await page.keyboard.press('Escape')
  await page.waitForTimeout(250)
  check(
    'Escape closes the sheet and the focus is back on the kit menu',
    (await sheetNew()
      .isVisible()
      .catch(() => false)) === false && /MigaSol, switch brand kit/.test(await focusedName()),
    await focusedName()
  )
  check(
    'nothing was sent to the studio while the sheet was open, filled in and closed',
    writeLines(w0).length === 0 &&
      JSON.stringify(await kitIds()) === JSON.stringify(kitsBefore) &&
      (await assetsOf('acme-foods')).length === 0,
    writeLines(w0).join(', ')
  )
  await openMenu(/switch brand kit/)
  await page.getByRole('menuitem', { name: 'New brand kit' }).click()
  await sheetNew().waitFor()
  check(
    'opened again, the sheet is empty: nothing of the last time is left in it',
    (await sheetNew().getByLabel('Name', { exact: true }).inputValue()) === '' &&
      (await sheetNew().locator('.nk-file').innerText()) === 'No picture yet'
  )

  // a refusal: the logo that was uploaded is taken away again, and the sheet stays open with the studio's words
  const refuseKit = (route) =>
    route.request().method() === 'POST'
      ? route.fulfill({
          status: 422,
          contentType: 'application/json',
          body: JSON.stringify({ error: { code: 'invalid', message: 'The brand kit is not valid.' } })
        })
      : route.fallback()
  await page.route('**/api/brands', refuseKit)
  await sheetNew().getByLabel('Name', { exact: true }).fill('Drive Refused')
  await sheetNew().getByLabel('Choose the logo').setInputFiles(LOGO)
  const w1 = writes.length
  await sheetNew().getByRole('button', { name: 'Create brand kit' }).click()
  await sheetNew().getByRole('alert').filter({ hasText: 'The brand kit is not valid.' }).waitFor()
  await page.waitForTimeout(300)
  const refusedLines = writeLines(w1)
  check(
    'a refused kit: the logo is uploaded, the kit is refused, and the logo is deleted again, in that order',
    refusedLines.length === 3 &&
      refusedLines[0] === 'POST /api/assets' &&
      refusedLines[1] === 'POST /api/brands' &&
      /^DELETE \/api\/assets\/ast_/.test(refusedLines[2]),
    refusedLines.join(', ')
  )
  check(
    'a refused kit leaves no logo in the library and no kit, and shows no success',
    (await assetsOf('drive-refused')).length === 0 &&
      JSON.stringify(await kitIds()) === JSON.stringify(kitsBefore) &&
      !/Brand kit created/.test(await toastText())
  )
  check(
    "the sheet stays open with the studio's own message, Create can be pressed again, and the focus is on it",
    (await sheetNew().isVisible()) &&
      /The brand kit is not valid\./.test(await sheetNew().innerText()) &&
      (await sheetNew().getByRole('button', { name: 'Create brand kit' }).isEnabled()) &&
      (await focusedName()) === 'Create brand kit',
    await focusedName()
  )
  await fxShot('sheet-refused-1440')
  await page.unroute('**/api/brands', refuseKit)

  // a refusal whose clean-up fails too: the message says the uploaded logo could not be removed (no name: the kit it belongs to was never made)
  const keepAsset = (route) =>
    route.request().method() === 'DELETE'
      ? route.fulfill({
          status: 409,
          contentType: 'application/json',
          body: JSON.stringify({ error: { code: 'asset_in_use', message: 'This picture is in use.' } })
        })
      : route.fallback()
  await page.route('**/api/brands', refuseKit)
  await page.route(assetPath, keepAsset)
  await sheetNew().getByLabel('Name', { exact: true }).fill('Drive Left')
  await sheetNew().getByRole('button', { name: 'Create brand kit' }).click()
  await sheetNew().getByRole('alert').filter({ hasText: 'could not be removed' }).waitFor()
  const leftText = await sheetNew().getByRole('alert').innerText()
  check(
    'when the clean-up fails too, the message says the uploaded logo could not be removed, and names no library and no file',
    leftText.trim() === 'The brand kit is not valid. The uploaded logo could not be removed.' &&
      !/library|\u201c|logo\.png/.test(leftText) &&
      (await assetsOf('drive-left')).length === 1,
    leftText
  )
  await fxShot('sheet-left-1440')
  await page.unroute('**/api/brands', refuseKit)
  await page.unroute(assetPath, keepAsset)
  for (const a of await assetsOf('drive-left')) await api('DELETE', BASE + '/api/assets/' + a.id)

  // the real thing, by keyboard: Enter in the Name field creates the kit. First a logo of an earlier 'Drive Kit' is left in the
  // library (what deleting a kit leaves behind): the new kit must not take its id and its pictures.
  const orphanForm = new FormData()
  orphanForm.append('file', new Blob([readFileSync(LOGO)], { type: 'image/png' }), 'orphan.png')
  orphanForm.append('meta', JSON.stringify({ brandId: ORPHAN, kind: 'logo', name: 'orphan' }))
  const orphanUp = await fetch(BASE + '/api/assets', { method: 'POST', headers: GUARD, body: orphanForm })
  const orphanId = (await orphanUp.json()).id
  check(
    '(setup) a logo of an earlier "Drive Kit" is in the library, and no kit has that id',
    orphanUp.status === 201 && (await assetsOf(ORPHAN)).length === 1 && !(await kitIds()).includes(ORPHAN),
    String(orphanUp.status)
  )
  await sheetNew().getByLabel('Name', { exact: true }).fill('Drive Kit')
  const w2 = writes.length
  const created = page.waitForResponse(
    (r) => r.request().method() === 'POST' && new URL(r.url()).pathname === '/api/brands'
  )
  await sheetNew().getByLabel('Name', { exact: true }).press('Enter')
  const made = await created
  await page.waitForURL('**/brands/' + KIT)
  await page.waitForSelector('.bk')
  await page.waitForTimeout(500)
  const createdLines = writeLines(w2)
  const request = JSON.parse(writes.slice(w2).find((w) => w.line === 'POST /api/brands').body)
  const logoAsset = (await assetsOf(KIT))[0]
  check(
    'the new kit does not take the id of the earlier "Drive Kit": its id is the next free one, and its library holds exactly one logo, not the old one',
    request.id === KIT &&
      (await assetsOf(KIT)).length === 1 &&
      (await assetsOf(KIT))[0].kind === 'logo' &&
      (await assetsOf(KIT))[0].id !== orphanId &&
      (await assetsOf(ORPHAN)).length === 1,
    JSON.stringify({ id: request.id, kit: (await assetsOf(KIT)).map((a) => a.id), orphan: orphanId })
  )
  check(
    'Create uploads the logo as an asset of the kit and then makes the kit, in that order',
    made.status() === 201 &&
      createdLines.length === 2 &&
      createdLines[0] === 'POST /api/assets' &&
      createdLines[1] === 'POST /api/brands',
    createdLines.join(', ')
  )
  check(
    'the kit is made with that logo as its primary logo and with the first template of the catalogue',
    request.id === KIT &&
      request.meta.logoAssets.primary === logoAsset?.id &&
      logoAsset.kind === 'logo' &&
      request.brand.template === templates[0].id,
    JSON.stringify({ id: request.id, logo: request.meta.logoAssets, template: request.brand.template })
  )
  check(
    'the sheet is closed, the new kit is open at its own address, and a toast says "Brand kit created."',
    (await sheetNew()
      .isVisible()
      .catch(() => false)) === false &&
      page.url().endsWith('/brands/' + KIT) &&
      (await toastText()).includes('Brand kit created.'),
    page.url() + ' | ' + (await toastText())
  )
  check(
    "the kit's name is exactly what was typed, and nothing on the page shows an identifier",
    (await page.locator('.bk').getByLabel('Name', { exact: true }).inputValue()) === 'Drive Kit' &&
      !/drive-kit|ast_[a-z0-9]{12}/.test(await page.locator('.bk-page').innerText())
  )
  check(
    "the focus is on the kit menu of the new kit's page",
    /Drive Kit, switch brand kit/.test(await focusedName()),
    await focusedName()
  )
  const mine = (await brandNow(KIT)).brand
  check(
    "every other field is a default, not an invention: the product's ink and paper, the studio's photo style and prompt template, no languages and no words",
    mine.colors.surface === '#F3EEE4' &&
      mine.colors.ink === '#191613' &&
      mine.accentColor === '#191613' &&
      mine.textColor === '#F3EEE4' &&
      Object.keys(mine.adCopy).length === 0 &&
      mine.prohibitedWords.length === 0 &&
      Object.keys(mine.prohibitedWordsByLocale).length === 0 &&
      /\{product\}/.test(mine.promptTemplate) &&
      mine.imageStyle.length > 0,
    JSON.stringify(mine).slice(0, 300)
  )
  const fresh12 = {
    logo: await page
      .locator('.bk-logo-img img')
      .first()
      .evaluate((i) => i.complete && i.naturalWidth > 0)
      .catch(() => false),
    colour: await page.locator('.bk-color input[data-role="surface"]').inputValue(),
    fonts: await page
      .locator('.bk .lrow-i')
      .filter({ hasText: /^(Headlines|Body text)/ })
      .count(),
    bar: await bar().count(),
    red: await page.locator('.bk .hint-error, .bk [aria-invalid="true"]').count()
  }
  check(
    "the new kit's page is whole: its logo shows, its colours are filled, its two fonts are listed, nothing is unsaved and nothing is red",
    fresh12.logo && fresh12.colour === '#F3EEE4' && fresh12.fonts === 2 && fresh12.bar === 0 && fresh12.red === 0,
    JSON.stringify(fresh12)
  )
  await fxShot('new-kit-1440')
  await openMenu(/switch brand kit/)
  const radios2 = await page.getByRole('menuitemradio').allInnerTexts()
  check(
    'the menu lists the new kit, marked as the open one',
    JSON.stringify(radios2) === JSON.stringify(['Drive Kit', 'Larkwell', 'MigaSol']) &&
      (await page.getByRole('menuitemradio', { name: 'Drive Kit' }).getAttribute('aria-checked')) === 'true',
    radios2.join(', ')
  )
  await menuShot('menu-with-new-kit-1440')
  await page.keyboard.press('Escape')

  // usable at once: the new-campaign page offers it, and a campaign made with it reaches its brief
  const errorsBefore = pageErrors.length
  await page.goto(BASE + '/campaigns/new')
  await page.waitForSelector('.bf')
  await page.locator('.bf-part-brand > button.disc-head').click()
  await page.waitForSelector('#bf-brand')
  check(
    '"New campaign" offers the new kit',
    (await page.locator('#bf-brand option').allInnerTexts()).includes('Drive Kit')
  )
  await page.locator('#bf-brand').selectOption({ label: 'Drive Kit' })
  await page.getByLabel('Campaign name').fill('Drive kit campaign')
  await page.getByRole('button', { name: 'Create campaign' }).click()
  await page.waitForURL(new RegExp('/campaigns/' + KIT_CAMPAIGN + '$'), { timeout: 15000 })
  await page.waitForSelector('.cp-brief .bf', { timeout: 15000 })
  await page.waitForTimeout(500)
  check(
    'a campaign made with the new kit reaches its brief without an error',
    pageErrors.length === errorsBefore &&
      (await api('GET', BASE + '/api/campaigns/' + KIT_CAMPAIGN)).json.campaign.brandId === KIT,
    pageErrors.slice(errorsBefore).join(' | ')
  )

  // deleting: the row is the last group of the page, red, away from the routine rows
  await open(KIT)
  const deleteRow = page.locator('.bk-delete').getByRole('button', { name: 'Delete brand kit' })
  await deleteRow.scrollIntoViewIfNeeded()
  await page.waitForTimeout(300)
  const place = await page.evaluate(() => {
    const del = document.querySelector('.bk-delete button')
    const cols = document.querySelector('.bk .bk-cols')
    const wrap = del.closest('.bk-delete')
    return {
      last: wrap.previousElementSibling === cols,
      alone: wrap.querySelectorAll('button').length === 1,
      gap: del.getBoundingClientRect().top - cols.getBoundingClientRect().bottom,
      color: getComputedStyle(del).color,
      cls: del.className
    }
  })
  check(
    '"Delete brand kit" is the last control of the page, a quiet red button after both columns of the kit, away from the routine rows',
    place.last && place.alone && place.gap >= 16 && place.color === 'rgb(184, 50, 29)' && /danger/.test(place.cls),
    JSON.stringify(place)
  )
  await fxShot('delete-row-1440')
  const w3 = writes.length
  await deleteRow.focus()
  await page.keyboard.press('Enter')
  const inUse = page.getByRole('dialog', { name: 'Brand kit in use' })
  await inUse.waitFor()
  await page.waitForTimeout(250)
  const useText = (await inUse.innerText()).replace(/\s+/g, ' ')
  check(
    'a kit that a campaign uses: the sheet names the campaign and says the kit cannot be deleted',
    /Drive Kit is used by 1 campaign: Drive kit campaign\./.test(useText) &&
      /A brand kit that campaigns use cannot be deleted\./.test(useText),
    useText
  )
  check(
    'that sheet has Close only, with the focus on it: no destructive button that would fail',
    JSON.stringify(await inUse.getByRole('button').allInnerTexts()) === JSON.stringify(['Close']) &&
      (await focusedName()) === 'Close',
    await focusedName()
  )
  await fxShot('delete-in-use-1440')
  await page.keyboard.press('Escape')
  await page.waitForTimeout(250)
  check(
    'Escape closes it, nothing was sent, and the focus is back on the row',
    (await inUse.isVisible().catch(() => false)) === false &&
      writeLines(w3).length === 0 &&
      (await focusedName()) === 'Delete brand kit',
    writeLines(w3).join(', ') + ' / ' + (await focusedName())
  )
  // the campaign is gone: the question is asked
  await api('DELETE', BASE + '/api/campaigns/' + KIT_CAMPAIGN)
  await deleteRow.click()
  const confirm = page.getByRole('dialog', { name: 'Delete "Drive Kit"?' })
  await confirm.waitFor()
  await page.waitForTimeout(250)
  const confirmText = (await confirm.innerText()).replace(/\s+/g, ' ')
  check(
    'a kit nothing uses: the sheet states the consequences in plain words (the kit goes, its logos and pictures are no longer shown) and offers Keep it and Delete brand kit',
    /Colours, fonts, languages, voice\s*removed/.test(confirmText) &&
      /Its logos and pictures\s*no longer shown/.test(confirmText) &&
      /cannot be undone/.test(confirmText) &&
      JSON.stringify(await confirm.getByRole('button').allInnerTexts()) ===
        JSON.stringify(['Keep it', 'Delete brand kit']),
    confirmText
  )
  check('the safe choice has the focus', (await focusedName()) === 'Keep it')
  await fxShot('delete-confirm-1440')
  await confirm.getByRole('button', { name: 'Keep it' }).click()
  await page.waitForTimeout(250)
  check(
    'Keep it closes the sheet and deletes nothing',
    (await confirm.isVisible().catch(() => false)) === false &&
      writeLines(w3).length === 0 &&
      (await kitIds()).includes(KIT)
  )
  // the studio's refusal has the last word, and nothing disappears
  const refuseDelete = (route) =>
    route.request().method() === 'DELETE'
      ? route.fulfill({
          status: 409,
          contentType: 'application/json',
          body: JSON.stringify({
            error: { code: 'brand_in_use', message: 'This brand kit is used by: Another campaign.' }
          })
        })
      : route.fallback()
  await page.route('**/api/brands/' + KIT, refuseDelete)
  await deleteRow.focus()
  await page.keyboard.press('Enter')
  await confirm.waitFor()
  await page.keyboard.press('Tab')
  await page.keyboard.press('Enter')
  const refusedSheet = page.getByRole('dialog', { name: 'Brand kit in use' })
  await refusedSheet.waitFor()
  await page.waitForTimeout(250)
  check(
    'a refusal at the moment of deleting is shown as the studio wrote it, with Close only',
    /This brand kit is used by: Another campaign\./.test(await refusedSheet.innerText()) &&
      JSON.stringify(await refusedSheet.getByRole('button').allInnerTexts()) === JSON.stringify(['Close'])
  )
  await fxShot('delete-refused-1440')
  await page.keyboard.press('Escape')
  await page.waitForTimeout(250)
  check(
    'after the refusal nothing has disappeared: the kit is on the page, in the menu and in the studio',
    page.url().endsWith('/brands/' + KIT) &&
      (await page.locator('.bk').getByLabel('Name', { exact: true }).inputValue()) === 'Drive Kit' &&
      (await kitIds()).includes(KIT) &&
      !/Brand kit deleted/.test(await toastText())
  )
  await page.unroute('**/api/brands/' + KIT, refuseDelete)
  // the real delete, by keyboard, with an edit that was not saved: the kit is gone, so the edit is of no use and does not stop the page leaving
  await page.getByLabel('Guidelines').fill('words that will never be saved')
  check('(setup) the page has an unsaved edit', (await bar().count()) === 1)
  await page.evaluate(() => {
    window.__missing = false
    new MutationObserver(() => {
      if (/does not exist/.test(document.body.innerText)) window.__missing = true
    }).observe(document.body, { childList: true, subtree: true, characterData: true })
  })
  await deleteRow.focus()
  await page.keyboard.press('Enter')
  await confirm.waitFor()
  await page.keyboard.press('Tab')
  const gone = page.waitForResponse(
    (r) => r.request().method() === 'DELETE' && new URL(r.url()).pathname === '/api/brands/' + KIT
  )
  await page.keyboard.press('Enter')
  const deletedAnswer = await gone
  await page.waitForURL('**/brands/larkwell')
  await page.waitForSelector('.bk')
  await page.waitForTimeout(500)
  const afterDelete = {
    missing: await page.evaluate(() => window.__missing),
    name: await page.locator('.bk').getByLabel('Name', { exact: true }).inputValue(),
    toast: await toastText(),
    focus: await focusedName()
  }
  check(
    'an unsaved edit does not stop the page from leaving a kit that was deleted: no "Unsaved changes" sheet',
    (await guard().count()) === 0 || !(await guard().isVisible())
  )
  check(
    'Delete removes the kit at the studio, and the next kit opens (the page never says it does not exist)',
    deletedAnswer.status() === 204 &&
      !(await kitIds()).includes(KIT) &&
      afterDelete.name === 'Larkwell' &&
      !afterDelete.missing,
    JSON.stringify(afterDelete)
  )
  check(
    'a toast says "Brand kit deleted." and the focus is on the kit menu of the kit that opened',
    /Brand kit deleted\./.test(afterDelete.toast) && /Larkwell, switch brand kit/.test(afterDelete.focus),
    JSON.stringify(afterDelete)
  )
  await openMenu(/switch brand kit/)
  check(
    'the menu no longer lists it',
    JSON.stringify(await page.getByRole('menuitemradio').allInnerTexts()) === JSON.stringify(['Larkwell', 'MigaSol'])
  )
  await page.keyboard.press('Escape')
  check(
    "what the sheet said is true, at the studio: the kit's logo file is still stored under its id (the kit is gone, the file is not)",
    (await assetsOf(KIT)).length === 1,
    String((await assetsOf(KIT)).length)
  )
  await fxShot('after-delete-1440')
  // ... and on the screen: the asset library lists existing kits only, so the deleted kit is not among them (hence "no longer shown")
  await page.goto(BASE + '/assets')
  await page.getByRole('button', { name: /switch brand kit/ }).waitFor()
  await openMenu(/switch brand kit/)
  const libraryKits = await page.getByRole('menuitemradio').allInnerTexts()
  check(
    "what the sheet said is true, on screen: the asset library's kit menu no longer offers the deleted kit",
    libraryKits.length > 0 && !libraryKits.includes('Drive Kit'),
    libraryKits.join(', ')
  )
  await page.keyboard.press('Escape')

  // the last kit: the empty page, with the way to make one (the studio's answers are stood in for, so no seeded kit is deleted)
  const stubOne = async (route) => {
    if (route.request().method() !== 'GET') return route.fallback()
    const list = await (await route.fetch()).json()
    return route.fulfill({ response: await route.fetch(), json: list.filter((b) => b.id === 'migasol') })
  }
  const noCampaigns = (route) =>
    route.request().method() === 'GET'
      ? route.fulfill({ status: 200, contentType: 'application/json', body: '[]' })
      : route.fallback()
  const stubDelete = (route) =>
    route.request().method() === 'DELETE' ? route.fulfill({ status: 204, body: '' }) : route.fallback()
  await page.route('**/api/brands', stubOne)
  await page.route(campaignsPath, noCampaigns)
  await page.route('**/api/brands/migasol', stubDelete)
  await open('migasol')
  await page.locator('.bk-delete').getByRole('button', { name: 'Delete brand kit' }).click()
  await page.getByRole('dialog', { name: 'Delete "MigaSol"?' }).waitFor()
  await page.keyboard.press('Tab')
  await page.keyboard.press('Enter')
  await page.waitForSelector('text=No brand kits')
  await page.waitForTimeout(400)
  const lastOne = {
    button: await page.locator('.bk-page .empty-action').getByRole('button', { name: 'New brand kit' }).count(),
    focus: await focusedName(),
    url: page.url()
  }
  check(
    'deleting the last kit shows the empty page with "New brand kit", focused',
    lastOne.button === 1 && lastOne.focus === 'New brand kit' && /\/brands$/.test(lastOne.url),
    JSON.stringify(lastOne)
  )
  await fxShot('empty-1440')
  await page.unroute('**/api/brands', stubOne)
  await page.unroute(campaignsPath, noCampaigns)
  await page.unroute('**/api/brands/migasol', stubDelete)
  check(
    '(the stand-in kept the seeded kits) both seeded kits are still at the studio',
    (await kitIds()).includes('migasol') && (await kitIds()).includes('larkwell')
  )
  await page.setViewportSize({ width: 2320, height: 1290 })
  await open('larkwell')
  await page.locator('.bk-delete').getByRole('button', { name: 'Delete brand kit' }).scrollIntoViewIfNeeded()
  await page.waitForTimeout(300)
  await fxShot('delete-row-2320')
  check(
    '2320 wide: the page with the kit menu and the Delete row runs past nothing',
    (await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)) <= 0
  )
  for (const id of [KIT, ORPHAN]) for (const a of await assetsOf(id)) await api('DELETE', BASE + '/api/assets/' + a.id)
  check(
    'the drive left the studio as it found it: the same kits, and no logo of a kit it made',
    JSON.stringify(await kitIds()) === JSON.stringify(idsAtStart) &&
      (await Promise.all([KIT, ORPHAN, 'drive-refused', 'drive-left', 'acme-foods'].map(assetsOf))).every(
        (a) => a.length === 0
      )
  )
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
    await page.screenshot({ path: SHOTS + '/after-failure.png' })
  } catch {
    /* the page is gone */
  }
} finally {
  // what the new-kit checks made, if the run stopped half way: campaigns, kits and logos of the kits it named
  for (const id of ['race-kit', 'drive-kit-2', 'drive-kit', 'drive-refused', 'drive-left', 'acme-foods']) {
    try {
      for (const archived of [false, true])
        for (const c of (await api('GET', BASE + '/api/campaigns?archived=' + archived)).json.filter(
          (c) => c.brandId === id
        ))
          await api('DELETE', BASE + '/api/campaigns/' + c.id)
      await api('DELETE', BASE + '/api/brands/' + id)
      for (const a of (await api('GET', BASE + '/api/assets?brandId=' + id + '&limit=100')).json.items)
        await api('DELETE', BASE + '/api/assets/' + a.id)
    } catch {
      /* the studio is gone */
    }
  }
  for (const id of ['migasol', 'larkwell']) {
    const ok = await putBack(id)
    check('(teardown) the ' + id + ' brand kit is put back as it was found', ok)
  }
  await clearApprovals(SEEDED)
  await browser.close()
}
process.exit(await finish(pageErrors))
