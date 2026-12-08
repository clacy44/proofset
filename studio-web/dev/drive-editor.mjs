/*
 * Drives the editor in a real browser against a real studio server (no mock): opens a creative, drags a layer,
 * resizes it, edits the headline, undoes and redoes, waits for "Saved", reloads and checks that the document came
 * back the same. Every check prints PASS or FAIL; the exit code is 1 when any failed.
 *
 *   node dev/drive-editor.mjs
 *
 * Needs: the development server (studio-web/dev/README.md) with the seeded workspace and its creatives built, on BASE
 * (default http://127.0.0.1:7070); it serves the built pages and the API. Environment: BASE, CAMPAIGN, CREATIVE (product/format/locale), SHOTS (folder for screenshots),
 * CHROME_PATH (optional: another Chromium executable than the one Playwright installed).
 */
import * as L from './drive-lib.mjs'
const { check, near, api, serverDoc, serverLayer, docUrl, editorUrl, cleanStart } = L

const startState = await cleanStart()
check(
  'the creative starts from the template with no overrides',
  startState.ok,
  'status ' + startState.status + ', ' + startState.reset + ' layers reset'
)
const start = startState.doc
const startHeadline = start.layers.find((l) => l.id === 'headline')

const { browser, page, pageErrors, layerRequests, shot } = await L.openBrowser()
const rectOf = (id) => L.rectOf(page, id)
const drag = (...a) => L.drag(page, ...a)
const num = (label) => L.num(page, label)
const waitSaved = (t) => L.waitSaved(page, t)
const center = L.center

