/*
 * Drives the keyboard focus of the model lists in the Settings dialog, in a real browser. A list of models is asked for when a
 * model's menu opens, and the menu's last row ("Asking ... for its models") is replaced when the answer arrives: the focus must
 * stay in the menu then, so that the arrow keys keep working and Escape closes the menu, not the dialog with its unsaved choices.
 * It needs only the built app (vite preview): every /api call is answered here, nothing is sent to a studio or a provider,
 * and nothing is written anywhere.
 *
 *   BASE=http://127.0.0.1:4186 node dev/drive-models.mjs
 *
 * Every key it presses and what it expects is in the check names. Environment: BASE, CHROME_PATH (see drive-lib.mjs).
 */
import { BASE, check, launchBrowser, results } from './drive-lib.mjs'

const SETTING = 'GEMINI_LAYOUT_MODEL'
const entry = (over) => ({ source: 'none', editable: true, listable: false, effective: over.default, ...over })
const MODELS = {
  settings: [
    entry({ setting: 'LAYOUT_PROVIDER', choices: ['gemini', 'openai'], default: 'gemini' }),
    entry({ setting: 'GEMINI_LAYOUT_LOOK', choices: ['on', 'record', 'off'], default: 'on' }),
    entry({
      setting: SETTING,
      provider: 'gemini',
      default: 'model-default',
      value: 'model-in-use',
      effective: 'model-in-use',
      source: 'file',
      listable: true
    }),
    entry({
      setting: 'GEMINI_LAYOUT_THINKING',
      provider: 'gemini',
      choices: ['low', 'medium', 'high'],
      default: 'medium'
    }),
    entry({ setting: 'GEMINI_IMAGE_MODEL', provider: 'gemini', default: 'image-default' }),
    entry({ setting: 'OPENAI_LAYOUT_MODEL', provider: 'openai', default: 'openai-default' }),
    entry({
      setting: 'OPENAI_LAYOUT_THINKING',
      provider: 'openai',
      choices: ['low', 'medium', 'high'],
      default: 'medium'
    }),
    entry({ setting: 'OPENAI_IMAGE_MODEL', provider: 'openai', default: 'openai-image-default' })
  ]
}
const KEYS = {
  keys: ['gemini', 'openai', 'photoroom'].map((provider) => ({
    provider,
    name: provider,
    setting: provider.toUpperCase() + '_API_KEY',
    configured: false,
    usable: false,
    source: 'none',
    editable: true,
    lockedReason: null,
    fileAlsoHolds: false,
    version: 0
  }))
}
const json = (route, status, body) =>
  route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })

const browser = await launchBrowser()
const pageErrors = []

/** The studio's answers to a request for models: the list arrives after delayMs, as listed names or as a refusal. */
async function open(answer, delayMs = 1500) {
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  await ctx.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const method = route.request().method()
    if (url.pathname === '/api/settings/keys' && method === 'GET') return json(route, 200, KEYS)
    if (url.pathname === '/api/settings/models' && method === 'GET') return json(route, 200, MODELS)
    if (url.pathname === '/api/settings/models/choices' && method === 'POST') {
      await new Promise((resolve) => setTimeout(resolve, delayMs))
      return answer(route)
    }
    return json(route, 404, { error: { code: 'not_found', message: 'There is no studio in this drive.' } })
  })
  const page = await ctx.newPage()
  page.on('pageerror', (e) => pageErrors.push('pageerror: ' + e.message))
  page.on(
    'console',
    (m) => m.type() === 'error' && !/status of (404|409)/.test(m.text()) && pageErrors.push('console: ' + m.text())
  )
  await page.goto(BASE + '/campaigns', { waitUntil: 'networkidle' })
  await page.getByRole('button', { name: 'Settings' }).first().click()
  const dialog = page.locator('dialog[open]')
  await dialog.waitFor()
  const trigger = dialog.locator('.model-row[data-setting="' + SETTING + '"] button[aria-haspopup="menu"]')
  await trigger.waitFor()
  // The dialog's other parts are still being read: a menu opened while the page moves under it is closed by the scroll rule.
  await page.waitForLoadState('networkidle')
  await trigger.scrollIntoViewIfNeeded()
  await page.waitForTimeout(600)
  return { ctx, page, dialog, trigger }
}

/** What has the focus: its role, its label and whether it is inside the menu. */
const focused = (page) =>
  page.evaluate(() => {
    const el = document.activeElement
    return {
      role: el?.getAttribute('role') ?? null,
      label: el?.querySelector('.mm-label')?.textContent ?? null,
      inMenu: el?.closest('[role="menu"]') != null
    }
  })

const listed = (route) =>
  json(route, 200, {
    setting: SETTING,
    provider: 'gemini',
    outcome: 'listed',
    models: ['model-a', 'model-b', 'model-default']
  })
