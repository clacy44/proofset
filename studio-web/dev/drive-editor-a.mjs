/*
 * Steps 5 and 6: every control of the text, CTA, badge and logo inspectors, the effects, the add menu, the
 * text and shape tools, the image library, and the keyboard shortcuts, against a real studio server. Each control is
 * changed, the save is awaited, the stored document is read back, and the editor is reloaded to show it came back.
 *
 *   node dev/drive-editor-a.mjs     (same environment as dev/drive-editor.mjs; the development server on :7070, studio-web/dev/README.md)
 */
import * as L from './drive-lib.mjs'
const { check, near, api, serverDoc, serverLayer, cleanStart } = L

const startState = await cleanStart()
check('the creative starts from the template with no overrides', startState.ok, 'status ' + startState.status)
{
  // layers added by hand (no slot) survive a rebuild: take away any an earlier run left, so the run starts from the template
  const cur = (await api('GET', L.docUrl)).json.document
  const free = cur.layers.filter((l) => l.slot == null)
  if (free.length > 0) {
    const put = await api('PUT', L.docUrl, {
      baseRevision: cur.revision,
      document: { ...cur, layers: cur.layers.filter((l) => l.slot != null) }
    })
    check(
      'layers left by an earlier run were taken away',
      put.status === 200,
      free.length + ' removed, status ' + put.status
    )
  }
}
const { browser, page, pageErrors, layerRequests, shot, mark } = await L.openBrowser()
const waitSaved = () => L.waitSaved(page)
const num = (label) => L.num(page, label)
const fill = async (label, v) => {
  const el = page.getByLabel(label, { exact: true })
  await el.fill(String(v))
  await page.keyboard.press('Enter')
}
const pick = async (id) => {
  const c = L.centre(await L.rectOf(page, id))
  await page.mouse.click(c.x, c.y)
  await page.waitForTimeout(150)
}
const seg = (group, name) =>
  page.getByRole('group', { name: group, exact: true }).getByRole('button', { name, exact: true }).click()
const sw = (name) => page.getByRole('switch', { name: new RegExp('^' + name) })
const reload = async () => {
  await waitSaved()
  await L.quiet(page) // the review and the campaign are read again a moment after a save: let them finish
  await page.reload()
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
}
const requestsFor = (id) => layerRequests.filter((r) => r.id === id).length
/** Change something, wait for the save, and read the layer back from the server. */
async function change(name, id, act, expect, spriteChanges) {
  const before = requestsFor(id)
  await act()
  await waitSaved()
  const stored = await serverLayer(id)
  let ok = false
  let detail = ''
  try {
    ok = !!expect(stored)
  } catch (e) {
    detail = String(e)
  }
  check(name + ': stored on the server', ok, detail)
  if (spriteChanges === 'cached') {
    await page.waitForTimeout(500)
    console.log(
      '     (' +
        name +
        ': returns to a look seen before, so the cached sprite may be used: requests ' +
        before +
        ' -> ' +
        requestsFor(id) +
        ')'
    )
  } else if (spriteChanges !== undefined) {
    await page.waitForTimeout(500)
    const grew = requestsFor(id) > before
    check(
      name + (spriteChanges ? ': a new sprite was rendered' : ': no sprite was fetched'),
      grew === spriteChanges,
      'requests ' + before + ' -> ' + requestsFor(id)
    )
  }
  return stored
}
const colour = async (label, how) => {
  await page.getByRole('button', { name: new RegExp('^' + label + ':') }).click()
  await how()
}
const swatch = (token) => page.locator('.ed-color-panel [data-color="' + token + '"]').click()
const closePanels = async () => {
  for (const b of await page.locator('.ed-color-trigger[aria-expanded="true"]').all()) await b.click()
}

