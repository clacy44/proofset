/*
 * Drives the picture generator of the editor: the "Generate a picture" button of the tool rail and the Add menu, in a real browser against a
 * real studio (the placeholder provider, no key: no image provider is ever called). It opens the sheet by mouse and by keyboard,
 * generates a real job, adds the picture to the creative with "Add to this creative" and reads the document as the studio stored it,
 * undoes and redoes it (one step), does the same for a backdrop that fills the artboard and sits directly above the background layer,
 * reads the request sent each time (a "purpose" only for a backdrop), uses the two Add menu items, shows the "Current" tile of the sheet
 * that replaces a layer's picture, and the "Use the current picture" checkbox (with the provider list stubbed, the check's name ends
 * "(stubbed)", because no image provider is set up without a key). The studio's two refusals about a backdrop are shown as the studio
 * wrote them (the request is altered on its way, so the real studio answers). Where the keyboard focus is after the sheet closes is checked
 * every time. The sheet opened from a backdrop layer's inspector makes backdrops, and a slowed accept lets only one picture be added. It works on a scratch copy of a seeded campaign, and deletes it and the pictures it generated.
 *
 *   node dev/drive-editor-pictures.mjs
 *
 * Needs: the development server (studio-web/dev/README.md) with the seeded workspace, on BASE (default http://127.0.0.1:7070). Environment: BASE, SHOTS (a folder for screenshots), CHROME_PATH. Its screenshots are s2p-*.png at 1440 x 900 and 2320 x 1290.
 */
import { BASE, SEEDED, SHOTS, api, check, finish, openBrowser, sleep, until, waitSaved } from './drive-lib.mjs'

const SOURCE = SEEDED[0]
const COPY = 'pictures-drive-copy'
const camp = BASE + '/api/campaigns/' + COPY

const { browser, page, pageErrors, mark } = await openBrowser({ allow: [400, 409] })
const posts = []
page.on('request', (r) => {
  if (r.method() === 'POST' && /\/generations$/.test(r.url())) posts.push({ at: Date.now(), body: r.postDataJSON() })
})
const prompts = []
page.on('request', (r) => {
  if (r.method() === 'GET' && /\/prompt\?/.test(r.url())) prompts.push(new URL(r.url()).searchParams)
})
const lastPost = () => posts[posts.length - 1]?.body

const shot = async (name, both = false) => {
  await page.screenshot({ path: SHOTS + '/s2p-' + name + '.png' })
  if (!both) return
  await page.setViewportSize({ width: 2320, height: 1290 })
  await sleep(500)
  await page.screenshot({ path: SHOTS + '/s2p-' + name + '-2320.png' })
  await page.setViewportSize({ width: 1440, height: 900 })
  await sleep(300)
}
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
const SHEET = 'dialog[open]'
const focused = () =>
  page.evaluate(
    () =>
      document.activeElement?.getAttribute('aria-label') ??
      document.activeElement?.textContent?.trim() ??
      document.activeElement?.tagName
  )
const pressedPart = () => text(SHEET + ' .gen-part .seg button[aria-pressed="true"]')
const getDoc = async (key) => (await api('GET', camp + '/documents/' + key)).json?.document
const rail = () => page.locator('.ed-rail').getByRole('button', { name: 'Generate a picture', exact: true })
const generate = () => page.locator(SHEET).getByRole('button', { name: 'Generate', exact: true })
/** Waits until Generate can be pressed again: the answer to the last request has arrived. */
const answered = async () => {
  await sleep(150)
  await until(async () => generate().isEnabled(), 10000)
  await sleep(150)
}
const waitSheet = () => page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
const sheetGone = () => page.waitForSelector(SHEET, { state: 'detached', timeout: 20000 })
const openEditor = async (key) => {
  await page.goto(BASE + '/campaigns/' + COPY + '/editor/' + key)
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 30000 })
  await sleep(500)
}
/** Runs the job the sheet's Generate starts and waits until it has finished and its candidate is shown. */
const makeOne = async () => {
  const before = posts.length
  await generate().click()
  await until(async () => posts.length > before, 10000)
  await page.waitForSelector(SHEET + ' .gp-cand', { timeout: 30000 })
  await until(
    async () =>
      (await page
        .locator(SHEET + ' .jp')
        .first()
        .getAttribute('data-phase')) === 'succeeded',
    20000
  )
  const jobs = (await api('GET', camp + '/jobs')).json
  const job = jobs.find((j) => j.kind === 'generateHero')
  const detail = (await api('GET', BASE + '/api/jobs/' + job.id)).json
  return { job: detail, asset: (await api('GET', BASE + '/api/assets/' + detail.result.assetIds[0])).json }
}
const confirmStandIn = async () => {
  await page.getByRole('button', { name: 'Use anyway' }).click()
}

