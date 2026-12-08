/*
 * The editor's side panels in a real browser against a real studio server: the "Not shown" list (what each kind of row
 * says and offers, Try designs bringing the layout cards into view, Restore that reports success only when the layer
 * is back), the "This size only" / "Edited here" line with Revert as one undo step and the link to the campaign, the
 * language names, the artboard panel without Format and Safe area, crop controls only on the canvas bar while
 * cropping, word labels and whole pixels on the number fields, and the colour role names.
 *
 *   node dev/drive-editor-panels.mjs        (same environment as dev/drive-editor.mjs)
 *
 * Two rows cannot be had from the seeded data (no product here lacks a picture, no text here is too long for its box),
 * and a stale list cannot be had without a second tab: those answers of the studio are stubbed (the first GET of the
 * creative only; every later answer is the real one) and each such check says so in its name.
 */
import * as L from './drive-lib.mjs'
const { check, near, api, serverLayer, serverDoc, cleanStart, BASE, CAMPAIGN } = L

const CREATIVE = L.CREATIVE
const PRODUCT = CREATIVE.split('/')[0]
const urlOf = (key) => BASE + '/campaigns/' + CAMPAIGN + '/editor/' + key
const apiOf = (key) => BASE + '/api/campaigns/' + CAMPAIGN + '/documents/' + key
const SMALL = 'hot-cake-mix/large-mobile-banner/en' // the studio leaves the legal line out (no room)
const NARROW = 'hot-cake-mix/leaderboard/en' // the layout has no place for four slots

const startState = await cleanStart()
check('the creative starts from the template with no overrides', startState.ok, 'status ' + startState.status)
const { browser, page, pageErrors, shot, mark } = await L.openBrowser()
const row = (name) =>
  page.locator('.ed-row', { has: page.locator('.ed-row-name', { hasText: new RegExp('^' + name) }) }).first()
const pickRow = async (name) => {
  await row(name).click()
  await page.waitForTimeout(150)
}
const panelText = async () => ((await page.locator('.ed-insp-scroll').textContent()) ?? '').replace(/\s+/g, ' ')
const clearFocus = () =>
  page.evaluate(() => document.activeElement instanceof HTMLElement && document.activeElement.blur())
const reachText = async () => ((await page.locator('.ed-reach').first().innerText()) ?? '').replace(/\s+/g, ' ').trim()

