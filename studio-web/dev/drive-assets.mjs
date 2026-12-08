/*
 * Drives the asset library and the asset picker in a real browser against a real studio server (no mock, and only the
 * placeholder provider: no image provider is ever called). It uses each item of the UX round for this area: the brand as a
 * menu button beside the title and remembered between visits, the search in the filter row, the count under the title;
 * a selection that follows what is shown; tags as chips that save at once (the quick typing that used to lose letters,
 * and the bulk panel); a candidate's decision under its preview and the next candidate selected after it; the three facts
 * and nothing the pipeline wrote for itself; the grouped usage with its sizes opening the creative in the editor;
 * the actions as a list with Delete last, red, and replaced by its reason when the picture is in use; no Duplicate; the
 * delete sheets (one picture, and a mixed selection); a long name that breaks only between words; and the picker's
 * search that only matches other types and its full-width empty state. Pictures it makes are removed again and the two
 * seeded campaigns are compared before and after.
 *
 *   node dev/drive-assets.mjs
 *
 * Needs: the development server (studio-web/dev/README.md) with the seeded workspace, on BASE (default
 * http://127.0.0.1:7070). Environment: BASE, SHOTS (a folder for screenshots), CHROME_PATH (optional).
 */
import {
  api,
  BASE,
  check,
  GUARD,
  launchBrowser,
  results,
  SHOTS,
  sleep,
  snapshot,
  snapshotDiff,
  until
} from './drive-lib.mjs'

const url = (p) => BASE + p
const BRAND_KEY = 'studio.assets.brand'
const CAMPAIGN = 'summer-refresh'
const PREFIX = 'drive-assets '
const formatBytes = (n) =>
  n < 1024 ? n + ' B' : n < 1024 * 1024 ? Math.round(n / 1024) + ' KB' : (n / (1024 * 1024)).toFixed(1) + ' MB'

const found = await snapshot()
const camp = (await api('GET', url('/api/campaigns/' + CAMPAIGN))).json
const brandId = camp.campaign.brandId
const product = camp.campaign.brief.products[0]
const heroBefore = camp.campaign.media?.[product.id]?.heroAssetId
/** What the product's pictures were when the script began: the flat picture, the product picture and the backdrop. */
const mediaBefore = camp.campaign.media?.[product.id] ?? {}
const brands = (await api('GET', url('/api/brands'))).json
const brandName = (id) => brands.find((b) => b.id === id).brand.name
const otherBrand = brands.find((b) => b.id !== brandId)
const listAssets = async (b, status = 'active', q = '') =>
  (
    await api(
      'GET',
      url('/api/assets?brandId=' + b + '&status=' + status + '&limit=100' + (q ? '&q=' + encodeURIComponent(q) : ''))
    )
  ).json.items
const getAsset = async (id) => await api('GET', url('/api/assets/' + id))
const created = []
/** Every picture of the kit as found (any state): a picture the studio makes by itself while the script chooses pictures, such as the plain backdrop made when a product is first shown alone, is not in it. */
const assetsFound = new Set(
  (await api('GET', url('/api/assets?brandId=' + brandId + '&limit=100&status=all'))).json.items.map((a) => a.id)
)
/** Puts the product's three pictures back as they were found: choosing a flat picture takes the product picture and the backdrop away, so each is chosen again. */
async function putMediaBack() {
  const mediaNow = async () =>
    (await api('GET', url('/api/campaigns/' + CAMPAIGN))).json.campaign.media?.[product.id] ?? {}
  if (mediaBefore.heroAssetId && (await mediaNow()).heroAssetId !== mediaBefore.heroAssetId)
    await api('POST', url('/api/assets/' + mediaBefore.heroAssetId + '/accept'), {
      campaignId: CAMPAIGN,
      useAsHeroFor: product.id
    })
  if (mediaBefore.productAssetId && (await mediaNow()).productAssetId !== mediaBefore.productAssetId)
    await api('POST', url('/api/assets/' + mediaBefore.productAssetId + '/accept'), {
      campaignId: CAMPAIGN,
      useAs: 'product',
      forProduct: product.id
    })
  if (mediaBefore.backdropAssetId && (await mediaNow()).backdropAssetId !== mediaBefore.backdropAssetId)
    await api('POST', url('/api/assets/' + mediaBefore.backdropAssetId + '/accept'), {
      campaignId: CAMPAIGN,
      useAs: 'backdrop',
      forProduct: product.id
    })
}

const browser = await launchBrowser()
const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 })
const page = await ctx.newPage()
page.setDefaultTimeout(12000)
const pageErrors = []
page.on('pageerror', (e) => pageErrors.push(String(e)))
page.on('console', (m) => m.type() === 'error' && pageErrors.push(m.text()))
page.on('response', (r) => r.status() >= 500 && pageErrors.push(r.status() + ' ' + r.url()))
const shot = (name, sel) =>
  sel
    ? page
        .locator(sel)
        .first()
        .screenshot({ path: SHOTS + '/assets-' + name + '.png' })
    : page.screenshot({ path: SHOTS + '/assets-' + name + '.png' })
const text = (sel) => page.locator(sel).first().innerText()
const tile = (name) => page.locator('button[aria-label="Select ' + name + '"]')
const mark = (name) => page.locator('[role="checkbox"][aria-label="Mark ' + name + '"]')
const paneName = async () =>
  (await page.locator('.al-detail .ad-name h2').count()) ? (await text('.al-detail .ad-name h2')).trim() : ''
const goLibrary = async (path = '/assets') => {
  await page.goto(url(path))
  await page.waitForSelector('.al-thumb', { timeout: 20000 })
  await page.waitForTimeout(300)
}
const y = (sel) =>
  page
    .locator(sel)
    .first()
    .evaluate((el) => el.getBoundingClientRect().top)
const bottom = (sel) =>
  page
    .locator(sel)
    .first()
    .evaluate((el) => el.getBoundingClientRect().bottom)
const tagsOf = async (id) => (await getAsset(id)).json.tags
const savedShown = async () =>
  !!(await until(async () => (await page.locator('.al-detail .saved-in').count()) > 0, 5000))

