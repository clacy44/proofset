/*
 * The demonstration of section 18 of the specification, walked as a person would walk it, in the browser, at 1440 x 900,
 * with the placeholder provider (nothing leaves the machine and no key is used): the twelve steps one after the
 * other, a screenshot of each in the folder named by SHOTS (demo-01-open.png ... demo-12-trace.png), and at each step
 * a check of what the specification says the person sees. Every action is made through the screens; the API is used only
 * to read what must be put back and to put it back (the hero images, the pictures and the edits the walk made).
 * Where the screen and the specification disagree the check says so, with the step number. Step 12 reads docs/ARCHITECTURE.md.
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-demo.mjs
 *
 * Needs the studio with the seeded workspace and the built app on BASE (see dev/README.md). Environment: BASE, SHOTS,
 * CHROME_PATH (optional).
 */
import { existsSync, readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import {
  BASE,
  SHOTS,
  api,
  check,
  cleanStart,
  clearApprovals,
  finish,
  openBrowser,
  reviewAll,
  waitSaved,
  rectOf,
  center,
  drag
} from './drive-lib.mjs'

const here = dirname(fileURLToPath(import.meta.url))
const CAMPAIGN = 'migasol-golden-mornings'
const P1 = 'hot-cake-mix' // the product whose picture is generated and used (steps 5 and 6)
const P2 = 'maple-style-syrup' // the product the uploaded photo becomes the hero of (step 4)
// The creative edited, reviewed, approved and exported (steps 7, 10, 11) is one of the second product: the picture of
// the first is a stand-in from the placeholder provider, and a creative that uses a stand-in is To fix in review.
const KEY = P2 + '/social-square/en'
const camp = '/api/campaigns/' + CAMPAIGN
const url = (p) => BASE + p
const shotName = (n, name) => SHOTS + '/demo-' + String(n).padStart(2, '0') + '-' + name + '.png'

// ---- what must be put back: the campaign's heroes and the assets there are now
const campaign0 = (await api('GET', url(camp))).json.campaign
const brandId = campaign0.brandId
const media0 = JSON.stringify(campaign0.media ?? {})
const listAssets = async () =>
  (await api('GET', url('/api/assets?brandId=' + brandId + '&limit=100'))).json.items.map((a) => a.id)
const assets0 = await listAssets()
const exports0 = (await api('GET', url(camp + '/exports'))).json.length
check(
  'the studio is the seeded one: two campaigns, the MigaSol one with 60 creatives',
  (await api('GET', url('/api/campaigns'))).json.length >= 2 &&
    (await api('GET', url(camp + '/matrix'))).json.cells.filter((c) => c.exists).length === 60
)

const { browser, page, pageErrors, mark } = await openBrowser()
const shot = (n, name) => page.screenshot({ path: shotName(n, name) })
const text = (sel) => page.locator(sel).first().innerText()
const body = () => page.locator('body').innerText()
const until = async (fn, ms = 20000) => {
  const end = Date.now() + ms
  while (Date.now() < end) {
    if (await fn()) return true
    await page.waitForTimeout(250)
  }
  return false
}
/** A step that throws is reported as a failed check and the walk goes on, so every step has its screenshot. */
async function step(n, name, run) {
  try {
    await run()
  } catch (e) {
    check(
      'step ' + n + ' ran to its end',
      false,
      String(e?.message ?? e)
        .split('\n')
        .slice(0, 3)
        .join(' / ')
    )
  }
  await shot(n, name).catch(() => undefined)
  mark('step ' + n)
}
const renderVersions = async (selector) =>
  page
    .locator(selector)
    .evaluateAll((els) => els.map((e) => /[?&]v=(\d+)/.exec(e.getAttribute('src') ?? '')?.[1] ?? '').sort())
const mismatches = []
const mismatch = (stepN, says, screen) => {
  mismatches.push({ step: stepN, says, screen })
  console.log('MISMATCH step ' + stepN + ': the document says "' + says + '"; the screen says "' + screen + '"')
}

let candidateId
let uploadedName = ''
let matrixBefore = []
try {
  // ---------------------------------------------------------------- 1. open the application
  await step(1, 'open', async () => {
    await page.goto(url('/'))
    await page.waitForSelector('a[href="/campaigns/' + CAMPAIGN + '"]', { timeout: 20000 })
    const t = await body()
    check(
      'step 1: the Campaigns screen lists the two examples',
      t.includes('Campaigns') &&
        t.includes('Golden Mornings') &&
        t.includes('Summer Refresh') &&
        (await page.locator('a[href^="/campaigns/"]').count()) >= 2,
      t.replace(/\s+/g, ' ').slice(0, 120)
    )
  })

  // ---------------------------------------------------------------- 2. open a campaign
  await step(2, 'campaign', async () => {
    mismatch(
      2,
      'Click the MigaSol campaign',
      'the campaign is called Golden Mornings; MigaSol is its brand kit (the card shows "MigaSol" as the brand)'
    )
    await page
      .locator('a[href="/campaigns/' + CAMPAIGN + '"]')
      .first()
      .click()
    await page.waitForSelector('.cp', { timeout: 20000 })
    await page.waitForSelector('.cr-tile img', { timeout: 20000 })
    check(
      'step 2: the workspace shows the brief and, beside it, the creatives of the campaign (the matrix page is gone: the creatives are on this page)',
      (await page.locator('.cp').getByText('Creative brief').count()) > 0 &&
        (await page.locator('.cr-tile img').count()) > 0 &&
        (await page.getByRole('link', { name: 'Creative matrix' }).count()) === 0
    )
    const brief = await text('.cp')
    check(
      "step 2: the brief on the screen is the MigaSol campaign's (its brand kit and its products)",
      brief.includes('MigaSol') && brief.includes('Maple Style Syrup'),
      brief.replace(/\s+/g, ' ').slice(0, 100)
    )
  })

  // ---------------------------------------------------------------- 3. review the brief and the brand kit
  await step(3, 'brand-kit', async () => {
    const briefName = await page
      .locator('.cp')
      .getByLabel('Campaign name')
      .inputValue()
      .catch(() => '')
    check(
      'step 3: the brief can be read (the campaign name is in its field)',
      briefName === 'Golden Mornings',
      briefName
    )
    await page.getByRole('link', { name: 'Brand kits' }).first().click()
    await page.waitForSelector('button[aria-label$="switch brand kit"]', { timeout: 15000 })
    // the kits are chosen from a menu button beside the title
    await page.getByRole('button', { name: /switch brand kit$/ }).click()
    await page.getByRole('menuitemradio', { name: 'MigaSol', exact: true }).click()
    await page.waitForFunction(() => document.body.innerText.includes('Golden Mornings'), null, { timeout: 15000 })
    const t = await body()
    check(
      'step 3: the MigaSol kit opens, used by the Golden Mornings campaign',
      t.includes('MigaSol') && /Used by 1 campaign/.test(t) && t.includes('Golden Mornings'),
      t.replace(/\s+/g, ' ').slice(0, 140)
    )
    mismatch(
      3,
      'the line beside Save that says saving puts reviews out of date',
      'the line is gone: the page asks, with the numbers, only when a save would take approvals away; there is no Save until something is changed'
    )
    check(
      'step 3: there is nothing to save until something is changed (no save bar), and no fixed line about reviews',
      (await page.getByRole('group', { name: 'Unsaved changes' }).count()) === 0 &&
        (await page.getByRole('button', { name: 'Save changes' }).count()) === 0 &&
        (await page.locator('[data-testid="brand-save-note"]').count()) === 0
    )
  })

  // ---------------------------------------------------------------- 4. upload a photo and choose it as a hero
  await step(4, 'assets', async () => {
    mismatch(
      4,
      'drop a photo in',
      'the walk gives the photo to the file chooser of the drop zone (a script cannot drag a file from the desktop); the screen offers both'
    )
    await page.goto(url('/campaigns/' + CAMPAIGN + '/assets'))
    await page.waitForSelector('input[type="file"]', { state: 'attached', timeout: 15000 })
    const before = await page.locator('button[aria-label^="Select "]').count()
    await page
      .locator('input[type="file"]')
      .first()
      .setInputFiles(
        join(here, '..', '..', 'examples', 'migasol', 'assets', 'maple-style-syrup', 'generated-1x1-64f16335.jpg')
      )
    await until(async () => (await page.locator('button[aria-label^="Select "]').count()) === before + 1, 30000)
    const newest = await listAssets()
    uploadedName =
      ((await api('GET', url('/api/assets/' + newest.find((id) => !assets0.includes(id))))).json ?? {}).name ?? ''
    check(
      'step 4: the photo is in the library after it is dropped in',
      newest.length === assets0.length + 1 &&
        (await page.locator('button[aria-label="Select ' + uploadedName + '"]').count()) === 1,
      uploadedName
    )
    await page.locator('button[aria-label="Select ' + uploadedName + '"]').click()
    await page.waitForSelector('.ad-hero', { timeout: 10000 })
    await page.locator('.ad-hero select[aria-label="Product"]').selectOption(P2)
    await page.locator('.ad-hero').getByRole('button', { name: 'Use as flat picture' }).click()
    await until(async () => (await body()).includes('is now the flat picture of'), 20000)
    check(
      'step 4: it is chosen as the flat picture of the Maple Style Syrup product (the screen says so)',
      (await body()).includes(uploadedName + ' is now the flat picture of Maple Style Syrup'),
      ''
    )
  })

  // ---------------------------------------------------------------- 5. generate a picture (placeholder provider)
  // The placeholder draws a pattern, not a product, so it cannot make the product picture alone (the sheet says so): with no provider key the
  // picture the walk generates is the BACKDROP of the first product, which the placeholder can make.
  await step(5, 'generate', async () => {
    mismatch(
      5,
      'Choose ... Gemini or OpenAI ... Start',
      'no key is set, so "Made with" offers the placeholder only (Gemini and OpenAI are listed as "Not set up", as the document says for step 5); the start button is called "Generate"; the placeholder cannot make a product picture, so the walk generates the backdrop of the first product'
    )
    await page.goto(url('/campaigns/' + CAMPAIGN + '/generate'))
    await page.waitForSelector('.pb[data-product="' + P1 + '"]', { timeout: 20000 })
    await page.getByRole('button', { name: 'Change the backdrop of MigaSol Classic Pancake Mix' }).click()
    await page.waitForSelector('dialog[open] .gp-form textarea:not([disabled])', { timeout: 20000 })
    check(
      'step 5: the sheet is for the chosen product and its backdrop',
      (await text('dialog[open] .hs-title h3')).startsWith('MigaSol Classic Pancake Mix') &&
        (await text('dialog[open] .hs-title h3')).includes('Backdrop'),
      await text('dialog[open] .hs-title h3')
    )
    await page.getByRole('button', { name: /^Made with/ }).click()
    const makers = await page
      .locator('[role="menuitemradio"]')
      .evaluateAll((els) =>
        els.map(
          (e) =>
            (e.textContent ?? '').replace(/\s+/g, ' ').trim() +
            (e.getAttribute('aria-checked') === 'true' ? ' (chosen)' : '') +
            (e.getAttribute('aria-disabled') === 'true' || e.disabled ? ' (off)' : '')
        )
      )
    await page.keyboard.press('Escape')
    check(
      'step 5: a shape and a maker can be chosen (the placeholder is the one set up; the others say Not set up), and the placeholder has no count to set',
      (await page.getByRole('group', { name: 'Shape of the picture' }).getByRole('button').count()) === 3 &&
        makers.some((m) => m.startsWith('Placeholder') && m.includes('(chosen)')) &&
        makers.filter((m) => m.includes('(off)')).every((m) => m.includes('Not set up')) &&
        (await page.locator('dialog[open] .gp-stepper').count()) === 0,
      makers.join(' | ')
    )
    await page.getByRole('group', { name: 'Shape of the picture' }).getByRole('button', { name: 'Square' }).click()
    const prompt = await page.locator('.gp-form textarea').inputValue()
    check('step 5: the prompt is shown to read', prompt.length > 40, prompt.slice(0, 80))
    await page.locator('dialog[open]').getByRole('button', { name: 'Generate', exact: true }).click()
    await page.waitForSelector('.gp-cand', { timeout: 30000 })
    await until(
      async () =>
        (await page
          .locator('.gp .jp')
          .first()
          .getAttribute('data-phase')
          .catch(() => null)) === 'succeeded',
      20000
    )
    check(
      'step 5: the job finishes (the progress reads succeeded)',
      (await page.locator('.gp .jp').first().getAttribute('data-phase')) === 'succeeded'
    )
    candidateId = await page.locator('.gp-cand').first().getAttribute('data-asset')
    const card = await text('.gp-cand')
    check(
      'step 5: a candidate appears, saved at once, with its provider (Placeholder) and no timing',
      !!candidateId && card.includes('Placeholder') && !/\d\s?ms\b/.test(card),
      card.replace(/\s+/g, ' ').slice(0, 120)
    )
    check(
      'step 5: a call that went well is not listed (only a failed provider call is), so the list is empty here',
      (await page.locator('.gp-calls li').count()) === 0
    )
  })

  // ---------------------------------------------------------------- 6. use it as the backdrop of every creative of the product
  await step(6, 'accept', async () => {
    mismatch(
      6,
      'Accept a candidate and choose to use it as the hero of its product',
      'the card has no "Accept"; its button is "Use as the backdrop" (Reject is in the picture\'s menu), a stand-in asks "Use a stand-in?" first, and the notice says each creative needs its review again'
    )
    await page.goto(url('/campaigns/' + CAMPAIGN))
    await page.waitForSelector('.cr-tile img', { timeout: 20000 })
    await page.waitForTimeout(800)
    await page.locator('.cr-bar [data-tab="' + P1 + '"]').click()
    matrixBefore = await renderVersions('.cr-tile img')
    await page.goto(url('/campaigns/' + CAMPAIGN + '/generate'))
    await page.waitForSelector('.pb[data-product="' + P1 + '"]', { timeout: 20000 })
    await page.getByRole('button', { name: 'Change the backdrop of MigaSol Classic Pancake Mix' }).click()
    await page.waitForSelector('.gp-cand[data-asset="' + candidateId + '"]', { timeout: 20000 })
    await page
      .locator('.gp-cand[data-asset="' + candidateId + '"]')
      .getByRole('button', { name: 'Use as the backdrop' })
      .click()
    await page.getByRole('button', { name: 'Use anyway' }).click()
    await until(async () => (await text('.gp .notice').catch(() => '')).includes('need review again'), 20000)
    check(
      'step 6: using it says every creative of the product needs its review again',
      (await text('.gp .notice')).includes('need review again'),
      (await text('.gp .notice')).replace(/\s+/g, ' ').slice(0, 120)
    )
    await page.goto(url('/campaigns/' + CAMPAIGN))
    await page.waitForSelector('.cr-tile img', { timeout: 20000 })
    await page.waitForTimeout(1200)
    await page.locator('.cr-bar [data-tab="' + P1 + '"]').click()
    const after = await renderVersions('.cr-tile img')
    check(
      'step 6: on the campaign page every creative of the product shows the new picture (each preview was drawn again)',
      after.length > 0 &&
        after.length === matrixBefore.length &&
        after.every((v, i) => v !== '' && v !== matrixBefore[i]) &&
        (await page
          .locator('.cr-tile a.cr-open')
          .evaluateAll((els, p) => els.every((e) => e.getAttribute('href').includes('/editor/' + p + '/')), P1)),
      matrixBefore.slice(0, 3) + ' -> ' + after.slice(0, 3)
    )
  })

  // ---------------------------------------------------------------- 7. edit the headline, its position and the button
  await step(7, 'editor', async () => {
    await page.goto(url('/campaigns/' + CAMPAIGN))
    await page.waitForSelector('.cr-tile img', { timeout: 20000 })
    await page.locator('.cr-bar [data-tab="' + P2 + '"]').click()
    await page.locator('.cr-tile a.cr-open[href$="/' + KEY + '"]').click()
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    check(
      'step 7: clicking a creative on the campaign page opens the editor on it',
      page.url().includes('/editor/' + KEY),
      page.url().replace(BASE, '')
    )
    await page
      .locator('.ed-row')
      .filter({ has: page.getByText('Headline', { exact: true }) })
      .first()
      .click()
    const field = page.locator('[data-content-field]').first()
    await field.fill('Free mornings, golden')
    await page.waitForTimeout(400)
    const h0 = await rectOf(page, 'headline')
    // Sideways only: moved down, the headline would lie over the sub-line, and the review blocks copy that overlaps (copy_spacing).
    await drag(page, center(h0), { x: center(h0).x + 50, y: center(h0).y }, 8)
    const h1 = await rectOf(page, 'headline')
    check(
      'step 7: the headline words changed and the headline moved',
      (await field.inputValue()) === 'Free mornings, golden' && Math.abs(h1.x - h0.x) > 20,
      Math.round(h1.x - h0.x) + ' px, field "' + (await field.inputValue()) + '"'
    )
    await page.locator('.ed-row', { hasText: 'Button' }).first().click()
    await page.getByLabel('Button text', { exact: true }).fill('Order now')
    await waitSaved(page, 15000)
    check(
      'step 7: saving is automatic (the indicator reads Saved) and the button label is changed',
      (await page.getByLabel('Button text', { exact: true }).inputValue()) === 'Order now'
    )
  })

  // ---------------------------------------------------------------- 8. produce every creative
  await step(8, 'produce', async () => {
    await page.goto(url('/campaigns/' + CAMPAIGN))
    await page.waitForSelector('.cp', { timeout: 20000 })
    const createButtons = await page.getByRole('button', { name: /^Create (creatives|missing)$/ }).count()
    if (createButtons === 0)
      mismatch(
        8,
        'On the Campaign workspace click Create creatives',
        'the workspace has no Create creatives button while every creative exists (it appears when some are missing); production is made from the creatives pane of the campaign page, which offers it (Create creatives, Create missing) only while some creatives do not exist; here the walk has the studio take the production and the pane follows it'
      )
    mismatch(
      8,
      'Produce the campaign with the placeholder provider',
      'the production is asked of the studio by its API with the placeholder named; the campaign page shows the running job'
    )
    const taken = await api('POST', url('/api/campaigns/' + CAMPAIGN + '/produce'), { provider: 'placeholder' })
    await page.goto(url('/campaigns/' + CAMPAIGN))
    const run = page.locator('.mx-production .jp') // titled "Creating creatives" while it runs, "Creatives created" once it succeeded
    await run.waitFor({ timeout: 20000 })
    await until(
      async () => ['succeeded', 'failed', 'cancelled'].includes((await run.getAttribute('data-phase')) ?? ''),
      120000
    )
    await run.locator('.jp-outs').waitFor({ timeout: 20000 }) // the card reads the campaign again before it words the result
    await run.locator('button[aria-expanded="false"]', { hasText: 'Show steps' }).click()
    const stages = await run
      .locator('.jp-stage')
      .evaluateAll((els) =>
        els.map((e) => e.getAttribute('data-state') + ':' + (e.textContent ?? '').replace(/\s+/g, ' ').trim())
      )
    check(
      'step 8: the progress shows stage by stage and the production succeeds',
      (await run.getAttribute('data-phase')) === 'succeeded' &&
        stages.length >= 3 &&
        stages.every((s) => s.startsWith('done:')),
      stages.join(' | ').slice(0, 200)
    )
    const runText = (await run.innerText()).replace(/\s+/g, ' ')
    check(
      'step 8: it ends with 60 creatives created, none failed, no Open matrix (the creatives are on screen) and Dismiss',
      taken.status === 202 &&
        /\b60 created\b/.test(runText) &&
        !/\b[1-9]\d* failed\b/.test(runText) &&
        (await run.getByRole('button', { name: 'Open matrix' }).count()) === 0 &&
        (await run.getByRole('button', { name: 'Dismiss' }).count()) === 1,
      runText.slice(0, 200)
    )
  })

  // ---------------------------------------------------------------- 9. the creatives of the campaign
  await step(9, 'creatives', async () => {
    await page.goto(url('/campaigns/' + CAMPAIGN))
    await page.waitForSelector('.cr-tile img', { timeout: 20000 })
    // the pane shows one product in one language at a time: every product and every language is one look
    const products = await page
      .locator('.cr-bar [role="tab"]')
      .evaluateAll((els) => els.map((e) => e.getAttribute('data-tab')))
    const languages = await page
      .locator('.cr-bar .seg [data-value]')
      .evaluateAll((els) => els.map((e) => e.getAttribute('data-value')))
    let total = 0
    const states = new Set()
    let blockedOfFirst = 0
    for (const p of products) {
      await page.locator('.cr-bar [data-tab="' + p + '"]').click()
      for (const l of languages) {
        await page.locator('.cr-bar .seg [data-value="' + l + '"]').click()
        await page.waitForSelector('.cr-tile img', { timeout: 20000 })
        const here = await page.locator('.cr-tile .cr-open').count()
        total += here
        for (const w of await page
          .locator('.cr-tile .sbadge')
          .evaluateAll((els) => els.map((e) => e.textContent.trim()))) {
          states.add(w)
          if (p === P1 && w === 'To fix') blockedOfFirst += 1
        }
      }
    }
    check(
      'step 9: the pane shows every product, format and language (60 creatives)',
      products.length === 2 && languages.length === 2 && total === 60,
      products.length + ' products, ' + languages.length + ' languages, ' + total + ' creatives'
    )
    // the production checks every creative as it makes it: each has a state in words (the first product's, on its stand-in backdrop, is To fix)
    check(
      'step 9: each creative has its state in words, and the creatives on the stand-in picture are the To fix ones',
      states.size > 0 &&
        [...states].every((s) => ['To fix', 'To look at', 'Ready', 'Approved', 'Needs review'].includes(s)) &&
        blockedOfFirst > 0,
      [...states].join(',') + '; ' + blockedOfFirst + ' To fix on the first product'
    )
    await page.goto(url('/campaigns/' + CAMPAIGN + '/editor/' + KEY))
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    await page
      .locator('.ed-row')
      .filter({ has: page.getByText('Headline', { exact: true }) })
      .first()
      .click()
    check(
      'step 9: the headline edited by hand in step 7 is kept through the production',
      (await page.locator('[data-content-field]').first().inputValue()) === 'Free mornings, golden'
    )
    await page.goto(url('/campaigns/' + CAMPAIGN))
    await page.waitForSelector('.cr-tile img', { timeout: 20000 })
  })

  // ---------------------------------------------------------------- 10. review, fix, review again, approve
  await step(10, 'review', async () => {
    await page.goto(url('/campaigns/' + CAMPAIGN + '/review'))
    await page.waitForSelector('.rv-bar .seg', { timeout: 20000 })
    await page.getByRole('button', { name: 'Review all creatives' }).click()
    await page.waitForFunction(() => /Reviewed 60 creatives/.test(document.body.innerText), null, { timeout: 90000 })
    await page.waitForFunction(() => !document.body.innerText.includes('Reading the review of'), null, {
      timeout: 30000
    })
    const standIn = page.locator('.rv-row[data-key="' + P1 + '/social-square/en"]')
    await until(async () => (await standIn.getAttribute('data-state')) === 'blocked', 20000)
    check(
      "step 10: a creative of the product whose picture is the placeholder's stand-in is blocked in review",
      (await standIn.getAttribute('data-state')) === 'blocked',
      await standIn.getAttribute('data-state')
    )
    mismatch(
      10,
      'a blocking issue stops the approval; fix it, review again, then approve (for the creatives made in step 6)',
      'with the placeholder provider the product picked in step 6 can not be approved at all: its stand-in picture leaves it To fix, which editing the words does not remove; the walk approves a creative of the other product'
    )
    const row = page.locator('.rv-row[data-key="' + KEY + '"]')
    await until(async () => (await row.getAttribute('data-state')) === 'blocked', 20000)
    check(
      'step 10: the edited creative, with a prohibited word in its headline, is blocked',
      (await row.getAttribute('data-state')) === 'blocked',
      await row.getAttribute('data-state')
    )
    await row.click()
    await page.waitForSelector('.rv-detail .rv-out[data-check="legal_prohibited_word"]', { timeout: 10000 })
    await until(async () => (await text('.rv-detail')).includes('Edit Headline'), 10000)
    const detail = await text('.rv-detail')
    check(
      'step 10: each creative lists its checks, and the one that blocks it is about the Headline layer',
      detail.includes('Legal check') && detail.includes('Edit Headline'),
      detail.replace(/\s+/g, ' ').slice(0, 600)
    )
    await shot(10, 'review')
    const blockKey = await page.locator('.rv-detail').getAttribute('data-key')
    const blockMsg =
      (await api('GET', url(camp + '/documents/' + blockKey + '/review'))).json.outcomes.find(
        (o) => o.status === 'blocking'
      )?.message ?? '\u0000'
    check(
      "step 10: a creative that is To fix cannot be approved: no Approve is offered, and the studio's reason stands in the To fix list of the same panel (the foot says it cannot be approved yet and offers the fix)",
      (await page
        .locator('.rv-detail')
        .getByRole('button', { name: /^Approve/ })
        .count()) === 0 &&
        (await text('.rv-appr')).includes("Can't be approved yet") &&
        (await text('.rv-detail .rv-group[data-status="blocking"]')).includes(blockMsg) &&
        blockMsg.length > 0 &&
        (await row.getAttribute('data-state')) === 'blocked',
      (await text('.rv-detail .rv-group[data-status="blocking"]')).replace(/\s+/g, ' ').slice(0, 120)
    )
    await page.locator('.rv-appr-fixes').getByRole('button', { name: 'Edit Headline' }).click()
    await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 20000 })
    await page.locator('[data-content-field]').first().fill('Slow mornings, golden')
    await waitSaved(page, 15000)
    await page.goto(url('/campaigns/' + CAMPAIGN + '/review?creative=' + encodeURIComponent(KEY)))
    await page.waitForSelector('.rv-detail', { timeout: 20000 })
    check(
      'step 10: after the fix the review says it changed since the review',
      (await text('.rv-appr')).includes('Changed since the review.')
    )
    await page.locator('.rv-appr').getByRole('button', { name: 'Review now' }).click()
    await page.waitForFunction(
      (k) =>
        document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') !== 'outOfDate' &&
        document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') !== 'blocked',
      KEY,
      { timeout: 30000 }
    )
    await page.locator('.rv-detail').getByLabel('Note (optional)').fill('Checked in the demonstration walk.')
    await page.locator('.rv-detail').getByRole('button', { name: 'Approve', exact: true }).click()
    await page.waitForFunction(
      (k) => document.querySelector('.rv-row[data-key="' + k + '"]')?.getAttribute('data-state') === 'approved',
      KEY,
      { timeout: 20000 }
    )
    // the footer shows the time and the note once the studio's list of reviews has been read again after the approval
    await page
      .locator('.rv-detail .rv-appr-note')
      .waitFor({ timeout: 10000 })
      .catch(() => {})
    const approved = await text('.rv-detail')
    check(
      'step 10: it is approved, with the date and the note shown',
      approved.includes('Approved') && approved.includes('Checked in the demonstration walk.'),
      approved.replace(/\s+/g, ' ').slice(0, 120)
    )
  })

  // ---------------------------------------------------------------- 11. export the approved creative
  await step(11, 'export', async () => {
    await page.goto(url('/campaigns/' + CAMPAIGN + '/export'))
    await page.getByRole('radio', { name: /^Approved/ }).waitFor({ timeout: 20000 })
    await page.getByRole('radio', { name: /^Approved/ }).check()
    await page.getByRole('button', { name: 'PNG', exact: true }).click()
    await page.getByRole('button', { name: 'Export 1 creative' }).click()
    await page.waitForSelector('.ex-result', { timeout: 120000 })
    const download = page.waitForEvent('download', { timeout: 30000 })
    await page
      .locator('.ex-result')
      .getByRole('link', { name: /Download ZIP/ })
      .first()
      .click()
    const file = await download
    const stream = await file.createReadStream()
    const chunks = []
    for await (const c of stream) chunks.push(c)
    const bytes = Buffer.concat(chunks)
    check(
      'step 11: the ZIP downloads, and holds the one approved creative',
      bytes.length > 1000 && bytes.subarray(0, 2).toString() === 'PK' && bytes.includes(Buffer.from(KEY.split('/')[1])),
      file.suggestedFilename() + ' ' + bytes.length + ' bytes'
    )
  })

  // ---------------------------------------------------------------- 12. trace it
  await step(12, 'trace', async () => {
    await page.goto(url('/campaigns/' + CAMPAIGN + '/generate'))
    await page.waitForSelector('.pb[data-product="' + P1 + '"]', { timeout: 20000 })
    const docText = readFileSync(join(here, '..', '..', 'docs', 'ARCHITECTURE.md'), 'utf8')
    check(
      'step 12: docs/ARCHITECTURE.md has the trace map with the row for Gemini',
      existsSync(join(here, '..', '..', 'docs', 'ARCHITECTURE.md')) &&
        /## Trace map/.test(docText) &&
        docText.includes('Where Gemini API calls are made')
    )
    const replay = page.locator('.gn-hrow button[aria-expanded]').first()
    if ((await replay.count()) > 0) await replay.click()
    check(
      'step 12: the screen keeps the record of the run to trace (the history, each job opening to its steps)',
      (await replay.count()) > 0 && (await page.locator('.gn-replay').count()) === 1
    )
    mismatch(
      12,
      'follow the row for Gemini, or for OpenAI, down to the line that sends the request',
      'with the placeholder there is no provider line to follow; the walk shows the placeholder run in the history of the Product pictures screen'
    )
  })
} finally {
  mark('end')
  await browser.close()
  // ---- put back what the walk changed (the only direct use of the API)
  for (const [p, m0] of Object.entries(JSON.parse(media0))) {
    for (const [field, role] of [
      ['heroAssetId', 'hero'],
      ['productAssetId', 'product'],
      ['backdropAssetId', 'backdrop']
    ]) {
      const want = m0[field]
      if (!want) continue
      const now = (await api('GET', url(camp))).json.campaign.media?.[p]?.[field]
      if (now !== want)
        await api('POST', url('/api/assets/' + want + '/accept'), { campaignId: CAMPAIGN, useAs: role, forProduct: p })
    }
  }
  await cleanStart([], url(camp + '/documents/' + KEY))
  for (const id of await listAssets()) if (!assets0.includes(id)) await api('DELETE', url('/api/assets/' + id))
  await clearApprovals()
  console.log('mismatches: ' + JSON.stringify(mismatches))
  console.log('exports kept by the walk: ' + ((await api('GET', url(camp + '/exports'))).json.length - exports0))
}
check(
  '(teardown) the pictures chosen for the products and the assets are as they were found',
  JSON.stringify((await api('GET', url(camp))).json.campaign.media ?? {}) === media0 &&
    (await listAssets()).length === assets0.length
)
const real = pageErrors.filter((e) => !/net::ERR_ABORTED/.test(e)) // a request the browser cancels by moving to the next screen is not a failure
pageErrors.length = 0
pageErrors.push(...real)
process.exit(await finish(pageErrors))