try {
  await L.openEditor(page)
  const campaign = (await api('GET', BASE + '/api/campaigns/' + CAMPAIGN)).json.campaign
  const originalHeadline = (await serverLayer('headline')).text

  mark('before: language names')
  // ---- the language switch names the languages
  {
    const menu = await L.openMenu(page, L.languageButton(page))
    const body = (await page.locator('body').innerText()).replace(/\s+/g, ' ')
    check(
      'the language button and its menu say English and Spanish (Mexico), and no locale code is on screen',
      menu.map((r) => r.name).join('|') === 'English|Spanish (Mexico)' &&
        body.includes('English') &&
        body.includes('Spanish (Mexico)') &&
        !/\b(es-MX|en-US|es_MX)\b/.test(body),
      body.match(/English.{0,40}/)?.[0] ?? ''
    )
    const footer = (
      (await page
        .locator('.ed-stagefoot')
        .first()
        .textContent()
        .catch(() => '')) ?? ''
    ).replace(/\s+/g, ' ')
    const statusLine = ((await page.getByTestId('status-line').textContent()) ?? '').replace(/\s+/g, ' ').trim()
    check(
      'the line under the canvas reads only the size, and the size button and the language button above name the creative',
      statusLine === '1080 \u00d7 1080' &&
        (await L.sizeNow(page)) === 'Square social' &&
        (await L.languageNow(page)) === 'English' &&
        menu[0].checked,
      statusLine + ' / ' + footer.slice(0, 100)
    )
    await page.getByRole('menuitemradio', { name: 'Spanish (Mexico)', exact: true }).click()
    await page.waitForFunction(() => /\/es-MX$/.test(location.pathname), null, { timeout: 8000 })
    await page.waitForFunction(
      () => document.querySelector('.ed-language .mm-btn')?.getAttribute('aria-label') === 'Language: Spanish (Mexico)',
      null,
      { timeout: 15000 }
    )
    await page.waitForSelector('.ed-artboard[data-ready]')
    const after = (await page.locator('body').innerText()).replace(/\s+/g, ' ')
    check(
      'choosing Spanish (Mexico) opens the Spanish creative and the switch names it, with no code on screen',
      /\/es-MX$/.test(new URL(page.url()).pathname) &&
        (await page.getByTestId('status-line').textContent()) === '1080 \u00d7 1080' &&
        !/\bes-MX\b/.test(after),
      after.match(/Spanish \(Mexico\).{0,30}/)?.[0] ?? ''
    )
    await L.quiet(page, 1500) // leave nothing in flight for the next page load to cancel
    await L.openEditor(page)
  }

  mark('before: one name for one thing')
  // ---- a picture is a "picture" everywhere in the editor; the text section is "Alignment"; the badge is a "Circle"
  {
    const pick = async (id) => {
      const r = await L.rectOf(page, id)
      await page.mouse.click(L.centre(r).x, L.centre(r).y)
      await page.waitForTimeout(150)
    }
    await pickRow('Backdrop')
    check(
      'the selected backdrop is typed "Picture" over a section called "Picture", with Change picture and Generate a backdrop',
      ((await page.locator('.ed-insp-type').textContent()) ?? '').trim() === 'Picture' &&
        (await page.locator('.ed-inspector .ed-sec-head h3', { hasText: /^Picture$/ }).count()) === 1 &&
        (await page.getByRole('button', { name: 'Change picture' }).count()) === 1 &&
        (await page.getByRole('button', { name: 'Generate a backdrop' }).count()) >= 1
    )
    const rail = page.locator('.ed-rail')
    check(
      'the rail button is "Picture" with the tooltip "Picture from the library (I)"',
      (await rail.getByRole('button', { name: 'Picture', exact: true }).getAttribute('title')) ===
        'Picture from the library (I)'
    )
    check(
      'and no word "Image" is left in the rail, the inspector or the layers list',
      !/\bImage\b/.test(
        await page
          .locator('.ed-rail, .ed-inspector, .ed-layers')
          .evaluateAll((els) =>
            els
              .map((e) =>
                [
                  e.innerText,
                  ...[...e.querySelectorAll('[aria-label],[title]')].map(
                    (n) => (n.getAttribute('aria-label') ?? '') + ' ' + (n.getAttribute('title') ?? '')
                  )
                ].join(' ')
              )
              .join(' ')
          )
      )
    )
    await pick('headline')
    const sections = await page.locator('.ed-inspector .ed-sec-head h3').allTextContents()
    check(
      'the text inspector has a section "Alignment" and none called "Layout" (that word is the creative\'s layout)',
      sections.includes('Alignment') && !sections.includes('Layout'),
      sections.join(' | ')
    )
    await pick('badge')
    check(
      'the badge inspector offers the shape "Circle", as the Add menu does',
      (await page
        .getByRole('group', { name: 'Badge shape' })
        .getByRole('button', { name: 'Circle', exact: true })
        .count()) === 1
    )
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    const groups = await page.locator('.ed-menu-group h4').allTextContents()
    const badgeItems = await page
      .getByRole('group', { name: 'Badge', exact: true })
      .getByRole('menuitem')
      .allTextContents()
    check(
      'the Add menu groups say Picture (not Image) and its Badge group has Circle (not Circle offer)',
      groups.includes('Picture') &&
        !groups.includes('Image') &&
        badgeItems.includes('Circle') &&
        !badgeItems.some((t) => /Circle offer/.test(t)),
      groups.join(',') + ' / ' + badgeItems.join(',')
    )
    await page.keyboard.press('Escape')
    await page.keyboard.press('Escape')
  }

  mark('before: the artboard panel')
  // ---- the artboard panel: no Format, no Safe area, the layout cards are still there and marked
  {
    await page.mouse.click(340, 260) // the bare stage beside the artboard
    await page.waitForTimeout(250)
    const t = await panelText()
    check(
      'with nothing selected the right panel is the artboard panel and it has the Design section',
      /Design/.test(t) && (await page.locator('[data-layouts-anchor]').count()) === 1,
      t.slice(0, 120)
    )
    check(
      'the artboard panel has no Format section and no Safe area section (the format is chosen on the bar, the safe area toggles under the canvas)',
      !/\bFormat\b/.test(t) && !/Safe area/.test(t),
      t.slice(0, 160)
    )
    check(
      'the safe area still toggles under the canvas',
      (await page.locator('body').innerText()).includes('Safe area')
    )
    await shot('p01-artboard')
  }

  mark('before: this size only')
  // ---- "This size only": every layer made from the campaign says it, with the link to the campaign
  {
    await pickRow('Headline')
    check(
      'Headline says "This size only" and offers "Edit for all sizes", and no Revert while it is as the campaign gave it',
      (await reachText()) === 'This size only Edit for all sizes' &&
        (await page.locator('.ed-reach').getByRole('button', { name: 'Revert' }).count()) === 0,
      await reachText()
    )
    const href = await page.locator('.ed-reach').getByRole('link', { name: 'Edit for all sizes' }).getAttribute('href')
    check(
      "the link opens the campaign brief at the headline field in this creative's language",
      href === '/campaigns/' + CAMPAIGN + '?focus=headline&lang=en',
      String(href)
    )
    const hrefs = {}
    for (const [name, key] of [
      ['Supporting line', 'supporting'],
      ['Eyebrow', 'eyebrow'],
      ['Button', 'button'],
      ['Legal line', 'legal'],
      ['Badge', 'badge']
    ]) {
      await pickRow(name)
      hrefs[name] = [await reachText(), await page.locator('.ed-reach').getByRole('link').getAttribute('href'), key]
    }
    check(
      'the other words of the brief each say "This size only" and link to their own field',
      Object.values(hrefs).every(
        ([t, h, k]) =>
          t === 'This size only Edit for all sizes' && h === '/campaigns/' + CAMPAIGN + '?focus=' + k + '&lang=en'
      ),
      JSON.stringify(hrefs).slice(0, 200)
    )
    // The pictures are made and chosen in the sheet that makes them, which changes every size: unedited, they have no reach line and no link to edit for all sizes.
    for (const name of ['Backdrop', 'Product']) {
      await pickRow(name)
      check(
        'an unedited ' +
          name.toLowerCase() +
          ' picture has no reach line (nothing to revert, and no place in the campaign to edit it for all sizes)',
        (await page.locator('.ed-reach').count()) === 0 &&
          !/Edit for all sizes|This size only|Edited here/.test(await panelText()),
        await panelText().then((t) => t.slice(0, 120))
      )
    }
    // A flat picture (link "hero": a product with no cut-out) still says "This size only" and links to the product's picture sheet (reach.ts REACHING, ReachLine.tsx:30).
    // Every seeded product is split now, so the first answer is stubbed to show the Product layer as a flat picture; nothing is saved.
    {
      const flatPattern = new RegExp('/api/campaigns/' + CAMPAIGN + '/documents/' + CREATIVE + '$')
      let firstFlat = true
      await page.route(flatPattern, async (route) => {
        if (route.request().method() !== 'GET' || !firstFlat) return route.continue()
        firstFlat = false
        const res = await route.fetch()
        const body = await res.json()
        body.document.layers = body.document.layers.map((l) => (l.link === 'product' ? { ...l, link: 'hero' } : l))
        return route.fulfill({ response: res, json: body })
      })
      await L.openEditor(page, urlOf(CREATIVE))
      await pickRow('Product')
      const flatCount = await page.locator('.ed-reach').count()
      const flatText = flatCount ? await reachText() : ''
      const flatHref = flatCount
        ? await page.locator('.ed-reach').getByRole('link', { name: 'Edit for all sizes' }).getAttribute('href')
        : null
      check(
        '(stubbed: the product layer as a flat picture) a flat picture says "This size only" and links to the product\'s picture sheet',
        flatText === 'This size only Edit for all sizes' &&
          flatHref === '/campaigns/' + CAMPAIGN + '/generate?product=' + PRODUCT,
        flatText + ' / ' + String(flatHref)
      )
      await page.unroute(flatPattern)
      await L.openEditor(page, urlOf(CREATIVE))
    }
    await pickRow('Logo lockup')
    check(
      'an unedited logo has no reach line (nothing to revert, and no place in the campaign to edit it for all sizes)',
      (await page.locator('.ed-reach').count()) === 0 &&
        !/Edit for all sizes|This size only|Edited here/.test(await panelText()),
      await panelText().then((t) => t.slice(0, 120))
    )
    await pickRow('Sun disc')
    check('a decoration has no reach line', (await page.locator('.ed-reach').count()) === 0)
  }

  mark('before: edited here')
  // ---- "Edited here" and Revert: as one undo step; the studio says what was edited, not the editor
  {
    await pickRow('Headline')
    const field = page.locator('[data-content-field]')
    await field.fill('Golden syrup mornings, all year')
    await L.waitSaved(page)
    check(
      'after an edit it reads "Edited here" with Revert, and the link stays',
      (await reachText()) === 'Edited here Revert Edit for all sizes',
      await reachText()
    )
    check(
      'the studio recorded the text as edited by hand (that is what "Edited here" is read from)',
      (await serverLayer('headline')).overrides.includes('text')
    )
    await shot('p02-edited')
    // it survives a reload: the studio, not the session, knows
    await L.openEditor(page)
    await pickRow('Headline')
    check(
      '"Edited here" is still said after a reload',
      (await reachText()).startsWith('Edited here'),
      await reachText()
    )
    await clearFocus()
    await page.locator('.ed-reach').getByRole('button', { name: 'Revert' }).click()
    await page.waitForFunction((t) => document.querySelector('[data-content-field]')?.value === t, originalHeadline, {
      timeout: 8000
    })
    check(
      'after Revert a status line says "Reverted" (for screen readers)',
      ((await page.locator('.ed-insp-scroll [role="status"]').first().textContent()) ?? '').trim() === 'Reverted'
    )
    await L.waitSaved(page)
    check(
      'Revert puts the campaign\'s words back and the line reads "This size only" again',
      (await reachText()) === 'This size only Edit for all sizes' &&
        (await page.locator('[data-content-field]').inputValue()) === originalHeadline,
      await reachText()
    )
    check(
      'the studio no longer records the text as edited',
      !(await serverLayer('headline')).overrides.includes('text') &&
        (await serverLayer('headline')).text === originalHeadline
    )
    // one undo step
    await clearFocus()
    await page.keyboard.press('Control+z')
    await page.waitForFunction(
      () => document.querySelector('[data-content-field]')?.value === 'Golden syrup mornings, all year',
      null,
      { timeout: 8000 }
    )
    check(
      'one undo after Revert brings back the edited words (Revert was one step)',
      (await page.locator('[data-content-field]').inputValue()) === 'Golden syrup mornings, all year' &&
        (await reachText()).startsWith('Edited here'),
      await reachText()
    )
    await L.waitSaved(page)
    check(
      'the undone Revert is saved: the studio holds the edited words again',
      (await serverLayer('headline')).text === 'Golden syrup mornings, all year'
    )
    await clearFocus()
    await page.keyboard.press('Control+Shift+z')
    await page.waitForFunction((t) => document.querySelector('[data-content-field]')?.value === t, originalHeadline, {
      timeout: 8000
    })
    await L.waitSaved(page)
    // The studio keeps "edited" once a property was edited by hand, even when the words come back the same: redo saves the words as an ordinary edit.
    // So the line and the studio's record must agree, whichever it is.
    const said = (await reachText()).startsWith('Edited here')
    check(
      "after redo the line agrees with the studio's record of the text",
      said === (await serverLayer('headline')).overrides.includes('text') &&
        (await serverLayer('headline')).text === originalHeadline,
      await reachText()
    )
    // a layer that was not edited never says so
    await pickRow('Supporting line')
    check(
      'a layer nobody edited does not say "Edited here"',
      (await reachText()).startsWith('This size only'),
      await reachText()
    )
    // Revert from the keyboard: the button goes away with the edit, so the focus must land on "Edit for all sizes" and not fall to the page.
    // (A click does not leave the focus on a button in this editor: it gives the keys back to the editor, so the mouse path has no focus to keep.)
    await pickRow('Headline')
    await page.locator('[data-content-field]').fill('Golden syrup mornings, once more')
    await L.waitSaved(page)
    await page.keyboard.press('Tab')
    const onRevert = await page.evaluate(
      () => document.activeElement?.tagName === 'BUTTON' && document.activeElement.textContent.trim() === 'Revert'
    )
    check('(positive control) Tab from the text field reaches Revert', onRevert)
    await page.keyboard.press('Enter')
    await page.waitForFunction((t) => document.querySelector('[data-content-field]')?.value === t, originalHeadline, {
      timeout: 8000
    })
    await page.waitForTimeout(100) // the focus moves on the next frame
    const where = await page.evaluate(() => ({
      tag: document.activeElement?.tagName,
      text: (document.activeElement?.textContent ?? '').trim().slice(0, 30),
      inLine: !!document.activeElement?.closest('.ed-reach')
    }))
    check(
      'after Revert from the keyboard the focus is on "Edit for all sizes", not on the page behind',
      where.tag === 'A' && where.text === 'Edit for all sizes' && where.inLine,
      JSON.stringify(where)
    )
    check(
      'after Revert from the keyboard a status line says "Reverted"',
      ((await page.locator('.ed-insp-scroll [role="status"]').first().textContent()) ?? '').trim() === 'Reverted'
    )
    await L.waitSaved(page)
  }
  mark('before: edited logo')
  // ---- the logo: "Edited here" and Revert once another version is chosen, with no link (its version is chosen here only)
  {
    // The seeded brand kit has one logo version, so there is none to choose: the first brand answers are stubbed with a second version
    // (the same picture) in the kit. The studio stores the layer's version as sent, and every other answer is the real one.
    const brandUrl = new RegExp('/api/brands/' + campaign.brandId + '$')
    await page.route(brandUrl, async (route) => {
      if (route.request().method() !== 'GET') return route.continue()
      const res = await route.fetch()
      const body = await res.json()
      body.meta.logoAssets = { ...body.meta.logoAssets, secondary: body.meta.logoAssets.primary }
      return route.fulfill({ response: res, json: body })
    })
    await L.openEditor(page)
    await pickRow('Logo lockup')
    const originalVariant = (await serverLayer('logo')).variant
    const select = page.getByLabel('Logo version', { exact: true })
    const options = await select.locator('option').evaluateAll((o) => o.map((x) => x.value))
    check(
      '(stubbed brand kit) the logo offers a second version',
      options.length > 1 && options.includes(originalVariant),
      options.join(',')
    )
    const other = options.find((v) => v !== originalVariant)
    await select.selectOption(other)
    await L.waitSaved(page)
    const logoLine = await reachText()
    check(
      'another logo version reads "Edited here Revert" with no "Edit for all sizes" link',
      logoLine === 'Edited here Revert' && (await page.locator('.ed-reach a').count()) === 0,
      logoLine
    )
    check(
      'the studio recorded the logo version as edited by hand and holds the other version',
      (await serverLayer('logo')).overrides.includes('variant') && (await serverLayer('logo')).variant === other,
      (await serverLayer('logo')).variant + ' / ' + (await serverLayer('logo')).overrides.join(',')
    )
    await shot('p02b-logo-edited')
    await select.focus()
    await page.keyboard.press('Tab')
    check(
      '(positive control) Tab from the logo version reaches Revert',
      await page.evaluate(
        () => document.activeElement?.tagName === 'BUTTON' && document.activeElement.textContent.trim() === 'Revert'
      )
    )
    await page.keyboard.press('Enter')
    await page.waitForFunction(
      (v) => document.querySelector('select[aria-label="Logo version"]')?.value === v,
      originalVariant,
      { timeout: 8000 }
    )
    await page.waitForTimeout(100) // the focus moves on the next frame
    check(
      'after Revert of the logo the focus is on the version control and the line is gone',
      await page.evaluate(
        () =>
          document.activeElement?.getAttribute('aria-label') === 'Logo version' && !document.querySelector('.ed-reach')
      ),
      await page.evaluate(
        () => document.activeElement?.tagName + ' ' + (document.activeElement?.getAttribute('aria-label') ?? '')
      )
    )
    check(
      'after Revert of the logo a status line says "Reverted"',
      ((await page.locator('.ed-insp-scroll [role="status"]').first().textContent()) ?? '').trim() === 'Reverted'
    )
    await L.waitSaved(page)
    const logoNow = await serverLayer('logo')
    check(
      'Revert puts the original logo version back and the studio no longer records it as edited',
      logoNow.variant === originalVariant && !logoNow.overrides.includes('variant'),
      logoNow.variant + ' / ' + logoNow.overrides.join(',')
    )
    await page.unroute(brandUrl)
  }
  const afterReverts = await cleanStart()
  check('the creative is clean again after the edit drill', afterReverts.ok)
  await L.openEditor(page)

  mark('before: number fields')
  // ---- number fields: a word over each, whole pixels, leaving a field without typing changes nothing
  {
    await pickRow('Headline')
    const captions = await page.locator('.ed-num-caption').allTextContents()
    check(
      'the geometry fields carry words: From left, From top, Width, Height, Rotation',
      ['From left', 'From top', 'Width', 'Height', 'Rotation'].every((w) => captions.includes(w)),
      captions.join(' | ')
    )
    const drawn = (await page.locator('.ed-sec-meta').allTextContents()).find((t) => /^drawn at /.test(t))
    check(
      'the Typography header gives the size it is drawn at in whole pixels',
      /^drawn at \d+ px$/.test(drawn ?? ''),
      String(drawn)
    )
    const serverX = (await serverLayer('headline')).x
    check(
      'positive control: the studio holds a fractional position for the headline',
      serverX !== Math.round(serverX),
      String(serverX)
    )
    const shownX = await page.getByLabel('From left', { exact: true }).inputValue()
    check(
      'the field shows whole pixels (the studio holds ' + serverX + ', the field says ' + shownX + ')',
      shownX === String(Math.round(serverX))
    )
    const before = await serverLayer('headline')
    await page.getByLabel('From left', { exact: true }).focus()
    await page.keyboard.press('Tab')
    await page.waitForTimeout(900)
    const same = await serverLayer('headline')
    check(
      'leaving a field without typing keeps the stored decimals and records nothing as edited',
      same.x === before.x && same.overrides.length === before.overrides.length,
      'x ' + same.x + ', overrides ' + same.overrides.join(',')
    )
    await page.getByLabel('From left', { exact: true }).fill('100')
    await page.keyboard.press('Enter')
    await L.waitSaved(page)
    check(
      'a typed number is stored as typed',
      (await serverLayer('headline')).x === 100,
      String((await serverLayer('headline')).x)
    )
    await shot('p03-numbers')
    await clearFocus()
    await page.keyboard.press('Control+z')
    await L.waitSaved(page)
    check(
      'and it is one undo step',
      Math.abs((await serverLayer('headline')).x - before.x) < 1e-6,
      String((await serverLayer('headline')).x)
    )
  }

  mark('before: colour roles')
  // ---- colour: the roles are named in words
  {
    await pickRow('Headline')
    const trigger = page.locator('.ed-color-trigger').first()
    check(
      'the colour of the headline reads by its role (Text), not by a token',
      ((await trigger.locator('.ed-color-name').textContent()) ?? '').trim() === 'Text',
      (await trigger.getAttribute('aria-label')) ?? ''
    )
    await trigger.click()
    const names = await page
      .locator('.ed-color-panel .ed-swatches')
      .first()
      .locator('.ed-swatch-btn')
      .evaluateAll((els) => els.map((e) => (e.getAttribute('aria-label') ?? '').replace(/\s*#[0-9a-fA-F]{3,8}$/, '')))
    const want = ['Brand', 'Second', 'Background', 'Text', 'Button', 'Button text', 'Text on brand']
    check(
      'the swatches are named Brand, Second, Background, Text, Button, Button text and Text on brand',
      want.every((w) => names.includes(w)) && names.length === want.length,
      names.join(' | ')
    )
    check(
      'no token name is on screen in the colour panel',
      !/primary|secondary|accent|surface|onPrimary|onAccent|\bink\b/i.test(
        (await page.locator('.ed-color-panel').textContent()) ?? ''
      )
    )
    await page.locator('.ed-swatch-btn').nth(0).hover()
    const peek = ((await page.locator('.ed-color-peek').textContent()) ?? '').trim()
    check(
      'hovering a swatch names it in the caption',
      peek.length > 0 &&
        /Brand/.test(peek + ((await page.locator('.ed-swatch-btn').nth(0).getAttribute('aria-label')) ?? '')),
      peek
    )
    await shot('p04-colour')
    await page.keyboard.press('Escape')
    check('Escape closes the colour panel', (await page.locator('.ed-color-panel').count()) === 0)
  }

  mark('before: crop')
  // ---- crop: the controls are on the canvas bar, and only while cropping
  {
    await pickRow('Backdrop')
    check(
      "the rail has no Crop button (it is in the picture's panel)",
      (await page.locator('.ed-rail').getByRole('button', { name: /crop/i }).count()) === 0
    )
    check(
      'before cropping there is no crop bar and no zoom slider',
      (await page.locator('.ed-crop-bar').count()) === 0 &&
        (await page.locator('[aria-label="Crop zoom"]').count()) === 0
    )
    await page.locator('.ed-insp-scroll').getByRole('button', { name: 'Crop', exact: true }).click()
    await page.waitForSelector('.ed-crop-bar')
    await page.waitForFunction(() => document.querySelector('.ed-crop-pic')?.complete === true, null, { timeout: 8000 }) // leave nothing in flight for Esc to cancel
    check(
      'while cropping the bar on the canvas has the zoom slider and Reset',
      (await page.locator('.ed-crop-bar [aria-label="Crop zoom"]').count()) === 1 &&
        (await page.locator('.ed-crop-bar').getByRole('button', { name: 'Reset' }).count()) === 1
    )
    check(
      'while cropping the right panel holds no crop controls (it says where they are)',
      (await page.locator('.ed-insp-scroll [aria-label="Crop zoom"]').count()) === 0 &&
        /Cropping on the canvas/.test(await panelText()),
      (await panelText()).slice(0, 80)
    )
    const z0 = ((await page.locator('.ed-crop-zoomval').textContent()) ?? '').trim()
    await page.locator('.ed-crop-zoom').focus()
    for (let i = 0; i < 5; i++) await page.keyboard.press('ArrowRight')
    const z1 = ((await page.locator('.ed-crop-zoomval').textContent()) ?? '').trim()
    check('the slider zooms the picture', z1 !== z0 && parseFloat(z1) > parseFloat(z0), z0 + ' to ' + z1)
    await shot('p05-crop')
    await page.locator('.ed-crop-bar').getByRole('button', { name: 'Reset' }).click()
    const z2 = ((await page.locator('.ed-crop-zoomval').textContent()) ?? '').trim()
    check(
      'Reset puts the crop back to the whole picture (zoom 1.00) and is then not offered again',
      parseFloat(z2) === 1 && (await page.locator('.ed-crop-bar').getByRole('button', { name: 'Reset' }).isDisabled()),
      z0 + ' to ' + z2
    )
    await page.keyboard.press('Escape')
    await page.waitForTimeout(300)
    check('Esc leaves crop: the bar is gone', (await page.locator('.ed-crop-bar').count()) === 0)
  }
  await L.openEditor(page)

  mark('before: Not shown, deleted')
  // ---- Not shown: a deleted layer is offered Restore, and it is back
  {
    await pickRow('Supporting line')
    await clearFocus()
    await page.keyboard.press('Delete')
    await L.waitSaved(page)
    const list = page.locator('.ed-leftout')
    await list.waitFor()
    const r = list.locator('.lrow', { hasText: 'Supporting line' })
    check(
      'a deleted layer is listed under "Not shown" as Deleted with Restore',
      (await list.getByText('Not shown', { exact: true }).count()) === 1 &&
        /Deleted/.test((await r.textContent()) ?? '') &&
        (await r.getByRole('button', { name: 'Restore' }).count()) === 1,
      ((await list.textContent()) ?? '').replace(/\s+/g, ' ')
    )
    check(
      'the list has no identifier, no locale code and no pixel size',
      !/\bsubheadline\b|\bes-MX\b|\d+ x \d+ px/.test((await list.textContent()) ?? '')
    )
    await shot('p06-notshown-deleted')
    await r.getByRole('button', { name: 'Restore' }).click()
    await page.getByText('Supporting line is back.').waitFor({ timeout: 8000 })
    check(
      "Restore says the layer is back and the layer is on the canvas and in the studio's copy",
      (await page.locator('.ed-row .ed-row-name', { hasText: /^Supporting line/ }).count()) === 1 &&
        (await serverDoc()).layers.some((l) => l.id === 'subheadline')
    )
    check(
      'the row is gone from the list',
      (await page.locator('.ed-leftout .lrow', { hasText: 'Supporting line' }).count()) === 0
    )
  }

  mark('before: Not shown, no room')
  // ---- Not shown: no room / not in this layout offer Try designs, which brings the layout cards into view
  {
    await L.openEditor(page, urlOf(SMALL))
    const list = page.locator('.ed-leftout')
    const r = list.locator('.lrow', { hasText: 'Legal line' })
    check(
      'a slot the creative has no room for says "No room" and offers Try designs (not Restore)',
      /No room/.test((await r.textContent()) ?? '') &&
        (await r.getByRole('button', { name: 'Try designs' }).count()) === 1 &&
        (await r.getByRole('button', { name: 'Restore' }).count()) === 0,
      ((await r.textContent()) ?? '').replace(/\s+/g, ' ')
    )
    await pickRow('Headline')
    check(
      'before Try designs a layer is selected and its panel is open',
      /Headline/.test((await page.locator('.ed-insp-head h2').textContent()) ?? '') &&
        (await page.locator('[data-layouts-anchor]').count()) === 0
    )
    await shot('p07-notshown-noroom')
    await r.getByRole('button', { name: 'Try designs' }).click()
    await page.waitForSelector('[data-layouts-anchor]', { timeout: 5000 })
    await page.waitForTimeout(700)
    const inView = await page.evaluate(() => {
      const a = document.querySelector('[data-layouts-anchor]').getBoundingClientRect()
      const s = document.querySelector('.ed-insp-scroll').getBoundingClientRect()
      return {
        top: a.top >= s.top - 1,
        bottomOfTop: a.top < s.bottom,
        focusInside: !!document.activeElement?.closest('[data-layouts-anchor]')
      }
    })
    check(
      'Try designs opens the artboard panel (the selection is cleared) and brings the layout cards into view',
      (await page.locator('.ed-row[aria-selected="true"]').count()) === 0 && inView.top && inView.bottomOfTop,
      JSON.stringify(inView)
    )
    check('and puts the keyboard on the first layout card', inView.focusInside)
    await shot('p08-layouts-shown')

    // The panel is already open and the cards already in view (what a first-time user meets): the click must still show where the layouts are.
    await page.waitForTimeout(1400) // the ring of the first request is gone
    for (let i = 0; i < 4 && (await page.locator('.ed-row[aria-selected="true"]').count()) > 0; i++)
      await page.keyboard.press('Escape')
    await clearFocus()
    await page.waitForTimeout(200)
    const visible = await page.evaluate(() => {
      const a = document.querySelector('[data-layouts-anchor] .ed-layouts')?.getBoundingClientRect()
      const s = document.querySelector('.ed-insp-scroll').getBoundingClientRect()
      return !!a && a.top >= s.top - 1 && a.top < s.bottom
    })
    check(
      '(positive control) nothing is selected and the layout cards are in view before Try designs',
      visible &&
        (await page.locator('.ed-row[aria-selected="true"]').count()) === 0 &&
        (await page.locator('[data-layouts-anchor]').count()) === 1 &&
        (await page.locator('[data-layouts-anchor][data-reveal]').count()) === 0
    )
    await page
      .locator('.ed-leftout .lrow', { hasText: 'Legal line' })
      .getByRole('button', { name: 'Try designs' })
      .click()
    await page.waitForTimeout(150)
    const shown = await page.evaluate(() => {
      const a = document.querySelector('[data-layouts-anchor]')
      const cards = a?.querySelector('.ed-layouts')
      const cs = cards ? getComputedStyle(cards) : null
      return {
        marked: !!a?.hasAttribute('data-reveal'),
        ring: cs?.boxShadow ?? '',
        animation: cs?.animationName ?? '',
        focusInside: !!document.activeElement?.closest('[data-layouts-anchor]')
      }
    })
    check(
      'Try designs with the artboard panel already open shows where the layouts are',
      shown.marked && (shown.ring !== 'none' || shown.animation === 'ed-layouts-reveal') && shown.focusInside,
      JSON.stringify(shown)
    )
    await shot('p08b-layouts-ring')
    await page.waitForTimeout(1400)
    check(
      'the ring goes away again after its moment',
      (await page.locator('[data-layouts-anchor][data-reveal]').count()) === 0
    )

    await L.openEditor(page, urlOf(NARROW))
    const rows = await page
      .locator('.ed-leftout .lrow')
      .evaluateAll((els) => els.map((e) => e.textContent.replace(/\s+/g, ' ').trim()))
    check(
      'every slot the layout has no place for says "Not in this design" and offers Try designs',
      rows.length >= 2 && rows.every((t) => /Not in this design/.test(t) && /Try designs/.test(t)),
      rows.join(' | ')
    )
    await shot('p09-notshown-notinlayout')
  }

  mark('before: Not shown, restore that does not bring it back')
  // ---- Not shown: Restore that does not bring the layer back says so and the row becomes its real reason
  {
    // The first answer is stale (another tab deleted the legal line, which this size has no room for); every later answer is the studio's own.
    let once = true
    await page.route(new RegExp('/api/campaigns/' + CAMPAIGN + '/documents/' + SMALL + '$'), async (route) => {
      if (route.request().method() !== 'GET' || !once) return route.continue()
      once = false
      const res = await route.fetch()
      const body = await res.json()
      body.notShown = [{ slot: 'legal', kind: 'deleted' }]
      return route.fulfill({ response: res, json: body })
    })
    await L.openEditor(page, urlOf(SMALL))
    const r = page.locator('.ed-leftout .lrow', { hasText: 'Legal line' })
    check(
      '(stubbed first answer) the list offers Restore for the legal line as Deleted',
      /Deleted/.test((await r.textContent()) ?? '') && (await r.getByRole('button', { name: 'Restore' }).count()) === 1
    )
    await r.getByRole('button', { name: 'Restore' }).click()
    await page.getByText('Legal line is still not shown: no room.').waitFor({ timeout: 8000 })
    await shot('p11-restore-refused')
    check(
      'the studio answers that the layer is not shown, so no success is reported',
      (await page.getByText('Legal line is back.').count()) === 0
    )
    const after = page.locator('.ed-leftout .lrow', { hasText: 'Legal line' })
    check(
      'the row stays and becomes its new reason: No room, with Try designs',
      /No room/.test((await after.textContent()) ?? '') &&
        (await after.getByRole('button', { name: 'Try designs' }).count()) === 1 &&
        (await after.getByRole('button', { name: 'Restore' }).count()) === 0,
      ((await after.textContent()) ?? '').replace(/\s+/g, ' ')
    )
    check(
      "the studio's copy has no legal layer (nothing was claimed that is not true)",
      !(await api('GET', apiOf(SMALL))).json.document.layers.some((l) => l.id === 'legal')
    )
    await page.unroute(new RegExp('/api/campaigns/' + CAMPAIGN + '/documents/' + SMALL + '$'))
  }

  mark('before: Not shown, links')
  // ---- Not shown: the rows that go to another screen
  {
    // No seeded creative lacks a picture or has text too long for its box: the first answer carries those two rows.
    let once = true
    const pattern = new RegExp('/api/campaigns/' + CAMPAIGN + '/documents/' + CREATIVE + '$')
    await page.route(pattern, async (route) => {
      if (route.request().method() !== 'GET' || !once) return route.continue()
      once = false
      const res = await route.fetch()
      const body = await res.json()
      // a list shows a slot only while the creative has no layer for it: the stubbed answer has none for the picture and the subheadline
      body.document.layers = body.document.layers.filter((l) => l.id !== 'product' && l.id !== 'subheadline')
      body.notShown = [
        { slot: 'product', kind: 'noHero' },
        { slot: 'subheadline', kind: 'tooLong' }
      ]
      return route.fulfill({ response: res, json: body })
    })
    await L.openEditor(page, urlOf(CREATIVE))
    await page
      .locator('.ed-leftout')
      .waitFor({ timeout: 8000 })
      .catch(() => undefined)
    const rows = await page.locator('.ed-leftout .lrow').evaluateAll((els) =>
      els.map((e) => ({
        text: e.textContent.replace(/\s+/g, ' ').trim(),
        href: e.querySelector('a')?.getAttribute('href')
      }))
    )
    check(
      "(stubbed first answer) no picture yet offers Choose picture, to the product's picture sheet",
      rows.some(
        (r) =>
          /No picture yet/.test(r.text) &&
          /Choose picture/.test(r.text) &&
          r.href === '/campaigns/' + CAMPAIGN + '/generate?product=' + PRODUCT
      ),
      JSON.stringify(rows)
    )
    check(
      '(stubbed first answer) too long offers Edit text, to the brief at the supporting-line field in this language',
      rows.some(
        (r) =>
          /Too long/.test(r.text) &&
          /Edit text/.test(r.text) &&
          r.href === '/campaigns/' + CAMPAIGN + '?focus=supporting&lang=en'
      ),
      JSON.stringify(rows)
    )
    await shot('p10-notshown-links')
    await page.locator('.ed-leftout').getByRole('link', { name: 'Edit text' }).click()
    await page.waitForFunction(() => !location.pathname.includes('/editor/'), null, { timeout: 8000 })
    check(
      "Edit text leaves the editor for the campaign's brief",
      new URL(page.url()).pathname === '/campaigns/' + CAMPAIGN &&
        new URL(page.url()).searchParams.get('focus') === 'supporting' &&
        new URL(page.url()).searchParams.get('lang') === 'en',
      page.url().replace(BASE, '')
    )
    await page.unroute(pattern)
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
  await shot('p98-failure').catch(() => undefined)
}
await browser.close()
for (const k of [CREATIVE, SMALL, NARROW]) await cleanStart([], apiOf(k))
const final = await cleanStart()
check('the creative is left clean again', final.ok)
process.exit(await L.finish(pageErrors))