try {
  // ---- setup: pictures of its own, and candidates from the placeholder provider
  const heroAsset = (await listAssets(brandId)).find((a) => a.kind === 'hero' && !a.provenance.placeholder)
  const heroBytes = Buffer.from(await (await fetch(url('/api/assets/' + heroAsset.id + '/original'))).arrayBuffer())
  const logoAsset = (await listAssets(brandId)).find((a) => a.kind === 'logo')
  const logoBytes = Buffer.from(await (await fetch(url('/api/assets/' + logoAsset.id + '/original'))).arrayBuffer())
  async function upload(name, kind, bytes, type, tags = []) {
    const f = new FormData()
    f.append('file', new Blob([bytes], { type }), 'drive.' + (type === 'image/png' ? 'png' : 'jpg'))
    f.append('meta', JSON.stringify({ brandId, kind, name, tags }))
    const res = await fetch(url('/api/assets'), { method: 'POST', headers: GUARD, body: f })
    const a = await res.json()
    if (!a.id) throw new Error('upload of "' + name.slice(0, 30) + '" refused: ' + JSON.stringify(a).slice(0, 120))
    created.push(a.id)
    return a
  }
  const alpha = await upload(PREFIX + 'alpha', 'lifestyle', heroBytes, 'image/jpeg', ['ocean', 'beach'])
  const beta = await upload(PREFIX + 'beta', 'background', logoBytes, 'image/png')
  const gamma = await upload(PREFIX + 'gamma', 'lifestyle', heroBytes, 'image/jpeg', ['ocean', 'sun'])
  const longName =
    PREFIX + 'extraordinarily descriptive retouched picture name that goes on for a good while, breaking between words'
  const long = await upload(longName, 'lifestyle', heroBytes, 'image/jpeg')
  const unbroken = 'u'.repeat(70)
  const solid = await upload(PREFIX + unbroken, 'lifestyle', heroBytes, 'image/jpeg')
  const candidates = []
  for (let i = 0; i < 3; i++) {
    const gen = await api('POST', url('/api/campaigns/' + CAMPAIGN + '/generations'), {
      productId: product.id,
      shape: '1:1',
      count: 1,
      provider: 'placeholder'
    })
    const job = await until(async () => {
      const j = (await api('GET', url('/api/jobs/' + gen.json.jobId))).json
      return j && ['succeeded', 'failed', 'cancelled'].includes(j.status) ? j : undefined
    }, 30000)
    for (const id of job?.result?.assetIds ?? []) {
      candidates.push(id)
      created.push(id)
    }
  }
  check(
    '(setup) five pictures uploaded and three candidates made by the placeholder provider',
    created.length === 8 && candidates.length === 3,
    created.length + ' created'
  )

  // ---- 1. the brand beside the title, remembered; search in the filter row; the count under the title
  await goLibrary()
  const firstCount = (await listAssets(brandId)).length
  const brandBtn = page.getByRole('button', { name: brandName(brandId) + ', switch brand kit' })
  const headBox = await page.locator('.pagehdr h1').boundingBox()
  const btnBox = await brandBtn.boundingBox()
  check(
    'the brand is a menu button on the title row, to the right of the title',
    !!btnBox &&
      btnBox.x > headBox.x + headBox.width - 4 &&
      Math.abs(btnBox.y + btnBox.height / 2 - (headBox.y + headBox.height / 2)) < 30,
    JSON.stringify([btnBox, headBox])
  )
  check(
    'there is no row of brand segments any more',
    (await page.getByRole('group', { name: 'Brand kit' }).count()) === 0
  )
  const countBox = await page.locator('.al-count').boundingBox()
  check(
    'the count sits under the title (as on Campaigns) and is the real number',
    (await text('.al-count')).trim() === firstCount + (firstCount === 1 ? ' asset' : ' assets') &&
      countBox.y >= headBox.y + headBox.height - 2 &&
      Math.abs(countBox.x - headBox.x) < 4,
    JSON.stringify([countBox, headBox]) + ' ' + (await text('.al-count'))
  )
  check(
    'the only line under the title is the count, no description sentence',
    (await page.locator('.pagehdr p').count()) === 1 && (await page.locator('.pagehdr p .al-count').count()) === 1
  )
  check(
    'the search sits in the filter row, not in the header',
    (await page.locator('.al-filters input[type="search"]').count()) === 1 &&
      (await page.locator('.pagehdr input').count()) === 0
  )
  await brandBtn.click()
  const menuItems = await page
    .locator('[role="menu"] [role^="menuitem"]')
    .evaluateAll((els) => els.map((e) => [e.textContent.trim(), e.getAttribute('aria-checked')]))
  check(
    'the menu lists every brand kit, the current one checked',
    JSON.stringify(menuItems) ===
      JSON.stringify(brands.map((b) => [b.brand.name, b.id === brandId ? 'true' : 'false'])),
    JSON.stringify(menuItems)
  )
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: brandName(brandId) + ', switch brand kit' }).click()
  await page.locator('[role="menu"]').getByText(otherBrand.brand.name, { exact: true }).click()
  const otherCount = (await listAssets(otherBrand.id)).length
  await until(async () => (await text('.al-count')).startsWith(String(otherCount) + ' asset'), 8000)
  check(
    'choosing another brand shows its pictures and its count',
    (await text('.al-count')).startsWith(String(otherCount) + ' asset') &&
      (await page.locator('.al-thumb').count()) === otherCount,
    await text('.al-count')
  )
  check(
    'the choice is remembered in the browser',
    (await page.evaluate((k) => localStorage.getItem(k), BRAND_KEY)) === otherBrand.id
  )
  await page.reload()
  await page.waitForSelector('.al-thumb')
  check(
    'after a reload the library opens on that brand',
    (await page.getByRole('button', { name: otherBrand.brand.name + ', switch brand kit' }).count()) === 1
  )
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Campaigns' }).click()
  await page.waitForTimeout(500)
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Asset library' }).click()
  await page.waitForSelector('.al-thumb')
  check(
    'after leaving the page and coming back it still does',
    (await page.getByRole('button', { name: otherBrand.brand.name + ', switch brand kit' }).count()) === 1
  )
  await page.evaluate((k) => localStorage.setItem(k, 'a-kit-that-is-gone'), BRAND_KEY)
  await page.reload()
  await page.waitForSelector('.al-thumb')
  check(
    'a remembered kit that no longer exists is not an error: the first kit is shown',
    (await page.getByRole('button', { name: brandName(brands[0].id) + ', switch brand kit' }).count()) === 1
  )
  // by keyboard alone: Enter opens the menu with the focus on its first item, one arrow down, Enter chooses the second
  await page.getByRole('button', { name: brandName(brands[0].id) + ', switch brand kit' }).focus()
  await page.keyboard.press('Enter')
  await page.keyboard.press('ArrowDown')
  await page.keyboard.press('Enter')
  await page.waitForTimeout(500)
  check(
    'the menu works from the keyboard alone (Enter, arrow, Enter)',
    (await page.evaluate((k) => localStorage.getItem(k), BRAND_KEY)) === brands[1].id &&
      (await page.getByRole('button', { name: brands[1].brand.name + ', switch brand kit' }).count()) === 1
  )
  await page.evaluate(([k, v]) => localStorage.setItem(k, v), [BRAND_KEY, brandId])
  await goLibrary()
  await shot('01-library')

  // ---- 1b. W3.5 the tab says what it holds; W3.14 the name under a picture selects it; W2.13 the pane ends where the page's margin does
  {
    const tabs = (await page.locator('.al-filters .seg button').allInnerTexts()).map((t) => t.trim())
    check(
      'W3.5 the status tabs are Library, Candidates, Rejected, and Library is the one open',
      tabs.join('|') === 'Library|Candidates|Rejected' &&
        (await page.locator('.al-filters .seg button[data-value="active"]').getAttribute('aria-pressed')) === 'true',
      tabs.join('|')
    )
    check(
      'W3.5 no tab is called "In use" (a picture uploaded a moment ago is in the Library, used nowhere)',
      !tabs.includes('In use')
    )
    const justUploaded = created[0]
    const justName = (await getAsset(justUploaded)).json.name
    await page
      .locator('.al-tile', { has: page.locator('button[aria-label="Select ' + justName + '"]') })
      .locator('.al-cap b')
      .click()
    await page.waitForSelector('.al-detail .ad-name')
    check(
      'W3.14 clicking the name under a thumbnail selects the picture, and its pane opens',
      (await paneName()) === justName && (await tile(justName).getAttribute('aria-pressed')) === 'true',
      (await paneName()) + ' / ' + justName
    )
    check(
      'W3.14 the name looks clickable (pointer cursor)',
      (await page
        .locator('.al-tile', { has: page.locator('button[aria-label="Select ' + justName + '"]') })
        .locator('.al-cap')
        .evaluate((el) => getComputedStyle(el).cursor)) === 'pointer'
    )
    const edges = await page.evaluate(() => ({
      pane: document.querySelector('.al-detail-in').getBoundingClientRect().right,
      margin: innerWidth - parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--gutter'))
    }))
    check(
      "W2.13 the pane ends exactly at the page's right margin (the same edge as the top bar's content), not past it",
      Math.abs(edges.pane - edges.margin) < 0.6,
      JSON.stringify(edges)
    )
    await shot('01b-pane')
    await page.screenshot({ path: SHOTS + '/shots/fx-W2.13-pane-1440.png' })
    await page.screenshot({
      path: SHOTS + '/shots/fx-W3.5-library-tab.png',
      clip: { x: 0, y: 0, width: 1440, height: 420 }
    })
    await goLibrary() // the selection starts empty for the steps that follow
  }

  // ---- 2. the selection follows what is shown
  await mark(PREFIX + 'alpha').click()
  await mark(PREFIX + 'beta').click()
  await mark(PREFIX + 'gamma').click()
  await page.waitForSelector('text=3 assets selected')
  await page.getByRole('button', { name: /^Background/ }).click()
  await until(async () => !(await page.locator('text=3 assets selected').count()), 5000)
  check(
    'a type filter takes the pictures it hides out of the selection: the pane shows the one that is left',
    (await paneName()) === PREFIX + 'beta' && (await page.getByText(/Delete 3/).count()) === 0,
    await paneName()
  )
  await page.getByRole('button', { name: /^All/ }).click()
  await tile(PREFIX + 'alpha').click()
  await page.waitForSelector('.al-detail .ad-name')
  await page.getByRole('button', { name: /^Background/ }).click()
  await until(async () => (await page.locator('.al-detail .ad-panel').count()) === 0, 5000)
  check(
    'with one picture selected, filtering it away empties the pane',
    (await page.locator('.al-detail .al-none').count()) === 1 &&
      (await page.locator('.al-detail .ad-panel').count()) === 0
  )
  await page.getByRole('button', { name: /^All/ }).click()
  await mark(PREFIX + 'alpha').click()
  await mark(PREFIX + 'gamma').click()
  await page.waitForSelector('text=2 assets selected')
  await page.getByLabel('Search assets').fill('alpha')
  await until(async () => (await paneName()) === PREFIX + 'alpha', 8000)
  check(
    'a search takes the pictures it hides out of the selection too',
    (await paneName()) === PREFIX + 'alpha' && (await page.locator('text=2 assets selected').count()) === 0,
    await paneName()
  )
  check(
    'the count reads as a result count while searching',
    /^1 result$/.test((await text('.al-count')).trim()),
    await text('.al-count')
  )
  await page.getByLabel('Search assets').fill('')
  await page.waitForTimeout(600)

  // ---- 3. tags are chips that save at once
  await tile(PREFIX + 'gamma').click()
  await page.waitForSelector('.al-detail .tf-input')
  check(
    'tags are a chip field: no "Add tags" button, no "Separate with commas" line',
    (await page.getByRole('button', { name: 'Add tags' }).count()) === 0 &&
      !(await text('.al-detail')).includes('Separate with commas')
  )
  check(
    'the chips show the stored tags',
    JSON.stringify(await page.locator('.al-detail .tf-chip .tf-text').allInnerTexts()) ===
      JSON.stringify(['ocean', 'sun'])
  )
  await page.locator('.al-detail .tf-input').click()
  await page.keyboard.type('Glow')
  await page.keyboard.press('Enter')
  await page.keyboard.type('#Evening')
  await page.keyboard.press('Enter')
  check('"Saved" appears after the server has answered', await savedShown())
  await until(async () => (await tagsOf(gamma.id)).length === 4, 8000)
  check(
    'two quick additions are both stored, in lower case and without the hash',
    JSON.stringify(await tagsOf(gamma.id)) === JSON.stringify(['ocean', 'sun', 'glow', 'evening']),
    JSON.stringify(await tagsOf(gamma.id))
  )
  // typing a note and then a tag straight away used to wipe the first letter of the tag when the note's save came back
  await page.locator('.al-detail textarea').click()
  await page.keyboard.type('Sunset by the pier')
  await page.locator('.al-detail .tf-input').click()
  const notesSaved = !!(await until(
    async () => (await page.locator('.al-detail .field:has(textarea) .saved-in').count()) > 0,
    6000
  ))
  await page.keyboard.type('dusk')
  await page.keyboard.press('Enter')
  await until(
    async () =>
      (await tagsOf(gamma.id)).includes('dusk') && (await getAsset(gamma.id)).json.description === 'Sunset by the pier',
    8000
  )
  check(
    'a note followed at once by a tag keeps every letter of both',
    (await tagsOf(gamma.id)).includes('dusk') && (await getAsset(gamma.id)).json.description === 'Sunset by the pier',
    JSON.stringify(await tagsOf(gamma.id))
  )
  check('the notes field says "Saved" too, after the server answered', notesSaved)
  await page.getByRole('button', { name: 'Remove glow' }).click()
  await until(async () => !(await tagsOf(gamma.id)).includes('glow'), 8000)
  check(
    'the cross on a chip removes the tag',
    !(await tagsOf(gamma.id)).includes('glow'),
    JSON.stringify(await tagsOf(gamma.id))
  )
  await page.locator('.al-detail .tf-input').click()
  await page.keyboard.press('Backspace')
  await page.keyboard.press('Backspace')
  await until(async () => !(await tagsOf(gamma.id)).includes('dusk'), 8000)
  check(
    'Backspace twice in the empty field removes the last chip',
    JSON.stringify(await tagsOf(gamma.id)) === JSON.stringify(['ocean', 'sun', 'evening']),
    JSON.stringify(await tagsOf(gamma.id))
  )
  // the bulk panel: the tags all of them share
  await mark(PREFIX + 'alpha').click()
  await page.waitForSelector('text=2 assets selected')
  check(
    'the bulk panel shows the tags every selected picture shares',
    JSON.stringify(await page.locator('.al-detail .tf-chip .tf-text').allInnerTexts()) === JSON.stringify(['ocean']),
    JSON.stringify(await page.locator('.al-detail .tf-chip .tf-text').allInnerTexts())
  )
  await page.locator('.al-detail .tf-input').click()
  await page.keyboard.type('shared')
  await page.keyboard.press('Enter')
  await until(
    async () => (await tagsOf(alpha.id)).includes('shared') && (await tagsOf(gamma.id)).includes('shared'),
    10000
  )
  check(
    'a tag added in the bulk panel is added to every picture, each keeping its own',
    (await tagsOf(alpha.id)).join() === 'ocean,beach,shared' &&
      (await tagsOf(gamma.id)).join() === 'ocean,sun,evening,shared',
    (await tagsOf(alpha.id)).join() + ' | ' + (await tagsOf(gamma.id)).join()
  )
  await page.getByRole('button', { name: 'Remove ocean' }).click()
  await until(
    async () => !(await tagsOf(alpha.id)).includes('ocean') && !(await tagsOf(gamma.id)).includes('ocean'),
    10000
  )
  check(
    'a tag removed in the bulk panel is removed from every picture',
    (await tagsOf(alpha.id)).join() === 'beach,shared' && (await tagsOf(gamma.id)).join() === 'sun,evening,shared',
    (await tagsOf(alpha.id)).join() + ' | ' + (await tagsOf(gamma.id)).join()
  )
  check(
    'the bulk panel has no "Add tags" button either',
    (await page.getByRole('button', { name: 'Add tags' }).count()) === 0
  )
  await shot('03-bulk', '.al-detail')

  // ---- 4. the pane, in order; the facts; no Duplicate; the actions as a list
  await tile(PREFIX + 'beta').click()
  await page.waitForSelector('.al-detail .ad-facts')
  const betaNow = (await getAsset(beta.id)).json
  const rowsOf = async (sel) =>
    page
      .locator(sel)
      .evaluateAll((rows) =>
        rows.map((r) => [
          r.querySelector('.lrow-title')?.textContent?.trim(),
          r.querySelector('.lrow-trail')?.textContent?.trim()
        ])
      )
  const facts = await rowsOf('.al-detail .ad-facts .lrow')
  check(
    'the facts are three rows: Size, Source, Added',
    facts.map((f) => f[0]).join() === 'Size,Source,Added',
    JSON.stringify(facts)
  )
  check(
    'Size says dimensions, weight and format in one line, and "transparent" when it is',
    facts[0][1] ===
      betaNow.file.width +
        ' × ' +
        betaNow.file.height +
        ' · ' +
        formatBytes(betaNow.file.bytes) +
        ' · PNG, transparent',
    facts[0][1]
  )
  check(
    'Source says "Uploaded" and Added says when',
    facts[1][1] === 'Uploaded' && facts[2][1].startsWith('Today '),
    JSON.stringify(facts)
  )
  const orderY = [
    await y('.al-detail .ad-prev'),
    await y('.al-detail .ad-name'),
    await y('.al-detail [aria-label="Actions"]'),
    await y('.al-detail .ad-facts'),
    await y('.al-detail .ad-used'),
    await y('.al-detail .tf'),
    await y('.al-detail textarea')
  ]
  check(
    'the pane runs in order: preview, name, actions, facts, usage, tags, notes',
    orderY.every((v, i) => i === 0 || v > orderY[i - 1]),
    orderY.map(Math.round).join(' < ')
  )
  const acts = await rowsOf('.al-detail [aria-label="Actions"] .lrow')
  check(
    'the actions are a list of Rename, Download original, Delete',
    acts.map((a) => a[0]).join() === 'Rename,Download original,Delete',
    JSON.stringify(acts)
  )
  const delRow = page.locator('.al-detail [aria-label="Actions"] .lrow').last()
  check(
    'Delete is the last row and in the danger tone',
    (await delRow.getAttribute('class')).includes('lrow-danger') &&
      (await delRow.evaluate((el) => getComputedStyle(el.querySelector('.lrow-title')).color)) === 'rgb(184, 50, 29)'
  )
  check('there is no Duplicate in the pane', (await page.getByRole('button', { name: /Duplicate/ }).count()) === 0)
  check(
    'the pane prints no pipeline sentence, no identifier and no aspect ratio',
    !/Aspect ratio|Provider|Dimensions|examples\/|pipeline run|ast_[a-z0-9]{6}/.test(await text('.al-detail')),
    (await text('.al-detail')).slice(0, 80)
  )
  // Rename from the list
  await page.locator('.al-detail [aria-label="Actions"]').getByRole('button', { name: 'Rename' }).click()
  await page
    .locator('.al-detail input')
    .first()
    .fill(PREFIX + 'beta two')
  await page.keyboard.press('Enter')
  await until(async () => (await getAsset(beta.id)).json.name === PREFIX + 'beta two', 8000)
  check('Rename works from its row', (await getAsset(beta.id)).json.name === PREFIX + 'beta two')
  await api('PATCH', url('/api/assets/' + beta.id), { name: PREFIX + 'beta' })
  await page.reload()
  await page.waitForSelector('.al-thumb')

  // ---- 5. usage, grouped
  const library = await listAssets(brandId)
  let usedAsset
  let usage = []
  for (const a of library) {
    const u = (await api('GET', url('/api/assets/' + a.id + '/usage'))).json
    if (u.filter((d) => d.role === 'creative').length > usage.filter((d) => d.role === 'creative').length) {
      usedAsset = a
      usage = u
    }
  }
  const groupKeys = [...new Set(usage.filter((d) => d.campaignId).map((d) => d.campaignId + '/' + d.productId))]
  const firstGroup = groupKeys[0]
  const inFirst = usage.filter((d) => d.campaignId + '/' + d.productId === firstGroup)
  const creativesFirst = inFirst.filter((d) => d.role === 'creative')
  await tile(usedAsset.name).click()
  await page.waitForSelector('.al-detail .ad-used .glist')
  await page.waitForTimeout(400)
  const groupsOnScreen = await page.locator('.al-detail .ad-used [role="list"]').count()
  const brandUses = usage.some((d) => d.brandId && !d.campaignId) ? 1 : 0
  check(
    'usage is one sheet per campaign and product, not one row per creative',
    groupsOnScreen === groupKeys.length + brandUses,
    groupsOnScreen + ' sheets for ' + usage.length + ' entries'
  )
  const firstRow = page.locator('.al-detail .ad-used [role="list"]').first().locator('.lrow').first()
  const rowText = (await firstRow.innerText()).replace(/\s+/g, ' ')
  const d0 = inFirst[0]
  check(
    'a row reads "<Campaign> · <Product>", the role word and Open',
    rowText.includes(d0.campaignName + ' · ' + d0.productName) &&
      /Flat picture|Reference|In creatives/.test(rowText) &&
      rowText.includes('Open'),
    rowText
  )
  const disclosure = page.locator('.al-detail .ad-used [role="list"]').first().locator('button[aria-expanded]')
  check(
    'the creatives are behind a disclosure that says how many, closed at first',
    (await disclosure.innerText()).replace(/\s+/g, ' ').startsWith(creativesFirst.length + ' creatives') &&
      (await disclosure.getAttribute('aria-expanded')) === 'false',
    (await disclosure.innerText()).replace(/\s+/g, ' ')
  )
  check(
    'closed, none of the sizes can be reached',
    (await page.locator('.al-detail .ad-used [role="list"]').first().locator('a.lrow:visible').count()) === 1
  )
  await disclosure.click()
  await page.waitForTimeout(400)
  const sizeIds = [...new Set(creativesFirst.map((d) => d.formatId))]
  const openBody = page.locator('.al-detail .ad-used [role="list"]').first().locator('.ad-sizes .disc-body')
  const sizeRows = openBody.locator('.lrow')
  check(
    'opened, it lists exactly one row to a size, not one to a creative',
    (await sizeRows.count()) === sizeIds.length && sizeIds.length < creativesFirst.length,
    (await sizeRows.count()) + ' rows for ' + sizeIds.length + ' sizes and ' + creativesFirst.length + ' creatives'
  )
  const editorPath = (d) => '/campaigns/' + d.campaignId + '/editor/' + d.key
  const hrefs = await openBody.locator('a').evaluateAll((as) => as.map((a) => new URL(a.href).pathname))
  check(
    'every creative is reachable through exactly one link, and no other link is there',
    hrefs.length === creativesFirst.length &&
      JSON.stringify([...hrefs].sort()) === JSON.stringify(creativesFirst.map(editorPath).sort()),
    hrefs.length + ' links for ' + creativesFirst.length + ' creatives'
  )
  const rowTitles = await sizeRows.evaluateAll((rows) =>
    rows.map((r) => r.querySelector('.lrow-title')?.textContent?.trim())
  )
  check(
    'each size row is titled with the size name',
    JSON.stringify(rowTitles) ===
      JSON.stringify(sizeIds.map((id) => creativesFirst.find((d) => d.formatId === id).formatName)),
    JSON.stringify(rowTitles.slice(0, 3))
  )
  const pick = creativesFirst[Math.min(3, creativesFirst.length - 1)]
  const langName = { en: 'English', 'es-MX': 'Spanish (Mexico)' }[pick.locale] ?? pick.locale
  const pickLink = openBody.locator('a[href$="/editor/' + pick.key + '"]')
  check(
    'a language mark says its language by name for a screen reader, and is a short word on screen',
    (await pickLink.count()) === 1 &&
      (await pickLink.getAttribute('aria-label')) === pick.formatName + ', ' + langName &&
      langName.startsWith((await pickLink.innerText()).trim()) &&
      (await pickLink.innerText()).trim().length > 0,
    (await pickLink.getAttribute('aria-label')) + ' / ' + (await pickLink.innerText())
  )
  const paneAll = await text('.al-detail')
  check(
    'no locale code, creative key or sentence for an engineer is in the pane',
    !/\b[a-z]{2}-[A-Z]{2}\b/.test(paneAll) &&
      !paneAll.includes('in the campaign') &&
      !paneAll.includes(pick.key) &&
      !/Creative [a-z-]+\//.test(paneAll),
    paneAll.slice(0, 60)
  )
  await shot('05-usage', '.al-detail')
  await pickLink.click()
  await page.waitForURL('**/campaigns/' + pick.campaignId + '/editor/' + pick.key, { timeout: 15000 })
  check(
    'a size opens THAT creative in the editor',
    page.url().endsWith('/campaigns/' + pick.campaignId + '/editor/' + pick.key),
    page.url()
  )
  await page.waitForSelector('section[aria-label="Canvas"]', { timeout: 20000 })
  await page.goBack()
  await page.waitForSelector('.al-thumb')
  await page.waitForTimeout(300)
  // Open goes to the campaign
  await tile(usedAsset.name).click()
  await page.waitForSelector('.al-detail .ad-used a.lrow')
  await page.locator('.al-detail .ad-used a.lrow', { hasText: 'Open' }).first().click()
  await page.waitForURL('**/campaigns/' + d0.campaignId, { timeout: 10000 })
  check('Open goes to the campaign', page.url().endsWith('/campaigns/' + d0.campaignId), page.url())
  await goLibrary()

  // ---- 6. in use: Delete is replaced by its reason; unused: a sheet that says it cannot be undone
  await tile(usedAsset.name).click()
  await page.waitForSelector('.al-detail [aria-label="Actions"]')
  const campaignsUsing = new Set(usage.filter((d) => d.campaignId).map((d) => d.campaignId)).size
  const inUseRow = page.locator('.al-detail [aria-label="Actions"] .lrow').last()
  await until(async () => (await inUseRow.innerText()).includes('Used in'), 8000)
  const inUseText = (await inUseRow.innerText()).replace(/\s+/g, ' ')
  check(
    'a picture in use shows "Used in N campaigns" on a disabled Delete row',
    (await inUseRow.getAttribute('aria-disabled')) === 'true' &&
      inUseText.includes('Delete') &&
      inUseText.includes('Used in ' + campaignsUsing + (campaignsUsing === 1 ? ' campaign' : ' campaigns')),
    inUseText
  )
  await inUseRow.click({ force: true })
  await page.waitForTimeout(400)
  check('and pressing it opens nothing', (await page.locator('dialog[open]').count()) === 0)
  await tile(PREFIX + 'beta').click()
  await page.waitForSelector('.al-detail [aria-label="Actions"]')
  await until(
    async () =>
      (await page.locator('.al-detail [aria-label="Actions"] .lrow').last().getAttribute('aria-disabled')) !== 'true',
    5000
  )
  await page.locator('.al-detail [aria-label="Actions"] .lrow').first().focus()
  await page.keyboard.press('Tab')
  await page.keyboard.press('Tab')
  const focused = await page.evaluate(() => ({
    text: document.activeElement?.textContent?.trim(),
    ring: getComputedStyle(document.activeElement).boxShadow
  }))
  check(
    'Delete is reachable by keyboard and shows a focus ring',
    focused.text.startsWith('Delete') && focused.ring !== 'none' && focused.ring.includes('rgb'),
    JSON.stringify(focused)
  )
  await page.keyboard.press('Enter')
  await page.waitForSelector('dialog[open]')
  const sheet1 = (await text('dialog[open]')).replace(/\s+/g, ' ')
  check(
    'the sheet is for this picture only and says it cannot be undone',
    sheet1.includes('Delete "' + PREFIX + 'beta"?') && sheet1.includes('cannot be undone'),
    sheet1
  )
  await shot('06-delete-sheet')
  await page.keyboard.press('Escape')
  await page.waitForTimeout(300)
  check(
    'Escape keeps the picture',
    (await page.locator('dialog[open]').count()) === 0 && (await getAsset(beta.id)).status === 200
  )
  await page.locator('.al-detail [aria-label="Actions"] .lrow').last().click()
  await page.waitForSelector('dialog[open]')
  await page.locator('dialog[open]').getByRole('button', { name: 'Delete', exact: true }).click()
  await until(async () => (await getAsset(beta.id)).status === 404, 8000)
  check(
    'Delete in the sheet deletes it',
    (await getAsset(beta.id)).status === 404 && (await tile(PREFIX + 'beta').count()) === 0
  )
  created.splice(created.indexOf(beta.id), 1)
  check('the pane is empty again', (await page.locator('.al-detail .al-none').count()) === 1)

  // a mixed selection: two that can go and one in use
  await mark(PREFIX + 'alpha').click()
  await mark(PREFIX + 'gamma').click()
  await mark(usedAsset.name).click()
  await page.waitForSelector('text=3 assets selected')
  const bulkRows = await rowsOf('.al-detail [aria-label="Actions"] .lrow')
  check(
    'the bulk actions are a list too: Clear selection, then Delete 3 last',
    bulkRows.map((r) => r[0]).join() === 'Clear selection,Delete 3',
    JSON.stringify(bulkRows)
  )
  await page.locator('.al-detail [aria-label="Actions"] .lrow').last().click()
  await page.waitForSelector('dialog[open]')
  await until(async () => (await text('dialog[open]')).includes('Delete 2 of 3?'), 8000)
  const sheet2 = (await text('dialog[open]')).replace(/\s+/g, ' ')
  check(
    'the sheet says "Delete 2 of 3?", names who goes and who stays, with the numbers',
    sheet2.includes('Delete 2 of 3?') &&
      sheet2.includes(PREFIX + 'alpha') &&
      sheet2.includes(PREFIX + 'gamma') &&
      sheet2.includes(usedAsset.name + ' is in use and stays') &&
      /Deleted for good\s*2/.test(sheet2) &&
      /stay\s*1/.test(sheet2),
    sheet2
  )
  await shot('06b-delete-mixed')
  await page.locator('dialog[open]').getByRole('button', { name: 'Keep them' }).click()
  check(
    '"Keep them" deletes nothing',
    (await getAsset(alpha.id)).status === 200 && (await getAsset(gamma.id)).status === 200
  )
  await page.locator('.al-detail [aria-label="Actions"] .lrow').last().click()
  await page.waitForSelector('dialog[open]')
  await until(async () => (await text('dialog[open]')).includes('Delete 2 of 3?'), 8000)
  await page.locator('dialog[open]').getByRole('button', { name: 'Delete 2', exact: true }).click()
  await until(async () => (await getAsset(alpha.id)).status === 404 && (await getAsset(gamma.id)).status === 404, 10000)
  check(
    'Delete 2 deletes the two that were free and leaves the one in use',
    (await getAsset(alpha.id)).status === 404 &&
      (await getAsset(gamma.id)).status === 404 &&
      (await getAsset(usedAsset.id)).status === 200
  )
  created.splice(created.indexOf(alpha.id), 1)
  created.splice(created.indexOf(gamma.id), 1)

  // ---- 7. a long name breaks only between words
  await tile(longName).click()
  await page.waitForSelector('.al-detail .ad-name h2')
  const broke = await page.locator('.al-detail .ad-name h2').evaluate((h) => {
    const words = []
    const walker = document.createTreeWalker(h, NodeFilter.SHOW_TEXT)
    const node = walker.nextNode()
    const t = node.textContent
    let i = 0
    for (const w of t.split(' ')) {
      const r = document.createRange()
      r.setStart(node, i)
      r.setEnd(node, i + w.length)
      if (r.getClientRects().length > 1) words.push(w)
      i += w.length + 1
    }
    return {
      words,
      over: h.scrollWidth > h.clientWidth,
      style: getComputedStyle(h).wordBreak + ' ' + getComputedStyle(h).overflowWrap,
      lines: Math.round(h.getBoundingClientRect().height / parseFloat(getComputedStyle(h).lineHeight))
    }
  })
  check(
    'a long name wraps over several lines and no word is cut in two',
    broke.lines >= 3 && broke.words.length === 0 && !broke.over,
    JSON.stringify(broke)
  )
  await shot('07-long-name', '.al-detail')
  await tile(PREFIX + unbroken).click()
  await page.waitForTimeout(500)
  const wide = await page.locator('.al-detail .ad-name h2').evaluate((h) => ({
    over: h.scrollWidth > h.clientWidth,
    pane: document.querySelector('.al-detail').scrollWidth > document.querySelector('.al-detail').clientWidth
  }))
  check('a single word wider than the pane still stays inside it', !wide.over && !wide.pane, JSON.stringify(wide))
  check(
    'a different picture opens at the top of the pane',
    (await page.locator('.al-detail').evaluate((el) => el.scrollTop)) === 0
  )

  // ---- 8. candidates: the decision under the preview, and the next one selected
  const idOf = (src) => /\/assets\/([^/]+)\/thumbnail/.exec(src ?? '')?.[1]
  const idsShown = async () =>
    (await page.locator('button.al-thumb img').evaluateAll((imgs) => imgs.map((i) => i.getAttribute('src')))).map(idOf)
  const selectedId = async () =>
    idOf(await page.locator('button.al-thumb[aria-pressed="true"] img').first().getAttribute('src'))
  const paneId = async () => idOf(await page.locator('.al-detail .ad-prev img').first().getAttribute('src'))
  await page.getByRole('button', { name: 'Candidates' }).click()
  await until(async () => {
    const now = await idsShown()
    return candidates.every((id) => now.includes(id))
  }, 10000)
  const ids0 = await idsShown()
  check(
    'the candidates tab lists the candidates',
    candidates.every((id) => ids0.includes(id)),
    ids0.length + ' shown'
  )
  await page.locator('button.al-thumb').nth(0).click()
  await page.waitForSelector('.al-detail .ad-decide')
  const decideTop = await y('.al-detail .ad-decide')
  const nameBottom = await bottom('.al-detail .ad-name')
  check(
    'the decision sits directly under the preview and the name, above the actions and the facts',
    decideTop - nameBottom < 70 &&
      decideTop < (await y('.al-detail [aria-label="Actions"]')) &&
      decideTop < (await y('.al-detail .ad-facts')),
    decideTop + ' vs ' + nameBottom
  )
  await until(async () => (await text('.al-detail .ad-decide')).includes('Use for'), 8000)
  const buttons = (await page.locator('.al-detail .ad-decide button').allInnerTexts()).map((s) => s.trim())
  check(
    'it offers "Use for <product>" and Reject',
    buttons.join() === 'Use for ' + product.name + ',Reject',
    buttons.join()
  )
  const promptDisc = page.locator('.al-detail button[aria-expanded]', { hasText: 'Prompt' })
  check(
    'the prompt is behind a disclosure, closed',
    (await promptDisc.count()) === 1 && (await promptDisc.getAttribute('aria-expanded')) === 'false'
  )
  await promptDisc.click()
  await page.waitForTimeout(300)
  await shot('08-candidate', '.al-detail')
  const [first, second] = ids0
  check('the first candidate is the one selected', (await paneId()) === first)
  // by keyboard, as someone without a pointer does it: the button is gone once it has done its work, and the focus must not fall to the page
  await page.getByRole('button', { name: 'Reject', exact: true }).focus()
  await page.keyboard.press('Enter')
  await until(async () => (await getAsset(first)).json.status === 'rejected', 8000)
  await until(async () => (await idsShown()).length === ids0.length - 1, 5000)
  const ids1 = await idsShown()
  check(
    'Reject rejects it on the server and the tile leaves the candidates',
    (await getAsset(first)).json.status === 'rejected' && !ids1.includes(first) && ids1.length === ids0.length - 1,
    ids1.length + ' left'
  )
  const focusInPane = await until(
    async () => page.evaluate(() => !!document.activeElement?.closest('.al-detail')),
    3000
  )
  check(
    'after Reject by keyboard the focus is in the pane of the next candidate, not lost to the page',
    !!focusInPane,
    await page.evaluate(() => document.activeElement?.tagName + ' ' + (document.activeElement?.className ?? ''))
  )
  check(
    'the next candidate is selected, with its own decision showing',
    (await selectedId()) === second &&
      (await paneId()) === second &&
      (await page.locator('.al-detail .ad-decide').count()) === 1,
    (await selectedId()) + ' / ' + (await paneId())
  )
  // the primary button, from the keyboard
  await page.locator('.al-detail .ad-decide button').first().focus()
  await page.keyboard.press('Enter')
  await until(
    async () =>
      (await api('GET', url('/api/campaigns/' + CAMPAIGN))).json.campaign.media[product.id].heroAssetId === second,
    10000
  )
  const heroNow = (await api('GET', url('/api/campaigns/' + CAMPAIGN))).json.campaign.media[product.id].heroAssetId
  await until(async () => (await getAsset(second)).json.status === 'active', 8000)
  check(
    '"Use for <product>" accepts it and makes it that product\'s hero in one step',
    heroNow === second && (await getAsset(second)).json.status === 'active',
    heroNow
  )
  await until(async () => (await idsShown()).length === ids0.length - 2, 5000)
  const ids2 = await idsShown()
  check(
    'it leaves the candidates and the one after it is selected',
    !ids2.includes(second) &&
      ids2.length === ids0.length - 2 &&
      (await selectedId()) === ids2[0] &&
      (await paneId()) === ids2[0],
    ids2.length + ' left'
  )
  // put the hero back before anything else looks at it
  await putMediaBack()
  await api('POST', url('/api/campaigns/' + CAMPAIGN + '/review'), {}) // the creatives were out of date for a moment: the campaign opens on its brief again
  for (let n = 0; n < 6 && (await page.locator('.al-detail .ad-decide').count()) > 0; n++) {
    await page.getByRole('button', { name: 'Reject', exact: true }).click()
    await page.waitForTimeout(600)
  }
  check(
    'after the last candidate is decided the pane is empty and the tab says so',
    (await page.locator('.al-detail .al-none').count()) === 1 &&
      (await page.locator('.al-body').innerText()).includes('Nothing to review')
  )
  await page.getByRole('button', { name: 'Rejected' }).click()
  await until(async () => (await idsShown()).includes(first), 8000)
  await page.locator('button.al-thumb img[src*="' + first + '"]').click()
  await page.waitForSelector('.al-detail .ad-decide')
  check(
    'a rejected picture offers Restore',
    (await page.locator('.al-detail .ad-decide button').allInnerTexts()).map((s) => s.trim()).join() === 'Restore'
  )
  await page.getByRole('button', { name: 'Restore', exact: true }).click()
  await until(async () => (await getAsset(first)).json.status === 'active', 8000)
  await page.waitForTimeout(500)
  check(
    'Restore makes it active and it leaves the rejected tab',
    (await getAsset(first)).json.status === 'active' && !(await idsShown()).includes(first)
  )

  // ---- 9. the picker: a search that only matches other types, and an empty state as wide as the grid
  await page.goto(url('/campaigns/' + CAMPAIGN + '?focus=products')) // Products is a closed part of the brief for a campaign that exists
  await page.getByRole('button', { name: 'Change' }).first().waitFor()
  const nowCamp = (await api('GET', url('/api/campaigns/' + CAMPAIGN))).json.campaign
  const heroProduct = nowCamp.brief.products.find((p) => nowCamp.media?.[p.id]?.heroAssetId)
  const heroOfFirstChange = nowCamp.media[heroProduct.id].heroAssetId
  await page.getByRole('button', { name: 'Change' }).first().click()
  await page.getByRole('menuitem', { name: 'From library' }).click() // the hero's menu: From library, Upload, Generate
  await page.waitForSelector('.picker .pick')
  const firstPick = page.locator('.picker .pick').first()
  const firstPickSrc = await firstPick.locator('img').first().getAttribute('src')
  check(
    "the picker opened from a hero's Change lists that hero first, marked as selected and as Current",
    (await firstPick.getAttribute('aria-selected')) === 'true' &&
      (await firstPick.innerText()).includes('Current') &&
      idOf(firstPickSrc) === heroOfFirstChange &&
      (await page.locator('.picker .pick[aria-selected="true"]').count()) === 1,
    firstPickSrc + ' vs ' + heroOfFirstChange
  )
  await firstPick.click()
  await until(async () => (await page.locator('dialog[open]').count()) === 0, 5000)
  const heroAfterCurrent = (await api('GET', url('/api/campaigns/' + CAMPAIGN))).json.campaign.media[heroProduct.id]
    .heroAssetId
  check(
    'choosing the current picture just closes the picker and leaves the hero as it was',
    (await page.locator('dialog[open]').count()) === 0 && heroAfterCurrent === heroOfFirstChange,
    heroAfterCurrent
  )
  await page.getByRole('button', { name: 'Change' }).first().click()
  await page.getByRole('menuitem', { name: 'From library' }).click() // the hero's menu: From library, Upload, Generate
  await page.waitForSelector('.picker .pick')
  const kindsOffered = ['packshot', 'cutout', 'hero', 'lifestyle', 'reference']
  const logoMatches = (await listAssets(brandId, 'active', logoAsset.name)).filter(
    (a) => !kindsOffered.includes(a.kind)
  )
  await page.getByLabel('Search the library').fill(logoAsset.name)
  await until(async () => (await page.locator('.picker-empty').count()) === 1, 8000)
  const emptyText = (await text('.picker-empty')).replace(/\s+/g, ' ')
  check(
    'a search that matches only other types says so, with the count and the type',
    emptyText.includes('No match for "' + logoAsset.name + '"') &&
      emptyText.includes('Found ' + logoMatches.length) &&
      emptyText.includes('Logo lockup') &&
      emptyText.includes('not offered here') &&
      !/\ba (Icon|Exported)/.test(emptyText),
    emptyText
  )
  check('and offers no button for it', (await page.locator('.picker-empty button').count()) === 0)
  const widths = await page.evaluate(() => [
    document.querySelector('.picker-empty').getBoundingClientRect().width,
    document.querySelector('.picker').getBoundingClientRect().width
  ])
  check(
    'the empty state is as wide as the grid, not squeezed into one cell',
    widths[0] >= widths[1] * 0.9,
    widths.join(' / ')
  )
  await shot('09-picker-logo', 'dialog[open]')
  await page.getByLabel('Search the library').fill('zzzz')
  await until(
    async () => (await page.locator('.picker-empty').count()) === 1 && (await text('.picker-empty')).includes('zzzz'),
    8000
  )
  check(
    'a search that matches nothing at all says to try another word, and speaks of the picture, not an image',
    (await text('.picker-empty')).includes('Try another word, or upload the picture.') &&
      !/image/i.test(await text('.picker-empty')),
    (await text('.picker-empty')).replace(/\s+/g, ' ')
  )
  await page.getByLabel('Search the library').fill('')
  await until(async () => (await page.locator('.picker .pick').count()) > 0, 8000)
  check('clearing the search brings the pictures back', (await page.locator('.picker .pick').count()) > 0)
  {
    const dlgText = await text('dialog[open]')
    check(
      'the picker says "Upload a picture" and names its parts with "picture", never "image"',
      (await page.locator('dialog[open]').getByRole('button', { name: 'Upload a picture', exact: true }).count()) ===
        1 &&
        (await page.locator('dialog[open] input[type="file"]').getAttribute('aria-label')) ===
          'Choose a picture to upload' &&
        (
          await page
            .locator('dialog[open] [aria-label]')
            .evaluateAll((els) => els.map((e) => e.getAttribute('aria-label')).filter((l) => /image/i.test(l ?? '')))
        ).length === 0,
      dlgText.replace(/\s+/g, ' ').slice(0, 120)
    )
    await shot('09-picker-words', 'dialog[open]')
    await page.locator('dialog[open]').screenshot({ path: SHOTS + '/shots/fx-W4.5-picker-upload-a-picture.png' })
  }
  await page.getByRole('button', { name: 'Close' }).click()

  // ---- 9b. W2.11 the studio cannot be read: the card has the page's margins and names what failed
  {
    const before = pageErrors.length
    await page.route('**/api/brands', (route) =>
      route.fulfill({
        status: 500,
        contentType: 'application/json',
        body: JSON.stringify({ error: { code: 'internal', message: 'Something broke' } })
      })
    )
    await page.goto(url('/assets'))
    await page.waitForSelector('.al-fail', { timeout: 15000 })
    const box = await page.evaluate(() => {
      const f = document.querySelector('.al-fail')
      const card = f.firstElementChild.getBoundingClientRect()
      const top = document.querySelector('.top').getBoundingClientRect()
      const gutter = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--gutter'))
      return {
        padL: parseFloat(getComputedStyle(f).paddingLeft),
        gutter,
        left: card.left,
        right: innerWidth - card.right,
        gap: card.top - top.bottom,
        text: f.innerText.replace(/\s+/g, ' ')
      }
    })
    check(
      'W2.11 the failure card says "The asset library could not be loaded" (not the brand kits)',
      box.text.includes('The asset library could not be loaded') && !/brand kits/.test(box.text),
      box.text
    )
    check(
      "W2.11 and it has the page's margins: the gutter at both sides and room under the top bar, not edge to edge",
      Math.abs(box.left - box.gutter) < 1 && Math.abs(box.right - box.gutter) < 1 && box.gap >= 20,
      JSON.stringify(box)
    )
    await page.screenshot({ path: SHOTS + '/shots/fx-W2.11-assets-failure.png' })
    await page.unroute('**/api/brands')
    await page.getByRole('button', { name: 'Try again' }).click()
    await page.waitForSelector('.al-thumb', { timeout: 15000 })
    check('W2.11 Try again reads the library once the studio answers', (await page.locator('.al-fail').count()) === 0)
    pageErrors.length = before // the 500 was made on purpose
  }

  // ---- 9c. no brand kit at all (a person can delete the last one): the spinner is for the loading only, then the page says so
  {
    const before = pageErrors.length
    const spinner = () => page.getByRole('status', { name: 'Loading the library' })
    const empty = () => page.locator('main .empty')
    // the list of kits is answered as empty, after a pause long enough to look at the page while it is still loading
    const noKits = async (route) => {
      if (route.request().method() !== 'GET') return route.fallback()
      await sleep(900)
      return route.fulfill({ status: 200, contentType: 'application/json', body: '[]' })
    }
    await page.route('**/api/brands', noKits)
    await page.goto(url('/assets'), { waitUntil: 'commit' })
    await spinner().waitFor({ timeout: 5000 })
    check(
      'F1 while the kits are loading the page shows the spinner and not the empty state',
      (await spinner().count()) === 1 && (await empty().count()) === 0
    )
    await empty().waitFor({ timeout: 8000 })
    const emptyText = (await empty().innerText()).replace(/\s+/g, ' ')
    const actions = await empty().getByRole('button').allInnerTexts()
    check(
      'F1 with no kit the spinner is gone for good and the page says "Nothing here yet" and "No brand kits", as the Brand kits page does',
      (await spinner().count()) === 0 && emptyText.startsWith('Nothing here yet No brand kits'),
      emptyText
    )
    check(
      'F1 and it has one action, the primary button "Open Brand kits" (it does not borrow the words "New brand kit")',
      JSON.stringify(actions) === JSON.stringify(['Open Brand kits']) &&
        (await empty().locator('.btn.primary').count()) === 1 &&
        !/New brand kit/.test(await page.locator('main').innerText()),
      actions.join(', ')
    )
    await page.waitForTimeout(1200)
    check(
      'F1 the empty state stays: no spinner comes back',
      (await spinner().count()) === 0 && (await empty().count()) === 1
    )
    const libBox = await empty().boundingBox()
    await page.screenshot({ path: SHOTS + '/fx-c3-f1-assets-no-kit.png' })
    await empty().getByRole('button', { name: 'Open Brand kits' }).click()
    await page.waitForURL('**/brands', { timeout: 8000 })
    await page.waitForSelector('.bk-page .empty', { timeout: 8000 })
    check(
      'F1 the action arrives at the Brand kits page (the answer is still empty there, so its own empty state shows)',
      /\/brands$/.test(page.url()) &&
        (await text('.bk-page')).includes('No brand kits') &&
        (await page.locator('.top [aria-current="page"]').first().innerText()).trim() === 'Brand kits',
      page.url()
    )
    const kitsBox = await page.locator('.bk-page .empty').boundingBox()
    check(
      'F1 the empty card has the box the Brand kits page gives its own (same left, top and width)',
      Math.abs(libBox.x - kitsBox.x) < 1 &&
        Math.abs(libBox.y - kitsBox.y) < 1 &&
        Math.abs(libBox.width - kitsBox.width) < 1,
      JSON.stringify([libBox, kitsBox])
    )
    await page.unroute('**/api/brands', noKits)
    await goLibrary()
    check(
      "F1 with the studio's real answer the library loads as before: no empty state, the kit menu and the pictures",
      (await page.locator('.al-fail').count()) === 0 &&
        (await page.locator('.al-thumb').count()) > 0 &&
        (await page.getByRole('button', { name: brandName(brandId) + ', switch brand kit' }).count()) === 1
    )
    pageErrors.length = before
  }

  // ---- 10. the campaign's own library keeps "Use as hero", and the pane there is the same pane
  await goLibrary('/campaigns/' + CAMPAIGN + '/assets')
  await tile(longName).click()
  await page.waitForSelector('.al-detail .ad-hero')
  check(
    'inside a campaign the pane keeps its "Use as hero" choice, and the brand is a plain name (one kit)',
    (await page.locator('.ad-hero select[aria-label="Product"]').count()) === 1 &&
      (await page.locator('.al-brand-name').count()) === 1 &&
      (await page.locator('.pagehdr button[aria-haspopup="menu"]').count()) === 0
  )
  {
    const e = await page.evaluate(() => ({
      pane: document.querySelector('.al-detail-in').getBoundingClientRect().right,
      band: document.querySelector('.guide').getBoundingClientRect().right
    }))
    check(
      'W2.13 inside a campaign the pane ends where the step band ends',
      Math.abs(e.pane - e.band) < 0.6,
      JSON.stringify(e)
    )
  }

  // ---- 11. a very large screen
  await page.setViewportSize({ width: 2320, height: 1290 })
  await goLibrary()
  await tile(longName).click()
  await page.waitForSelector('.al-detail .ad-name')
  const big = await page.evaluate(() => ({
    over: document.documentElement.scrollWidth > innerWidth,
    pane: document.querySelector('.al-detail').getBoundingClientRect().right <= innerWidth
  }))
  check('at 2320 x 1290 nothing overflows the page', !big.over && big.pane, JSON.stringify(big))
  {
    const e = await page.evaluate(() => ({
      pane: document.querySelector('.al-detail-in').getBoundingClientRect().right,
      margin: innerWidth - parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--gutter'))
    }))
    check(
      "W2.13 at 2320 x 1290 the pane ends at the page's right margin, as at 1440",
      Math.abs(e.pane - e.margin) < 0.6,
      JSON.stringify(e)
    )
    await page.screenshot({ path: SHOTS + '/shots/fx-W2.13-pane-2320.png' })
  }
  await shot('11-big')
  await page.setViewportSize({ width: 1440, height: 900 })
} catch (e) {
  check('the script ran to the end', false, String(e).split('\n').slice(0, 3).join(' '))
  await page.screenshot({ path: SHOTS + '/assets-failure.png' }).catch(() => undefined)
} finally {
  // put everything back: the hero, then the pictures this run made
  try {
    await putMediaBack()
    for (const a of (await api('GET', url('/api/assets?brandId=' + brandId + '&limit=100&status=all'))).json.items)
      if (!assetsFound.has(a.id) && !created.includes(a.id)) created.push(a.id) // made by the studio on the script's behalf
    for (const id of created) {
      await api('POST', url('/api/assets/' + id + '/reject'))
      const del = await api('DELETE', url('/api/assets/' + id))
      if (del.status !== 204 && del.status !== 200 && del.status !== 404)
        console.log('NOTE could not remove ' + id + ' (' + del.status + ')')
    }
    await api('POST', url('/api/campaigns/' + CAMPAIGN + '/review'), {})
  } catch (e) {
    console.log('NOTE could not put everything back: ' + e)
  }
  await browser.close()
}

const after = await snapshot()
const diff = snapshotDiff(found, after)
check('the two campaigns and the brand kits are as they were found', diff.length === 0, diff.slice(0, 3).join(' | '))
check('no page errors, no console errors, no 5xx answers', pageErrors.length === 0, pageErrors.slice(0, 3).join(' | '))
const failed = results.filter((r) => !r).length
console.log('\n' + (results.length - failed) + ' passed, ' + failed + ' failed')
process.exit(failed === 0 ? 0 : 1)
