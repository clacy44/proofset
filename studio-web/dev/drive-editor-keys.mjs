/*
 * Keyboard shortcuts from wherever the focus is, in a real browser against a real studio server. Every shortcut of the
 * sheet is meant to work from anywhere in the editor except while a text field, a text-editing layer or a dialog owns
 * the key: this drive puts the focus where a person leaves it (a slider just dragged, a menu just used, a button just
 * clicked, Caps Lock on, Shift held, the keypad, Cmd instead of Ctrl) and presses the keys.
 *
 *   node dev/drive-editor-keys.mjs        (same environment as dev/drive-editor.mjs)
 */
import * as L from './drive-lib.mjs'
import { layerOrder, restoreLayerOrder } from './drive-order.mjs'
const { check, near, cleanStart } = L

const startOrder = await layerOrder()
const startState = await cleanStart()
check('the creative starts from the template with no overrides', startState.ok, 'status ' + startState.status)
const { browser, page, pageErrors, shot, mark } = await L.openBrowser()
const rectOf = (id) => L.rectOf(page, id)
const num = (label) => L.num(page, label)
const tool = () => page.locator('.ed-tool[aria-pressed="true"]').getAttribute('aria-label')
const rowNames = () => page.locator('.ed-row .ed-row-name').allTextContents()
const heading = () => page.locator('.ed-insp-head h2').textContent()
const active = () =>
  page.evaluate(() => {
    const a = document.activeElement
    return a
      ? a.tagName.toLowerCase() + (a.getAttribute('aria-label') ? '[' + a.getAttribute('aria-label') + ']' : '')
      : 'none'
  })
const pick = async (id) => {
  const c = L.centre(await rectOf(id))
  await page.mouse.click(c.x, c.y)
  await page.waitForTimeout(120)
}
/** A key press the keyboard cannot make in a test (the keypad with Num Lock off): sent to whatever has the focus. */
const send = async (init) => {
  await page.evaluate(
    (i) =>
      (document.activeElement ?? document.body).dispatchEvent(
        new KeyboardEvent('keydown', { bubbles: true, cancelable: true, ...i })
      ),
    init
  )
  await page.waitForTimeout(90)
}
/** A key press, and a moment for the editor to draw what it did. */
const key = async (k) => {
  await page.keyboard.press(k)
  await page.waitForTimeout(90)
}
const fresh = async () => {
  await L.openEditor(page)
  await page.waitForTimeout(250)
}