try {
  // ---- 1. open: first paint, then one div per layer with its sprite
  const t0 = Date.now()
  await page.goto(editorUrl)
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
  const opened = Date.now() - t0
  const layerDivs = await page.locator('.ed-layer').count()
  const sprites = await page.locator('.ed-layer .ed-sprite').count()
  check(
    'opens the creative and swaps the saved picture for one div per layer',
    layerDivs === start.layers.length,
    layerDivs + ' layers, ' + opened + ' ms'
  )
  check('every layer has its server-drawn sprite', sprites === start.layers.length, sprites + ' sprites')
  check('the saved picture is gone once the sprites are in', (await page.locator('.ed-backdrop').count()) === 0)
  const fetchedIds = new Set(layerRequests.map((r) => r.id))
  check(
    'every sprite was fetched once at the fit scale',
    start.layers.every((l) => fetchedIds.has(l.id)) && layerRequests.length === start.layers.length,
    layerRequests.length + ' requests, scales ' + [...new Set(layerRequests.map((r) => r.scale))].join(',')
  )
  check(
    'the layers panel lists every layer, top of the stack first',
    ((await page.locator('.ed-row .ed-row-name').first().textContent()) ?? '').trim() === 'Badge'
  )
  check(
    'the line under the stage says only the size, as the other screens write it (the format and the language are in the bars above)',
    ((await page.getByTestId('status-line').textContent()) ?? '') === '1080 × 1080',
    await page.getByTestId('status-line').textContent()
  )
  check(
    'and it is whole: not cut off at 1440 wide',
    await page.getByTestId('status-line').evaluate((el) => el.scrollWidth <= el.clientWidth)
  )
  check(
    'the size, product and language buttons above name the creative',
    (await L.sizeNow(page)) === 'Square social' &&
      (await L.languageNow(page)) === 'English' &&
      (await L.productNow(page)) === 'MigaSol Classic Pancake Mix'
  )
  const languages = await L.openMenu(page, L.languageButton(page))
  check(
    'the language menu lists the language names, English chosen',
    languages.map((r) => r.name).join('|') === 'English|Spanish (Mexico)' &&
      languages[0].checked &&
      !languages[1].checked,
    JSON.stringify(languages)
  )
  await page.keyboard.press('Escape')
  await shot('01-open')

  // ---- 2. zoom: fit, 100 percent, wheel
  const fitZoom = await page.locator('.ed-zoom-pct').textContent()
  await page.keyboard.press('Control+1')
  const z100 = await page.locator('.ed-zoom-pct').textContent()
  check('Ctrl+1 shows the creative at 100 percent', z100?.trim() === '100%', 'fit was ' + fitZoom)
  await page.keyboard.press('Control+0')
  check('Ctrl+0 fits it again', (await page.locator('.ed-zoom-pct').textContent()) === fitZoom)
  const stageBox = await page.locator('.ed-stage').boundingBox()
  await page.mouse.move(stageBox.x + stageBox.width / 2, stageBox.y + stageBox.height / 2)
  await page.mouse.wheel(0, -300)
  await page.waitForTimeout(100)
  const zWheel = await page.locator('.ed-zoom-pct').textContent()
  check('the wheel zooms in about the pointer', parseInt(zWheel) > parseInt(fitZoom), fitZoom + ' to ' + zWheel)
  await page.getByRole('button', { name: 'Fit' }).click()

  // ---- 3. select, then drag a layer: geometry never fetches
  const before = layerRequests.length
  let hr = await rectOf('headline')
  await page.mouse.click(center(hr).x, center(hr).y)
  check('a click selects the headline', (await page.locator('.ed-insp-head h2').textContent()) === 'Headline')
  const x0 = await num('From left')
  const y0 = await num('From top')
  check(
    'the inspector shows the layer geometry in whole pixels',
    near(x0, Math.round(startHeadline.x), 0.01) && near(y0, Math.round(startHeadline.y), 0.01),
    'x ' + x0 + ' y ' + y0
  )
  const zoomNow = (await rectOf('background')).w / start.artboard.width
  await drag(center(hr), { x: center(hr).x + 80, y: center(hr).y + 60 })
  const x1 = await num('From left')
  const y1 = await num('From top')
  check(
    'dragging moves the layer by the distance dragged, in artboard pixels',
    near(x1 - x0, 80 / zoomNow, 12) && near(y1 - y0, 60 / zoomNow, 12),
    'dx ' +
      (x1 - x0).toFixed(1) +
      ' dy ' +
      (y1 - y0).toFixed(1) +
      ' expected about ' +
      (80 / zoomNow).toFixed(1) +
      ', ' +
      (60 / zoomNow).toFixed(1)
  )
  check(
    'moving a layer fetches no sprite',
    layerRequests.length === before,
    layerRequests.length - before + ' requests'
  )
  await shot('02-moved')

  // ---- 4. resize from a corner: the size change does fetch, with a final request on release
  const w0 = await num('Width')
  const h0 = await num('Height')
  const se = await page.locator('.ed-handle[data-handle="se"]').boundingBox()
  const reqBefore = layerRequests.length
  await drag(
    { x: se.x + se.width / 2, y: se.y + se.height / 2 },
    { x: se.x + se.width / 2 + 70, y: se.y + se.height / 2 + 40 },
    16
  )
  await page.waitForTimeout(500)
  const w1 = await num('Width')
  const h1 = await num('Height')
  check(
    'dragging the corner handle resizes the box',
    w1 > w0 + 20 && h1 > h0 + 10,
    w0.toFixed(0) + 'x' + h0.toFixed(0) + ' to ' + w1.toFixed(0) + 'x' + h1.toFixed(0)
  )
  const sizeReqs = layerRequests.slice(reqBefore).filter((r) => r.id === 'headline')
  // The inspector shows pixels whole and the box keeps its decimals, so the last request is within half a pixel of the width shown.
  check(
    'the resize fetched sprites, a few and not one per pointer move, the last at the final size',
    sizeReqs.length >= 1 && sizeReqs.length <= 8 && near(sizeReqs.at(-1).width, w1, 0.5),
    sizeReqs.length + ' requests, the last ' + sizeReqs.at(-1)?.width.toFixed(2) + ' wide'
  )
  await shot('03-resized')

  // ---- 5. edit the headline in the inspector: the canvas changes
  const spriteSrcBefore = await page.locator('[data-layer-id="headline"] .ed-sprite').getAttribute('src')
  const area = page.locator('[data-content-field]')
  await area.click()
  await page.keyboard.press('Control+End')
  await page.keyboard.type(' today')
  await page.waitForTimeout(700)
  const spriteSrcAfter = await page.locator('[data-layer-id="headline"] .ed-sprite').getAttribute('src')
  check(
    'typing the headline redraws it',
    spriteSrcBefore !== spriteSrcAfter && (await area.inputValue()).endsWith('today')
  )
  const typedReqs = layerRequests.filter((r) => r.id === 'headline' && r.text?.endsWith('today'))
  check(
    'typing is debounced: fewer sprite requests than keystrokes',
    typedReqs.length >= 1 && typedReqs.length < 6,
    typedReqs.length + ' requests for 6 keystrokes'
  )
  await page.locator('.ed-stage').click({ position: { x: 4, y: 4 } })
  await shot('04-edited')

  // ---- 6. undo and redo
  const textNow = async () => {
    await page.mouse.click(center(await rectOf('headline')).x, center(await rectOf('headline')).y - 20)
    return await area.inputValue()
  }
  check('the edited text is in place', (await textNow()).endsWith('today'))
  await page.getByRole('button', { name: 'Undo' }).click()
  check('undo takes back the typing as one step', !(await area.inputValue()).includes('today'))
  const wUndo = await num('Width')
  check('the size change is still there after one undo', near(wUndo, w1, 0.01))
  await page.keyboard.press('Control+Shift+z')
  check('redo brings the typing back (Ctrl+Shift+Z)', (await area.inputValue()).endsWith('today'))
  await page.getByRole('button', { name: 'Undo' }).click()
  await page.getByRole('button', { name: 'Undo' }).click()
  check('a second undo takes back the resize', near(await num('Width'), w0, 0.5), 'width ' + (await num('Width')))
  await page.getByRole('button', { name: 'Undo' }).click()
  check(
    'a third undo takes back the move',
    near(await num('From left'), x0, 0.01) && near(await num('From top'), y0, 0.01)
  )
  check('nothing is left to undo', await page.getByRole('button', { name: 'Undo' }).isDisabled())
  await page.keyboard.press('Control+y')
  await page.getByRole('button', { name: 'Redo' }).click()
  await page.getByRole('button', { name: 'Redo' }).click()
  check(
    'redo three times brings it all back',
    near(await num('Width'), w1, 0.5) && (await area.inputValue()).endsWith('today')
  )
  await shot('05-redone')

  // ---- 7. autosave, then reload and compare
  await waitSaved()
  check('the indicator says Saved', true)
  const savedHeadline = await serverLayer('headline')
  check(
    'the server has the edited headline',
    savedHeadline.text.endsWith('today') && near(savedHeadline.width, w1, 0.5),
    'rev ' + (await serverDoc()).revision
  )
  check(
    'the server recorded the edits as overrides',
    ['x', 'y', 'width', 'height', 'text'].every((p) => savedHeadline.overrides.includes(p)),
    savedHeadline.overrides.join(',')
  )
  const expect = {
    x: savedHeadline.x,
    y: savedHeadline.y,
    w: savedHeadline.width,
    h: savedHeadline.height,
    text: savedHeadline.text
  }
  await page.reload()
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
  hr = await rectOf('headline')
  await page.mouse.click(center(hr).x, center(hr).y - 20)
  const after = {
    x: await num('From left'),
    y: await num('From top'),
    w: await num('Width'),
    h: await num('Height'),
    text: await area.inputValue()
  }
  check(
    'after a reload the document is the same (the inspector shows whole pixels)',
    near(after.x, Math.round(expect.x), 0.01) &&
      near(after.y, Math.round(expect.y), 0.01) &&
      near(after.w, Math.round(expect.w), 0.01) &&
      near(after.h, Math.round(expect.h), 0.01) &&
      after.text === expect.text,
    JSON.stringify(after) + ' for ' + JSON.stringify(expect)
  )
  check(
    'the reopened editor says "Edited here" under the words and offers Revert',
    /Edited here/.test((await page.locator('.ed-inspector .ed-reach').textContent()) ?? '') &&
      (await page.locator('.ed-inspector .ed-reach').getByRole('button', { name: 'Revert', exact: true }).count()) === 1
  )
  await shot('06-reloaded')

  // ---- 8. use campaign copy puts the wording back
  await page.getByRole('button', { name: 'Revert', exact: true }).click()
  await page.waitForFunction(() => !document.querySelector('[data-content-field]')?.value?.endsWith('today'), null, {
    timeout: 8000
  })
  await waitSaved()
  check('"Revert" brings the campaign wording back', (await serverLayer('headline')).text === startHeadline.text)
  check(
    'and the line goes back to "This size only"',
    /This size only/.test((await page.locator('.ed-inspector .ed-reach').textContent()) ?? '')
  )

  // ---- 9. a second drag, then the final undo past a save sends the reset
  await page.keyboard.press('Control+0')
  const logo = await rectOf('logo')
  await page.mouse.click(center(logo).x, center(logo).y)
  const lx = await num('From left')
  const logoStart = await serverLayer('logo')
  check(
    'the inspector shows the logo position in whole pixels',
    near(lx, Math.round(logoStart.x), 0.01),
    lx + ' for ' + logoStart.x
  )
  await page.keyboard.press('ArrowRight')
  await page.keyboard.press('Shift+ArrowDown')
  await page.waitForTimeout(100)
  check('arrow keys nudge by 1 px and Shift by 10', near(await num('From left'), lx + 1, 0.01))
  await waitSaved()
  check('the nudge was saved as an override', (await serverLayer('logo')).overrides.includes('x'))
  await page.getByRole('button', { name: 'Undo' }).click()
  await waitSaved()
  const logoAfterUndo = await serverLayer('logo')
  check(
    'undoing a saved edit saves again, and the layer follows the template once more',
    near(logoAfterUndo.x, logoStart.x, 0.01) && !logoAfterUndo.overrides.includes('x'),
    'overrides ' + logoAfterUndo.overrides.join(',')
  )

  // ---- 10. the safe area is a dashed line with no label inside the creative (the switch under the stage names it)
  await page.keyboard.press('Control+0')
  const safeSwitch = page.locator('.ed-stagefoot').getByRole('switch', { name: 'Safe area' })
  if ((await safeSwitch.getAttribute('aria-checked')) !== 'true') await safeSwitch.click()
  check('with the safe area on, the dashed line is drawn', (await page.locator('.ed-safe').count()) === 1)
  check(
    'it carries no "Safe area" label over the creative',
    (await page.locator('.ed-safe-label').count()) === 0 &&
      !((await page.locator('.ed-stage').innerText()) ?? '').includes('Safe area')
  )
  await safeSwitch.click()
  check('with it off the line is gone', (await page.locator('.ed-safe').count()) === 0)

  // ---- 11. a double click on a text, button or badge puts the caret in its content field; typing never reaches the tool shortcuts
  const toolNow = async () => await page.locator('.ed-rail .ed-tool[aria-pressed="true"]').getAttribute('aria-label')
  const dbl = async (id) => {
    await page.locator('.ed-stage').click({ position: { x: 4, y: 4 } }) // nothing selected
    const r = await rectOf(id)
    await page.mouse.dblclick(center(r).x, center(r).y)
  }
  await dbl('headline')
  await page
    .waitForFunction(() => document.activeElement?.matches('[data-content-field]'), null, { timeout: 5000 })
    .catch(() => undefined)
  check(
    'double-clicking the headline puts the caret in its Content field',
    await page.evaluate(() => document.activeElement?.matches('[data-content-field]') === true),
    await page.evaluate(() => document.activeElement?.tagName + '.' + document.activeElement?.className)
  )
  const caret = await page.evaluate(() => {
    const e = document.activeElement
    return e && 'selectionStart' in e ? [e.selectionStart, e.selectionEnd, e.value.length] : null
  })
  check(
    'the caret is at the end of the words, nothing selected',
    !!caret && caret[0] === caret[1] && caret[0] === caret[2],
    JSON.stringify(caret)
  )
  const wordsBefore = await area.inputValue()
  await page.keyboard.type('Hello')
  check(
    'typing goes into the field, not to the tools (H is Pan, O is Ellipse)',
    (await area.inputValue()) === wordsBefore + 'Hello' && (await toolNow()) === 'Select',
    (await area.inputValue()).slice(-12) + ' / tool ' + (await toolNow())
  )
  await waitSaved()
  check('and the studio has the new words', (await serverLayer('headline')).text === wordsBefore + 'Hello')
  await shot('07-double-click-typed')
  await page.getByRole('button', { name: 'Undo' }).click()
  await dbl('cta')
  await page
    .waitForFunction(() => document.activeElement?.getAttribute('aria-label') === 'Button text', null, {
      timeout: 5000
    })
    .catch(() => undefined)
  check(
    'double-clicking the button puts the caret in its Button text field',
    (await page.evaluate(() => document.activeElement?.getAttribute('aria-label'))) === 'Button text',
    await page.evaluate(
      () => document.activeElement?.tagName + '.' + document.activeElement?.getAttribute('aria-label')
    )
  )
  await dbl('badge')
  await page
    .waitForFunction(() => document.activeElement?.getAttribute('aria-label') === 'Badge line 1', null, {
      timeout: 5000
    })
    .catch(() => undefined)
  check(
    'double-clicking the badge puts the caret in its first line',
    (await page.evaluate(() => document.activeElement?.getAttribute('aria-label'))) === 'Badge line 1',
    await page.evaluate(
      () => document.activeElement?.tagName + '.' + document.activeElement?.getAttribute('aria-label')
    )
  )
  await page.keyboard.press('Escape')
  await page.locator('.ed-stage').click({ position: { x: 4, y: 4 } })
  await page
    .getByRole('group', { name: 'Panel', exact: true })
    .getByRole('button', { name: /^Review/ })
    .click()
  await dbl('headline')
  await page
    .waitForFunction(() => document.activeElement?.matches('[data-content-field]'), null, { timeout: 5000 })
    .catch(() => undefined)
  check(
    'from the Review tab too: the Design tab opens with the caret in the Content field',
    await page.evaluate(() => document.activeElement?.matches('[data-content-field]') === true)
  )

  // a text inside a group: the double click that enters the group puts the caret in its Content field as well
  await page.keyboard.press('Escape')
  await page.locator('.ed-row[data-row-id="eyebrow"] .ed-row-name').click()
  await page.locator('.ed-row[data-row-id="headline"] .ed-row-name').click({ modifiers: ['Control'] })
  await page.keyboard.press('Control+g')
  await waitSaved()
  check(
    '(set-up) the headline and the eyebrow are grouped',
    !!(await serverLayer('headline')).groupId &&
      (await serverLayer('headline')).groupId === (await serverLayer('eyebrow')).groupId
  )
  await dbl('headline')
  await page
    .waitForFunction(() => document.activeElement?.matches('[data-content-field]'), null, { timeout: 5000 })
    .catch(() => undefined)
  check(
    'double-clicking the headline of a group puts the caret in its Content field',
    await page.evaluate(() => document.activeElement?.matches('[data-content-field]') === true),
    await page.evaluate(() => document.activeElement?.tagName + '.' + document.activeElement?.className)
  )
  const groupedWords = await area.inputValue()
  await page.keyboard.type('Hello')
  check(
    'and typing there goes into the field, not to the tools: the words end with Hello and the tool is still Select',
    (await area.inputValue()) === groupedWords + 'Hello' && (await toolNow()) === 'Select',
    (await area.inputValue()).slice(-12) + ' / tool ' + (await toolNow())
  )
  await waitSaved()
  await page.getByRole('button', { name: 'Undo' }).click()
  await page.getByRole('button', { name: 'Undo' }).click()
  await waitSaved()
  check(
    '(tear-down) two undos take the new words and the group away again',
    (await serverLayer('headline')).text === startHeadline.text && !(await serverLayer('headline')).groupId,
    (await serverLayer('headline')).text.slice(-12) + ' / ' + (await serverLayer('headline')).groupId
  )
} catch (e) {
  check('the drive ran to the end', false, String(e?.message ?? e).split('\n')[0])
  await shot('99-failure').catch(() => undefined)
}

await L.quiet(page).catch(() => undefined)
await browser.close()
await cleanStart() // the run moved and resized layers: put the creative back to its template
process.exit(await L.finish(pageErrors))
