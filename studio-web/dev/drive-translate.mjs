/*
 * Drives "Write in <language> with Gemini" in a real browser.
 *
 *   BASE=http://127.0.0.1:7205 SHOTS=<folder> node dev/drive-translate.mjs
 *
 * Part 1 runs against a studio started with no Gemini key and only reads: it opens the seeded campaign's Spanish copy and checks that the action is
 * disabled and says why. Part 2 is a LOOK at the other states only: it makes a copy of the seeded campaign, answers the providers list and the
 * translation call itself (stubbed in the browser, no provider is called, nothing here proves the server side), looks at the written and marked
 * states, and deletes the copy.
 */
import { BASE, SHOTS, api, check, finish, openBrowser } from './drive-lib.mjs'

const { browser, page, pageErrors } = await openBrowser({ allow: [400, 409, 502] })
const shot = (name) => page.screenshot({ path: SHOTS + '/translate-' + name + '.png' })
const settle = (ms = 600) => page.waitForTimeout(ms)
const made = []

async function openSpanish(id) {
  await page.goto(BASE + '/campaigns/' + id)
  await page.waitForSelector('.cp-brief .bf')
  await page.waitForLoadState('networkidle', { timeout: 5000 }).catch(() => {})
  await page.locator('.bf-copy .seg button', { hasText: /Spanish/ }).click()
  await settle()
  await page.waitForSelector('.tr')
}

try {
  // ---------------------------------------------------------------- no key: the action is disabled and says why
  await openSpanish('summer-refresh')
  const button = page.locator('.tr .btn', { hasText: /Write in Spanish/ })
  check('the action is named for the language', (await button.count()) === 1, await page.locator('.tr').innerText())
  check('with no key the action is disabled', await button.isDisabled())
  const why = (await page.locator('.tr-why').innerText()).replace(/\s+/g, ' ')
  check(
    'it says why: "Needs a Gemini key" and the studio\'s own note',
    /Needs a Gemini key/.test(why) && /GEMINI_API_KEY/.test(why),
    why
  )
  const described = await button.getAttribute('aria-describedby')
  check(
    'the reason is tied to the button for a screen reader',
    !!described && (await page.locator('.tr-why').getAttribute('id')) === described,
    String(described)
  )
  check('nothing is marked as written', (await page.locator('.tr-check').count()) === 0)
  await page.locator('.bf-copy').scrollIntoViewIfNeeded()
  await shot('keyless')

  // ---------------------------------------------------------------- the other states, looked at with the replies stubbed in the browser
  const dup = await api('POST', BASE + '/api/campaigns/summer-refresh/duplicate', {
    id: 'translate-drive-copy',
    name: 'Translate drive copy'
  })
  check(
    'a copy of the seeded campaign is made for the look',
    dup.status === 200 || dup.status === 201,
    String(dup.status)
  )
  made.push('translate-drive-copy')
  await page.route('**/api/providers', async (route) => {
    const real = await route.fetch()
    const body = await real.json()
    const list = Array.isArray(body) ? body : body.providers
    for (const p of list)
      if (p.id === 'gemini') Object.assign(p, { available: true, note: 'Ready.', layoutModel: 'gemini-test-model' })
    await route.fulfill({ response: real, json: body })
  })
  await page.route('**/api/translations', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      json: {
        locale: 'es-MX',
        provider: 'gemini',
        model: 'gemini-test-model',
        elapsedMs: 3200,
        fields: {
          headline: { lines: ['Dale un toque dorado a tus mananas'] },
          cta: { lines: ['Busca tu tienda'] },
          legal: { lines: [], problem: 'It had 130 characters, and the limit is 120.' }
        },
        usage: { inputTokens: 420, outputTokens: 80 }
      }
    })
  })
  await openSpanish('translate-drive-copy')
  const ready = page.locator('.tr .btn', { hasText: /Write in Spanish/ })
  check(
    'with a key the action is enabled and the reason is gone',
    (await ready.isEnabled()) && (await page.locator('.tr-why').count()) === 0
  )
  await shot('ready')
  await ready.click()
  // the Spanish of the seeded campaign holds words, so writing again asks first
  await page.getByRole('button', { name: 'Replace with Gemini' }).click()
  await page.waitForSelector('.tr-done')
  await settle(400)
  const done = (await page.locator('.tr-done').innerText()).replace(/\s+/g, ' ')
  check(
    'it says what happened, as measured',
    /Gemini wrote 2 lines in 3\.2 s/.test(done) && /420 tokens in, 80 out/.test(done),
    done
  )
  check(
    'the written fields are marked "Written by Gemini, not yet checked"',
    /Written by Gemini, not yet checked/.test(await page.locator('.tr-check').innerText()) &&
      (await page.locator('.field-written').count()) >= 2
  )
  check(
    'a field that failed is left empty with its reason',
    /Left empty\. It had 130 characters/.test(await page.locator('.bf-copy').innerText())
  )
  await page.locator('.bf-copy').scrollIntoViewIfNeeded()
  await shot('written')
  await page.locator('#bf-button').fill('Encuentra tu tienda')
  await settle(300)
  const afterEdit = await page.locator('.tr-check').innerText()
  check(
    'editing a field takes the mark off that field only',
    /Headline/.test(afterEdit) && !/Button text/.test(afterEdit),
    afterEdit.replace(/\s+/g, ' ')
  )
  await page.getByRole('button', { name: 'Mark as checked' }).click()
  await settle(300)
  check(
    '"Mark as checked" clears the mark',
    (await page.locator('.tr-check').count()) === 0 && (await page.locator('.field-written').count()) === 0
  )
  await shot('confirmed')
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
    await shot('failure')
  } catch {
    /* the page is gone */
  }
} finally {
  await page.unroute('**/api/providers').catch(() => {})
  await page.unroute('**/api/translations').catch(() => {})
  for (const id of made) await api('DELETE', BASE + '/api/campaigns/' + id)
  await browser.close()
}
process.exit(await finish(pageErrors))