try {
  await L.openEditor(page)
  await page.setViewportSize({ width: 1440, height: 1500 })

  // ---------------------------------------------------------------- text
  await pick('headline')
  check(
    'the text inspector is shown for the headline',
    (await page.locator('.ed-insp-head h2').textContent()) === 'Headline'
  )
  await change(
    'text content',
    'headline',
    async () => {
      const t = page.locator('[data-content-field]')
      await t.fill('Golden mornings, every day')
    },
    (l) => l.text === 'Golden mornings, every day' && l.overrides.includes('text'),
    true
  )
  await shot('a-text-1')
  // The weight control is side-by-side buttons for a family with few weights and a menu for one with many.
  const wgroup = () => page.getByLabel('Font weight', { exact: true })
  const woffered = () =>
    wgroup().evaluate((el) =>
      el.tagName === 'SELECT'
        ? [...el.options].map((o) => Number(o.value))
        : [...el.querySelectorAll('button')].map((b) => Number(b.dataset.value))
    )
  const wshown = () =>
    wgroup().evaluate((el) =>
      el.tagName === 'SELECT' ? Number(el.value) : Number(el.querySelector('[aria-pressed="true"]')?.dataset.value)
    )
  const wchoose = async (w) =>
    (await wgroup().evaluate((el) => el.tagName)) === 'SELECT'
      ? wgroup().selectOption(String(w))
      : wgroup()
          .locator('button[data-value="' + w + '"]')
          .click()
  const fam = await (await fetch(L.BASE + '/api/fonts')).json()
  const families = (fam.fonts ?? fam).filter((f) => f.source !== 'brand')
  const other = families.find((f) => f.weights.length > 1) ?? families[0]
  await change(
    'font family: a bundled family',
    'headline',
    async () => {
      await page.getByLabel('Font family', { exact: true }).selectOption(other.family)
    },
    (l) => l.font.family === other.family,
    true
  )
  const weightOptions = await woffered()
  check(
    'only the weights of that family are offered',
    JSON.stringify(weightOptions) === JSON.stringify(other.weights),
    weightOptions.join(',') + ' vs ' + other.weights.join(',')
  )
  const curW = (await serverLayer('headline')).font.weight
  const w2 = other.weights.find((w) => w !== curW)
  await change(
    'font weight',
    'headline',
    async () => {
      await wchoose(w2)
    },
    (l) => l.font.weight === w2,
    true
  )
  await change(
    'font family: back to the brand headline font',
    'headline',
    async () => {
      await page.getByLabel('Font family', { exact: true }).selectOption('brand:display')
    },
    (l) => l.font.family === 'brand:display',
    'cached'
  )
  {
    const brandWeights = ((await fam.fonts) ?? fam).find((f) => f.family === 'Outfit')?.weights ?? []
    const offered = await woffered()
    check(
      'a brand font offers the weights of the brand kit family',
      brandWeights.length > 1 && JSON.stringify(offered) === JSON.stringify(brandWeights),
      offered.join(',') + ' vs Outfit ' + brandWeights.join(',')
    )
  }
  await change(
    'fit text: smallest size',
    'headline',
    () => fill('Smallest size', 40),
    (l) => near(l.fit.minSize, 40, 0.01),
    true
  )
  await change(
    'fit text: largest size',
    'headline',
    () => fill('Largest size', 90),
    (l) => near(l.fit.maxSize, 90, 0.01),
    true
  )
  await change(
    'max lines (fit)',
    'headline',
    () => fill('Max lines', 3),
    (l) => l.fit.maxLines === 3,
    true
  )
  await change(
    'fit text turned off',
    'headline',
    () => sw('Fit to box').click(),
    (l) => !l.fit,
    true
  )
  await change(
    'font size',
    'headline',
    () => fill('Font size', 70),
    (l) => near(l.fontSize, 70, 0.01),
    true
  )
  await change(
    'max lines (no fit)',
    'headline',
    () => fill('Max lines', 2),
    (l) => l.maxLines === 2,
    true
  )
  await change(
    'fit text turned on again',
    'headline',
    () => sw('Fit to box').click(),
    (l) => !!l.fit && l.fit.maxLines >= 1,
    true
  )
  await change(
    'line height',
    'headline',
    () => fill('Line height', 1.2),
    (l) => near(l.lineHeight, 1.2, 0.001),
    true
  )
  await change(
    'letter spacing',
    'headline',
    () => fill('Letter spacing', 0.05),
    (l) => near(l.letterSpacing, 0.05, 0.001),
    true
  )
  await change(
    'alignment centre',
    'headline',
    () => seg('Alignment', 'Centre'),
    (l) => l.align === 'center',
    true
  )
  await change(
    'alignment right',
    'headline',
    () => seg('Alignment', 'Right'),
    (l) => l.align === 'right',
    true
  )
  await change(
    'vertical alignment middle',
    'headline',
    () => seg('Vertical alignment', 'Middle'),
    (l) => l.verticalAlign === 'middle',
    true
  )
  await change(
    'vertical alignment bottom',
    'headline',
    () => seg('Vertical alignment', 'Bottom'),
    (l) => l.verticalAlign === 'bottom',
    true
  )
  await change(
    'capital letters',
    'headline',
    () => sw('Capital letters').click(),
    (l) => l.transform === 'uppercase',
    true
  )
  await change(
    'text colour: a brand swatch is stored as a token',
    'headline',
    () => colour('Text colour', () => swatch('brand:primary')),
    (l) => l.color === 'brand:primary',
    true
  )
  await change(
    'text colour: a typed hex',
    'headline',
    async () => {
      await page.getByLabel('Text colour: hex colour', { exact: true }).fill('#C0392B')
      await page.keyboard.press('Enter')
    },
    (l) => l.color === '#C0392B',
    true
  )
  await closePanels()
  // effects
  await change(
    'text shadow on',
    'headline',
    () => sw('Shadow').click(),
    (l) => l.shadow && l.shadow.opacity > 0 && typeof l.shadow.color === 'string',
    true
  )
  await change(
    'shadow across',
    'headline',
    () => fill('Shadow across', 6),
    (l) => near(l.shadow.dx, 6, 0.01),
    true
  )
  await change(
    'shadow down',
    'headline',
    () => fill('Shadow down', 9),
    (l) => near(l.shadow.dy, 9, 0.01),
    true
  )
  await change(
    'shadow blur',
    'headline',
    () => fill('Shadow blur', 14),
    (l) => near(l.shadow.blur, 14, 0.01),
    true
  )
  await change(
    'shadow strength (slider)',
    'headline',
    async () => {
      const s = page.getByLabel('Shadow strength', { exact: true })
      await s.focus()
      for (let i = 0; i < 5; i++) await page.keyboard.press('ArrowDown')
      await page.locator('[data-content-field]').focus() // leaving the slider closes the undo entry
    },
    (l) => l.shadow.opacity < 0.35,
    true
  )
  await change(
    'shadow colour: a brand swatch',
    'headline',
    () => colour('Shadow colour', () => swatch('brand:accent')),
    (l) => l.shadow.color === 'brand:accent',
    true
  )
  await closePanels()
  await change(
    'text outline on',
    'headline',
    () => sw('Outline').click(),
    (l) => l.outline && l.outline.width > 0,
    true
  )
  await change(
    'outline width',
    'headline',
    () => fill('Outline width', 7),
    (l) => near(l.outline.width, 7, 0.01),
    true
  )
  await change(
    'outline colour: a brand swatch',
    'headline',
    () => colour('Outline colour', () => swatch('brand:surface')),
    (l) => l.outline.color === 'brand:surface',
    true
  )
  await closePanels()
  await shot('a-text-2')
  await page.screenshot({ path: L.SHOTS + '/l7a-text-effects.png' })
  await change(
    'text shadow off',
    'headline',
    () => sw('Shadow').click(),
    (l) => !l.shadow,
    true
  )
  await change(
    'text outline off',
    'headline',
    () => sw('Outline').click(),
    (l) => !l.outline,
    'cached'
  )
  mark('text')

  // reload: every text change is still there
  await reload()
  await pick('headline')
  const hl = await serverLayer('headline')
  check(
    'after a reload the text inspector shows what was stored',
    (await page.locator('[data-content-field]').inputValue()) === hl.text &&
      near(await num('Line height'), 1.2, 0.001) &&
      near(await num('Letter spacing'), 0.05, 0.001)
  )
  check(
    'after a reload the segmented controls show what was stored',
    (await page
      .getByRole('group', { name: 'Alignment', exact: true })
      .getByRole('button', { name: 'Right' })
      .getAttribute('aria-pressed')) === 'true'
  )
  // one undo step per change: typing then pausing is one step
  await page.locator('[data-content-field]').fill('One')
  await page.locator('[data-content-field]').press('Tab')
  await waitSaved()
  await page.keyboard.press('Control+z')
  await waitSaved()
  check('typing in the text field is one undo step', (await serverLayer('headline')).text === hl.text)
  await page.keyboard.press('Control+Shift+z')
  await waitSaved()

  // ---------------------------------------------------------------- CTA
  await pick('cta')
  check(
    'the button inspector is shown (the studio names the layer CTA; the heading says Button), and its type word says "Button"',
    (await page.locator('.ed-insp-head h2').textContent()) === 'Button' &&
      (await serverLayer('cta')).name === 'CTA' &&
      ((await page.locator('.ed-insp-type').textContent()) ?? '').trim() === 'Button',
    (await page.locator('.ed-insp-type').textContent()) ?? ''
  )
  await change(
    'CTA label',
    'cta',
    () => page.getByLabel('Button text', { exact: true }).fill('Shop now'),
    (l) => l.text === 'Shop now',
    true
  )
  await page.getByLabel('Button text', { exact: true }).fill('')
  await page.getByLabel('Button text', { exact: true }).press('Tab')
  await page.waitForTimeout(400)
  check(
    'an empty CTA label is not sent: the last good label returns',
    (await page.getByLabel('Button text', { exact: true }).inputValue()) === 'Shop now' &&
      (await serverLayer('cta')).text === 'Shop now'
  )
  const presets = ['Pill outline', 'Rounded', 'Square', 'Ghost', 'Pill']
  for (const p of presets) {
    await change(
      'CTA preset ' + p,
      'cta',
      async () => {
        await page
          .getByRole('group', { name: 'Look', exact: true })
          .getByRole('button', { name: p, exact: true })
          .click()
      },
      (l) => {
        if (p === 'Pill outline') return l.stroke && !l.fill
        if (p === 'Rounded') return l.fill && l.cornerRadius > 0 && l.cornerRadius < l.height / 2 - 0.5
        if (p === 'Square') return l.cornerRadius === 0 && l.fill
        if (p === 'Ghost') return !l.fill && l.stroke && l.cornerRadius < l.height / 2 - 0.5
        return l.fill && l.cornerRadius >= l.height / 2 - 0.5
        // Pill is the look a button starts with; when its corner radius is exactly half its height the sprite of that first look is used again.
      },
      p === 'Pill' ? 'cached' : true
    )
    check(
      'the ' + p + ' preset shows as chosen',
      (await page
        .getByRole('group', { name: 'Look', exact: true })
        .getByRole('button', { name: p, exact: true })
        .getAttribute('aria-pressed')) === 'true'
    )
  }
  await shot('a-cta-presets')
  await change(
    'CTA fill: a brand swatch',
    'cta',
    () => colour('Fill colour', () => swatch('brand:primary')),
    (l) => l.fill?.type === 'solid' && l.fill.color === 'brand:primary',
    true
  )
  await closePanels()
  await change(
    'CTA fill: gradient',
    'cta',
    () => seg('Fill type', 'Gradient'),
    (l) => l.fill?.type === 'linear' && l.fill.stops.length >= 2,
    true
  )
  await change(
    'CTA fill: back to solid',
    'cta',
    () => seg('Fill type', 'Solid'),
    (l) => l.fill?.type === 'solid',
    'cached'
  )
  await change(
    'CTA fill: none',
    'cta',
    () => seg('Fill type', 'None'),
    (l) => !l.fill,
    true
  )
  await change(
    'CTA fill: solid again',
    'cta',
    () => seg('Fill type', 'Solid'),
    (l) => l.fill?.type === 'solid',
    'cached'
  )
  await change(
    'CTA label colour: a brand swatch',
    'cta',
    () => colour('Text colour', () => swatch('brand:onPrimary')),
    (l) => l.textColor === 'brand:onPrimary',
    true
  )
  await closePanels()
  await change(
    'CTA border on',
    'cta',
    () => sw('Border').click(),
    (l) => l.stroke && l.stroke.width > 0,
    true
  )
  await change(
    'CTA border width',
    'cta',
    () => fill('Border width', 3),
    (l) => near(l.stroke.width, 3, 0.01),
    true
  )
  await change(
    'CTA border colour',
    'cta',
    () => colour('Border colour', () => swatch('brand:ink')),
    (l) => l.stroke.color === 'brand:ink',
    true
  )
  await closePanels()
  await change(
    'CTA border off',
    'cta',
    () => sw('Border').click(),
    (l) => !l.stroke,
    'cached'
  )
  await change(
    'CTA corner radius',
    'cta',
    () => fill('Corner radius', 12),
    (l) => near(l.cornerRadius, 12, 0.01),
    true
  )
  await change(
    'CTA icon chevron',
    'cta',
    () => seg('Icon', 'Chevron'),
    (l) => l.icon === 'chevron',
    true
  )
  await change(
    'CTA icon none',
    'cta',
    () => seg('Icon', 'None'),
    (l) => l.icon === 'none',
    true
  )
  await change(
    'CTA icon arrow',
    'cta',
    () => seg('Icon', 'Arrow'),
    (l) => l.icon === 'arrow',
    true
  )
  const w0 = (await serverLayer('cta')).width
  await change(
    'CTA padding across (a hugging button grows)',
    'cta',
    () => fill('Padding across', 70),
    (l) => near(l.paddingX, 70, 0.01) && l.width > w0 + 20,
    true
  )
  await change(
    'CTA padding down',
    'cta',
    () => fill('Padding down', 28),
    (l) => near(l.paddingY, 28, 0.01),
    true
  )
  await change(
    'CTA typography: size',
    'cta',
    () => fill('Font size', 40),
    (l) => near(l.fontSize, 40, 0.01),
    true
  )
  await change(
    'CTA typography: letter spacing',
    'cta',
    () => fill('Letter spacing', 0.08),
    (l) => near(l.letterSpacing, 0.08, 0.001),
    true
  )
  await change(
    'CTA typography: capital letters',
    'cta',
    () => sw('Capital letters').click(),
    (l) => l.transform === 'uppercase',
    true
  )
  await change(
    'CTA font family',
    'cta',
    () => page.getByLabel('Font family', { exact: true }).selectOption('brand:display'),
    (l) => l.font.family === 'brand:display',
    true
  )
  await change(
    'CTA shadow on',
    'cta',
    () => sw('Shadow').click(),
    (l) => !!l.shadow,
    true
  )
  await change(
    'CTA shadow blur',
    'cta',
    () => fill('Shadow blur', 20),
    (l) => near(l.shadow.blur, 20, 0.01),
    true
  )
  await change(
    'CTA shadow colour',
    'cta',
    () => colour('Shadow colour', () => swatch('brand:primary')),
    (l) => l.shadow.color === 'brand:primary',
    true
  )
  await closePanels()
  await shot('a-cta-2')
  // hug: off keeps the width, and a longer label then shrinks to fit; hug on follows the label
  await change(
    'CTA fit to label off',
    'cta',
    () => sw('Fit to text').click(),
    (l) => l.hug === false,
    true
  )
  const wFixed = (await serverLayer('cta')).width
  await change(
    'CTA label changed with fit to label off keeps the width',
    'cta',
    () => page.getByLabel('Button text', { exact: true }).fill('Find a store near you today'),
    (l) => near(l.width, wFixed, 0.5),
    true
  )
  await change(
    'CTA fit to label on again',
    'cta',
    () => sw('Fit to text').click(),
    (l) => l.hug === true,
    true
  )
  {
    // one word for the words on a button: the field is "Button text", and the rows beside it say "text", never "label"
    const words = ((await page.locator('.ed-inspector').textContent()) ?? '').replace(/\s+/g, ' ')
    check(
      'the button inspector says "Button text", "Text colour" and "Fit to text", and no row of it says "label"',
      /Button text/.test(words) && /Text colour/.test(words) && /Fit to text/.test(words) && !/label/i.test(words),
      words.slice(0, 160)
    )
    await sw('Fit to text').scrollIntoViewIfNeeded()
    await page.screenshot({ path: L.SHOTS + '/left-l1-editor-button-inspector.png' })
  }
  for (const a of ['Centre', 'Right', 'Left']) {
    await change(
      'CTA grow from ' + a,
      'cta',
      () => seg('Edge that stays in place', a),
      (l) => l.anchor === a.toLowerCase().replace('centre', 'center'),
      'cached'
    )
  }
  mark('cta')
  await reload()
  await pick('cta')
  const cl = await serverLayer('cta')
  check(
    'after a reload the CTA inspector shows what was stored',
    (await page.getByLabel('Button text', { exact: true }).inputValue()) === cl.text &&
      near(await num('Padding across'), cl.paddingX, 0.05)
  )

  // ---------------------------------------------------------------- badge
  await pick('badge')
  check('the badge inspector is shown', (await page.locator('.ed-insp-head h2').textContent()) === 'Badge')
  for (const [name, shape] of [
    ['Burst', 'burst'],
    ['Ribbon', 'ribbon'],
    ['Pill', 'pill'],
    ['Circle', 'circle']
  ]) {
    await change(
      'badge shape ' + name,
      'badge',
      () => seg('Badge shape', name),
      (l) => l.shape === shape,
      name === 'Circle' ? 'cached' : true
    )
  }
  await change(
    'badge first line',
    'badge',
    () => page.getByLabel('Badge line 1', { exact: true }).fill('Save 20'),
    (l) => l.lines[0] === 'Save 20',
    true
  )
  await change(
    'badge: add a line',
    'badge',
    () => page.getByRole('button', { name: 'Add a line' }).click(),
    (l) => l.lines.length === 2,
    true
  )
  await change(
    'badge second line',
    'badge',
    () => page.getByLabel('Badge line 2', { exact: true }).fill('percent'),
    (l) => l.lines[1] === 'percent',
    true
  )
  await change(
    'badge: third line',
    'badge',
    () => page.getByRole('button', { name: 'Add a line' }).click(),
    (l) => l.lines.length === 3,
    true
  )
  check('no more than three lines can be added', (await page.getByRole('button', { name: 'Add a line' }).count()) === 0)
  await change(
    'badge: remove a line',
    'badge',
    () => page.getByRole('button', { name: 'Remove line 3' }).click(),
    (l) => l.lines.length === 2,
    'cached'
  )
  await page.getByLabel('Badge line 2', { exact: true }).fill('')
  await page.getByLabel('Badge line 2', { exact: true }).press('Tab')
  await page.waitForTimeout(400)
  check(
    'an empty badge line is not sent: the last good line returns',
    (await page.getByLabel('Badge line 2', { exact: true }).inputValue()) === 'percent'
  )
  await change(
    'badge: remove the second line',
    'badge',
    () => page.getByRole('button', { name: 'Remove line 2' }).click(),
    (l) => l.lines.length === 1,
    'cached'
  )
  await change(
    'badge fill: a brand swatch',
    'badge',
    () => colour('Fill colour', () => swatch('brand:accent')),
    (l) => l.fill.type === 'solid' && l.fill.color === 'brand:accent',
    true
  )
  await closePanels()
  await change(
    'badge fill: gradient',
    'badge',
    () => seg('Fill type', 'Gradient'),
    (l) => l.fill.type === 'linear',
    true
  )
  await change(
    'badge fill: solid',
    'badge',
    () => seg('Fill type', 'Solid'),
    (l) => l.fill.type === 'solid',
    'cached'
  )
  check(
    'a badge has no "None" fill',
    (await page
      .getByRole('group', { name: 'Fill type', exact: true })
      .getByRole('button', { name: 'None' })
      .count()) === 0
  )
  await change(
    'badge text colour',
    'badge',
    () => colour('Text colour', () => swatch('brand:ink')),
    (l) => l.textColor === 'brand:ink',
    true
  )
  await closePanels()
  await change(
    'badge border on',
    'badge',
    () => sw('Border').click(),
    (l) => !!l.stroke,
    true
  )
  await change(
    'badge border width',
    'badge',
    () => fill('Border width', 5),
    (l) => near(l.stroke.width, 5, 0.01),
    true
  )
  await change(
    'badge border off',
    'badge',
    () => sw('Border').click(),
    (l) => !l.stroke,
    'cached'
  )
  await change(
    'badge font family',
    'badge',
    () => page.getByLabel('Font family', { exact: true }).selectOption('brand:display'),
    (l) => l.font.family === 'brand:display',
    true
  )
  await change(
    'badge largest size',
    'badge',
    () => fill('Font size', 60),
    (l) => near(l.fontSize, 60, 0.01),
    true
  )
  await change(
    'badge capital letters off',
    'badge',
    () => sw('Capital letters').click(),
    (l) => l.transform === 'none',
    true
  )
  await shot('a-badge')
  mark('badge')
  await reload()
  await pick('badge')
  check(
    'after a reload the badge inspector shows what was stored',
    (await page.getByLabel('Badge line 1', { exact: true }).inputValue()) === 'Save 20'
  )

  // ---------------------------------------------------------------- logo
  await pick('logo')
  check('the logo inspector is shown', (await page.locator('.ed-insp-head h2').textContent()) === 'Logo lockup')
  const variants = await page
    .getByLabel('Logo version', { exact: true })
    .locator('option')
    .evaluateAll((o) => o.map((x) => x.value))
  check(
    'the version list is the brand kit versions (always including the current one)',
    variants.includes('primary'),
    variants.join(',')
  )
  for (const a of ['Centre', 'Right', 'Left']) {
    await change(
      'logo position ' + a,
      'logo',
      () => seg('Logo alignment', a),
      (l) => l.align === a.toLowerCase().replace('centre', 'center'),
      a === 'Left' ? 'cached' : true
    )
  }
  if (variants.length > 1) {
    const v = variants.find((x) => x !== 'primary')
    await change(
      'logo version ' + v,
      'logo',
      () => page.getByLabel('Logo version', { exact: true }).selectOption(v),
      (l) => l.variant === v,
      true
    )
    await change(
      'logo version back to primary',
      'logo',
      () => page.getByLabel('Logo version', { exact: true }).selectOption('primary'),
      (l) => l.variant === 'primary',
      true
    )
  } else {
    console.log(
      '     (the brand kit has one logo version, so there is no other version to choose; the control shows only it)'
    )
  }
  await shot('a-logo')
  mark('logo')

  // ---------------------------------------------------------------- add menu and tools
  await page.keyboard.press('Escape')
  const countLayers = async () => (await serverDoc()).layers.length
  const base = await countLayers()
  const added = []
  async function addFromMenu(group, item, expectType) {
    const before = (await serverDoc()).layers.map((l) => l.id)
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    await page
      .getByRole('group', { name: group, exact: true })
      .getByRole('menuitem', { name: item, exact: true })
      .click()
    await waitSaved()
    const doc = await serverDoc()
    const fresh = doc.layers.filter((l) => !before.includes(l.id))
    const l = fresh[0]
    check(
      'Add > ' + item + ': one new ' + expectType + ' layer is saved',
      fresh.length === 1 && l.type === expectType,
      fresh.map((x) => x.type).join(',')
    )
    if (l) {
      check(
        'Add > ' + item + ': it is a free copy (no slot, no link, no overrides)',
        l.slot == null && l.link == null && l.overrides.length === 0
      )
      const a = doc.artboard
      const sa = a.safeArea ?? { x: 0, y: 0, width: a.width, height: a.height }
      const cx = l.x + l.width / 2
      const cy = l.y + l.height / 2
      const full = l.width >= a.width - 1 && l.height >= a.height - 1
      check(
        'Add > ' + item + ': it is placed on the artboard' + (full ? ' (full artboard)' : ' and centred'),
        full ||
          (l.x >= 0 &&
            l.y >= 0 &&
            l.x + l.width <= a.width + 0.5 &&
            l.y + l.height <= a.height + 0.5 &&
            near(cx, a.width / 2, 2) &&
            near(cy, a.height / 2, 2)),
        'box ' + [l.x, l.y, l.width, l.height].map((n) => Math.round(n)).join(',')
      )
      check('Add > ' + item + ': it is selected', (await page.locator('.ed-insp-head h2').textContent()) === l.name)
      check(
        'Add > ' +
          item +
          ': its name is one no other layer has, as the list shows it (the first free number after the name)',
        new Set(doc.layers.map((x) => x.name)).size === doc.layers.length &&
          (!(item === 'Headline' || (group === 'Button' && item === 'Pill')) || / 2$/.test(l.name)) &&
          (await page.locator('.ed-layer-list .ed-row-name').allTextContents()).map((t) => t.trim()).length ===
            new Set((await page.locator('.ed-layer-list .ed-row-name').allTextContents()).map((t) => t.trim())).size,
        l.name
      )
      added.push(l)
    }
    await page.keyboard.press('Control+z')
    await waitSaved()
    check('Add > ' + item + ': one undo removes it', (await countLayers()) === before.length)
    return l
  }
  await page.getByRole('button', { name: 'Add', exact: true }).click()
  await shot('a-addmenu')
  await page.screenshot({ path: L.SHOTS + '/l7a-addmenu.png' })
  await page.keyboard.press('Escape')
  check('Escape closes the add menu', (await page.getByRole('menu').count()) === 0)
  for (const [group, item, type] of [
    ['Text', 'Headline', 'text'],
    ['Text', 'Body text', 'text'],
    ['Text', 'Legal line', 'text'],
    ['Button', 'Pill', 'cta'],
    ['Button', 'Pill outline', 'cta'],
    ['Button', 'Rounded', 'cta'],
    ['Button', 'Square', 'cta'],
    ['Button', 'Ghost', 'cta'],
    ['Badge', 'Circle', 'badge'],
    ['Badge', 'Burst', 'badge'],
    ['Badge', 'Ribbon', 'badge'],
    ['Badge', 'Pill', 'badge'],
    ['Shape', 'Rectangle', 'shape'],
    ['Shape', 'Ellipse', 'shape'],
    ['Shape', 'Diagonal panel', 'shape'],
    ['Shape', 'Divider', 'shape'],
    ['Logo', 'Primary logo', 'logo']
  ]) {
    await addFromMenu(group, item, type)
  }
  await shot('a-after-add')

  // "Background colour" and "Gradient" change the fill of the creative's own background layer (one undo step each); only a creative with none gets a layer
  const was = await serverDoc()
  const bg0 = was.layers.find((l) => l.slot === 'background')
  const pickBackdrop = async (item) => {
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    await page
      .getByRole('group', { name: 'Background and gradient', exact: true })
      .getByRole('menuitem', { name: item, exact: true })
      .click()
    await waitSaved()
    return (await serverDoc()).layers.find((l) => l.slot === 'background')
  }
  const selectedIsBackground = async () =>
    (await page.locator('.ed-insp-head h2').textContent()) === 'Background' &&
    (await page.locator('.ed-layer-list .ed-row[data-selected]').count()) === 1 &&
    ((await page.locator('.ed-layer-list .ed-row[data-selected] .ed-row-name').textContent()) ?? '').trim() ===
      'Background'
  let bg1 = await pickBackdrop('Gradient')
  check(
    'Add > Gradient: no second full-size layer is added',
    (await countLayers()) === was.layers.length,
    was.layers.length + ' to ' + (await countLayers())
  )
  check(
    'Add > Gradient: the background layer now has the gradient and is still the bottom layer',
    bg1.fill?.type === 'linear' && bg1.fill.stops.length >= 2 && (await serverDoc()).layers[0].id === bg1.id,
    JSON.stringify(bg1.fill).slice(0, 80)
  )
  check('Add > Gradient: the background layer is selected, in the panel and in its row', await selectedIsBackground())
  check(
    'Add > Gradient where the background shows: no sentence about it being behind the picture',
    (await page.locator('.toast', { hasText: 'behind the picture' }).count()) === 0
  )
  await shot('a-backdrop-gradient')
  bg1 = await pickBackdrop('Background colour')
  check(
    'Add > Background colour: the background layer now has the paper colour, and still no layer is added',
    bg1.fill?.type === 'solid' && bg1.fill.color === 'brand:surface' && (await countLayers()) === was.layers.length,
    JSON.stringify(bg1.fill)
  )
  check('Add > Background colour: the background layer is selected', await selectedIsBackground())
  await shot('a-backdrop-colour')
  await page.getByRole('button', { name: 'Add', exact: true }).click()
  await page
    .getByRole('group', { name: 'Background and gradient', exact: true })
    .getByRole('menuitem', { name: 'Background colour', exact: true })
    .click()
  await page
    .locator('.toast', { hasText: 'already' })
    .waitFor({ timeout: 5000 })
    .catch(() => undefined)
  check(
    'Add > Background colour when the background already has it: the studio says so and nothing is changed or made',
    (await page.locator('.toast', { hasText: 'The background already has this fill.' }).count()) === 1 &&
      (await countLayers()) === was.layers.length &&
      (await selectedIsBackground())
  )
  await page.keyboard.press('Control+z')
  await page.keyboard.press('Control+z')
  await waitSaved()
  const back = (await serverDoc()).layers.find((l) => l.slot === 'background')
  check(
    'Add > Gradient and Background colour: two undos put the first fill back (one step each)',
    JSON.stringify(back.fill) === JSON.stringify(bg0.fill) && (await countLayers()) === was.layers.length
  )
  {
    // a creative whose picture and colour panel cover the whole artboard (Diagonal): the change is made, and the person is told it is behind the picture
    const seaUrl = L.BASE + '/api/campaigns/summer-refresh/documents/sea-salt-dark-chocolate/social-square/en'
    const sea = await L.cleanStart([], seaUrl)
    check(
      '(set-up) the Sea Salt Dark Chocolate square creative starts from its template',
      sea.ok,
      'status ' + sea.status
    )
    await page.goto(L.BASE + '/campaigns/summer-refresh/editor/sea-salt-dark-chocolate/social-square/en')
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
    const seaBefore = (await api('GET', seaUrl)).json.document
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    await page
      .getByRole('group', { name: 'Background and gradient', exact: true })
      .getByRole('menuitem', { name: 'Gradient', exact: true })
      .click()
    await waitSaved()
    const seaAfter = (await api('GET', seaUrl)).json.document
    check(
      'Add > Gradient on a Diagonal creative changes the background fill and adds no layer',
      seaAfter.layers.length === seaBefore.layers.length &&
        seaAfter.layers.find((l) => l.slot === 'background')?.fill?.type === 'linear',
      String(seaAfter.layers.length)
    )
    check(
      'and says so: "Background changed behind the picture."',
      (await page.locator('.toast', { hasText: 'Background changed behind the picture.' }).count()) === 1,
      (await page.locator('.toast').allTextContents()).join(' | ')
    )
    await shot('a-backdrop-behind-picture')
    await page.keyboard.press('Control+z')
    await waitSaved()
    await L.cleanStart([], seaUrl)
    await page.goto(L.editorUrl)
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
    check('(tear-down) the first creative is open again', (await countLayers()) === was.layers.length)
  }
  {
    // the row of the layer just added is brought into view, also when the list is long and scrolled the other way
    await page.setViewportSize({ width: 1440, height: 520 })
    await page.waitForTimeout(300)
    const list = page.locator('.ed-layer-list')
    await list.evaluate((e) => {
      e.scrollTop = e.scrollHeight
    })
    check(
      '(set-up) in a short window the layers list scrolls, and is scrolled to its foot',
      await list.evaluate((e) => e.scrollHeight > e.clientHeight + 20 && e.scrollTop > 0)
    )
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    await page
      .getByRole('group', { name: 'Shape', exact: true })
      .getByRole('menuitem', { name: 'Rectangle', exact: true })
      .click()
    await waitSaved()
    check(
      'a layer added while the list is scrolled to its foot has its row selected and in view',
      await page.locator('.ed-layer-list .ed-row[data-selected]').evaluate((row) => {
        const r = row.getBoundingClientRect()
        const l = row.parentElement.getBoundingClientRect()
        return r.top >= l.top - 1 && r.bottom <= l.bottom + 1
      })
    )
    await page.keyboard.press('Control+z')
    await waitSaved()
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.waitForTimeout(300)
    check('(tear-down) the added rectangle is undone', (await countLayers()) === was.layers.length)
  }
  {
    // a creative with no background layer: the entry adds one, directly above whatever covers the artboard
    await page.locator('.ed-layer-list .ed-row', { hasText: 'Background' }).first().click()
    await page.keyboard.press('Delete')
    await waitSaved()
    const none = await serverDoc()
    check(
      '(set-up) the background layer is deleted for the next check',
      !none.layers.some((l) => l.slot === 'background')
    )
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    await page
      .getByRole('group', { name: 'Background and gradient', exact: true })
      .getByRole('menuitem', { name: 'Gradient', exact: true })
      .click()
    await waitSaved()
    const withNew = await serverDoc()
    const made = withNew.layers.filter((l) => !none.layers.some((x) => x.id === l.id))
    check(
      'Add > Gradient on a creative with no background layer adds one full-size gradient layer',
      made.length === 1 &&
        made[0].type === 'shape' &&
        made[0].fill?.type === 'linear' &&
        made[0].width >= withNew.artboard.width - 1,
      made.map((l) => l.name).join(',')
    )
    await page.keyboard.press('Control+z')
    await page.keyboard.press('Control+z')
    await waitSaved()
    check(
      '(tear-down) two undos bring the background back',
      (await serverDoc()).layers.some((l) => l.slot === 'background') && (await countLayers()) === base
    )
  }

  // the text tool: click, then click on the canvas
  const bg = await L.rectOf(page, 'background')
  let before = (await serverDoc()).layers.map((l) => l.id)
  await page.keyboard.press('t')
  check(
    'T selects the text tool',
    (await page.getByRole('button', { name: 'Text', exact: true }).getAttribute('aria-pressed')) === 'true'
  )
  await page.mouse.click(bg.x + bg.w * 0.3, bg.y + bg.h * 0.3)
  await waitSaved()
  let fresh = (await serverDoc()).layers.filter((l) => !before.includes(l.id))
  check(
    'a click with the text tool places a text layer there',
    fresh.length === 1 && fresh[0].type === 'text',
    fresh.map((l) => l.type).join(',')
  )
  if (fresh[0]) {
    const zoom = bg.w / (await serverDoc()).artboard.width
    const l = fresh[0]
    check(
      'the text sits where it was clicked',
      near(l.x + l.width / 2, (bg.w * 0.3) / zoom, 60),
      'x centre ' + Math.round(l.x + l.width / 2) + ' vs ' + Math.round((bg.w * 0.3) / zoom)
    )
    check(
      'the tool returns to select and the text content is focused for typing',
      (await page.getByRole('button', { name: 'Select', exact: true }).getAttribute('aria-pressed')) === 'true' &&
        (await page.evaluate(() => document.activeElement?.hasAttribute('data-content-field')))
    )
  }
  await page.evaluate(() => document.activeElement?.blur()) // the new text takes the typing focus; undo is the editor's
  await page.keyboard.press('Control+z')
  await waitSaved()
  check('one undo removes the placed text', (await serverDoc()).layers.length === before.length)
  // rectangle by dragging
  before = (await serverDoc()).layers.map((l) => l.id)
  await page.keyboard.press('r')
  await L.drag(page, { x: bg.x + bg.w * 0.2, y: bg.y + bg.h * 0.2 }, { x: bg.x + bg.w * 0.5, y: bg.y + bg.h * 0.4 }, 8)
  await waitSaved()
  fresh = (await serverDoc()).layers.filter((l) => !before.includes(l.id))
  const zoom2 = bg.w / (await serverDoc()).artboard.width
  check(
    'dragging with the rectangle tool places a shape of that size',
    fresh.length === 1 &&
      fresh[0].type === 'shape' &&
      near(fresh[0].width, (bg.w * 0.3) / zoom2, 8) &&
      near(fresh[0].height, (bg.h * 0.2) / zoom2, 8),
    fresh[0] ? 'size ' + Math.round(fresh[0].width) + ' x ' + Math.round(fresh[0].height) : 'none'
  )
  await page.keyboard.press('Control+z')
  await waitSaved()
  // ellipse by click
  before = (await serverDoc()).layers.map((l) => l.id)
  await page.keyboard.press('o')
  await page.mouse.click(bg.x + bg.w * 0.6, bg.y + bg.h * 0.6)
  await waitSaved()
  fresh = (await serverDoc()).layers.filter((l) => !before.includes(l.id))
  check(
    'a click with the ellipse tool places an ellipse',
    fresh.length === 1 && fresh[0].type === 'shape' && fresh[0].shape === 'ellipse',
    fresh[0] ? fresh[0].shape : 'none'
  )
  await page.keyboard.press('Control+z')
  await waitSaved()
  await page.keyboard.press('Escape')
  await page.keyboard.press('v')

  // image from the library: the picker opens (key I and the menu), pick the first asset
  await page.keyboard.press('i')
  const dlg = page.getByRole('dialog')
  await dlg.waitFor({ timeout: 5000 })
  check('I opens the picture library', await dlg.isVisible())
  await shot('a-picker')
  console.log('     (library dialog text: ' + (await dlg.innerText()).replace(/\s+/g, ' ').slice(0, 160) + ')')
  const idsBefore = (await serverDoc()).layers.map((l) => l.id)
  await dlg.getByRole('option').first().click()
  await waitSaved()
  const imgDoc = await serverDoc()
  const newImg = imgDoc.layers.filter((l) => !idsBefore.includes(l.id))
  check(
    'picking a picture from the library adds one image layer',
    newImg.length === 1 && newImg[0].type === 'image',
    newImg.map((l) => l.type).join(',')
  )
  if (newImg[0]) {
    const l = newImg[0]
    check(
      'the new image is a free copy, inside the artboard, centred',
      l.slot == null &&
        l.link == null &&
        l.overrides.length === 0 &&
        l.x >= 0 &&
        l.y >= 0 &&
        l.x + l.width <= imgDoc.artboard.width + 0.5 &&
        near(l.x + l.width / 2, imgDoc.artboard.width / 2, 2) &&
        near(l.y + l.height / 2, imgDoc.artboard.height / 2, 2),
      'box ' + [l.x, l.y, l.width, l.height].map(Math.round).join(',')
    )
    await shot('a-image-added')
  }
  await page.keyboard.press('Control+z')
  await waitSaved()
  check('one undo removes the added image', (await serverDoc()).layers.length === idsBefore.length)
  // C crops the selected picture
  await pick('product')
  await page.keyboard.press('c')
  await page.waitForTimeout(400)
  const cropping = (await page.locator('.ed-crop').count()) > 0
  console.log(
    '     (C on the product picture: crop mode ' +
      (cropping
        ? 'entered'
        : 'not entered (the product is a cut-out, not a cover-fit picture, or Seat B has other rules)') +
      ')'
  )
  await page.keyboard.press('Escape')
  await page.keyboard.press('Escape')

  // ---------------------------------------------------------------- shortcuts sheet
  await page.getByRole('button', { name: 'Keyboard shortcuts' }).click()
  const sheet = page.getByRole('dialog', { name: 'Keyboard shortcuts' })
  await sheet.waitFor({ timeout: 4000 })
  check('the toolbar button opens the keyboard shortcuts sheet', await sheet.isVisible())
  await page.screenshot({ path: L.SHOTS + '/l7a-keys.png' })
  await page.keyboard.press('Escape')
  await page.waitForTimeout(200)
  check('Escape closes the sheet', !(await sheet.isVisible()))
  await page.keyboard.press('Shift+?')
  check('? opens the sheet', await sheet.isVisible())
  await page.keyboard.press('Escape')

  // ---------------------------------------------------------------- Fit
  await page.keyboard.press('Control+0')
  await page.waitForTimeout(300)
  const stage = await page.locator('.ed-stage').boundingBox()
  const ab = await L.rectOf(page, 'background')
  const mx = Math.min(ab.x - stage.x, stage.x + stage.width - (ab.x + ab.w))
  const my = Math.min(ab.y - stage.y, stage.y + stage.height - (ab.y + ab.h))
  check(
    'Fit leaves a margin of about 32 px on the tight side',
    near(Math.min(mx, my), 32, 3),
    'margins ' + Math.round(mx) + ' and ' + Math.round(my)
  )
  const names = await page
    .locator('.ed-row .ed-row-name')
    .evaluateAll((els) => els.map((e) => ({ t: e.textContent, clipped: e.scrollWidth > e.clientWidth + 1 })))
  check(
    'no layer name in the layers panel is cut short',
    names.every((n) => !n.clipped),
    names
      .filter((n) => n.clipped)
      .map((n) => n.t)
      .join(', ')
  )
  mark('tools')

  // ---------------------------------------------------------------- the weight of the brand faces, on both campaigns
  const fontList = await (await fetch(L.BASE + '/api/fonts')).json()
  const allFamilies = fontList.fonts ?? fontList
  const SECOND = { campaign: 'summer-refresh', creative: 'citrus-sparkling-water/social-square/en' }
  const shownFor = (wanted, weights) =>
    weights.reduce(
      (best, w) =>
        Math.abs(w - wanted) < Math.abs(best - wanted) || (Math.abs(w - wanted) === Math.abs(best - wanted) && w > best)
          ? w
          : best,
      weights[0]
    )
  for (const target of [{ campaign: L.CAMPAIGN, creative: L.CREATIVE }, SECOND]) {
    const url = L.BASE + '/api/campaigns/' + target.campaign + '/documents/' + target.creative
    const editor = L.BASE + '/campaigns/' + target.campaign + '/editor/' + target.creative
    const tag = target.campaign + ': '
    const start = await L.cleanStart([], url)
    check(tag + 'the creative starts clean', start.ok)
    const brandView = (
      await api(
        'GET',
        L.BASE + '/api/brands/' + (await api('GET', L.BASE + '/api/campaigns/' + target.campaign)).json.campaign.brandId
      )
    ).json
    const display = allFamilies.find((f) => f.family === brandView.display.family)
    const body = allFamilies.find((f) => f.family === brandView.text.family)
    check(
      tag + 'the brand kit names allFamilies the studio has',
      !!display && !!body,
      brandView.display.family + ' / ' + brandView.text.family
    )
    // put one more look into the document through the API: an eyebrow at 600, which sits between two weights of the family
    const doc0 = start.doc
    const edited = JSON.parse(JSON.stringify(doc0))
    edited.layers.find((l) => l.id === 'eyebrow').font.weight = 600
    // Round 2: the seeded subheadline weight is no longer one the body family lacks (the repaired server's templates
    // changed), so the script puts such a weight there itself: the first of these the family does not have.
    const lacking = [500, 300, 400, 600, 800, 200, 100, 900].find((w) => !body.weights.includes(w))
    edited.layers.find((l) => l.id === 'subheadline').font.weight = lacking
    check(
      tag + 'a weight between two of the family weights, and one the body family lacks, are stored (setup)',
      (await api('PUT', url, { baseRevision: doc0.revision, document: edited })).status === 200
    )
    await L.openEditor(page, editor)
    const optionsNow = woffered
    const stored = async (id) => (await (await api('GET', url)).json.document.layers.find((l) => l.id === id)).font
    const revision0 = (await api('GET', url)).json.document.revision

    await pick('headline')
    check(
      tag + 'the headline (brand headline font) offers the weights of ' + display.family,
      JSON.stringify(await optionsNow()) === JSON.stringify(display.weights),
      (await optionsNow()).join(',')
    )
    check(
      tag + 'the headline shows its own weight, ' + doc0.layers.find((l) => l.id === 'headline').font.weight,
      (await wshown()) === doc0.layers.find((l) => l.id === 'headline').font.weight
    )
    check(
      tag + 'no "one weight" hint for a family with several',
      (await page.getByText('has one weight').count()) === 0
    )
    await shot('a-brandweight-' + target.campaign)
    await page.screenshot({ path: L.SHOTS + '/l7c-weight-' + target.campaign + '.png' })

    await pick('subheadline')
    const subStored = lacking
    const overridesBefore = JSON.stringify(
      (await api('GET', url)).json.document.layers.find((l) => l.id === 'subheadline').overrides
    )
    const expectSub = shownFor(subStored, body.weights)
    check(
      tag + 'a weight the family lacks (' + subStored + ') shows the nearest the family has (' + expectSub + ')',
      (await wshown()) === expectSub && !body.weights.includes(subStored),
      'shows ' + (await wshown())
    )
    await L.quiet(page, 1500)
    const subAfter = await stored('subheadline')
    check(
      tag + 'showing it writes nothing: still ' + subStored + ', no new revision, no new override',
      subAfter.weight === subStored &&
        (await api('GET', url)).json.document.revision === revision0 &&
        JSON.stringify((await api('GET', url)).json.document.layers.find((l) => l.id === 'subheadline').overrides) ===
          overridesBefore
    )

    await pick('eyebrow')
    check(
      tag + 'a weight halfway between two (600) shows the heavier (' + shownFor(600, body.weights) + ')',
      (await wshown()) === shownFor(600, body.weights) && shownFor(600, body.weights) === 700,
      'shows ' + (await wshown())
    )
    check(tag + 'it is still 600 on the server', (await stored('eyebrow')).weight === 600)

    await pick('subheadline')
    const choose = body.weights.find((w) => w !== expectSub)
    await wchoose(choose)
    await waitSaved()
    const afterChoice = await (await api('GET', url)).json.document.layers.find((l) => l.id === 'subheadline')
    check(
      tag + 'choosing a weight writes it (' + choose + ') as an override of the font',
      afterChoice.font.weight === choose &&
        afterChoice.overrides.includes('font') &&
        afterChoice.font.family === 'brand:text',
      JSON.stringify(afterChoice.font)
    )
    await L.quiet(page)
    await page.reload()
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
    await pick('subheadline')
    check(tag + 'after a reload the control shows the chosen weight', (await wshown()) === choose)

    // the same on a CTA and a badge (both use the brand headline font here)
    await pick('cta')
    const ctaFont = await stored('cta')
    const ctaFamily = allFamilies.find(
      (f) => f.family === brandView[ctaFont.family === 'brand:text' ? 'text' : 'display'].family
    )
    check(
      tag + 'the CTA offers the weights of its brand family too',
      JSON.stringify(await optionsNow()) === JSON.stringify(ctaFamily.weights),
      (await optionsNow()).join(',')
    )
    await L.quiet(page)
    const back = await L.cleanStart([], url)
    check(tag + 'left as it was found', back.ok)
  }
  // new text on Larkwell's dark teal reads: it takes the brand's "on primary" colour, not the dark ink the kit also has
  {
    const url = L.BASE + '/api/campaigns/' + SECOND.campaign + '/documents/' + SECOND.creative
    await L.cleanStart([], url)
    await L.openEditor(page, L.BASE + '/campaigns/' + SECOND.campaign + '/editor/' + SECOND.creative)
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    await page.getByRole('menuitem', { name: 'Body text' }).click()
    await waitSaved()
    const added = (await (await api('GET', url)).json.document.layers).find((l) => l.id === 'body')
    check(
      'new body text on the dark teal panel takes the brand "on primary" colour',
      added?.color === 'brand:onPrimary',
      String(added?.color)
    )
    await L.quiet(page)
    // a layer the person adds is a free copy, so a rebuild keeps it: it is taken out again by hand
    const now = (await api('GET', url)).json.document
    const gone = await api('PUT', url, {
      baseRevision: now.revision,
      document: { ...now, layers: now.layers.filter((l) => l.id !== 'body') }
    })
    check(
      '(teardown) the layer added for the check is removed again',
      gone.status === 200 && !(await api('GET', url)).json.document.layers.some((l) => l.id === 'body')
    )
    check('(teardown) the Larkwell creative is back to its template', (await L.cleanStart([], url)).ok)
  }
  // a family with one weight says so and offers no choice: the studio's list is answered with such a family
  await page.route('**/api/fonts', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify([{ family: 'Outfit', weights: [700], source: 'bundled' }])
    })
  )
  await L.openEditor(page)
  await pick('headline')
  check(
    'a brand family with one weight offers no weight control and no sentence about it',
    (await page.getByLabel('Font weight', { exact: true }).count()) === 0 &&
      !(await page.locator('.ed-inspector').innerText()).includes('one weight')
  )
  await page.screenshot({ path: L.SHOTS + '/l7c-weight-hint.png' })
  await page.unroute('**/api/fonts')
  await L.quiet(page)
} catch (e) {
  check('the script ran to the end', false, String(e && e.stack ? e.stack : e).slice(0, 600))
  await page.screenshot({ path: L.SHOTS + '/l7a-failure.png' }).catch(() => {})
}
await L.quiet(page).catch(() => undefined)
const code = await L.finish(pageErrors)
await browser.close()
process.exit(code)
