/*
 * The rest of the editor's behaviour in a real browser against a real studio server: snapping with guides, rotating
 * and resizing a rotated layer, marquee selection, reordering, grouping, hiding, locking, duplicating, deleting and
 * restoring a layer, the dropped-slot list, a conflict (409) and a rejected save (422), format switching, and the
 * screen for a creative that could not be laid out.
 *
 *   node dev/drive-editor-more.mjs        (same environment as dev/drive-editor.mjs)
 */
import * as L from './drive-lib.mjs'
const { check, near, api, serverDoc, serverLayer, docUrl, editorUrl, cleanStart, BASE, CAMPAIGN } = L

let broken
const startState = await cleanStart()
check('the creative starts from the template with no overrides', startState.ok, 'status ' + startState.status)
const start = startState.doc
const { browser, page, pageErrors, layerRequests, shot, mark } = await L.openBrowser()
const rectOf = (id) => L.rectOf(page, id)
const num = (label) => L.num(page, label)
const waitSaved = () => L.waitSaved(page)
const centre = L.centre
const heading = () => page.locator('.ed-insp-head h2').textContent()
const rowNames = () => page.locator('.ed-row .ed-row-name').allTextContents()
const clickLayer = async (id, mods = []) => {
  const c = centre(await rectOf(id))
  for (const m of mods) await page.keyboard.down(m)
  await page.mouse.click(c.x, c.y)
  for (const m of mods) await page.keyboard.up(m)
}
const clickRow = (name, mods = []) =>
  page
    .locator('.ed-row', { has: page.locator('.ed-row-name', { hasText: new RegExp('^' + name) }) })
    .first()
    .click({ modifiers: mods })