try {
  await fresh()

  mark('before: a slider just used')
  // ---- the focus a mouse leaves on a control
  await pick('headline')
  const slider = page.locator('.ed-inspector input[type="range"][aria-label="Opacity"]')
  await slider.scrollIntoViewIfNeeded()
  const box = await slider.boundingBox()
  await page.mouse.click(box.x + box.width - 2, box.y + box.height / 2) // the right end: opacity stays 100 percent
  await key('r')
  check(
    'R chooses the rectangle tool right after the opacity slider was clicked',
    (await tool()) === 'Rectangle',
    'tool ' + (await tool()) + ', focus ' + (await active())
  )
  await key('v')
  const x0 = await num('From left')
  await key('ArrowRight')
  check(
    'an arrow key nudges the layer right after the opacity slider was clicked',
    near((await num('From left')) - x0, 1, 0.01),
    'x ' + x0 + ' to ' + (await num('From left'))
  )
  await key('Control+z')
  check('Ctrl+Z undoes the nudge after the slider', near(await num('From left'), x0, 0.01))

  mark('before: a slider focused by keyboard')
  await slider.focus()
  await key('r')
  check(
    'R chooses the rectangle tool while a slider has the focus (the slider keeps the arrow keys only)',
    (await tool()) === 'Rectangle',
    'tool ' + (await tool())
  )
  await key('v')
  const op0 = await slider.inputValue()
  await key('ArrowLeft')
  check(
    'an arrow key moves a focused slider, not the layer',
    (await slider.inputValue()) !== op0 && near(await num('From left'), x0, 0.01),
    'opacity ' + op0 + ' to ' + (await slider.inputValue())
  )
  await key('Control+z')

  mark('before: a menu just used')
  await pick('headline')
  const font = page.getByLabel('Font family', { exact: true })
  await font.scrollIntoViewIfNeeded()
  const family = await font.inputValue()
  const other = (await font.locator('option').evaluateAll((o) => o.map((x) => x.value))).find((v) => v !== family)
  await font.selectOption(other)
  await key('Escape')
  check(
    'Escape deselects right after a choice was made in the font menu',
    (await heading()) !== 'Headline',
    'heading ' + (await heading()) + ', focus ' + (await active())
  )
  await pick('headline')
  await key('Control+z')
  await font.focus()
  await key('t')
  check('T chooses the text tool while a menu has the focus', (await tool()) === 'Text', 'tool ' + (await tool()))
  await key('v')
  await key('Control+z')

  // the three menus of the top bar: the product, the language and the size
  for (const [what, button] of [
    ['product', L.productButton(page)],
    ['language', L.languageButton(page)],
    ['size', L.sizeButton(page)]
  ]) {
    mark('before: the ' + what + ' menu')
    await fresh()
    await button.click()
    await key('Escape')
    await key('t')
    check(
      'T chooses the text tool after the ' + what + ' menu was opened and closed',
      (await tool()) === 'Text',
      'tool ' + (await tool()) + ', focus ' + (await active())
    )
    await key('v')
    await button.focus()
    await key('Control+0')
    await key('r')
    check('R chooses the rectangle tool while the ' + what + ' button has the focus', (await tool()) === 'Rectangle')
    await key('v')
  }

  mark('before: a button just clicked')
  // ---- a click on a button must not keep the keyboard from the canvas
  await fresh()
  await page.getByRole('button', { name: 'Hide Eyebrow' }).click()
  const hidden = await page.getByRole('button', { name: 'Show Eyebrow' }).count()
  await page.keyboard.down('Space')
  await page.waitForTimeout(90)
  const panning = await page.locator('.ed-stage[data-panning]').count()
  await page.keyboard.up('Space')
  check(
    'Space after clicking the eye of a row pans, and does not press the eye again',
    panning === 1 && (await page.getByRole('button', { name: 'Show Eyebrow' }).count()) === hidden && hidden === 1,
    'panning ' + panning + ', still hidden ' + (await page.getByRole('button', { name: 'Show Eyebrow' }).count())
  )
  await page
    .getByRole('button', { name: 'Show Eyebrow' })
    .click({ timeout: 1500 })
    .catch(() => undefined)
  await fresh()

  await pick('headline')
  await page.getByRole('button', { name: 'Bold', exact: true }).click()
  const x1 = await num('From left')
  await key('ArrowRight')
  check(
    'an arrow key nudges the layer right after a weight was clicked, and does not change the weight',
    near((await num('From left')) - x1, 1, 0.01) &&
      (await page.getByRole('button', { name: 'Bold', exact: true }).getAttribute('aria-pressed')) === 'true',
    'x ' + x1 + ' to ' + (await num('From left'))
  )
  await key('Control+z')
  await key('Control+z')

  // a row of choices that was just clicked does not keep the arrow keys from the layer
  await pick('headline')
  await page.getByRole('group', { name: 'Panel' }).getByRole('button', { name: 'Review' }).click()
  await page.getByRole('group', { name: 'Panel' }).getByRole('button', { name: 'Design' }).click()
  const x3 = await num('From left')
  await key('ArrowRight')
  check(
    'an arrow key nudges the layer right after the Design tab was clicked (it does not switch to Review)',
    near((await num('From left')) - x3, 1, 0.01),
    'x ' + x3 + ' to ' + (await num('From left'))
  )
  await key('Control+z')
  await fresh()

  // a colour panel keeps the focus a click gives it: Escape closes the panel, and leaves the layer selected
  await pick('headline')
  const trigger = page.locator('.ed-inspector .ed-color-trigger').first()
  await trigger.scrollIntoViewIfNeeded()
  await trigger.click()
  await page.locator('.ed-color-panel .ed-swatch-btn').nth(1).click()
  await key('Escape')
  check(
    'Escape after a click on a swatch closes the colour panel and keeps the layer selected',
    (await trigger.getAttribute('aria-expanded')) === 'false' && (await heading()) === 'Headline',
    'expanded ' + (await trigger.getAttribute('aria-expanded')) + ', heading ' + (await heading())
  )
  await key('Control+z')
  await fresh()

  mark('before: Caps Lock, Shift, the keypad, Cmd')
  // ---- the form a key arrives in
  await key('Shift+r')
  check(
    'Shift+R (the letter arrives upper-case) chooses the rectangle tool',
    (await tool()) === 'Rectangle',
    'tool ' + (await tool())
  )
  await key('V')
  check('V upper-case with Caps Lock on chooses the select tool', (await tool()) === 'Select')
  await key('Shift+T')
  check('Shift+T chooses the text tool', (await tool()) === 'Text')
  await key('Escape')
  check('Escape back to the select tool', (await tool()) === 'Select')

  await key('Control+1')
  check('Ctrl+1 shows 100 percent', ((await page.locator('.ed-zoom-pct').textContent()) ?? '').trim() === '100%')
  const zoom = async () => ((await page.locator('.ed-zoom-pct').textContent()) ?? '').trim()
  await send({ key: 'Insert', code: 'Numpad0', ctrlKey: true })
  const fit = await zoom()
  check('Ctrl+keypad 0 with Num Lock off fits the creative', fit !== '100%', fit)
  await send({ key: 'End', code: 'Numpad1', ctrlKey: true })
  check('Ctrl+keypad 1 with Num Lock off shows 100 percent', (await zoom()) === '100%')
  await send({ key: '0', code: 'Numpad0', ctrlKey: true })
  check('Ctrl+keypad 0 with Num Lock on fits the creative', (await zoom()) === fit)
  await send({ key: '+', code: 'NumpadAdd', ctrlKey: true })
  check('Ctrl+keypad plus zooms in', parseInt(await zoom()) > parseInt(fit), fit + ' to ' + (await zoom()))
  await send({ key: '0', code: 'Numpad0', ctrlKey: true })
  await send({ key: '+', code: 'BracketRight', ctrlKey: true }) // the plus key of a German keyboard sits where the right bracket does
  check(
    'Ctrl+plus on a layout that has it at the right bracket zooms (it does not reorder)',
    parseInt(await zoom()) > parseInt(fit),
    fit + ' to ' + (await zoom())
  )
  await key('Control+0')

  await pick('headline')
  const x2 = await num('From left')
  await key('ArrowRight')
  await key('Meta+z')
  check('Cmd+Z undoes as Ctrl+Z does', near(await num('From left'), x2, 0.01))
  await key('Meta+Shift+z')
  check('Cmd+Shift+Z redoes', near((await num('From left')) - x2, 1, 0.01))
  await key('Meta+z')
  await send({ key: 'Delete', code: 'NumpadDecimal' })
  check('the keypad Delete (Num Lock off) deletes the layer', !(await rowNames()).includes('Headline'))
  await key('Control+z')
  await pick('headline')
  await key('Backspace')
  check('Backspace deletes the layer too', !(await rowNames()).includes('Headline'))
  await key('Control+z')

  mark('before: to the front and back')
  // ---- the keys that bring a layer to the front and send it to the back: Ctrl+Alt+] and Ctrl+Alt+[, and Ctrl+Shift+] and Ctrl+Shift+[, which the sheet shows on Windows and Linux
  await fresh()
  await pick('headline')
  await key('Control+Alt+BracketRight')
  check(
    'Ctrl+Alt+] brings the layer to the front',
    (await rowNames())[0] === 'Headline',
    (await rowNames()).slice(0, 3).join(', ')
  )
  await key('Control+Alt+BracketLeft')
  check(
    'Ctrl+Alt+[ sends the layer to the back',
    (await rowNames()).at(-1) === 'Headline',
    (await rowNames()).slice(-3).join(', ')
  )
  await key('Control+z')
  await key('Control+z')
  await key('Control+Shift+BracketRight')
  check(
    'Ctrl+Shift+] still brings the layer to the front where the browser passes it on',
    (await rowNames())[0] === 'Headline'
  )
  await key('Control+Shift+BracketLeft')
  check(
    'Ctrl+Shift+[ sends the layer to the back',
    (await rowNames()).at(-1) === 'Headline',
    (await rowNames()).slice(-3).join(', ')
  )
  await key('Control+z')
  await key('Control+z')
  await key('?')
  const sheet = (await page.locator('dialog[open]').innerText()).replace(/\s+/g, ' ')
  check(
    'the sheet shows Ctrl+Shift+] and Ctrl+Shift+[ for front and back on this platform, and no Alt+] or Alt+[',
    /Ctrl\+Shift\+\] Bring to front/.test(sheet) &&
      /Ctrl\+Shift\+\[ Send to back/.test(sheet) &&
      !/Alt\+[[\]]/.test(sheet),
    sheet.slice(sheet.indexOf('Arrange'), sheet.indexOf('Arrange') + 160)
  )
  check('the sheet lists Select all', /Select all/.test(sheet))
  await key('r')
  check('a key does not reach the editor while the sheet is open', (await tool()) === 'Select')
  await key('Escape')
  await page.waitForTimeout(150)
  await key('r')
  check("after Escape closes the sheet the keys are the editor's again", (await tool()) === 'Rectangle')
  await key('v')

  mark('before: a sheet is open and the focus has fallen to the page')
  // ---- a modal sheet has every key, also when the focus is on the page body behind it (the target of the key is then the body, not the dialog)
  await pick('headline')
  const rowsBefore = await rowNames()
  check(
    '(setup) the headline is selected and listed',
    (await heading()) === 'Headline' && rowsBefore.includes('Headline'),
    'heading ' + (await heading())
  )
  await key('?')
  check('(setup) the sheet of shortcuts is open', (await page.locator('dialog[open]').count()) === 1)
  await page.evaluate(() => document.activeElement instanceof HTMLElement && document.activeElement.blur())
  check('(setup) the focus has fallen to the page body', (await active()) === 'body', await active())
  await key('Delete')
  await key('Backspace')
  await page.waitForTimeout(200)
  check(
    'Delete and Backspace do not remove the layer under an open sheet',
    JSON.stringify(await rowNames()) === JSON.stringify(rowsBefore) &&
      (await heading()) === 'Headline' &&
      (await L.serverLayer('headline')) !== undefined,
    (await rowNames()).join(', ')
  )
  await key('r')
  await key('ArrowRight')
  check(
    'a tool letter and an arrow key do nothing under an open sheet either',
    (await tool()) === 'Select' && JSON.stringify(await rowNames()) === JSON.stringify(rowsBefore)
  )
  check('and the sheet is still open after them', (await page.locator('dialog[open]').count()) === 1)
  await page.screenshot({ path: L.SHOTS + '/left-l4-editor-sheet-open.png' })
  await key('Escape')
  await page.waitForTimeout(200)
  check(
    'Escape closes the sheet by its own means and leaves the selection alone (the editor does not deselect under it)',
    (await page.locator('dialog[open]').count()) === 0 && (await heading()) === 'Headline',
    'sheets ' + (await page.locator('dialog[open]').count()) + ', heading ' + (await heading())
  )
  check(
    'the layer is still there after Delete, Backspace and Escape',
    JSON.stringify(await rowNames()) === JSON.stringify(rowsBefore) && (await L.serverLayer('headline')) !== undefined
  )
  await key('Escape')
  check(
    "with the sheet closed Escape is the editor's again and deselects",
    (await heading()) !== 'Headline',
    await heading()
  )
  await pick('headline')
  await key('?')
  await page.evaluate(() => document.activeElement instanceof HTMLElement && document.activeElement.blur())
  await page.getByRole('button', { name: 'Close', exact: true }).click()
  await page.waitForTimeout(150)
  check(
    "the sheet's own Close button closes it and the selection stays",
    (await page.locator('dialog[open]').count()) === 0 && (await heading()) === 'Headline'
  )

  mark('before: typing')
  // ---- a text field keeps its keys
  await pick('headline')
  const area = page.locator('[data-content-field]')
  await area.click()
  await key('Control+a')
  await page.keyboard.type('rvt')
  check(
    'a text field gets the letters typed in it (the tools do not change)',
    (await tool()) === 'Select' && (await area.inputValue()) === 'rvt',
    await area.inputValue()
  )
  await key('Delete')
  check(
    'Delete in a text field does not delete the layer',
    (await rowNames()).includes('Headline') || (await heading()) === 'Headline'
  )
  await key('Control+z')

  mark('before: the add menu')
  // ---- the Add menu is a menu of the keyboard too: the focus goes in, the arrows move in it and never the layer behind it
  await key('Escape')
  await pick('headline')
  const addBtn = page.getByRole('button', { name: 'Add', exact: true })
  const focusedItem = () =>
    page.evaluate(() =>
      document.activeElement?.getAttribute('role') === 'menuitem'
        ? document.activeElement.textContent.replace(/\s+/g, ' ').trim()
        : 'not an item: ' + document.activeElement?.tagName
    )
  const menuOpen = async () => (await page.getByRole('menu').count()) === 1
  // Words typed into the field above are saved a moment after it loses the focus, and the studio then lays the column out again for them, which moves
  // the headline: wait for that before reading where the layer is, so that the checks below measure the arrow keys alone.
  await page.waitForTimeout(800)
  await waitSaved()
  const y0 = await num('From top')
  await addBtn.focus()
  await key('Enter')
  check(
    'Enter on Add opens the menu with the focus on its first item',
    (await menuOpen()) && (await focusedItem()) === 'Headline',
    await focusedItem()
  )
  await key('ArrowDown')
  await key('ArrowDown')
  check(
    'Arrow Down moves down the items, in reading order',
    (await focusedItem()) === 'Legal line',
    await focusedItem()
  )
  check(
    'and the selected layer behind the menu does not move',
    (await num('From top')) === y0,
    y0 + ' to ' + (await num('From top'))
  )
  await key('ArrowDown')
  check(
    'the next item after the Text group is the first of the Button group',
    (await focusedItem()) === 'Pill',
    await focusedItem()
  )
  await key('ArrowUp')
  check('Arrow Up moves back', (await focusedItem()) === 'Legal line', await focusedItem())
  await key('End')
  const lastItem = await page.evaluate(() => {
    const items = document.querySelectorAll('[role="menu"] [role="menuitem"]')
    return items[items.length - 1].textContent.replace(/\s+/g, ' ').trim()
  })
  check('End goes to the last item', (await focusedItem()) === lastItem, (await focusedItem()) + ' / ' + lastItem)
  await key('Home')
  check('Home goes to the first item', (await focusedItem()) === 'Headline')
  await key('h')
  check('a letter typed in the menu is not a tool shortcut', (await tool()) === 'Select' && (await menuOpen()))
  await shot('menu-keys')
  await key('Escape')
  check(
    'Escape closes the menu and the focus is back on Add',
    !(await menuOpen()) && (await active()) === 'button[Add]',
    await active()
  )
  await key('Space')
  check(
    'Space on Add opens the menu with the focus on its first item',
    (await menuOpen()) && (await focusedItem()) === 'Headline',
    await focusedItem()
  )
  await key('ArrowDown')
  check(
    'Arrow Down after Space does not move the layer either',
    (await num('From top')) === y0 && (await focusedItem()) === 'Body text'
  )
  await key('Tab')
  check(
    'Tab closes the menu and the focus moves on from the button, not to the page',
    !(await menuOpen()) && (await active()) !== 'body' && (await active()) !== 'none',
    await active()
  )
  await addBtn.focus()
  await key('ArrowUp')
  check(
    'Arrow Up on the closed button opens the menu on its last item',
    (await menuOpen()) && (await focusedItem()) === lastItem,
    await focusedItem()
  )
  await key('Escape')
  const rowCountBefore = (await rowNames()).length
  await addBtn.focus()
  await key('Enter')
  await key('ArrowDown')
  await key('Enter')
  check(
    'Enter on an item adds that layer, closes the menu and leaves the focus on Add',
    !(await menuOpen()) &&
      (await rowNames()).length === rowCountBefore + 1 &&
      (await rowNames())[0] === 'Body text' &&
      (await active()) === 'button[Add]',
    (await rowNames())[0] + ' / ' + (await active())
  )
  await key('Control+z')
  check('and one undo takes it away', (await rowNames()).length === rowCountBefore)

  mark('before: a sheet opens over a picture being cropped')
  // ---- C3: crop mode listens for Enter and Escape on the window; a sheet open over the editor has those keys, wherever the focus is
  await cleanStart() // the typing above leaves words in the headline: start from the template again
  await fresh()
  await page.locator('.ed-row[data-row-id="backdrop"] .ed-row-name').click() // the backdrop is the picture that fills its box, so it can be cropped; the product is drawn whole above it
  await page.waitForTimeout(120)
  const cropBtn = page.locator('.ed-inspector').getByRole('button', { name: 'Crop', exact: true })
  const cropOn = () => page.locator('.ed-crop-pic').count()
  const sheetsOpen = () => page.locator('dialog[open]').count()
  const storedCrop = async () => JSON.stringify((await L.serverLayer('backdrop')).crop)
  const cropStart = await storedCrop()
  await cropBtn.click()
  await page.waitForSelector('.ed-crop-pic', { timeout: 5000 })
  check('(setup) crop mode is on over the backdrop picture', (await cropOn()) === 1)
  await key('?')
  check(
    'the sheet of shortcuts opens over the crop, and the crop stays on',
    (await sheetsOpen()) === 1 && (await cropOn()) === 1,
    'sheets ' + (await sheetsOpen()) + ', crop ' + (await cropOn())
  )
  await page.screenshot({ path: L.SHOTS + '/shots/fx-C3-crop-sheet-open.png' })
  await key('Escape')
  await page.waitForTimeout(200)
  check(
    'Escape in the sheet closes the sheet and the crop is still on',
    (await sheetsOpen()) === 0 && (await cropOn()) === 1,
    'sheets ' + (await sheetsOpen()) + ', crop ' + (await cropOn())
  )
  // a button opens it too; Enter on the sheet's own button closes it, and the crop stays
  await page.getByRole('button', { name: 'Keyboard shortcuts', exact: true }).click()
  await page.waitForSelector('dialog[open]', { timeout: 3000 })
  check(
    'the Keyboard shortcuts button opens the sheet over the crop, which stays on',
    (await sheetsOpen()) === 1 && (await cropOn()) === 1
  )
  await page.getByRole('button', { name: 'Close', exact: true }).focus()
  await key('Enter')
  await page.waitForTimeout(200)
  check(
    "Enter on the sheet's button closes the sheet and does not end the crop",
    (await sheetsOpen()) === 0 && (await cropOn()) === 1,
    'sheets ' + (await sheetsOpen()) + ', crop ' + (await cropOn())
  )
  // the focus fallen to the page body behind an open sheet: the sheet still has Escape
  await key('?')
  await page.evaluate(() => document.activeElement instanceof HTMLElement && document.activeElement.blur())
  check(
    '(setup) the sheet is open and the focus is on the page body',
    (await sheetsOpen()) === 1 && (await active()) === 'body',
    await active()
  )
  await key('Escape')
  await page.waitForTimeout(200)
  check(
    'Escape with the focus on the body still closes the sheet, and the crop is still on',
    (await sheetsOpen()) === 0 && (await cropOn()) === 1,
    'sheets ' + (await sheetsOpen()) + ', crop ' + (await cropOn())
  )
  await page.screenshot({ path: L.SHOTS + '/shots/fx-C3-crop-still-on.png' })
  await key('Escape')
  await page.waitForSelector('.ed-crop-pic', { state: 'detached', timeout: 5000 }).catch(() => undefined)
  await page.waitForTimeout(600)
  check(
    'Escape pressed again ends the crop, and the stored crop is as it was',
    (await cropOn()) === 0 && (await storedCrop()) === cropStart,
    'crop ' + (await cropOn()) + ', ' + (await storedCrop())
  )

  mark("before: the button's text field")
  // ---- C4: the button inspector marks its text as the content field, as the text and badge inspectors do
  await pick('cta')
  check(
    'the button\'s "Button text" field is the content field (data-content-field), and the only one',
    (await page.locator('[data-content-field]').count()) === 1 &&
      (await page.locator('[data-content-field]').getAttribute('aria-label')) === 'Button text'
  )
} catch (e) {
  check(
    'the drive ran to the end',
    false,
    String(e?.message ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' / ')
  )
  await shot('98-failure').catch(() => undefined)
}
async function waitSaved() {
  await L.waitSaved(page, 15000)
}
await waitSaved().catch(() => undefined)
await browser.close()
const final = await cleanStart()
check(
  'the creative is left clean again, its layers in the order they were found',
  final.ok && (await restoreLayerOrder(startOrder))
)
process.exit(await L.finish(pageErrors))
