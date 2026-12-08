/*
 * Drives the colour, fill and stroke controls, the shape, image and artboard inspectors and crop mode in a real
 * browser against the real studio server (no mock). Every control is changed, the editor waits for "Saved", the page is
 * reloaded, and the stored document is read back from the server; where a change should redraw the layer, the sprite
 * on the canvas must have changed too. Every check prints PASS or FAIL; the exit code is 1 when any failed.
 *
 *   node dev/drive-editor-b.mjs
 *
 * Needs: the development server (studio-web/dev/README.md) with the seeded workspace, on BASE (default
 * http://127.0.0.1:7070); it serves the built pages and the API. The creative is
 * summer-refresh / citrus-sparkling-water / social-square / en. Environment: BASE, CAMPAIGN, CREATIVE, SHOTS (folder for
 * screenshots, named l7b-<name>.png), CHROME_PATH (optional: another Chromium executable than the one Playwright installed).
 */
process.env.CAMPAIGN ??= 'summer-refresh'
process.env.CREATIVE ??= 'citrus-sparkling-water/social-square/en'
const L = await import('./drive-lib.mjs')
const {
  check,
  near,
  api,
  serverDoc,
  serverLayer,
  docUrl,
  editorUrl,
  cleanStart,
  sleep,
  BASE,
  CAMPAIGN,
  CREATIVE,
  SHOTS
} = L

// ---- a known start: no overrides, no layers of mine from an earlier run
const start = await cleanStart()
check('the creative starts from the template with no overrides', start.ok, 'status ' + start.status)
{
  const cur = (await api('GET', docUrl)).json.document
  const mine = cur.layers.filter((l) => !l.slot)
  if (mine.length > 0)
    await api('PUT', docUrl, {
      baseRevision: cur.revision,
      document: { ...cur, layers: cur.layers.filter((l) => l.slot) }
    })
}
const template = (await serverDoc()).origin.templateId

const { browser, page, pageErrors, layerRequests } = await L.openBrowser()
const shot = (name) => page.screenshot({ path: SHOTS + '/l7b-' + name + '.png' })
const saved = async () => {
  await sleep(120)
  await L.waitSaved(page, 10000)
}
const pick = async (name) => {
  await page
    .locator('.ed-row')
    .filter({ has: page.locator('.ed-row-name', { hasText: new RegExp('^' + name) }) })
    .first()
    .click()
  await page.waitForFunction((n) => document.querySelector('.ed-insp-head h2')?.textContent?.includes(n), name, {
    timeout: 5000
  })
}
const spriteSrc = (id) => page.locator('[data-layer-id="' + id + '"] .ed-sprite').getAttribute('src')
const spriteChanged = async (id, before) => {
  try {
    await page.waitForFunction(
      ([i, b]) => document.querySelector('[data-layer-id="' + i + '"] .ed-sprite')?.getAttribute('src') !== b,
      [id, before],
      { timeout: 6000 }
    )
    return true
  } catch {
    return false
  }
}
const reopen = async () => {
  await page.reload()
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
}
const trigger = (label) => page.locator('button.ed-color-trigger[aria-label^="' + label + '"]')
const swatch = (token) => page.locator('.ed-color-panel [data-color="' + token + '"]')
const btn = (name) => page.getByRole('button', { name, exact: true })
const cropBtn = () => page.locator('.ed-inspector').getByRole('button', { name: 'Crop', exact: true })
const num = (label) => L.num(page, label)
const setNum = async (label, v) => {
  const el = page.getByLabel(label, { exact: true })
  await el.click()
  await el.fill(String(v))
  await page.keyboard.press('Enter')
}
const segment = (group, name) =>
  page.getByRole('group', { name: group, exact: true }).getByRole('button', { name, exact: true })