const refused = (route) =>
  json(route, 409, { error: { code: 'provider_unavailable', message: 'Gemini cannot be asked for its models now.' } })

const folding = (route) =>
  json(route, 200, {
    setting: SETTING,
    provider: 'gemini',
    outcome: 'listed',
    models: ['model-a', 'model-b', 'model-default', 'model-tts', 'model-whisper', 'model-image']
  })

/** The labels of the rows of the open menu, in order. */
const rowLabels = (menu) => menu.locator('[role^="menuitem"] .mm-label').allTextContents()

try {
  {
    const { ctx, page, dialog, trigger } = await open(folding, 300)
    await trigger.focus()
    await page.keyboard.press('ArrowDown')
    const menu = page.getByRole('menu')
    await menu.waitFor()
    await menu.getByText(/Asking/).waitFor({ state: 'detached', timeout: 8000 })
    await page.keyboard.press('End')
    const short = await rowLabels(menu)
    check(
      'the short list ends with the row that shows every name',
      short.at(-1) === 'All 6 models',
      JSON.stringify(short)
    )
    await page.keyboard.press('Enter')
    const full = await rowLabels(menu)
    check(
      'pressing it keeps the menu open and shows every name',
      (await menu.isVisible()) && full.includes('model-whisper'),
      JSON.stringify(full)
    )
    const way = full.indexOf('Only the 3 that fit')
    check(
      'the full list has the way back as the first row of its names, after the default and the name in use',
      way === 2 && !full.includes('All 6 models'),
      JSON.stringify(full)
    )
    const onWay = await focused(page)
    check(
      'the focus is on the way back row',
      onWay.inMenu && onWay.label === 'Only the 3 that fit',
      JSON.stringify(onWay)
    )
    await page.keyboard.press('Enter')
    const back = await rowLabels(menu)
    check(
      'pressing it keeps the menu open and shows the short list again',
      (await menu.isVisible()) && back.join('|') === short.join('|'),
      JSON.stringify(back)
    )
    const onAll = await focused(page)
    check(
      'the focus is on the row that shows every name again',
      onAll.inMenu && onAll.label === 'All 6 models',
      JSON.stringify(onAll)
    )
    await page.keyboard.press('ArrowUp')
    const up = await focused(page)
    check('the arrow keys still move through the menu', up.inMenu && up.label !== 'All 6 models', JSON.stringify(up))
    await page.keyboard.press('Escape')
    await menu.waitFor({ state: 'detached' })
    check('Escape closes the menu and not the dialog', (await dialog.count()) === 1 && (await dialog.isVisible()))
    await ctx.close()
  }
  for (const [how, press, answer] of [
    ['listed', 'ArrowUp', listed],
    ['listed', 'End', listed],
    ['refused', 'ArrowUp', refused]
  ]) {
    const { ctx, page, dialog, trigger } = await open(answer)
    await trigger.focus()
    if (press === 'End') {
      await page.keyboard.press('ArrowDown')
      await page.getByRole('menu').waitFor()
      await page.keyboard.press('End')
    } else await page.keyboard.press(press)
    const menu = page.getByRole('menu')
    await menu.waitFor()
    const asking = (await focused(page)).label ?? ''
    check(
      press + ' on the first open puts the focus on a row of the menu while the list is being asked for (' + how + ')',
      (await focused(page)).inMenu && /Asking/.test(asking),
      JSON.stringify(await focused(page))
    )
    await menu.getByText(/Asking/).waitFor({ state: 'detached', timeout: 8000 })
    const after = await focused(page)
    check(
      'after the answer (' + how + ') the focus is still on a row of the menu',
      after.role === 'menuitemradio' && after.inMenu,
      JSON.stringify(after)
    )
    await page.keyboard.press('ArrowUp')
    const moved = await focused(page)
    check(
      'ArrowUp then moves from that row to another row of the menu',
      moved.inMenu && moved.label !== after.label,
      JSON.stringify(moved)
    )
    await page.keyboard.press('Escape')
    await menu.waitFor({ state: 'detached' })
    check(
      'Escape closes the menu and gives the focus back to its button',
      (await trigger.evaluate((el) => el === document.activeElement)) === true
    )
    check('Escape does not close the Settings dialog', (await dialog.count()) === 1 && (await dialog.isVisible()))
    await ctx.close()
  }
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    String(e?.stack ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' | ')
  )
} finally {
  await browser.close()
}
check('no console or page errors', pageErrors.length === 0, pageErrors.slice(0, 3).join(' | '))
const failed = results.filter((r) => !r).length
console.log('\n' + (results.length - failed) + ' passed, ' + failed + ' failed')
process.exit(failed === 0 ? 0 : 1)