// ---- a known start: a scratch copy of a seeded campaign, with its creatives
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
  const dup = await api('POST', BASE + '/api/campaigns/' + SOURCE + '/duplicate', {
    id: COPY,
    name: 'Pictures drive copy'
  })
  madeCopy = dup.status === 200 || dup.status === 201
  check('(setup) a scratch copy of the seeded campaign was made', madeCopy, String(dup.status))
  let matrix = (await api('GET', camp + '/matrix')).json
  if (matrix.cells.filter((c) => c.exists).length === 0) {
    await api('POST', camp + '/documents/build', { mode: 'missing' })
    matrix = (await api('GET', camp + '/matrix')).json
  }
  const view = (await api('GET', camp)).json.campaign
  const [P1, P2] = view.brief.products.map((p) => p.id)
  const nameOf = (id) => view.brief.products.find((p) => p.id === id).name
  const SQUARE = P1 + '/social-square/en'
  const STORY = P1 + '/story/en'
  const MAPLE = P2 + '/social-square/en'
  check(
    '(setup) the copy has creatives to edit',
    matrix.cells.some((c) => c.key === SQUARE && c.exists) &&
      matrix.cells.some((c) => c.key === STORY && c.exists) &&
      matrix.cells.some((c) => c.key === MAPLE && c.exists)
  )
  const referenceOfP1 = view.media[P1]?.referenceAssetId

  // ---------------------------------------------------------------- 1. the rail button
  await openEditor(SQUARE)
  const names = await page.locator('.ed-rail button').evaluateAll((els) => els.map((e) => e.getAttribute('aria-label')))
  check(
    'the tool rail has one button named "Generate a picture", with that tooltip',
    (await rail().count()) === 1 &&
      (await rail().getAttribute('title')) === 'Generate a picture' &&
      names.filter((n) => n === 'Generate a picture').length === 1,
    names.join(' | ')
  )
  const layersBefore = (await getDoc(SQUARE)).layers
  await shot('editor-rail', true)
  await rail().hover()
  await sleep(300)
  await page.screenshot({ path: SHOTS + '/s2p-editor-rail-hover.png', clip: { x: 0, y: 130, width: 420, height: 470 } })
  await page.mouse.move(700, 450)
  await rail().focus()
  await page.keyboard.press('Shift+Tab')
  await page.keyboard.press('Tab')
  check(
    'the rail button can be reached by the keyboard, and it shows a focus ring',
    (await focused()) === 'Generate a picture' &&
      (await rail().evaluate((el) => getComputedStyle(el).boxShadow)) !== 'none'
  )
  await page.screenshot({ path: SHOTS + '/s2p-editor-rail-focus.png', clip: { x: 0, y: 130, width: 420, height: 470 } })
  await page.keyboard.press('Enter')
  await waitSheet()
  check(
    'Enter on the rail button opens the sheet, titled "Generate a picture", on Picture',
    (await text(SHEET + ' h3')) === 'Generate a picture' && (await pressedPart()) === 'Picture'
  )
  const parts = await page.locator(SHEET + ' .gen-part .seg button').evaluateAll((els) => els.map((e) => e.textContent))
  check(
    'the sheet starts with the two-part control, Picture first and chosen, then Backdrop',
    JSON.stringify(parts) === '["Picture","Backdrop"]' &&
      (await page.locator(SHEET + ' .gen-part .seg').getAttribute('aria-label')) === 'What to add',
    parts.join(',')
  )
  await shot('sheet-picture', true)
  await page.keyboard.press('Escape')
  await sheetGone()
  check(
    'Escape closes the sheet and the keyboard focus is back on the rail button',
    (await focused()) === 'Generate a picture'
  )
  await rail().click()
  await waitSheet()
  check('a click on the rail button opens the sheet too', (await text(SHEET + ' h3')) === 'Generate a picture')
  await page.locator(SHEET).getByRole('button', { name: 'Close', exact: true }).click()
  await sheetGone()
  check('Close shuts the sheet and the focus is back on the rail button', (await focused()) === 'Generate a picture')

  mark('rail')
  // ---------------------------------------------------------------- 2. a picture, added to the creative
  await rail().click()
  await waitSheet()
  const shapeShown = await text(SHEET + ' .gp-shape .seg button[aria-pressed="true"]')
  const running = (async () => {
    await generate().click()
    await page
      .waitForSelector(SHEET + ' .jp[data-phase="running"], ' + SHEET + ' .jp[data-phase="waiting"]', { timeout: 3000 })
      .catch(() => undefined)
    await page.screenshot({ path: SHOTS + '/s2p-job-running.png' })
  })()
  await running
  const gotCandidate = await page.waitForSelector(SHEET + ' .gp-cand', { timeout: 30000 }).then(() => true)
  await until(
    async () =>
      (await page
        .locator(SHEET + ' .jp')
        .first()
        .getAttribute('data-phase')) === 'succeeded',
    20000
  )
  const jobs1 = (await api('GET', camp + '/jobs')).json.filter((j) => j.kind === 'generateHero')
  const job1 = (await api('GET', BASE + '/api/jobs/' + jobs1[0].id)).json
  const candidate = (await api('GET', BASE + '/api/assets/' + job1.result.assetIds[0])).json
  const sent = lastPost()
  check(
    'Generate on Picture runs a real job: the request is the contract\'s and has no "purpose"',
    gotCandidate &&
      sent.productId === P1 &&
      sent.shape === '1:1' &&
      sent.count === 1 &&
      sent.provider === 'placeholder' &&
      !('purpose' in sent) &&
      !('referenceAssetId' in sent) &&
      !('creativePrompt' in sent) &&
      shapeShown === 'Square',
    JSON.stringify(sent)
  )
  check(
    'the studio recorded the job without a "purpose" and saved a hero candidate that says it is a stand-in',
    !('purpose' in job1.request) &&
      candidate.kind === 'hero' &&
      candidate.status === 'candidate' &&
      candidate.provenance.placeholder === true &&
      job1.status === 'succeeded',
    JSON.stringify(job1.request) + ' ' + candidate.kind
  )
  const sheetText = await text(SHEET)
  const actions = await page
    .locator(SHEET + ' .gp-cand-act .btn')
    .evaluateAll((els) => els.map((e) => e.textContent.trim()))
  check(
    'the candidate\'s action reads "Add to this creative", and no choice for every size is offered',
    JSON.stringify(actions) === '["Add to this creative"]' &&
      !sheetText.includes('Use for every format') &&
      !sheetText.includes('Use as hero') &&
      !sheetText.includes('Use in this creative'),
    actions.join(' | ')
  )
  await shot('sheet-candidates', true)
  await page.locator(SHEET).getByRole('button', { name: 'Add to this creative' }).click()
  await page.getByRole('button', { name: 'Use anyway' }).waitFor({ timeout: 10000 })
  check(
    'a stand-in asks first, and nothing was added yet',
    (await getDoc(SQUARE)).layers.length === layersBefore.length
  )
  await confirmStandIn()
  await sheetGone()
  await page.locator('.toast', { hasText: 'Picture added.' }).waitFor({ timeout: 10000 })
  check(
    'the toast says "Picture added." and the sheet is closed',
    (await page.locator('.toast', { hasText: 'Picture added.' }).count()) === 1
  )
  check('the keyboard focus is back on the rail button after adding', (await focused()) === 'Generate a picture')
  await waitSaved(page)
  const docAdded = await getDoc(SQUARE)
  const added = docAdded.layers.filter((l) => !layersBefore.some((b) => b.id === l.id))
  check(
    'the document as the studio stored it holds one new image layer with that picture, on top',
    docAdded.layers.length === layersBefore.length + 1 &&
      added.length === 1 &&
      added[0].type === 'image' &&
      added[0].asset === candidate.id &&
      docAdded.layers.at(-1).id === added[0].id,
    JSON.stringify(added.map((l) => [l.id, l.type, l.asset]))
  )
  check(
    'the layer is a free one (no slot, no link) called "Generated picture", and the asset is active now',
    added[0].slot === undefined &&
      added[0].link === undefined &&
      added[0].name === 'Generated picture' &&
      (await api('GET', BASE + '/api/assets/' + candidate.id)).json.status === 'active'
  )
  await sleep(400)
  await shot('added-picture', true)
  await page.getByRole('button', { name: 'Undo' }).click()
  await waitSaved(page)
  const docUndone = await getDoc(SQUARE)
  check(
    'one Undo removes the picture again, and that is saved',
    docUndone.layers.length === layersBefore.length && !docUndone.layers.some((l) => l.id === added[0].id),
    docUndone.layers.length + ' layers'
  )
  await page.getByRole('button', { name: 'Redo' }).click()
  await waitSaved(page)
  const docRedone = await getDoc(SQUARE)
  check(
    'Redo puts it back, in the same place',
    docRedone.layers.at(-1)?.asset === candidate.id && docRedone.layers.length === layersBefore.length + 1
  )
  await page.getByRole('button', { name: 'Undo' }).click()
  await waitSaved(page)

  mark('picture')
  // ---------------------------------------------------------------- 3. a backdrop, on a tall creative
  {
    // a picture and a panel on top of the new backdrop hide it: the scratch copy's story gets a full-size shape on top, so that nearly all of the backdrop is covered
    const cur = await getDoc(STORY)
    const floor = cur.layers.find((l) => l.slot === 'background')
    const cover = { ...floor, id: 'cover', name: 'Cover', overrides: [], fill: { type: 'solid', color: 'brand:ink' } }
    delete cover.slot
    // The seeded creative has a Backdrop layer, and a backdrop made in the editor then replaces that layer's picture (section 3b). The way that adds a layer is the one for a creative with
    // no Backdrop layer, so the story's own Backdrop layer is deleted here, as a person would delete it.
    const without = cur.layers.filter((l) => l.link !== 'backdrop')
    const put = await api('PUT', camp + '/documents/' + STORY, {
      baseRevision: cur.revision,
      document: {
        ...cur,
        layers: [...without, cover],
        removedSlots: [...new Set([...(cur.removedSlots ?? []), 'backdrop'])]
      }
    })
    check(
      '(setup) the story creative has no Backdrop layer and a full-size shape on top',
      put.status === 200 && !put.json.document.layers.some((l) => l.link === 'backdrop'),
      String(put.status)
    )
  }
  await openEditor(STORY)
  const storyBefore = await getDoc(STORY)
  const art = storyBefore.artboard
  await rail().click()
  await waitSheet()
  await page.locator(SHEET).getByRole('button', { name: 'Backdrop', exact: true }).click()
  await page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
  await sleep(400)
  const wantShape = art.height / art.width > 1.5 ? 'Tall' : 'Square'
  check(
    'choosing Backdrop shows the part chosen, its own word for the pictures, and starts on the shape of the artboard',
    (await pressedPart()) === 'Backdrop' &&
      (await text(SHEET + ' .gp-group h4')).startsWith('Backdrops') &&
      (await text(SHEET + ' .gp-shape .seg button[aria-pressed="true"]')) === wantShape,
    (await text(SHEET + ' .gp-shape .seg button[aria-pressed="true"]')) + ' for ' + art.width + 'x' + art.height
  )
  const promptApi = (await api('GET', camp + '/prompt?productId=' + P1 + '&shape=9:16&purpose=background')).json
  check(
    "its prompt is the studio's backdrop prompt, and the box holds the creative part of it",
    (await page.locator(SHEET + ' .gp-form textarea').inputValue()) === promptApi.creativePrompt &&
      promptApi.fullPrompt.includes('an empty backdrop with no product'),
    promptApi.creativePrompt.slice(0, 80)
  )
  await shot('sheet-backdrop', true)
  const made = await makeOne()
  const bsent = lastPost()
  check(
    'Generate on Backdrop sends "purpose": "background", the artboard\'s shape, and nothing about a reference photo',
    bsent.purpose === 'background' &&
      bsent.shape === '9:16' &&
      bsent.productId === P1 &&
      bsent.provider === 'placeholder' &&
      !('referenceAssetId' in bsent) &&
      !('creativePrompt' in bsent),
    JSON.stringify(bsent)
  )
  check(
    'the studio recorded the purpose and saved a background candidate named for its product and shape, drawn from the backdrop prompt',
    made.job.request.purpose === 'background' &&
      made.asset.kind === 'background' &&
      made.asset.name === nameOf(P1) + ' backdrop (9:16) candidate 1' &&
      made.asset.provenance.prompt === promptApi.fullPrompt &&
      made.asset.provenance.placeholder === true,
    made.asset.name
  )
  check(
    'the sheet lists it under Backdrops, and no earlier picture of another kind is listed with it',
    (await page.locator(SHEET + ' .gp-cand').count()) === 1 &&
      (await page
        .locator(SHEET + ' .gp-cand')
        .first()
        .getAttribute('data-asset')) === made.asset.id
  )
  await shot('sheet-backdrop-candidates', true)
  await page.locator(SHEET).getByRole('button', { name: 'Add to this creative' }).click()
  await confirmStandIn()
  await sheetGone()
  await page.locator('.toast', { hasText: 'Backdrop added' }).waitFor({ timeout: 10000 })
  await waitSaved(page)
  const docBackdrop = await getDoc(STORY)
  const backdrop = docBackdrop.layers.find((l) => l.asset === made.asset.id)
  // what the layers above the new backdrop hide of it, measured here from the stored document (pictures and filled shapes, polygons by their corners)
  const coveredShare = (doc, id) => {
    const at = doc.layers.findIndex((l) => l.id === id)
    const me = doc.layers[at]
    const above = doc.layers
      .slice(at + 1)
      .filter(
        (l) => l.visible && l.opacity >= 0.5 && (l.type === 'image' || (l.type === 'shape' && l.fill)) && !l.groupId
      )
    const inside = (l, x, y) => {
      if (x < l.x || y < l.y || x > l.x + l.width || y > l.y + l.height) return false
      if (l.type !== 'shape' || l.shape !== 'polygon' || (l.points ?? []).length < 3) return true
      const px = (x - l.x) / l.width
      const py = (y - l.y) / l.height
      let hit = false
      for (let i = 0, j = l.points.length - 1; i < l.points.length; j = i++) {
        const a = l.points[i]
        const b = l.points[j]
        if (a.y > py !== b.y > py && px < ((b.x - a.x) * (py - a.y)) / (b.y - a.y) + a.x) hit = !hit
      }
      return hit
    }
    let n = 0
    for (let i = 0; i < 24; i++)
      for (let j = 0; j < 24; j++)
        if (above.some((l) => inside(l, me.x + ((i + 0.5) / 24) * me.width, me.y + ((j + 0.5) / 24) * me.height))) n++
    return n / 576
  }
  const hidden = coveredShare(docBackdrop, backdrop.id)
  const toastWords = ((await page.locator('.toast', { hasText: 'Backdrop added' }).first().textContent()) ?? '').trim()
  check(
    'the toast says where the backdrop went ("Backdrop added behind the photograph. To put a backdrop behind the product, select the photograph and choose Separate product and backdrop.") when most of the new layer is covered by layers above it, else "Backdrop added."',
    toastWords ===
      (hidden > 0.5
        ? 'Backdrop added behind the photograph. To put a backdrop behind the product, select the photograph and choose Separate product and backdrop.'
        : 'Backdrop added.'),
    toastWords + ' (' + Math.round(hidden * 100) + ' percent hidden)'
  )
  check(
    'the new row is the selected one in the layers list, and in view',
    (await page.locator('.ed-layer-list .ed-row[data-selected]').count()) === 1 &&
      (await page.locator('.ed-layer-list .ed-row[data-selected] .ed-row-name').textContent())?.trim() ===
        'Generated backdrop' &&
      (await page.locator('.ed-layer-list .ed-row[data-selected]').evaluate((row) => {
        const r = row.getBoundingClientRect()
        const l = row.parentElement.getBoundingClientRect()
        return r.top >= l.top - 1 && r.bottom <= l.bottom + 1
      }))
  )
  const bgIndex = docBackdrop.layers.findIndex((l) => l.slot === 'background')
  check(
    'the stored document holds the backdrop covering the whole artboard',
    !!backdrop &&
      backdrop.type === 'image' &&
      backdrop.x === 0 &&
      backdrop.y === 0 &&
      backdrop.width === art.width &&
      backdrop.height === art.height &&
      docBackdrop.layers.length === storyBefore.layers.length + 1,
    JSON.stringify(backdrop && [backdrop.x, backdrop.y, backdrop.width, backdrop.height])
  )
  check(
    'it sits directly above the background layer, under everything else',
    bgIndex === 0 && docBackdrop.layers[bgIndex + 1]?.id === backdrop?.id,
    docBackdrop.layers
      .slice(0, 3)
      .map((l) => l.id)
      .join(' < ')
  )
  check(
    'the layer is called "Generated backdrop", and the focus is back on the rail button',
    backdrop?.name === 'Generated backdrop' && (await focused()) === 'Generate a picture'
  )
  await sleep(600)
  await shot('added-backdrop', true)
  await page.getByRole('button', { name: 'Undo' }).click()
  await waitSaved(page)
  check(
    'one Undo removes the backdrop, and Redo puts it back directly above the background',
    (await getDoc(STORY)).layers.length === storyBefore.layers.length
  )
  await page.getByRole('button', { name: 'Redo' }).click()
  await waitSaved(page)
  const redoneBackdrop = await getDoc(STORY)
  check('Redo puts the backdrop back in the same place', redoneBackdrop.layers[1]?.asset === made.asset.id)

  // the inspector's sheet on the backdrop layer makes a backdrop, from the backdrop's own words
  await page
    .getByRole('option', { name: /Generated backdrop/ })
    .first()
    .click()
  const backdropBtn = page.locator('.ed-inspector').getByRole('button', { name: 'Generate a picture', exact: true })
  await backdropBtn.waitFor({ timeout: 10000 })
  await backdropBtn.click()
  await waitSheet()
  await sleep(600)
  const backdropTitle = await text(SHEET + ' h3')
  const backdropHead = await text(SHEET + ' .gp-group h4')
  const backdropCurrent = await page
    .locator(SHEET + ' .gp-current')
    .first()
    .getAttribute('data-current')
  const backdropWords = await page.locator(SHEET + ' .gp-form textarea').inputValue()
  check(
    "the inspector's sheet on a backdrop layer is titled for backdrops, lists Backdrops, shows the backdrop as Current and starts from its own prompt",
    backdropTitle === 'Backdrops for ' + nameOf(P1) &&
      backdropHead.startsWith('Backdrops') &&
      backdropCurrent === made.asset.id &&
      backdropWords === made.asset.provenance.creativePrompt,
    JSON.stringify([backdropTitle, backdropHead, backdropCurrent, backdropWords.slice(0, 60)])
  )
  await shot('replace-backdrop', false)
  const replaceBodies = []
  await page.route('**/api/campaigns/*/generations', (route) => {
    replaceBodies.push(route.request().postDataJSON())
    return route.fulfill({
      status: 409,
      contentType: 'application/json',
      body: JSON.stringify({ error: { code: 'provider_unavailable', message: 'Stubbed: no job was started.' } })
    })
  })
  await generate().click()
  await until(async () => replaceBodies.length > 0, 8000)
  await page.waitForSelector(SHEET + ' .gp .notice', { timeout: 10000 })
  await answered()
  check(
    'Generate on a backdrop layer asks for a backdrop, with no reference photo (stubbed)',
    replaceBodies[0]?.purpose === 'background' && !('referenceAssetId' in replaceBodies[0]),
    JSON.stringify(replaceBodies[0])
  )
  await page.unroute('**/api/campaigns/*/generations')
  await page.keyboard.press('Escape')
  await sheetGone()
  check(
    "the focus is back on the inspector's control after the backdrop sheet closes",
    (await focused()) === 'Generate a picture' &&
      (await page.evaluate(() => !!document.activeElement?.closest('.ed-inspector')))
  )

  mark('backdrop')
  // ---------------------------------------------------------------- 3b. a backdrop, in a creative that has a Backdrop layer: it replaces that layer's picture
  await openEditor(MAPLE)
  const mapleBefore = await getDoc(MAPLE)
  const mapleBackdrop = mapleBefore.layers.find((l) => l.link === 'backdrop')
  await rail().click()
  await waitSheet()
  await page.locator(SHEET).getByRole('button', { name: 'Backdrop', exact: true }).click()
  await page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
  await sleep(400)
  const madeHere = await makeOne()
  const hereActions = await page
    .locator(SHEET + ' .gp-cand-act .btn')
    .evaluateAll((els) => els.map((e) => e.textContent.trim()))
  check(
    '(a creative with a Backdrop layer) the candidate of the Backdrop part is offered as "Use as the backdrop", not as "Add to this creative"',
    !!mapleBackdrop &&
      JSON.stringify(hereActions) === '["Use as the backdrop"]' &&
      madeHere.asset.kind === 'background',
    hereActions.join(' | ')
  )
  await page.locator(SHEET).getByRole('button', { name: 'Use as the backdrop' }).click()
  await confirmStandIn()
  await sheetGone()
  await page.locator('.toast', { hasText: 'Backdrop changed in this size.' }).waitFor({ timeout: 10000 })
  await waitSaved(page)
  const mapleAfter = await getDoc(MAPLE)
  const backdropAfter = mapleAfter.layers.find((l) => l.id === mapleBackdrop?.id)
  check(
    'it replaced the picture of the Backdrop layer in this size: no layer was added, the layer holds the new picture with its crop reset, and the studio records it as edited here',
    mapleAfter.layers.length === mapleBefore.layers.length &&
      backdropAfter?.asset === madeHere.asset.id &&
      backdropAfter.crop.zoom === 1 &&
      backdropAfter.overrides.includes('asset'),
    JSON.stringify(backdropAfter && [backdropAfter.asset, backdropAfter.crop, backdropAfter.overrides])
  )
  check(
    'the product picture above it was not touched',
    JSON.stringify(mapleAfter.layers.find((l) => l.link === 'product')) ===
      JSON.stringify(mapleBefore.layers.find((l) => l.link === 'product'))
  )
  await page.getByRole('button', { name: 'Undo' }).click()
  await waitSaved(page)
  const mapleUndone = await getDoc(MAPLE)
  check(
    "one Undo puts the Backdrop layer's earlier picture back, and that is saved",
    mapleUndone.layers.find((l) => l.id === mapleBackdrop.id).asset === mapleBackdrop.asset &&
      mapleUndone.layers.length === mapleBefore.layers.length
  )

  // ---------------------------------------------------------------- 4. the Add menu
  await openEditor(SQUARE)
  const addBtn = page.locator('.ed-rail').getByRole('button', { name: 'Add', exact: true })
  await addBtn.click()
  await page.waitForSelector('[role="menu"]')
  const imageItems = await page
    .locator('[role="group"][aria-label="Picture"] [role="menuitem"]')
    .evaluateAll((els) => els.map((e) => e.textContent.replace(/\s+/g, ' ').trim()))
  const backdropItems = await page
    .locator('[role="group"][aria-label="Background and gradient"] [role="menuitem"]')
    .evaluateAll((els) => els.map((e) => e.textContent.replace(/\s+/g, ' ').trim()))
  check(
    'the Picture group of the Add menu ends with "Generate…"',
    imageItems.at(-1) === 'Generate…' && imageItems.length === 2,
    imageItems.join(' | ')
  )
  check(
    'the Background group has "Generated backdrop…" after its two items',
    JSON.stringify(backdropItems) === '["Background colour","Gradient","Generated backdrop…"]',
    backdropItems.join(' | ')
  )
  await shot('add-menu')
  await page.getByRole('menuitem', { name: 'Generate…' }).click()
  await waitSheet()
  check(
    '"Generate…" opens the sheet on Picture',
    (await text(SHEET + ' h3')) === 'Generate a picture' && (await pressedPart()) === 'Picture'
  )
  await page.keyboard.press('Escape')
  await sheetGone()
  check('the focus is back on the Add button when that sheet closes', (await focused()) === 'Add')
  await addBtn.click()
  await page.getByRole('menuitem', { name: 'Generated backdrop…' }).click()
  await waitSheet()
  check(
    '"Generated backdrop…" opens the sheet on Backdrop',
    (await pressedPart()) === 'Backdrop' && (await text(SHEET + ' .gp-group h4')).startsWith('Backdrops')
  )
  await page.locator(SHEET).getByRole('button', { name: 'Close', exact: true }).click()
  await sheetGone()
  check('the focus is back on the Add button after Close', (await focused()) === 'Add')
  await addBtn.focus()
  await page.keyboard.press('Enter')
  await page.waitForSelector('[role="menu"]')
  await page.getByRole('menuitem', { name: 'Generate…' }).focus()
  await page.keyboard.press('Enter')
  await waitSheet()
  check('the Add menu works by keyboard: Enter on "Generate…" opens the sheet', (await pressedPart()) === 'Picture')
  await page.keyboard.press('Escape')
  await sheetGone()

  mark('add menu')
  // ---------------------------------------------------------------- 4b. one accept at a time
  await rail().click()
  await waitSheet()
  for (let n = 0; n < 2; n++) {
    const have = await page.locator(SHEET + ' .gp-cand').count()
    await generate().click()
    await until(async () => (await page.locator(SHEET + ' .gp-cand').count()) > have, 30000)
    await until(
      async () =>
        (await page
          .locator(SHEET + ' .jp')
          .first()
          .getAttribute('data-phase')) === 'succeeded',
      20000
    )
    await answered()
  }
  const slowIds = await page
    .locator(SHEET + ' .gp-cand')
    .evaluateAll((els) => els.map((e) => e.getAttribute('data-asset')))
  const slowBefore = (await getDoc(SQUARE)).layers.length
  let slowHeld = 0
  await page.route('**/api/assets/*/accept', async (route) => {
    slowHeld++
    await sleep(1500)
    await route.continue()
  })
  const addButton = (id) =>
    page.locator(SHEET + ' .gp-cand[data-asset="' + id + '"]').getByRole('button', { name: 'Add to this creative' })
  await addButton(slowIds[0]).click()
  await confirmStandIn()
  await until(async () => slowHeld > 0, 5000)
  await sleep(200)
  const second = addButton(slowIds[1])
  const secondDisabled = await second.isDisabled()
  const secondMore = await page
    .locator(SHEET + ' .gp-cand[data-asset="' + slowIds[1] + '"]')
    .getByRole('button', { name: 'More for this picture' })
    .isDisabled()
  await page.locator('.toast', { hasText: 'Picture added.' }).waitFor({ timeout: 10000 })
  await waitSaved(page)
  await sleep(400)
  const slowDoc = await getDoc(SQUARE)
  check(
    'while one picture is being accepted, the other candidate cannot be added, and the document gained exactly one layer (slowed answer)',
    slowIds.length >= 2 && secondDisabled && secondMore && slowHeld === 1 && slowDoc.layers.length === slowBefore + 1,
    JSON.stringify({
      ids: slowIds.length,
      secondDisabled,
      secondMore,
      held: slowHeld,
      layers: slowDoc.layers.length - slowBefore
    })
  )
  await page.unroute('**/api/assets/*/accept')
  await page.getByRole('button', { name: 'Undo' }).click()
  await waitSaved(page)
  check(
    'Undo takes that picture off again, so the data ends as it was found',
    (await getDoc(SQUARE)).layers.length === slowBefore
  )
  // ---------------------------------------------------------------- 5. the sheet that replaces a layer's picture
  await openEditor(MAPLE)
  const mapleDoc = await getDoc(MAPLE)
  const mapleHero = mapleDoc.layers.find((l) => l.type === 'image' && l.link === 'product') // the product picture: the layer whose sheet takes a reference photo (a backdrop never does)
  const mapleHeroName = (await api('GET', BASE + '/api/assets/' + mapleHero.asset)).json.name
  await page
    .getByRole('option', { name: /Product/ })
    .first()
    .click()
  const inspectorBtn = page.locator('.ed-inspector').getByRole('button', { name: 'Generate the product', exact: true })
  await inspectorBtn.waitFor({ timeout: 10000 })
  check(
    'the control in the inspector is still there, beside the rail button',
    (await inspectorBtn.count()) === 1 && (await rail().count()) === 1
  )
  await inspectorBtn.click()
  await waitSheet()
  await sleep(600)
  const grid = await page.locator(SHEET + ' .gp-grid > *').evaluateAll((els) =>
    els.map((e) => ({
      cls: e.className,
      current: e.getAttribute('data-current'),
      text: e.textContent.replace(/\s+/g, ' ').trim(),
      buttons: e.querySelectorAll('button, a, input').length,
      src: e.querySelector('img')?.getAttribute('src')
    }))
  )
  check(
    'replace mode titles the sheet for the product, with no Picture/Backdrop control',
    (await text(SHEET + ' h3')) === nameOf(P2) + ' on its own' &&
      (await page.locator(SHEET + ' .gen-part').count()) === 0
  )
  check(
    'a "Current" tile stands first, shows the layer\'s own picture, and is not a button',
    grid.length >= 1 &&
      grid[0].current === mapleHero.asset &&
      grid[0].text.startsWith('Current') &&
      grid[0].buttons === 0 &&
      grid[0].src.includes(mapleHero.asset),
    JSON.stringify(grid[0])
  )
  const replaceText = await text(SHEET)
  const emptyLeft = await page
    .locator(SHEET + ' .gp-empty-beside h3')
    .first()
    .evaluate((el) => el.getBoundingClientRect().left)
    .catch(() => -1)
  const tileLeft = await page
    .locator(SHEET + ' .gp-current')
    .first()
    .evaluate((el) => el.getBoundingClientRect().left)
  check(
    'beside the Current tile the sheet says "Nothing new yet", not "No pictures yet", on the grid\'s left edge',
    !replaceText.includes('No pictures yet') &&
      replaceText.includes('Nothing new yet') &&
      Math.abs(emptyLeft - tileLeft) <= 1,
    JSON.stringify({ emptyLeft, tileLeft })
  )
  check(
    "the reference checkbox is not offered when the provider takes no reference photo (the studio's real list: the placeholder)",
    (await page.getByRole('checkbox', { name: 'Use the current picture' }).count()) === 0
  )
  await shot('replace-current', true)
  await page.keyboard.press('Escape')
  await sheetGone()
  check(
    "the focus is back on the inspector's control after the sheet closes",
    (await focused()) === 'Generate the product' &&
      (await page.evaluate(() => !!document.activeElement?.closest('.ed-inspector')))
  )

  // the provider list stubbed as it would be with a key: the checkbox appears for a provider that takes a reference photo
  const real = (await api('GET', BASE + '/api/providers')).json
  const stubList = real.map((p) =>
    p.id === 'gemini' ? { ...p, available: true, usesReference: true, model: 'gemini-stub', note: '' } : p
  )
  await page.route('**/api/providers', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(stubList) })
  )
  await inspectorBtn.click()
  await waitSheet()
  await sleep(500)
  const box = page.getByRole('checkbox', { name: 'Use the current picture' })
  check(
    'with a provider that takes a reference photo, "Use the current picture" is shown, unticked while the campaign has none (stubbed)',
    (await box.count()) === 1 &&
      !(await box.isChecked()) &&
      (await text(SHEET + ' .gp-rows')).includes('Reference photo')
  )
  const before = prompts.length
  await box.check()
  await until(async () => prompts.length > before, 8000)
  await sleep(400)
  check(
    'ticking it asks for the prompt with the reference, and the reference row names the current picture (stubbed)',
    prompts.at(-1).get('withReference') === 'true' &&
      (await box.isChecked()) &&
      (await text(SHEET + ' .gp-rows')).includes(mapleHeroName)
  )
  await shot('reference-checkbox', true)
  const bodies = []
  await page.route('**/api/campaigns/*/generations', (route) => {
    bodies.push(route.request().postDataJSON())
    return route.fulfill({
      status: 409,
      contentType: 'application/json',
      body: JSON.stringify({ error: { code: 'provider_unavailable', message: 'Stubbed: no job was started.' } })
    })
  })
  await generate().click()
  await until(async () => bodies.length > 0, 8000)
  await page.waitForSelector(SHEET + ' .gp .notice', { timeout: 10000 })
  await answered()
  check(
    "Generate then sends the layer's own picture as the reference photo (stubbed)",
    bodies[0]?.referenceAssetId === mapleHero.asset &&
      bodies[0]?.provider === 'gemini' &&
      bodies[0]?.purpose === 'product',
    JSON.stringify(bodies[0])
  )
  await box.uncheck()
  await sleep(400)
  await generate().click()
  await until(async () => bodies.length > 1, 8000)
  await answered()
  check(
    "unticked, the layer's own picture is not sent: the product's own photo from the campaign (its reference photo, else its flat picture) is (stubbed)",
    !!bodies[1] &&
      !!bodies[1].referenceAssetId &&
      bodies[1].referenceAssetId !== mapleHero.asset &&
      bodies[1].referenceAssetId === (view.media[P2]?.referenceAssetId ?? view.media[P2]?.heroAssetId) &&
      bodies[1].purpose === 'product',
    JSON.stringify(bodies[1]) + ' / campaign photo ' + (view.media[P2]?.referenceAssetId ?? view.media[P2]?.heroAssetId)
  )
  await page.unroute('**/api/campaigns/*/generations')
  await page.keyboard.press('Escape')
  await sheetGone()

  mark('replace')
  // add mode with that list: a backdrop never takes a reference photo, and "Use the current picture" is only for replacing
  await openEditor(SQUARE)
  await rail().click()
  await waitSheet()
  await sleep(400)
  check(
    'add mode, Picture, with a provider that takes a reference: the reference row is there and "Use the current picture" is not (stubbed)',
    (await text(SHEET + ' .gp-rows')).includes('Reference photo') &&
      (await page.getByRole('checkbox', { name: 'Use the current picture' }).count()) === 0
  )
  await page.locator(SHEET).getByRole('button', { name: 'Backdrop', exact: true }).click()
  await page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
  await sleep(500)
  check(
    'add mode, Backdrop: neither the reference row nor the checkbox is shown (stubbed)',
    !(await text(SHEET + ' .gp-rows')).includes('Reference photo') &&
      (await page.getByRole('checkbox', { name: 'Use the current picture' }).count()) === 0,
    await text(SHEET + ' .gp-rows')
  )
  await shot('backdrop-no-reference', false)
  const refBodies = []
  await page.route('**/api/campaigns/*/generations', (route) => {
    refBodies.push(route.request().postDataJSON())
    return route.fulfill({
      status: 409,
      contentType: 'application/json',
      body: JSON.stringify({ error: { code: 'provider_unavailable', message: 'Stubbed: no job was started.' } })
    })
  })
  await generate().click()
  await until(async () => refBodies.length > 0, 8000)
  await page.waitForSelector(SHEET + ' .gp .notice', { timeout: 10000 })
  await answered()
  check(
    'a backdrop is asked for without a reference photo even though the campaign has one and the provider takes it (stubbed)',
    !!referenceOfP1 && refBodies[0]?.purpose === 'background' && !('referenceAssetId' in refBodies[0]),
    JSON.stringify(refBodies[0])
  )
  await page.unroute('**/api/campaigns/*/generations')
  await page.unroute('**/api/providers')
  await page.keyboard.press('Escape')
  await sheetGone()

  mark('stubbed add')
  // ---------------------------------------------------------------- 6. the studio's two refusals, as it wrote them (the real studio answers an altered request)
  const jobsBefore = (await api('GET', camp + '/jobs')).json.length
  const alter = (change) =>
    page.route('**/api/campaigns/*/generations', (route) =>
      route.continue({ postData: JSON.stringify({ ...route.request().postDataJSON(), ...change }) })
    )
  await rail().click()
  await waitSheet()
  await alter({ purpose: 'banner' })
  await generate().click()
  await page.waitForSelector(SHEET + ' .gp .notice', { timeout: 15000 })
  const refusal1 = await text(SHEET + ' .gp .notice')
  check(
    "a purpose that is none of hero, background or product is refused in the studio's words",
    refusal1.includes('The "purpose" must be hero, background or product.') && refusal1.includes('It did not start'),
    refusal1
  )
  mark('refusal 1')
  await shot('refusal-purpose', false)
  await page.unroute('**/api/campaigns/*/generations')
  await page.keyboard.press('Escape')
  await sheetGone()
  await rail().click()
  await waitSheet()
  await page.locator(SHEET).getByRole('button', { name: 'Backdrop', exact: true }).click()
  await page.waitForSelector(SHEET + ' .gp-form textarea:not([disabled])', { timeout: 20000 })
  await alter({ referenceAssetId: referenceOfP1 })
  await generate().click()
  await page.waitForSelector(SHEET + ' .gp .notice', { timeout: 15000 })
  const refusal2 = await text(SHEET + ' .gp .notice')
  check(
    "a reference photo sent to a provider that cannot use one (the placeholder, here with a backdrop) is refused in the studio's words",
    refusal2.includes(
      'placeholder makes the picture from the description alone and cannot use a reference photo. Leave the reference out, or choose a provider that takes one.'
    ) && refusal2.includes('It did not start'),
    refusal2
  )
  check(
    'the sheet stays usable after a refusal, and no job was started by either',
    (await generate().isEnabled()) && (await api('GET', camp + '/jobs')).json.length === jobsBefore
  )
  await shot('refusal-backdrop-reference', false)
  await page.unroute('**/api/campaigns/*/generations')
  await page.keyboard.press('Escape')
  await sheetGone()
  mark('the end')
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    e instanceof Error ? e.stack?.split('\n').slice(0, 4).join(' | ') : String(e)
  )
  await page.screenshot({ path: SHOTS + '/s2p-failure.png' }).catch(() => undefined)
} finally {
  // ---- put everything back: the scratch copy goes, and so do the pictures this run generated
  try {
    if (madeCopy) await api('DELETE', camp)
    const left = []
    for (const id of await assetIds()) {
      if (assetsAtStart.has(id)) continue
      const del = await api('DELETE', BASE + '/api/assets/' + id)
      if (del.status !== 204 && del.status !== 200) left.push(id + ' (' + del.status + ')')
    }
    check(
      '(teardown) the scratch copy and every picture this run generated are gone',
      (await api('GET', camp)).status === 404 &&
        left.length === 0 &&
        [...(await assetIds())].every((id) => assetsAtStart.has(id)),
      left.join(', ')
    )
  } catch (e) {
    console.log('NOTE could not put everything back: ' + e)
  }
  await browser.close()
}
process.exit(await finish(pageErrors))