try {
  await L.openEditor(page)

  // =========================================================== 1. colour, fill and stroke, on a copy of the stripe
  await pick('Accent stripe')
  await page.keyboard.press('Control+d')
  await page.waitForFunction(() => /copy/i.test(document.querySelector('.ed-insp-head h2')?.textContent ?? ''), null, {
    timeout: 5000
  })
  await saved()
  const copy = (await serverDoc()).layers.find((l) => !l.slot)
  check(
    'a duplicated layer is a free copy (no slot, no link, no overrides)',
    !!copy && copy.slot === undefined && copy.link === undefined && copy.overrides.length === 0,
    copy?.id
  )
  const id = copy.id
  check(
    'the shape inspector shows its own sections',
    (await page.locator('.ed-sec-head h3').allTextContents()).join('|').includes('Shape|Fill|Outline')
  )
  check(
    'an outline from the layout is shown as a custom shape',
    (await page.locator('.ed-kind[data-kind="custom"]').count()) === 1
  )
  await shot('01-shape-inspector')

  // -- the colour field: brand swatches write the token
  let src = await spriteSrc(id)
  await trigger('Fill colour').click()
  const brandCount = await page.locator('.ed-color-panel .ed-swatches').first().locator('.ed-swatch-btn').count()
  check('the colour field lists the seven brand colours first', brandCount === 7, brandCount + ' swatches')
  {
    // the colour the brand kit gives "secondary" (read from the studio, not assumed: the kit is edited in the brand screen)
    const brandId = (await api('GET', BASE + '/api/campaigns/' + CAMPAIGN)).json.campaign.brandId
    const hex = (await api('GET', BASE + '/api/brands/' + brandId)).json.tokens.secondary
    const rgb = 'rgb(' + [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)).join(', ') + ')'
    const shown = await swatch('brand:secondary')
      .locator('.ed-swatch')
      .evaluate((e) => getComputedStyle(e).backgroundColor)
    check('a brand swatch shows the colour it resolves to', shown.startsWith(rgb), shown + " vs the kit's " + hex)
  }
  await shot('02-colour-field')
  await swatch('brand:secondary').click()
  await saved()
  check(
    'choosing a brand swatch stores the token, not the hex',
    (await serverLayer(id)).fill?.color === 'brand:secondary',
    JSON.stringify((await serverLayer(id)).fill)
  )
  check('the sprite is redrawn in the new colour', await spriteChanged(id, src))

  // -- a custom colour by hex, then it shows under Recent
  src = await spriteSrc(id)
  await page.getByLabel('Fill colour: hex colour', { exact: true }).fill('#12ab9c')
  await page.keyboard.press('Enter')
  await saved()
  check(
    'a typed hex is stored as an upper case hex',
    (await serverLayer(id)).fill?.color === '#12AB9C',
    JSON.stringify((await serverLayer(id)).fill)
  )
  check('the sprite changed for the hex', await spriteChanged(id, src))
  check(
    'the hex joins the recent colours',
    (await page.locator('.ed-color-panel [data-color="#12AB9C"]').count()) === 1
  )
  await page.getByLabel('Fill colour: hex colour', { exact: true }).fill('nonsense')
  await page.keyboard.press('Enter')
  check(
    'a hex that is not a colour is refused with a sentence and nothing is saved',
    (await page.locator('.ed-color-panel .ed-hint-bad').count()) === 1 &&
      (await serverLayer(id)).fill?.color === '#12AB9C'
  )
  await swatch('brand:accent').click()
  await saved()
  check('a recent colour can be picked again', (await serverLayer(id)).fill?.color === 'brand:accent')
  await page.locator('.ed-color-panel [data-color="#12AB9C"]').click()
  await saved()
  check('...and writes its hex', (await serverLayer(id)).fill?.color === '#12AB9C')

  // -- a gradient: angle, stops
  await page.getByRole('button', { name: 'Gradient', exact: true }).click()
  await saved()
  let f = (await serverLayer(id)).fill
  check(
    'Gradient makes a linear fill of two stops, carrying the colour over',
    f?.type === 'linear' && f.stops.length === 2 && f.stops[0].color === '#12AB9C' && f.stops[1].opacity === 0,
    JSON.stringify(f)
  )
  await setNum('Fill gradient angle', 45)
  await saved()
  check('the angle is stored', (await serverLayer(id)).fill?.angle === 45)
  await btn('Add stop').click()
  await saved()
  f = (await serverLayer(id)).fill
  check(
    'Add stop puts a third stop in the widest gap',
    f.stops.length === 3 && near(f.stops[1].offset, 0.5, 0.001),
    JSON.stringify(f.stops.map((s) => s.offset))
  )
  await setNum('Stop 2 position', 30)
  await saved()
  check('a stop position is stored (as a fraction)', near((await serverLayer(id)).fill.stops[1].offset, 0.3, 0.001))
  await setNum('Stop 2 opacity', 50)
  await saved()
  check('a stop opacity is stored', near((await serverLayer(id)).fill.stops[1].opacity, 0.5, 0.001))
  await trigger('Stop 2 colour').click()
  await swatch('brand:primary').click()
  await saved()
  check(
    'a stop colour picked from the swatches is a token',
    (await serverLayer(id)).fill.stops[1].color === 'brand:primary'
  )
  const bar = await page.locator('.ed-gradient-bar').boundingBox()
  const stopBox = await page.locator('.ed-stop').nth(1).boundingBox()
  await L.drag(page, L.mid(stopBox), { x: bar.x + bar.width * 0.7, y: stopBox.y + stopBox.height / 2 }, 8)
  await saved()
  check(
    'dragging a stop on the bar moves it',
    near((await serverLayer(id)).fill.stops[1].offset, 0.7, 0.08),
    String((await serverLayer(id)).fill.stops[1].offset)
  )
  await shot('03-gradient')
  check(
    'stops stay in order',
    (await serverLayer(id)).fill.stops.every((s, i, a) => i === 0 || a[i - 1].offset <= s.offset)
  )
  await btn('Remove this stop').click()
  await saved()
  check('Remove this stop leaves two', (await serverLayer(id)).fill.stops.length === 2)
  check('a gradient never goes below two stops', await btn('Remove this stop').isDisabled())
  await reopen()
  await pick('Accent stripe copy')
  check(
    'after a reload the gradient is as saved',
    (await page.getByLabel('Fill gradient angle', { exact: true }).inputValue()) === '45'
  )
  await page.getByRole('button', { name: 'Solid', exact: true }).click()
  await saved()
  check(
    'Solid goes back to one colour',
    (await serverLayer(id)).fill?.type === 'solid' && (await serverLayer(id)).fill.color === '#12AB9C'
  )
  src = await spriteSrc(id)
  await page.getByRole('button', { name: 'None', exact: true }).click()
  await saved()
  check('None removes the fill', (await serverLayer(id)).fill === undefined)
  check('the sprite is redrawn without a fill', await spriteChanged(id, src))
  await page.getByRole('button', { name: 'Solid', exact: true }).click()
  await saved()

  // -- the outline
  await page.getByRole('switch', { name: 'Outline', exact: true }).click()
  await saved()
  let st = (await serverLayer(id)).stroke
  check('switching the outline on stores a colour and a width', !!st && st.width > 0 && !!st.color, JSON.stringify(st))
  await trigger('Outline colour').click()
  await swatch('brand:ink').click()
  await saved()
  check('the outline colour is a token', (await serverLayer(id)).stroke.color === 'brand:ink')
  src = await spriteSrc(id)
  await setNum('Outline width', 12)
  await saved()
  check('the outline width is stored', (await serverLayer(id)).stroke.width === 12)
  check('the sprite shows the outline', await spriteChanged(id, src))
  await page.getByRole('switch', { name: 'Outline', exact: true }).click()
  await saved()
  check('switching it off removes it', (await serverLayer(id)).stroke === undefined)

  // =========================================================== 2. the shape kinds
  const kinds = [
    ['Triangle', (l) => l.shape === 'polygon' && l.points.length === 3],
    ['Parallelogram', (l) => l.shape === 'polygon' && l.points.length === 4],
    ['Diagonal panel', (l) => l.shape === 'polygon' && l.points.length === 4 && l.points[2].x === 0.78],
    ['Ellipse', (l) => l.shape === 'ellipse' && l.points.length === 0],
    ['Arch', (l) => l.shape === 'arch'],
    ['Rectangle', (l) => l.shape === 'rect']
  ]
  for (const [name, ok] of kinds) {
    src = await spriteSrc(id)
    await page.locator('.ed-kind', { hasText: name }).click()
    await saved()
    const l = await serverLayer(id)
    check('shape kind "' + name + '" is stored', ok(l), l.shape + ' ' + l.points.length + ' points')
    if (name === 'Arch') await shot('04-arch')
    if (name !== 'Diagonal panel' && name !== 'Parallelogram')
      check('the sprite changes for "' + name + '"', await spriteChanged(id, src))
  }
  check(
    'only a rectangle offers corner radius',
    (await page.getByLabel('Corner radius in pixels', { exact: true }).count()) === 1
  )
  await setNum('Corner radius in pixels', 60)
  await saved()
  check('the corner radius is stored', (await serverLayer(id)).cornerRadius === 60)
  await page.getByLabel('Corner radius', { exact: true }).first().fill('120')
  await saved()
  check('the radius slider is stored', (await serverLayer(id)).cornerRadius === 120)
  await page.locator('.ed-kind', { hasText: 'Ellipse' }).click()
  check(
    'an ellipse has no corner radius',
    (await page.getByLabel('Corner radius in pixels', { exact: true }).count()) === 0
  )
  await saved()
  check('leaving the rectangle clears the radius', (await serverLayer(id)).cornerRadius === 0)
  await reopen()
  await pick('Accent stripe copy')
  check(
    'after a reload the ellipse is still an ellipse',
    (await page.locator('.ed-kind[aria-pressed="true"]').textContent())?.includes('Ellipse')
  )
  await page.keyboard.press('Delete')
  await saved()
  check(
    'the copy can be deleted',
    (await serverDoc()).layers.every((l) => l.slot)
  )

  // =========================================================== 3. the image inspector, on the backdrop (the picture that fills its box: the product is a cut-out that is shown whole)
  await pick('Backdrop')
  await page.waitForFunction(
    () => !/Loading the picture/.test(document.querySelector('.ed-asset-text')?.textContent ?? 'Loading the picture'),
    null,
    { timeout: 15000 }
  )
  const hero0 = await serverLayer('backdrop')
  check(
    'the picture inspector names the asset and says where it came from',
    /Citrus Sparkling Water backdrop/.test((await page.locator('.ed-asset-text').textContent()) ?? '') &&
      /Generated/.test((await page.locator('.ed-asset-text').textContent()) ?? ''),
    (await page.locator('.ed-asset-text').textContent())?.slice(0, 90)
  )
  await shot('05-image-inspector')
  src = await spriteSrc('backdrop')
  await btn('Change picture').click()
  await page.locator('.picker [role="option"]', { hasText: 'Sea Salt Dark Chocolate backdrop' }).click()
  await saved()
  let hero = await serverLayer('backdrop')
  const salt = (
    await api(
      'GET',
      BASE +
        '/api/assets?brandId=' +
        (await api('GET', BASE + '/api/campaigns/' + CAMPAIGN)).json.campaign.brandId +
        '&limit=100'
    )
  ).json.items.filter((a) => /^Sea Salt Dark Chocolate backdrop/.test(a.name) && a.kind === 'background')
  check(
    'choosing a picture from the library stores its asset',
    salt.length === 1 && hero.asset === salt[0].id && hero.asset !== hero0.asset,
    hero.asset + ' vs ' + salt.map((a) => a.id).join(',')
  )
  check(
    'the new picture resets the crop to the whole picture',
    hero.crop.zoom === 1 && hero.crop.focusX === 0.5 && hero.crop.focusY === 0.5,
    JSON.stringify(hero.crop)
  )
  check('the layer is marked as edited for this format', hero.overrides.includes('asset'))
  check('the sprite shows the new picture', await spriteChanged('backdrop', src))
  check('the inspector shows the new name', /Sea Salt/.test((await page.locator('.ed-asset-text').textContent()) ?? ''))
  await btn('Change picture').click()
  await page.locator('.picker [role="option"]', { hasText: 'Citrus Sparkling Water backdrop' }).click()
  await saved()
  check('and back again', (await serverLayer('backdrop')).asset === hero0.asset)

  // -- fit
  src = await spriteSrc('backdrop')
  await segment('How the picture fills its box', 'Whole picture').click()
  await saved()
  check('Fit "Whole picture" is stored', (await serverLayer('backdrop')).fit === 'contain')
  check('the sprite is redrawn', await spriteChanged('backdrop', src))
  check('crop is not offered for a picture that does not fill its box', (await cropBtn().count()) === 0)
  await segment('How the picture fills its box', 'Fill the box').click()
  await saved()
  check('Fit "Fill the box" is stored', (await serverLayer('backdrop')).fit === 'cover')

  // -- outside crop mode the inspector holds one Crop button and none of the crop controls (those are on the canvas bar, while cropping)
  check(
    'outside crop mode the inspector has a Crop button and no zoom, Done, Cancel or Reset',
    (await cropBtn().count()) === 1 &&
      (await page.locator('.ed-inspector').getByLabel('Crop zoom').count()) === 0 &&
      (await page
        .locator('.ed-inspector')
        .getByRole('button', { name: /^(Done|Cancel|Reset|Reset crop|Show the whole picture)$/ })
        .count()) === 0
  )
  check(
    'the rail has no Crop button, and no crop bar is open',
    (await page.locator('.ed-rail').getByRole('button', { name: 'Crop', exact: true }).count()) === 0 &&
      (await page.locator('.ed-crop-bar').count()) === 0
  )
  // -- the zoom slider of the canvas bar: stored on Done, held to 8
  src = await spriteSrc('backdrop')
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-bar', { timeout: 5000 })
  check(
    'while cropping the inspector says so and holds no crop control',
    /Cropping on the canvas/.test((await page.locator('.ed-inspector').textContent()) ?? '') &&
      (await page.locator('.ed-inspector').getByLabel('Crop zoom').count()) === 0 &&
      (await page
        .locator('.ed-inspector')
        .getByRole('button', { name: /^(Done|Cancel|Reset)$/ })
        .count()) === 0 &&
      (await cropBtn().count()) === 0
  )
  check(
    'the canvas bar has Zoom, Reset, Cancel and Done',
    (await page.locator('.ed-crop-bar').getByRole('button').allTextContents()).join('|') === 'Reset|Cancel|Done' &&
      (await page.locator('.ed-crop-bar').getByLabel('Crop zoom', { exact: true }).count()) === 1
  )
  await page.locator('.ed-crop-bar').getByLabel('Crop zoom', { exact: true }).fill('3')
  await page.locator('.ed-crop-bar').getByRole('button', { name: 'Done', exact: true }).click()
  await saved()
  check(
    'the crop zoom of the bar is stored on Done',
    near((await serverLayer('backdrop')).crop.zoom, 3, 0.011),
    JSON.stringify((await serverLayer('backdrop')).crop)
  )
  check('the sprite is redrawn at the new zoom', await spriteChanged('backdrop', src))
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-bar', { timeout: 5000 })
  await page.locator('.ed-crop-bar').getByLabel('Crop zoom', { exact: true }).fill('99')
  await page.locator('.ed-crop-bar').getByRole('button', { name: 'Done', exact: true }).click()
  await saved()
  check('the zoom is held to 8', (await serverLayer('backdrop')).crop.zoom === 8)
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-bar', { timeout: 5000 })
  await page.locator('.ed-crop-bar').getByLabel('Crop zoom', { exact: true }).fill('2')
  await page.locator('.ed-crop-bar').getByRole('button', { name: 'Done', exact: true }).click()
  await saved()
  check('the zoom is back at 2', (await serverLayer('backdrop')).crop.zoom === 2)

  // =========================================================== 4. crop mode
  const before = (await serverLayer('backdrop')).crop
  await L.openEditor(page)
  await pick('Backdrop')
  await page.keyboard.press('Control+0')
  src = await spriteSrc('backdrop')
  const reqBefore = layerRequests.filter((r) => r.id === 'backdrop').length
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-pic', { timeout: 5000 })
  await shot('06-crop-mode')
  check(
    'crop mode shows the whole picture, dimmed, round the window',
    (await page.locator('.ed-crop-pic').count()) === 1 &&
      Number(await page.locator('.ed-crop-pic').evaluate((e) => getComputedStyle(e).opacity)) < 0.6
  )
  check(
    'crop mode has its bar with Done and Cancel',
    (await page.locator('.ed-crop-bar').getByRole('button', { name: 'Done', exact: true }).count()) === 1 &&
      (await page.locator('.ed-crop-bar').getByRole('button', { name: 'Cancel', exact: true }).count()) === 1
  )
  const win = await page.locator('.ed-crop-window').boundingBox()
  const pic0 = await page.locator('.ed-crop-pic').boundingBox()
  const zoomPct = await page.locator('.ed-zoom-pct').textContent()
  await L.drag(page, L.mid(win), { x: L.mid(win).x - 70, y: L.mid(win).y + 10 }, 10)
  const pic1 = await page.locator('.ed-crop-pic').boundingBox()
  check(
    'dragging moves the picture with the pointer',
    near(pic1.x - pic0.x, -70, 6),
    'moved ' + (pic1.x - pic0.x).toFixed(1) + ' px of -70'
  )
  const mid = await page.locator('.ed-crop-bar').getByLabel('Crop zoom', { exact: true }).inputValue()
  await page.waitForTimeout(500)
  const dragReqs = layerRequests.filter((r) => r.id === 'backdrop').length - reqBefore
  check(
    'while dragging the real sprite is requested at a limited rate (not once per pointer move)',
    dragReqs >= 1 && dragReqs <= 8,
    dragReqs + ' requests'
  )
  check(
    'nothing is saved while crop mode is open',
    JSON.stringify((await serverLayer('backdrop')).crop) === JSON.stringify(before)
  )
  await page.mouse.move(L.mid(win).x, L.mid(win).y)
  await page.mouse.wheel(0, -400)
  await page.waitForTimeout(150)
  const zNow = Number(
    await page
      .locator('.ed-crop-zoomval')
      .textContent()
      .then((t) => t.replace(/[^\d.]/g, ''))
  )
  check(
    'the wheel zooms the picture, not the view',
    zNow > Number(mid) && (await page.locator('.ed-zoom-pct').textContent()) === zoomPct,
    'zoom ' + mid + ' to ' + zNow
  )
  await page.keyboard.press('Enter')
  await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 })
  await saved()
  const after = (await serverLayer('backdrop')).crop
  check(
    'Enter keeps the crop and it is saved',
    JSON.stringify(after) !== JSON.stringify(before) && after.zoom > before.zoom && after.focusX > before.focusX,
    JSON.stringify(before) + ' to ' + JSON.stringify(after)
  )
  check('the sprite shows the new crop', await spriteChanged('backdrop', src))
  await shot('07-crop-done')
  await page.getByRole('button', { name: 'Undo' }).click()
  await saved()
  check(
    'the whole crop is ONE undo step',
    JSON.stringify((await serverLayer('backdrop')).crop) === JSON.stringify(before),
    JSON.stringify((await serverLayer('backdrop')).crop)
  )
  await page.getByRole('button', { name: 'Redo' }).click()
  await saved()
  check('and redo brings it back', JSON.stringify((await serverLayer('backdrop')).crop) === JSON.stringify(after))
  // cancel
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-pic')
  const w2 = await page.locator('.ed-crop-window').boundingBox()
  await L.drag(page, L.mid(w2), { x: L.mid(w2).x + 50, y: L.mid(w2).y }, 8)
  await page.keyboard.press('Escape')
  await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 })
  check(
    'Esc leaves crop mode and leaves the layer selected',
    (await page.locator('.ed-crop-bar').count()) === 0 &&
      (await cropBtn().count()) === 1 &&
      /Backdrop/.test((await page.locator('.ed-insp-head h2').textContent()) ?? '')
  )
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-bar', { timeout: 5000 })
  check(
    'Esc put the crop back (the zoom is what it was)',
    near(
      Number(await page.locator('.ed-crop-bar').getByLabel('Crop zoom', { exact: true }).inputValue()),
      after.zoom,
      0.005
    ),
    await page.locator('.ed-crop-zoomval').textContent()
  )
  await page.keyboard.press('Escape')
  await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 })
  await sleep(1200)
  check(
    'Esc made no change to the stored crop',
    JSON.stringify((await serverLayer('backdrop')).crop) === JSON.stringify(after)
  )
  await page.getByRole('button', { name: 'Undo' }).click()
  await saved()
  check(
    'the next undo is the earlier change',
    JSON.stringify((await serverLayer('backdrop')).crop) === JSON.stringify(before)
  )
  await page.getByRole('button', { name: 'Redo' }).click()
  await saved()
  // done by the button, cancel by the button, selecting another layer commits
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-pic')
  await page.locator('.ed-crop-bar').getByRole('button', { name: 'Cancel', exact: true }).click()
  check('the Cancel button leaves crop mode', (await page.locator('.ed-crop-pic').count()) === 0)

  // the inspector's Crop button and the C key enter the same crop mode (the rail has no Crop button any more)
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-pic', { timeout: 5000 })
  check('the inspector Crop button enters crop mode', true)
  await page.keyboard.press('Escape')
  await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 })
  await page.keyboard.press('c')
  const byKey = await page.waitForSelector('.ed-crop-pic', { timeout: 3000 }).then(
    () => true,
    () => false
  )
  check('the C key enters crop mode', byKey)
  if (byKey) {
    await page.keyboard.press('Escape')
    await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 })
  }

  // -- mask
  src = await spriteSrc('backdrop')
  await segment('Mask', 'Rounded').click()
  await saved()
  let m = (await serverLayer('backdrop')).mask
  check(
    'Rounded writes a rectangle mask with soft corners',
    m?.shape === 'rect' && m.cornerRadius > 0,
    JSON.stringify(m)
  )
  check('the sprite is redrawn with the mask', await spriteChanged('backdrop', src))
  await setNum('Mask corner radius in pixels', 90)
  await saved()
  check('the mask radius is stored', (await serverLayer('backdrop')).mask.cornerRadius === 90)
  await shot('08-mask-rounded')
  for (const [name, shape] of [
    ['Ellipse', 'ellipse'],
    ['Arch', 'arch']
  ]) {
    src = await spriteSrc('backdrop')
    await segment('Mask', name).click()
    await saved()
    check('the ' + name.toLowerCase() + ' mask is stored', (await serverLayer('backdrop')).mask?.shape === shape)
    check('the sprite is redrawn for the ' + name.toLowerCase() + ' mask', await spriteChanged('backdrop', src))
  }
  await shot('09-mask-arch')
  // outline on the image
  await page.getByRole('switch', { name: 'Outline', exact: true }).click()
  await saved()
  check('an outline on the picture is stored', !!(await serverLayer('backdrop')).stroke)
  await trigger('Outline colour').click()
  await swatch('brand:accent').click()
  await saved()
  check('...with a brand token', (await serverLayer('backdrop')).stroke.color === 'brand:accent')
  await reopen()
  await pick('Backdrop')
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-bar', { timeout: 5000 })
  const zoomAfterReload = Number(
    await page.locator('.ed-crop-bar').getByLabel('Crop zoom', { exact: true }).inputValue()
  )
  await page.keyboard.press('Escape')
  await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 })
  check(
    'after a reload mask, crop and outline are as saved',
    (await page
      .getByRole('group', { name: 'Mask', exact: true })
      .getByRole('button', { name: 'Arch', exact: true })
      .getAttribute('aria-pressed')) === 'true' && near(zoomAfterReload, after.zoom, 0.02)
  )
  await segment('Mask', 'None').click()
  await saved()
  check('Mask "None" removes the mask', (await serverLayer('backdrop')).mask === undefined)
  await page.getByRole('switch', { name: 'Outline', exact: true }).click()
  await saved()
  await cropBtn().click()
  await page.waitForSelector('.ed-crop-bar', { timeout: 5000 })
  await page.locator('.ed-crop-bar').getByRole('button', { name: 'Reset', exact: true }).click()
  await page.locator('.ed-crop-bar').getByRole('button', { name: 'Done', exact: true }).click()
  await saved()
  check(
    'Reset on the crop bar shows the whole picture again',
    JSON.stringify((await serverLayer('backdrop')).crop) === JSON.stringify({ focusX: 0.5, focusY: 0.5, zoom: 1 })
  )

  // =========================================================== 5. the artboard inspector
  await page.keyboard.press('Escape')
  await page.waitForFunction(() => document.querySelector('.ed-insp-type')?.textContent === 'Artboard', null, {
    timeout: 5000
  })
  check(
    'with nothing selected the artboard inspector shows the format name',
    /Square social/.test((await page.locator('.ed-insp-head h2').textContent()) ?? '')
  )
  check(
    'the size is in the size button of the top bar, the one place that says it',
    (await L.sizeNow(page)) === 'Square social' && /1080 × 1080/.test((await L.sizeButton(page).textContent()) ?? '')
  )
  check(
    'the artboard panel has no Format and no Safe area section and no second format switch',
    (await page.locator('.ed-inspector .ed-sec-head h3').allTextContents()).every(
      (t) => !/^(Format|Safe area)$/.test(t)
    ) &&
      (await page.locator('.ed-inspector select').count()) === 0 &&
      (await page.locator('.ed-inspector').getByRole('switch').count()) === 0
  )
  await shot('10-artboard')
  const guides = () => page.locator('.ed-safe').count()
  const footerSwitch = page.locator('.ed-stagefoot').getByRole('switch', { name: 'Safe area' })
  const on0 = (await footerSwitch.getAttribute('aria-checked')) === 'true'
  await footerSwitch.click()
  check('the footer switch turns the guides off', (await guides()) === (on0 ? 0 : 1))
  await footerSwitch.click()
  check(
    'and back on',
    (await guides()) === (on0 ? 1 : 0) && (await footerSwitch.getAttribute('aria-checked')) === String(on0)
  )

  // edit some words and a position, then re-adapt: the edits are kept
  await pick('Headline')
  const ta = page.locator('[data-content-field]')
  await ta.click()
  await page.keyboard.press('Control+End')
  await page.keyboard.type(' now')
  await page.locator('.ed-stage').click({ position: { x: 4, y: 4 } })
  await pick('Logo')
  const lx = await num('From left')
  await setNum('From left', lx + 30)
  await saved()
  const rev0 = (await serverDoc()).revision
  await page.keyboard.press('Escape')
  await btn('Re-apply design').click()
  await page.waitForFunction((r) => true, rev0)
  await sleep(600)
  const afterRe = await serverDoc()
  check(
    'Re-apply design keeps what was changed by hand',
    afterRe.layers.find((l) => l.id === 'logo').x === lx + 30 &&
      afterRe.layers.find((l) => l.id === 'headline').text.endsWith(' now')
  )
  check(
    "and it says what happened in the studio's own terms: nothing changed here, so it says so",
    ((await page.locator('.toast').first().textContent()) ?? '').trim() === 'Already laid out: nothing changed.' &&
      (await page.locator('.ed-notice').count()) === 0
  )

  // other designs
  await page.waitForSelector('.ed-layout img', { timeout: 15000 })
  await sleep(400)
  // The studio lists the standard designs; the section draws two rows of them and the rest behind "Show all N standard designs".
  const stdCount = (await L.standardDesigns()).length
  await L.showAllStandard(page, '.ed-design-fold')
  await page.waitForFunction((n) => document.querySelectorAll('.ed-layout img').length === n, stdCount, {
    timeout: 20000
  })
  const cards = await page.locator('.ed-layout').count()
  check(
    'the Design section shows the standard designs the studio lists as drawn thumbnails',
    cards === stdCount && (await page.locator('.ed-layout img').count()) === stdCount,
    cards + ' cards, ' + stdCount + ' listed'
  )
  check(
    'the current design is marked',
    (await page.locator('.ed-layout[data-current]').getAttribute('data-template')) === template,
    template
  )
  await page.locator('.ed-insp-scroll').evaluate((e) => e.scrollTo(0, e.scrollHeight))
  await shot('11-layouts')
  await page.locator('.ed-layout[data-template="orbit"]').click()
  const sheetText = await page.locator('dialog[open]').textContent()
  check(
    'choosing a design asks first, saying what is kept and what follows the new design',
    /Kept: your words, badge lines and chosen picture/.test(sheetText) &&
      /Follows the new design: positions, sizes and styling/.test(sheetText) &&
      /undo history is cleared/.test(sheetText)
  )
  await sleep(350)
  await shot('12-layout-sheet')
  await page.locator('dialog[open]').getByRole('button', { name: 'Cancel', exact: true }).click()
  check('Cancel changes nothing', (await serverDoc()).origin.templateId === template)
  await page.locator('.ed-layout[data-template="orbit"]').click()
  await page.locator('dialog[open]').getByRole('button', { name: 'Use this design', exact: true }).click()
  await page.waitForFunction(
    () => /Design changed\. Undo history cleared\./.test(document.querySelector('.toast')?.textContent ?? ''),
    null,
    { timeout: 15000 }
  )
  const designToast = (await page.locator('.toast').first().textContent()) ?? ''
  await saved()
  const swapped = await serverDoc()
  check(
    'the document is rebuilt with the chosen layout',
    swapped.origin.templateId === 'orbit' && swapped.origin.templateOverridden === true
  )
  check('your words are kept', swapped.layers.find((l) => l.id === 'headline').text.endsWith(' now'))
  check('positions follow the new layout', swapped.layers.find((l) => l.id === 'logo').x !== lx + 30)
  check(
    'the undo history is cleared and the notice says so',
    (await page.getByRole('button', { name: 'Undo' }).isDisabled()) && /Undo history cleared/.test(designToast)
  )
  check(
    'the creative on the canvas is the new layout',
    (await page.locator('.ed-layer').count()) === swapped.layers.length
  )
  await shot('13-after-layout')
  await reopen()
  check(
    'after a reload the new layout is the saved one',
    (await page.locator('.ed-layout[data-current]').getAttribute('data-template')) === 'orbit'
  )

  // a layout that does not fit shows the server's reason
  await page.route('**/preview.png?*templateId=fullbleed*', (route) =>
    route.fulfill({
      status: 422,
      contentType: 'application/json',
      body: JSON.stringify({
        error: {
          code: 'invalid',
          message: 'The layout does not fit.',
          details: {
            failure: {
              templateId: 'fullbleed',
              formatId: 'social-square',
              productId: 'citrus-sparkling-water',
              locale: 'en',
              slot: 'headline',
              reason: 'The headline needs 5 lines and only 3 fit.',
              neededPx: 420,
              availablePx: 250
            }
          }
        }
      })
    })
  )
  await page.keyboard.press('Escape')
  await page.waitForSelector('.ed-layout')
  await page.reload()
  await page.waitForSelector('.ed-artboard[data-ready]')
  await page.keyboard.press('Escape')
  await page.waitForSelector('.ed-layout[data-template="fullbleed"] .ed-layout-reason', { timeout: 10000 })
  check(
    "a layout that fails says why, with the server's reason, and cannot be chosen",
    /needs 5 lines/.test(
      (await page.locator('.ed-layout[data-template="fullbleed"] .ed-layout-reason').textContent()) ?? ''
    ) && (await page.locator('.ed-layout[data-template="fullbleed"]').isDisabled())
  )
  await page.unroute('**/preview.png?*templateId=fullbleed*')
  await page.route('**/rebuild', (route) =>
    route.fulfill({
      status: 422,
      contentType: 'application/json',
      body: JSON.stringify({
        error: {
          code: 'invalid',
          message: 'The layout does not fit.',
          details: {
            failure: {
              templateId: 'arch',
              formatId: 'social-square',
              productId: 'citrus-sparkling-water',
              locale: 'en',
              slot: 'cta',
              reason: 'The button does not fit beside the headline.'
            }
          }
        }
      })
    })
  )
  await page.locator('.ed-layout[data-template="arch"]').click()
  await page.locator('dialog[open]').getByRole('button', { name: 'Use this design', exact: true }).click()
  await page.waitForFunction(
    () => /does not fit beside the headline/.test(document.querySelector('dialog[open]')?.textContent ?? ''),
    null,
    { timeout: 5000 }
  )
  check(
    'a rebuild that fails shows the reason in the sheet and changes nothing',
    (await serverDoc()).origin.templateId === 'orbit'
  )
  await sleep(350)
  await shot('14-layout-failure')
  await page.unroute('**/rebuild')
  await page.locator('dialog[open]').getByRole('button', { name: 'Cancel', exact: true }).click()
  // back to the campaign's own design
  await page.locator('.ed-layout[data-template="' + template + '"]').click()
  await page.locator('dialog[open]').getByRole('button', { name: 'Use this design', exact: true }).click()
  await page.waitForFunction(
    (t) => document.querySelector('.ed-layout[data-current]')?.getAttribute('data-template') === t,
    template,
    { timeout: 15000 }
  )
  await saved()
  check('the layout can be switched back', (await serverDoc()).origin.templateId === template)

  // =========================================================== 6. Lay out again says only what happened, and never covers the creative
  const pUrl = BASE + '/api/campaigns/' + CAMPAIGN + '/documents/citrus-sparkling-water/social-portrait/en'
  await cleanStart([], pUrl)
  await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/citrus-sparkling-water/social-portrait/en')
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
  await page.keyboard.press('Escape')
  const layersBefore = JSON.stringify((await api('GET', pUrl)).json.document.layers)
  const revBefore = (await api('GET', pUrl)).json.document.revision
  await btn('Re-apply design').click()
  await page.locator('.toast').first().waitFor({ timeout: 10000 })
  const t1 = ((await page.locator('.toast').first().textContent()) ?? '').trim()
  check(
    'Re-apply design on a creative nobody edited says "Already laid out: nothing changed."',
    t1 === 'Already laid out: nothing changed.',
    t1
  )
  check(
    'and it is true: the layers and the revision are as they were, and there is nothing to undo',
    JSON.stringify((await api('GET', pUrl)).json.document.layers) === layersBefore &&
      (await api('GET', pUrl)).json.document.revision === revBefore &&
      (await page.getByRole('button', { name: 'Undo' }).isDisabled())
  )
  check(
    'no banner is laid over the creative, and no sentence says "adapted" or offers an undo that is not there',
    (await page.locator('.ed-notice').count()) === 0 &&
      !/adapted|undo/i.test(t1) &&
      !/adapted/i.test(await page.locator('.ed').innerText())
  )
  const toastBox = await page.locator('.toast').first().boundingBox()
  const artBox = await page.locator('.ed-artboard').boundingBox()
  check(
    'the message does not sit on the artboard',
    !!toastBox &&
      !!artBox &&
      (toastBox.y >= artBox.y + artBox.height ||
        toastBox.y + toastBox.height <= artBox.y ||
        toastBox.x >= artBox.x + artBox.width ||
        toastBox.x + toastBox.width <= artBox.x),
    JSON.stringify(
      [toastBox, artBox].map((b) => b && [Math.round(b.x), Math.round(b.y), Math.round(b.width), Math.round(b.height)])
    )
  )
  await shot('15-laid-out-nothing')
  await page.waitForFunction(() => document.querySelectorAll('.toast').length === 0, null, { timeout: 8000 })
  // the studio's answer with something moved (stubbed): the layout was redone
  await page.route('**/rebuild', async (route) => {
    const res = await route.fetch()
    const json = await res.json()
    json.document.layers = json.document.layers.map((l) => (l.id === 'logo' ? { ...l, x: l.x + 9 } : l))
    await route.fulfill({ response: res, json })
  })
  const xBefore = (await api('GET', pUrl)).json.document.layers.find((l) => l.id === 'logo').x
  const logoLeft = async () => (await L.rectOf(page, 'logo')).x
  const leftBefore = await logoLeft()
  await btn('Re-apply design').click()
  await page.locator('.toast').first().waitFor({ timeout: 10000 })
  const t2 = ((await page.locator('.toast').first().textContent()) ?? '').trim()
  check(
    'Re-apply design that changed something says "Laid out again. Your own changes were kept." (stubbed)',
    t2 === 'Laid out again. Your own changes were kept.',
    t2
  )
  await shot('16-laid-out-again')
  check(
    'Re-apply design that changed something is one undo step (stubbed)',
    await page.getByRole('button', { name: 'Undo' }).isEnabled()
  )
  await page.waitForTimeout(400)
  const leftMoved = await logoLeft()
  check(
    '(set-up) the editor shows the logo where the stubbed answer put it, further right',
    leftMoved > leftBefore + 1,
    leftBefore + ' then ' + leftMoved
  )
  await page.keyboard.press('Control+z')
  await saved()
  const xUndone = (await api('GET', pUrl)).json.document.layers.find((l) => l.id === 'logo').x
  await page.waitForTimeout(300)
  check(
    'and one Ctrl+Z puts the logo back where it was before the layout was redone, in the editor and in the studio (stubbed)',
    xUndone === xBefore && near(await logoLeft(), leftBefore, 0.5),
    xBefore + ' then ' + xUndone + '; on screen ' + leftBefore + ', ' + leftMoved + ', ' + (await logoLeft())
  )
  await page.unroute('**/rebuild')
} catch (e) {
  check(
    'the drive ran to the end',
    false,
    String(e?.message ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' / ')
  )
  await shot('99-failure').catch(() => undefined)
}

await browser.close()
// A sprite request the editor drops because a newer one replaced it is aborted on purpose (contract D.4).
{
  // The first-paint backdrop (render.png) is dropped the moment the live sprites are ready, which the browser reports the same way.
  const aborted = pageErrors.filter((e) =>
    /requestfailed: (POST .*\/render\/layer|GET .*\/render\.png\?scale=)[^ ]* net::ERR_ABORTED/.test(e)
  )
  for (const e of aborted) pageErrors.splice(pageErrors.indexOf(e), 1)
  console.log(
    '     (' + aborted.length + ' superseded sprite or first-paint requests were aborted by the editor/browser (D.4))'
  )
}
// leave the creative as the template made it
await cleanStart()
process.exit(await L.finish(pageErrors))