try {
  await L.openEditor(page)

  mark('before: snapping: a layer pulled near the safe-a')
  // ---- snapping: a layer pulled near the safe-area edge jumps onto it and a guide shows while it is held there
  await clickLayer('subheadline')
  const sx0 = await num('From left')
  const zoom = (await rectOf('background')).w / start.artboard.width
  let c = centre(await rectOf('subheadline'))
  await page.mouse.move(c.x, c.y)
  await page.mouse.down()
  await page.mouse.move(c.x + 120, c.y, { steps: 6 })
  await page.mouse.move(c.x + 3, c.y, { steps: 6 }) // 3 screen px from where it began, which is the safe-area edge
  const guides = await page.locator('.ed-guide').count()
  const kinds = await page.locator('.ed-guide').evaluateAll((els) => els.map((e) => e.getAttribute('data-kind')))
  await page.mouse.up()
  const sx1 = await num('From left')
  check('a guide is drawn while the layer is held on a snap line', guides >= 1, guides + ' guides: ' + kinds.join(','))
  check(
    'the layer sits exactly on the line after the release',
    near(sx1, sx0, 0.05),
    'x ' + sx1 + ' (the line is at ' + sx0 + ', 3 screen px is ' + (3 / zoom).toFixed(1) + ' px of artboard)'
  )
  check('the guides are gone after the release', (await page.locator('.ed-guide').count()) === 0)
  await shot('10-snapped')
  await page.keyboard.press('Control+z')

  mark('before: rotate, then resize the rotated layer: t')
  // ---- rotate, then resize the rotated layer: the opposite corner stays where it was
  await clickLayer('headline')
  const rot = await page.locator('.ed-rotate').boundingBox()
  const fr = await page.locator('.ed-frame').boundingBox()
  const rc = L.mid(fr)
  await page.mouse.move(L.mid(rot).x, L.mid(rot).y)
  await page.mouse.down()
  await page.mouse.move(rc.x + 140, rc.y - 20, { steps: 10 })
  await page.mouse.up()
  const rotation = await num('Rotation in degrees')
  check('dragging the rotate handle turns the layer', rotation > 60 && rotation < 110, 'rotation ' + rotation)
  await page.getByLabel('Rotation in degrees', { exact: true }).fill('30')
  await page.keyboard.press('Enter')
  check('the rotation can be typed', near(await num('Rotation in degrees'), 30, 0.01))
  const nw = await page.locator('.ed-handle[data-handle="nw"]').boundingBox()
  const se = await page.locator('.ed-handle[data-handle="se"]').boundingBox()
  const w0 = await num('Width')
  await L.drag(page, L.mid(se), { x: L.mid(se).x + 50, y: L.mid(se).y + 30 }, 10)
  const nw2 = await page.locator('.ed-handle[data-handle="nw"]').boundingBox()
  check(
    'resizing a rotated layer keeps the opposite corner where it was',
    near(L.mid(nw2).x, L.mid(nw).x, 1.2) && near(L.mid(nw2).y, L.mid(nw).y, 1.2),
    'moved ' + (L.mid(nw2).x - L.mid(nw).x).toFixed(2) + ', ' + (L.mid(nw2).y - L.mid(nw).y).toFixed(2)
  )
  check('the width grew', (await num('Width')) > w0 + 10)
  await shot('11-rotated')
  await waitSaved()
  const srvHead = await serverLayer('headline')
  check('the server has the rotation', near(srvHead.rotation, 30, 0.01), 'rotation ' + srvHead.rotation)
  for (let i = 0; i < 6; i++)
    if (!(await page.getByRole('button', { name: 'Undo' }).isDisabled()))
      await page.getByRole('button', { name: 'Undo' }).click()
  check(
    'everything undoes',
    (await page.getByRole('button', { name: 'Undo' }).isDisabled()) && near(await num('Rotation in degrees'), 0, 0.01)
  )
  await waitSaved()

  mark('before: marquee')
  // ---- marquee
  await page.keyboard.press('Escape')
  const art = await rectOf('background')
  const st = await page.locator('.ed-stage').boundingBox()
  await L.drag(page, { x: st.x + 12, y: art.y + 6 }, { x: art.x + art.w * 0.5, y: art.y + art.h * 0.35 }, 10)
  const multi = await heading()
  check(
    'a rectangle dragged over several layers selects them',
    /^\d+ layers$/.test(multi) && parseInt(multi) >= 2,
    multi
  )
  await page.keyboard.press('Escape')
  check('Escape clears the selection', (await heading()) === 'Square social')

  mark('before: layers panel: select with the keyboard m')
  // ---- layers panel: select with the keyboard modifiers, group, ungroup
  await clickRow('Supporting line')
  await clickRow('Headline', ['Control'])
  check('Ctrl-click in the panel adds to the selection', (await heading()) === '2 layers')
  await page.keyboard.press('Control+g')
  await waitSaved()
  check(
    'Ctrl+G makes a group',
    (await serverDoc()).layers.some((l) => l.type === 'group')
  )
  check('the group row folds its members', (await page.locator('.ed-row[data-depth="1"]').count()) === 2)
  await shot('12-grouped')
  await page.keyboard.press('Control+Shift+g')
  await waitSaved()
  check('Ctrl+Shift+G takes it apart', !(await serverDoc()).layers.some((l) => l.type === 'group'))

  mark('before: reorder by dragging a row to the top')
  // ---- reorder by dragging a row to the top
  const rows0 = await rowNames()
  const eyebrow = await page.locator('.ed-row', { hasText: 'Eyebrow' }).first().boundingBox()
  const first = await page.locator('.ed-row').first().boundingBox()
  await L.drag(page, L.mid(eyebrow), { x: L.mid(first).x, y: first.y + 3 }, 12)
  const rows1 = await rowNames()
  check(
    'dragging a row to the top puts that layer on top of the stack',
    rows1[0]?.startsWith('Eyebrow') && rows0[0] !== rows1[0],
    rows1.slice(0, 3).join(' | ')
  )
  await waitSaved()
  const order = (await serverDoc()).layers.map((l) => l.id)
  check('the server has the new order, top of the stack last', order.at(-1) === 'eyebrow', order.join(','))
  await page.getByRole('button', { name: 'Undo' }).click()
  check('undo puts it back', (await rowNames())[0] === rows0[0])

  mark('before: hide, lock, duplicate, delete')
  // ---- hide, lock, duplicate, delete
  await page.getByRole('button', { name: 'Hide Eyebrow' }).click()
  await page.waitForTimeout(150)
  check(
    'hiding a layer hides it on the canvas',
    await page.evaluate(() => {
      const el = document.querySelector('[data-layer-id="eyebrow"]')
      return (
        !el ||
        getComputedStyle(el).display === 'none' ||
        getComputedStyle(el).visibility === 'hidden' ||
        el.hasAttribute('hidden')
      )
    })
  )
  await page.getByRole('button', { name: 'Show Eyebrow' }).click()
  await page.getByRole('button', { name: 'Lock Headline' }).click()
  const hx = await rectOf('headline')
  await L.drag(page, centre(hx), { x: centre(hx).x + 60, y: centre(hx).y + 40 }, 6)
  const draggedName = await heading()
  await clickRow('Headline')
  await page.keyboard.press('ArrowRight')
  check(
    'a locked layer is not picked or moved on the canvas (a drag over it reaches the layer below)',
    draggedName !== 'Headline' &&
      near(await num('From left'), Math.round(start.layers.find((l) => l.id === 'headline').x), 0.01),
    'dragging there moved: ' + draggedName
  )
  await page.getByRole('button', { name: 'Unlock Headline' }).click()
  await clickLayer('badge')
  const n0 = (await rowNames()).length
  await page.keyboard.press('Control+d')
  check('Ctrl+D duplicates the layer', (await rowNames()).length === n0 + 1)
  await page.keyboard.press('Delete')
  check('Delete removes the selection', (await rowNames()).length === n0)
  await clickLayer('cta')
  await page.keyboard.press('Delete')
  check(
    'a deleted template layer is listed as not shown, by the plain name of its slot (Button, not CTA), as Deleted, with Restore',
    /Button/.test((await page.locator('.ed-leftout').textContent()) ?? '') &&
      !/CTA/.test((await page.locator('.ed-leftout').textContent()) ?? '') &&
      (await page.locator('.ed-leftout').textContent())?.includes('Restore') === true &&
      (await page.locator('.ed-leftout').textContent())?.includes('Deleted') === true
  )
  await waitSaved()
  check('the server remembers the layer as removed', (await serverDoc()).removedSlots.includes('cta'))
  await shot('13-deleted')
  await page.getByRole('button', { name: 'Restore' }).first().click()
  await page.waitForSelector('[data-layer-id="cta"]', { timeout: 8000 })
  check(
    'Restore brings the layer back',
    (await serverDoc()).layers.some((l) => l.id === 'cta') && !(await serverDoc()).removedSlots.includes('cta')
  )

  mark('before: a rejected save (422): the problem is sh')
  // ---- a rejected save (422): the problem is shown, the local text stays
  await waitSaved()
  await clickLayer('headline')
  const area = page.locator('[data-content-field]')
  await area.click()
  await page.keyboard.press('Control+a')
  await page.keyboard.press('Delete')
  await page.waitForFunction(() => /Not saved/.test(document.querySelector('.ed-save')?.textContent ?? ''), null, {
    timeout: 8000
  })
  const label = (await page.locator('.ed-save').textContent()) ?? ''
  const reason = (await page.locator('.ed-save').getAttribute('title')) ?? ''
  check(
    "a rejected save says Not saved, with the reason in the indicator's tooltip",
    /^\s*Not saved/.test(label) && /^Not saved: .*text must be 1 to 500/.test(reason),
    label + ' / ' + reason
  )
  check('the text stays empty locally', (await area.inputValue()) === '')
  check('the notice names the problem', /was not saved/.test((await page.locator('.ed-notice').textContent()) ?? ''))
  await shot('14-not-saved')
  await page.keyboard.type('Fresh start')
  await waitSaved()
  check('typing something valid saves it', (await serverLayer('headline')).text === 'Fresh start')
  await page.getByRole('button', { name: 'Revert', exact: true }).click()
  await waitSaved()

  mark('before: a conflict (409): somebody else saved fi')
  // ---- a conflict (409): somebody else saved first
  const cur = await serverDoc()
  const other = JSON.parse(JSON.stringify(cur))
  other.layers.find((l) => l.id === 'logo').y += 40
  const put = await api('PUT', docUrl, { baseRevision: cur.revision, document: other })
  check('another writer saved first', put.status === 200)
  await clickLayer('badge')
  await page.keyboard.press('ArrowRight')
  await page.waitForFunction(
    () => /updated elsewhere/.test(document.querySelector('.ed-notice')?.textContent ?? ''),
    null,
    { timeout: 8000 }
  )
  check('a conflict shows that the creative was updated elsewhere', true)
  check(
    "the other writer's version is on screen and history is cleared",
    (await page.getByRole('button', { name: 'Undo' }).isDisabled()) &&
      near(
        await L.rectOf(page, 'logo').then((r) => r.y),
        (await rectOf('background')).y + other.layers.find((l) => l.id === 'logo').y * zoom,
        2
      )
  )
  check(
    'after reloading the other version the indicator reads Saved',
    (await page.locator('.ed-save').textContent())?.trim() === 'Saved',
    (await page.locator('.ed-save').textContent())?.trim()
  )
  await shot('15-conflict')

  mark('before: switching format and language')
  // ---- switching format and language
  await L.chooseMenuItem(page, L.sizeButton(page), /^Portrait social, /)
  await page.waitForFunction(
    () => document.querySelector('[data-testid="status-line"]')?.textContent === '1080 × 1350',
    null,
    { timeout: 15000 }
  )
  check(
    'choosing a size from the size menu opens that creative: the button names it and the line under the stage says its size',
    page.url().endsWith('/social-portrait/en') &&
      (await L.sizeNow(page)) === 'Portrait social' &&
      (await page.getByTestId('status-line').textContent()) === '1080 × 1350',
    page.url().split('/editor/')[1]
  )
  await L.chooseMenuItem(page, L.languageButton(page), 'Spanish (Mexico)')
  await page.waitForFunction(
    () =>
      location.pathname.endsWith('/social-portrait/es-MX') &&
      !!document.querySelector('.ed-artboard[data-ready]') &&
      document.querySelector('.ed-language .mm-btn')?.getAttribute('aria-label') === 'Language: Spanish (Mexico)',
    null,
    { timeout: 15000 }
  )
  check(
    'choosing a language opens that creative, and the language button names it',
    page.url().endsWith('/social-portrait/es-MX') && (await L.languageNow(page)) === 'Spanish (Mexico)'
  )
  await shot('16-spanish')

  mark('before: the dropped-slot list')
  // ---- the dropped-slot list
  // Round 2: which creative has a slot its layout leaves out depends on the templates (the repaired server fits the English
  // subheadline on the large banner), so the script looks for one in the studio's own documents and checks the list
  // against what the studio recorded for it.
  let dropKey
  let dropped
  for (const c of (await api('GET', BASE + '/api/campaigns/' + CAMPAIGN + '/matrix')).json.cells) {
    if (!c.exists) continue
    const d = (await api('GET', BASE + '/api/campaigns/' + CAMPAIGN + '/documents/' + c.key)).json
    if ((d.notShown ?? []).length > 0) {
      dropKey = c.key
      dropped = d.notShown
      break
    }
  }
  check(
    'the studio recorded a creative with a slot its layout leaves out (found by looking)',
    !!dropKey,
    dropKey ?? 'none'
  )
  await L.openEditor(
    page,
    BASE + '/campaigns/' + CAMPAIGN + '/editor/' + (dropKey ?? 'hot-cake-mix/large-mobile-banner/es-MX')
  )
  const leftOut = (await page.locator('.ed-leftout').textContent()) ?? ''
  // the plain names of the slots, as the studio's own sentences use them ("The legal line was left out", "The button label was reduced")
  // (and a slot is listed by the name its row has in the layers list: the one-photograph layer is "Flat picture" and the logo "Logo lockup")
  const PLAIN = {
    legal: 'Legal line',
    hero: 'Flat picture',
    backdrop: 'Backdrop',
    product: 'Product',
    eyebrow: 'Eyebrow',
    subheadline: 'Supporting line',
    badge: 'Badge',
    cta: 'Button',
    headline: 'Headline',
    logo: 'Logo lockup'
  }
  const wordFor = (slot) => PLAIN[slot] ?? slot.charAt(0).toUpperCase() + slot.slice(1)
  // The studio says why (notShown.kind); the list words it in one or two words and offers the one action that helps. Only a layer the person deleted is offered Restore.
  const WORDS = {
    deleted: 'Deleted',
    noRoom: 'No room',
    notInLayout: 'Not in this design',
    noHero: 'No picture yet',
    tooLong: 'Too long'
  }
  const ACTIONS = {
    deleted: 'Restore',
    noRoom: 'Try designs',
    notInLayout: 'Try designs',
    noHero: 'Choose picture',
    tooLong: 'Edit text'
  }
  const rowOf = (slot) =>
    page
      .locator('.ed-leftout .lrow')
      .filter({ hasText: wordFor(slot) })
      .first()
  check(
    'the list is called "Not shown" and every slot the studio reports is listed with its reason in words and its one action',
    !!dropped &&
      (await page.locator('.ed-leftout').getByText('Not shown', { exact: true }).count()) === 1 &&
      (
        await Promise.all(
          dropped.map(async (d) => {
            const t = (await rowOf(d.slot).textContent()) ?? ''
            return (
              t.includes(WORDS[d.kind]) &&
              t.includes(ACTIONS[d.kind]) &&
              (d.kind === 'deleted' || !t.includes('Restore'))
            )
          })
        )
      ).every(Boolean),
    leftOut.replace(/\s+/g, ' ').slice(0, 160)
  )
  check(
    'the list shows no sentence of the studio and no pixel size',
    !/\d+ x \d+ px|not enough room|has no place/.test(leftOut),
    leftOut.replace(/\s+/g, ' ').slice(0, 160)
  )
  await shot('17-dropped')
  // the size menu: it names every size the campaign has, the open one chosen, and it is whole in the window
  {
    const sizes = await L.openMenu(page, L.sizeButton(page))
    const box = await page.getByRole('menu').first().boundingBox()
    const view = page.viewportSize()
    const formats = new Set(
      (await api('GET', BASE + '/api/campaigns/' + CAMPAIGN + '/matrix')).json.cells.map((c) => c.key.split('/')[1])
    )
    const chosen = sizes.filter((s) => s.checked)
    check(
      'the size menu lists every size of the campaign, only the open one chosen, and it is the one the button names',
      sizes.length === formats.size && chosen.length === 1 && chosen[0].name.startsWith((await L.sizeNow(page)) + ', '),
      sizes.length + ' sizes of ' + formats.size + ', chosen ' + chosen.map((s) => s.name).join('|')
    )
    check(
      'and the menu is whole inside the window',
      !!box && box.x >= 0 && box.y >= 0 && box.x + box.width <= view.width && box.y + box.height <= view.height,
      JSON.stringify(box)
    )
    await page.keyboard.press('Escape')
  }

  mark('before: the arrows beside the size')
  // ---- the arrows beside the size step to the size before and after, in the order of the menu
  {
    await L.openEditor(page)
    const order = (await L.openMenu(page, L.sizeButton(page))).map((s) => s.name.split(', ')[0])
    await page.keyboard.press('Escape')
    const prev = page.getByRole('button', { name: /^Previous size/ })
    const next = page.getByRole('button', { name: /^Next size/ })
    check(
      'on the first size the arrow back is unavailable and the arrow forward names the size after',
      (await L.sizeNow(page)) === order[0] &&
        (await prev.isDisabled()) &&
        ((await next.getAttribute('aria-label')) ?? '') === 'Next size: ' + order[1],
      order[0] + ' / ' + (await next.getAttribute('aria-label'))
    )
    await next.click()
    await page.waitForFunction(
      (name) =>
        document.querySelector('.ed-size-name')?.textContent === name &&
        !!document.querySelector('.ed-artboard[data-ready]'),
      order[1],
      { timeout: 15000 }
    )
    check(
      'the arrow forward opens the next size, and the arrow back then names the size before',
      (await L.sizeNow(page)) === order[1] &&
        ((await prev.getAttribute('aria-label')) ?? '') === 'Previous size: ' + order[0],
      await L.sizeNow(page)
    )
    await prev.click()
    await page.waitForFunction(
      (name) =>
        document.querySelector('.ed-size-name')?.textContent === name &&
        !!document.querySelector('.ed-artboard[data-ready]'),
      order[0],
      { timeout: 15000 }
    )
    check(
      'the arrow back returns to the first size',
      (await L.sizeNow(page)) === order[0] && page.url().includes('/' + L.CREATIVE.split('/')[1] + '/')
    )
    await L.chooseMenuItem(page, L.sizeButton(page), new RegExp('^' + order.at(-1) + ', '))
    await page.waitForFunction(
      (name) =>
        document.querySelector('.ed-size-name')?.textContent === name &&
        !!document.querySelector('.ed-artboard[data-ready]'),
      order.at(-1),
      { timeout: 15000 }
    )
    check('on the last size the arrow forward is unavailable', await next.isDisabled(), order.at(-1))
  }

  mark('before: a creative that could not be laid out')
  // ---- a creative that could not be laid out: made on purpose (one unbreakable word as its headline), put right afterwards
  const FAIL_KEY = 'hot-cake-mix/wide-skyscraper/es-MX'
  broken = await L.breakLayout(FAIL_KEY)
  check(
    'a headline that cannot fit is reported by the studio as a layout failure of that creative',
    broken.ok && broken.failure.slot === 'headline',
    broken.failure ? broken.failure.reason : 'no failure'
  )
  await page.addInitScript(() => {
    // a flag only: set if the editor's own body ever says the creative was never created
    const watch = () => {
      new MutationObserver(() => {
        if (document.querySelector('.ed-missing-body')?.textContent?.includes('has not been created yet'))
          window.__sawNotCreated = true
      }).observe(document.documentElement, { childList: true, subtree: true, characterData: true })
    }
    if (document.documentElement) watch()
    else document.addEventListener('DOMContentLoaded', watch)
  })
  await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + FAIL_KEY)
  await page.locator('.ed-missing-body').getByText('could not be laid out').waitFor({ timeout: 15000 })
  const failedText = (await page.locator('.ed-missing-body').textContent()) ?? ''
  check(
    'a creative that failed its layout says why and offers another try',
    /headline/i.test(failedText) &&
      /px wide/.test(failedText) &&
      (await page.getByRole('button', { name: 'Try again' }).count()) === 1,
    failedText.replace(/\s+/g, ' ').slice(0, 200)
  )
  check(
    'the editor never called that creative not created while it was finding out',
    (await page.evaluate(() => window.__sawNotCreated)) !== true
  )
  await shot('18-failed-layout')
  {
    // the editor's own matrix request answers 500 (stubbed; the campaign frame asks the same address and is refused too): the screen must say it could not be opened, never "not created"
    const body = page.locator('.ed-missing-body')
    const off = await L.refuse(
      page,
      'GET',
      /\/matrix(\?.*)?$/,
      500,
      'internal',
      'The studio could not read the matrix.'
    )
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + FAIL_KEY)
    await body.getByText('could not be opened').waitFor({ timeout: 15000 })
    await page.waitForTimeout(600)
    const openText = ((await body.textContent()) ?? '').replace(/\s+/g, ' ')
    check(
      'a matrix that cannot be read leaves the editor saying the creative could not be opened, with Try again (stubbed)',
      /could not be opened/.test(openText) &&
        (await body.getByRole('button', { name: 'Try again' }).count()) === 1 &&
        (await body.getByRole('button', { name: 'All creatives' }).count()) === 1,
      openText.slice(0, 200)
    )
    check(
      'with the matrix unread, the editor never says the creative was not created, or offers to create it (stubbed)',
      !/has not been created yet/.test(openText) &&
        !/Create this creative/.test(openText) &&
        (await page.evaluate(() => window.__sawNotCreated)) !== true,
      openText.slice(0, 200)
    )
    await shot('18b-could-not-be-opened')
    await off()
    // the stub's own 500s are expected here and only here
    for (let i = pageErrors.length - 1; i >= 0; i--)
      if (/status of 500|^http 500: GET \S*\/matrix/.test(pageErrors[i])) pageErrors.splice(i, 1)
    await body.getByRole('button', { name: 'Try again' }).click()
    await body.getByText('could not be laid out').waitFor({ timeout: 15000 })
    const againText = (await body.textContent()) ?? ''
    check(
      'with the matrix readable again, Try again settles on the layout failure and its reason (stubbed)',
      /headline/i.test(againText) &&
        /px wide/.test(againText) &&
        (await page.getByRole('button', { name: 'Try again' }).count()) === 1,
      againText.replace(/\s+/g, ' ').slice(0, 200)
    )
    check(
      'the editor never called that creative not created through the whole step',
      (await page.evaluate(() => window.__sawNotCreated)) !== true
    )
  }
  {
    // the editor's own matrix request answers 404 (stubbed: the studio says the campaign is not there): that is "could not be opened", never "not created" with an offer to create it in a campaign that is gone
    const body = page.locator('.ed-missing-body')
    const gone = await L.refuse(
      page,
      'GET',
      /\/matrix(\?.*)?$/,
      404,
      'not_found',
      'There is no campaign ' + CAMPAIGN + '.'
    )
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + FAIL_KEY)
    await body.getByText(/could not be opened|has not been created yet/).waitFor({ timeout: 15000 })
    await page.waitForTimeout(600)
    const goneText = ((await body.textContent()) ?? '').replace(/\s+/g, ' ')
    check(
      "a matrix read that answers 404 leaves the editor saying the creative could not be opened, with the studio's sentence and Try again (stubbed)",
      /could not be opened/.test(goneText) &&
        goneText.includes('There is no campaign ' + CAMPAIGN) &&
        (await body.getByRole('button', { name: 'Try again' }).count()) === 1 &&
        (await body.getByRole('button', { name: 'All creatives' }).count()) === 1,
      goneText.slice(0, 200)
    )
    check(
      'with the matrix read answering 404 the editor never says the creative has not been created, or offers to create it (stubbed)',
      !/has not been created yet/.test(goneText) &&
        !/Create this creative/.test(goneText) &&
        (await body.getByRole('button', { name: 'Create this creative' }).count()) === 0 &&
        (await page.evaluate(() => window.__sawNotCreated)) !== true,
      goneText.slice(0, 200)
    )
    await page.screenshot({ path: L.SHOTS + '/left-l6-editor-could-not-be-opened.png' })
    await gone()
    // an answer of 501 is still "there is no matrix yet": the creative has not been created, and the editor offers to create it (stubbed)
    const none = await L.refuse(page, 'GET', /\/matrix(\?.*)?$/, 501, 'not_implemented', 'This studio keeps no matrix.')
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + FAIL_KEY)
    await body.getByText(/could not be opened|has not been created yet/).waitFor({ timeout: 15000 })
    await page.waitForTimeout(600)
    const noneText = ((await body.textContent()) ?? '').replace(/\s+/g, ' ')
    check(
      'a matrix read that answers 501 still reads as an empty matrix: "has not been created yet" and Create this creative (stubbed)',
      /has not been created yet/.test(noneText) &&
        (await body.getByRole('button', { name: 'Create this creative' }).count()) === 1,
      noneText.slice(0, 200)
    )
    await none()
    for (let i = pageErrors.length - 1; i >= 0; i--)
      if (/status of 501|^http 501: GET \S*\/matrix/.test(pageErrors[i])) pageErrors.splice(i, 1)
    await page.goto(BASE + '/campaigns/' + CAMPAIGN + '/editor/' + FAIL_KEY)
    await body.getByText('could not be laid out').waitFor({ timeout: 15000 })
  }
  await broken.restoreCopy()
  await page.getByRole('button', { name: 'Try again' }).click()
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
  check(
    'with the copy put right, Try again opens the editor on that creative',
    page.url().endsWith('/' + FAIL_KEY) && (await page.locator('.ed-layer').count()) > 0
  )

  mark('before: a campaign whose brand kit is gone')
  // ---- a campaign whose brand kit is gone (409 brand_kit_missing, stubbed: the app cannot remove a kit a campaign uses): the studio's sentence where the person is looking
  {
    const brandId = (await L.api('GET', BASE + '/api/campaigns/' + CAMPAIGN)).json.campaign.brandId
    const KIT = L.kitGone(brandId)
    await L.openEditor(page)
    let off = await L.refuse(page, 'POST', /\/rebuild$/, 409, 'brand_kit_missing', KIT)
    await page.getByRole('button', { name: /Re-apply design/ }).click()
    await page.waitForFunction((s) => document.body.innerText.includes(s), KIT, { timeout: 10000 })
    check(
      "Lay out again, refused with the kit gone, shows the studio's sentence in the panel beside the button",
      (await page.locator('.ed-panel').last().innerText()).includes(KIT)
    )
    await off()
    await L.openEditor(page)
    off = await L.refuse(page, 'PUT', new RegExp('/documents/' + L.CREATIVE + '$'), 409, 'brand_kit_missing', KIT)
    await page.getByRole('button', { name: 'Hide Eyebrow' }).click()
    await page.waitForFunction((s) => document.querySelector('.ed-save')?.getAttribute('title')?.includes(s), KIT, {
      timeout: 15000
    })
    check(
      'a save refused with the kit gone says "Not saved" at the top of the editor, with the studio\'s sentence in its tooltip (not a blank, not a spinner), and offers Try again',
      /^\s*Not saved/.test((await page.locator('.ed-save').textContent()) ?? '') &&
        ((await page.locator('.ed-save').getAttribute('title')) ?? '').includes(KIT) &&
        (await page.locator('.ed-save').getByRole('button', { name: 'Try again' }).count()) === 1,
      ((await page.locator('.ed-save').textContent()) ?? '').trim().slice(0, 60)
    )
    await shot('19-kit-gone-save')
    await off()
  }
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
await browser.close()
if (broken) await broken.restore() // the campaign's copy, the creative and its review are as they were found
const final = await cleanStart()
check('the creative is left clean again', final.ok)
process.exit(await L.finish(pageErrors))
