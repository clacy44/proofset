/*
 * Drives the layout of the screens that are not the editor, in a real browser against a real studio server:
 *   - the brief sidebar of a campaign: in both seeded campaigns, with one product given a very long name, a very long
 *     reference file name and a long unbroken word in its description (put in the studio's answers on the way to the page,
 *     so nothing is written to the studio), no element of any section reaches past the sidebar's content box and the
 *     sidebar does not scroll sideways, at the narrowest, the default and the widest sidebar, in two window sizes;
 *   - the sidebar's splitter: a separator with its values, dragging (over the content too, with no text selected),
 *     the keys, the double click, the remembered width and its clamping in a smaller window, and a main area that
 *     reflows without a sideways scrollbar;
 *   - the wheel: on every screen that is not the editor, the wheel scrolls the page from the left margin, the middle and
 *     the right margin alike, the scroller is the screen's own (it spans the window), and the bars above stay in place.
 *
 *   BASE=http://127.0.0.1:7070 SHOTS=<folder> node dev/drive-layout.mjs
 *
 * Nothing in the studio is changed. Environment: SHOTS, CHROME_PATH (see drive-lib.mjs).
 */
import { BASE, SEEDED, SHOTS, api, check, finish, openBrowser } from './drive-lib.mjs'

const { browser, page, pageErrors } = await openBrowser()
const shot = (name) => page.screenshot({ path: SHOTS + '/layout-' + name + '.png' })

const LONG_NAME =
  'Extra Smooth Single Origin Dark Roast Whole Bean Coffee with Chocolate and Orange Zest in a Resealable Bag'
const LONG_WORD = 'Supercalifragilisticexpialidocious'.repeat(8)
const LONG_FILE =
  'reference photo taken at the farmers market on a bright morning in late September, final version 12 (copy).jpeg'
const BRIEF_KEY = 'proofset.brief.width'

/** Gives the first product of a campaign the long name, the long word and a reference photo with a long file name. */
async function stressCampaign(campaignId) {
  const view = (await api('GET', BASE + '/api/campaigns/' + campaignId)).json
  const first = view.campaign.brief.products[0]
  const assets = (await api('GET', BASE + '/api/assets?brandId=' + view.campaign.brandId + '&limit=100')).json.items
  const asset =
    assets.find((a) => a.id === view.campaign.media?.[first.id]?.referenceAssetId) ??
    assets.find((a) => a.kind !== 'logo') ??
    assets[0]
  const stressed = JSON.parse(JSON.stringify(view))
  stressed.campaign.brief.products[0] = {
    ...first,
    name: LONG_NAME,
    description: 'A description with ' + LONG_WORD + ' in it.'
  }
  stressed.campaign.media = {
    ...(stressed.campaign.media ?? {}),
    [first.id]: { ...(stressed.campaign.media?.[first.id] ?? {}), referenceAssetId: asset.id }
  }
  const renamed = { ...asset, name: LONG_FILE }
  const json = (body) => ({ status: 200, contentType: 'application/json', body: JSON.stringify(body) })
  const onCampaign = (route) => (route.request().method() === 'GET' ? route.fulfill(json(stressed)) : route.fallback())
  const onAsset = (route) => (route.request().method() === 'GET' ? route.fulfill(json(renamed)) : route.fallback())
  await page.route('**/api/campaigns/' + campaignId, onCampaign)
  await page.route('**/api/assets/' + asset.id, onAsset)
  return async () => {
    await page.unroute('**/api/campaigns/' + campaignId, onCampaign)
    await page.unroute('**/api/assets/' + asset.id, onAsset)
  }
}

/** Every element of the sidebar whose right edge lies beyond the right edge of the sidebar's content box, by section. */
const reach = () =>
  page.evaluate(() => {
    const sb = document.querySelector('.cp-brief')
    const box = sb.getBoundingClientRect()
    const right = box.left + sb.clientLeft + sb.clientWidth - parseFloat(getComputedStyle(sb).paddingRight)
    const name = (el) =>
      el.tagName.toLowerCase() +
      (typeof el.className === 'string' && el.className ? '.' + el.className.trim().split(/\s+/).join('.') : '')
    const beyond = (root) =>
      [...root.querySelectorAll('*')]
        .filter((el) => el.getBoundingClientRect().width > 0 && el.getBoundingClientRect().right > right + 0.5)
        .map((el) => name(el) + ' +' + Math.round(el.getBoundingClientRect().right - right))
    // The brand kit of an existing campaign is one row with Open (not a part that opens and closes): it is still a section of the sidebar and is measured as one, in both states of the others.
    const parts = [...sb.querySelectorAll('.bf-part, .bf-brandrow')].map((p) =>
      p.classList.contains('bf-brandrow')
        ? { title: 'Brand kit', fixed: true, open: true, beyond: beyond(p) }
        : {
            title: p.querySelector('.bf-ttl')?.textContent ?? '?',
            open: p.classList.contains('is-open'),
            beyond: beyond(p)
          }
    )
    return { parts, all: beyond(sb), scrollW: sb.scrollWidth, clientW: sb.clientWidth, width: Math.round(box.width) }
  })

const separator = () => page.getByRole('separator', { name: 'Resize the brief' })
const sidebarWidth = () =>
  page.evaluate(() => Math.round(document.querySelector('.cp-brief').getBoundingClientRect().width))
const stored = () => page.evaluate((k) => window.localStorage.getItem(k), BRIEF_KEY)
const viewport = (width, height) => page.setViewportSize({ width, height })
/** The brief now opens with the Copy part alone; these checks are about every part open, as the brief used to open, so open them all. */
const openAllParts = async () => {
  const closed = page.locator('.bf-part > button[aria-expanded="false"]')
  while ((await closed.count()) > 0) {
    await closed.first().click()
    await page.waitForTimeout(60)
  }
  await page.waitForTimeout(400)
  await page.evaluate(() => document.querySelector('.cp-brief')?.scrollTo(0, 0)) // the clicks may have scrolled the brief to reach a header
}
const open = async (id, wait = '.bf-product') => {
  await page.goto(BASE + '/campaigns/' + id, { waitUntil: 'networkidle' })
  await page.waitForSelector(wait, { state: 'attached' })
  await openAllParts()
  await page.waitForTimeout(250)
}
/** The sideways reach of the screen: nothing scrolls sideways in the sidebar, the creatives or the page. */
const sideways = () =>
  page.evaluate(() => {
    const over = (sel) => {
      const el = document.querySelector(sel)
      return el ? el.scrollWidth - el.clientWidth : 0
    }
    return {
      brief: over('.cp-brief'),
      side: over('.cp-side'),
      main: over('.main'),
      page: document.documentElement.scrollWidth - document.documentElement.clientWidth
    }
  })
const noSideways = (s) => s.brief <= 0 && s.side <= 0 && s.main <= 0 && s.page <= 0

async function drag(from, to, { steps = 10, release = true } = {}) {
  await page.mouse.move(from.x, from.y)
  await page.mouse.down()
  for (let i = 1; i <= steps; i++)
    await page.mouse.move(from.x + ((to.x - from.x) * i) / steps, from.y + ((to.y - from.y) * i) / steps)
  if (release) await page.mouse.up()
}
const handlePoint = async () => {
  const b = await separator().boundingBox()
  return { x: b.x + 3, y: b.y + b.height / 2 }
}

async function section(name, run) {
  try {
    await run()
  } catch (e) {
    check(
      name + ': the drive ran to its end',
      false,
      String(e?.message ?? e)
        .split('\n')[0]
        .slice(0, 200)
    )
  }
}

try {
  // ---------------------------------------------------------------- 1. nothing in the brief sidebar passes its edge
  await section('item 1', async () => {
    for (const [w, h] of [
      [2320, 1290],
      [1440, 900]
    ]) {
      await viewport(w, h)
      for (const id of SEEDED) {
        const undo = await stressCampaign(id)
        // each campaign starts at the default width (the width of the last one is remembered, and a very wide brief holds the long name whole)
        await page.goto(BASE + '/campaigns', { waitUntil: 'networkidle' })
        await page.evaluate((k) => window.localStorage.removeItem(k), BRIEF_KEY)
        await open(id)
        const tag = id + ' at ' + w + ' x ' + h
        const named = await page.evaluate(() => ({
          field: document.querySelector('.bf-product input:not([type="file"])')?.value ?? '',
          ref: document.querySelector('.bf-ref-v b')?.textContent ?? '',
          title: document.querySelector('.bf-ref-v b')?.getAttribute('title') ?? ''
        }))
        check(
          tag + ': the first product shows the long name, the long reference file name and a title with it',
          named.field === LONG_NAME && named.ref === LONG_FILE && named.title === LONG_FILE,
          JSON.stringify(named).slice(0, 160)
        )
        const cut = await page.evaluate(() => {
          const b = document.querySelector('.bf-ref-v b')
          const s = getComputedStyle(b)
          return {
            ellipsis: s.textOverflow === 'ellipsis' && s.overflow === 'hidden',
            shortened: b.scrollWidth > b.clientWidth,
            scroll: b.scrollWidth,
            client: b.clientWidth,
            row: b.closest('.bf-ref')?.clientWidth
          }
        })
        check(
          tag + ': the long reference file name is shortened with an ellipsis',
          cut.ellipsis && cut.shortened,
          JSON.stringify(cut)
        )
        const widths = [['default', null]]
        if (await separator().count()) widths.push(['narrowest', 'Home'], ['widest', 'End'])
        for (const [label, key] of widths) {
          if (key) {
            await separator().focus()
            await page.keyboard.press(key)
            await page.waitForTimeout(150)
          }
          if (label === 'default' && id === SEEDED[0]) {
            await page.evaluate(() => document.querySelector('.bf-product').scrollIntoView({ block: 'start' }))
            await page.waitForTimeout(150)
            await shot('item1-stressed-' + w)
          }
          for (const closed of [false, true]) {
            if (closed) {
              while ((await page.locator('.bf-part > button[aria-expanded="true"]').count()) > 0)
                await page.locator('.bf-part > button[aria-expanded="true"]').first().click()
              await page.waitForTimeout(100)
            }
            const r = await reach()
            for (const p of r.parts)
              check(
                tag +
                  ', ' +
                  label +
                  ' sidebar (' +
                  r.width +
                  ' px), "' +
                  p.title +
                  '"' +
                  (closed ? ' closed' : '') +
                  ': nothing reaches past the content box',
                (p.fixed || p.open === !closed) && p.beyond.length === 0,
                p.beyond.slice(0, 4).join('; ')
              )
            check(
              tag +
                ', ' +
                label +
                ' sidebar, ' +
                (closed ? 'all sections closed' : 'all sections open') +
                ': the sidebar does not scroll sideways',
              r.scrollW <= r.clientW && r.all.length === 0,
              'scroll ' + r.scrollW + ' client ' + r.clientW + ' ' + r.all.slice(0, 3).join('; ')
            )
          }
          await openAllParts()
        }
        await undo()
      }
    }
  })

  // ---------------------------------------------------------------- 2. the splitter
  await section('item 2', async () => {
    await viewport(2320, 1290)
    await page.goto(BASE + '/campaigns/' + SEEDED[0], { waitUntil: 'networkidle' })
    await page.evaluate((k) => window.localStorage.removeItem(k), BRIEF_KEY)
    await open(SEEDED[0])
    const sep = separator()
    check('the sidebar has a separator named "Resize the brief"', (await sep.count()) === 1)
    const attrs = await sep.evaluate((el) => ({
      role: el.getAttribute('role'),
      orientation: el.getAttribute('aria-orientation'),
      now: el.getAttribute('aria-valuenow'),
      min: el.getAttribute('aria-valuemin'),
      max: el.getAttribute('aria-valuemax'),
      tab: el.tabIndex,
      cursor: getComputedStyle(el).cursor,
      controls: el.getAttribute('aria-controls')
    }))
    check(
      'it is a focusable vertical separator with its value, minimum and maximum',
      attrs.role === 'separator' &&
        attrs.orientation === 'vertical' &&
        attrs.tab === 0 &&
        attrs.now === '450' &&
        attrs.min === '320' &&
        attrs.max === '1160',
      JSON.stringify(attrs)
    )
    check(
      'it controls the sidebar and shows the column-resize cursor',
      attrs.controls === 'cp-brief' && attrs.cursor === 'col-resize',
      JSON.stringify(attrs)
    )
    check(
      'the sidebar has the width it always had (450 px at 2320, default)',
      (await sidebarWidth()) === 450 && (await stored()) === null
    )
    const line = async () => sep.evaluate((el) => getComputedStyle(el, '::before').backgroundColor)
    const rest = await line()
    await page.mouse.move((await handlePoint()).x, (await handlePoint()).y)
    await page.waitForTimeout(300)
    const hover = await line()
    await page.mouse.move(1500, 400)
    check(
      'the line is quiet at rest and stronger under the pointer',
      rest !== hover && /rgba\(0, 0, 0, 0\)|transparent/.test(rest),
      rest + ' -> ' + hover
    )
    await sep.focus()
    await page.keyboard.press('ArrowRight')
    await page.waitForTimeout(300)
    const focused = await line()
    check('the line is stronger on focus', focused !== rest && focused !== 'rgba(0, 0, 0, 0)', rest + ' -> ' + focused)
    await page.keyboard.press('ArrowLeft')

    // keys
    const key = async (k, mods = []) => {
      await sep.focus()
      for (const m of mods) await page.keyboard.down(m)
      await page.keyboard.press(k)
      for (const m of mods) await page.keyboard.up(m)
      await page.waitForTimeout(120)
      return { width: await sidebarWidth(), now: await sep.getAttribute('aria-valuenow') }
    }
    await page.evaluate((k) => window.localStorage.removeItem(k), BRIEF_KEY)
    await open(SEEDED[0])
    let r = await key('ArrowRight')
    check(
      'Right widens the sidebar by a step (450 to 474) and aria-valuenow follows',
      r.width === 474 && r.now === '474',
      JSON.stringify(r)
    )
    r = await key('ArrowLeft')
    check('Left narrows it by a step (back to 450)', r.width === 450 && r.now === '450', JSON.stringify(r))
    r = await key('ArrowRight', ['Shift'])
    check('Shift with Right takes a larger step (546)', r.width === 546, JSON.stringify(r))
    r = await key('Home')
    check('Home goes to the narrowest (320)', r.width === 320 && r.now === '320', JSON.stringify(r))
    r = await key('ArrowLeft')
    check('Left stops at the narrowest', r.width === 320, JSON.stringify(r))
    r = await key('End')
    check('End goes to the widest, half the window (1160)', r.width === 1160 && r.now === '1160', JSON.stringify(r))
    r = await key('ArrowRight')
    check('Right stops at the widest', r.width === 1160, JSON.stringify(r))
    check(
      'the keys leave the page where it was (they are not also scrolling it)',
      (await page.evaluate(
        () => document.querySelector('.cp-brief').scrollTop + document.querySelector('.main').scrollTop
      )) === 0
    )
    check('the chosen width is remembered', (await stored()) === '1160', String(await stored()))

    // what the wide sidebar and the reflowed main area look like
    check(
      'at the widest, nothing scrolls sideways: not the sidebar, the creatives, the main area or the page',
      noSideways(await sideways()),
      JSON.stringify(await sideways())
    )
    const grown = await page.evaluate(() => {
      // the right edge of what a section's body holds: its box less its padding
      const body = document.querySelector('.bf-body')
      const right = body.getBoundingClientRect().right - parseFloat(getComputedStyle(body).paddingRight)
      const f = (sel) => document.querySelector(sel)?.getBoundingClientRect().right ?? 0
      return {
        right,
        name: f('.bf-part .field input'),
        products: f('.bf-product textarea'),
        menu: f('.bf-pname .mm'),
        card: f('.bf-product'),
        brands: f('.bf-brandrow'),
        side: document.querySelector('.cp-side').getBoundingClientRect().left
      }
    })
    check(
      'at the widest, the fields and the cards grow with the sidebar (their right edges reach the edge of the body of a section)',
      grown.name >= grown.right - 2 &&
        grown.products >= grown.right - 2 &&
        grown.menu >= grown.right - 2 &&
        grown.card >= grown.right - 2 &&
        grown.brands >= grown.right - 2,
      JSON.stringify(grown)
    )
    check(
      'at the widest, the creatives start where the sidebar ends',
      Math.abs(grown.side - 1160) <= 1,
      String(grown.side)
    )
    await shot('item2-widest-2320')
    await key('Home')
    check('at the narrowest, nothing scrolls sideways', noSideways(await sideways()), JSON.stringify(await sideways()))
    await shot('item2-narrowest-2320')

    // double click
    await page.evaluate((k) => window.localStorage.setItem(k, '700'), BRIEF_KEY)
    await open(SEEDED[0])
    check(
      'a width remembered from an earlier visit is the width on opening (700)',
      (await sidebarWidth()) === 700,
      String(await sidebarWidth())
    )
    const p = await handlePoint()
    await page.mouse.dblclick(p.x, p.y)
    await page.waitForTimeout(150)
    check(
      'a double click returns to the default width (450) and forgets the choice',
      (await sidebarWidth()) === 450 && (await stored()) === null,
      (await sidebarWidth()) + ' ' + (await stored())
    )

    // drag
    let q = await handlePoint()
    await drag(q, { x: q.x + 250, y: q.y + 200 }, { release: false })
    const during = await page.evaluate(() => ({
      select: getComputedStyle(document.body).userSelect,
      cursor: getComputedStyle(document.querySelector('.cp-side')).cursor,
      selected: String(window.getSelection()),
      body: document.body.classList.contains('splitter-dragging')
    }))
    check(
      'while dragging: the sidebar follows the pointer (700) and no text is selected',
      (await sidebarWidth()) === 700 && during.selected === '' && during.select === 'none' && during.body,
      JSON.stringify(during)
    )
    check(
      'while dragging, the column-resize cursor shows over the content too',
      during.cursor === 'col-resize',
      during.cursor
    )
    await shot('item2-dragging-2320')
    await page.mouse.move(1900, 1000, { steps: 8 })
    check(
      'the drag survives the pointer moving far over the content (1900 px: the widest, 1160)',
      (await sidebarWidth()) === 1160,
      String(await sidebarWidth())
    )
    await page.mouse.move(5, 700, { steps: 8 })
    check('and past the other edge (the narrowest, 320)', (await sidebarWidth()) === 320, String(await sidebarWidth()))
    await page.mouse.move(800, 500, { steps: 4 })
    await page.mouse.up()
    await page.waitForTimeout(150)
    // the drag keeps the pointer's place on the handle: the width is where it began plus how far the pointer went
    const dropped = 450 + (800 - q.x)
    check(
      'after the drag the width stays (' + dropped + ') and is remembered',
      (await sidebarWidth()) === dropped && (await stored()) === String(dropped),
      (await sidebarWidth()) + ' ' + (await stored())
    )
    check(
      'after the drag no class or selection is left on the page',
      await page.evaluate(
        () => !document.body.classList.contains('splitter-dragging') && String(window.getSelection()) === ''
      )
    )
    await page.mouse.move(1500, 500)
    await page.mouse.click(1500, 500)
    check('a click away does not change the width', (await sidebarWidth()) === dropped)
    await open(SEEDED[0])
    check('the width is the same after reloading (' + dropped + ')', (await sidebarWidth()) === dropped)

    // a smaller window clamps it, a larger one gives it back
    await page.evaluate((k) => window.localStorage.setItem(k, '1000'), BRIEF_KEY)
    await open(SEEDED[0])
    check('1000 px is allowed in a window 2320 wide', (await sidebarWidth()) === 1000)
    await viewport(1440, 900)
    await page.waitForTimeout(250)
    const small = {
      width: await sidebarWidth(),
      max: await sep.getAttribute('aria-valuemax'),
      now: await sep.getAttribute('aria-valuenow')
    }
    check(
      'in a window 1440 wide the width is clamped to half of it (720) and the maximum follows',
      small.width === 720 && small.max === '720' && small.now === '720',
      JSON.stringify(small)
    )
    check(
      'in the smaller window nothing scrolls sideways',
      noSideways(await sideways()),
      JSON.stringify(await sideways())
    )
    check(
      'the clamp is not written over the choice (1000 is still remembered)',
      (await stored()) === '1000',
      String(await stored())
    )
    await viewport(2320, 1290)
    await page.waitForTimeout(250)
    check('when the window grows again the chosen width returns (1000)', (await sidebarWidth()) === 1000)
    await viewport(1440, 900)
    await page.evaluate((k) => window.localStorage.removeItem(k), BRIEF_KEY)
    await open(SEEDED[0])
    check(
      'the default in a window 1440 wide is 403 px, as before',
      (await sidebarWidth()) === 403 && (await sep.getAttribute('aria-valuemax')) === '720'
    )

    // the wheel over the handle
    await viewport(2320, 900)
    await open(SEEDED[0])
    const hp = await handlePoint()
    await page.mouse.move(hp.x, hp.y)
    await page.mouse.wheel(0, 300)
    await page.waitForTimeout(300)
    check(
      'the wheel over the handle scrolls the sidebar (the handle is not a dead strip)',
      (await page.evaluate(() => document.querySelector('.cp-brief').scrollTop)) > 0
    )
    await page.evaluate((k) => window.localStorage.removeItem(k), BRIEF_KEY)
  })

  // ---------------------------------------------------------------- 3. the wheel
  await section('item 3', async () => {
    const W = 2320
    const H = 520
    await viewport(W, H)
    const scrolled = () =>
      page.evaluate(() => {
        const name = (el) =>
          el === document.documentElement
            ? '(document)'
            : el.tagName.toLowerCase() +
              (typeof el.className === 'string' && el.className ? '.' + el.className.trim().split(/\s+/).join('.') : '')
        return [...document.querySelectorAll('*'), document.documentElement]
          .filter((el) => el.scrollTop > 0)
          .map((el) => name(el) + '=' + Math.round(el.scrollTop))
      })
    const reset = () =>
      page.evaluate(() =>
        [...document.querySelectorAll('*'), document.documentElement].forEach((el) => (el.scrollTop = 0))
      )
    const wheelAt = async (x, y = 300) => {
      await reset()
      await page.mouse.move(x, y)
      await page.mouse.wheel(0, 300)
      await page.waitForTimeout(300)
      return scrolled()
    }
    const camp = SEEDED[0]
    const pages = [
      ['the campaign list', '/campaigns', '.lg-page'],
      ['a brand kit', '/brands/migasol', '.bk'],
      ['the brand kits (no kit named)', '/brands', '.bk'],
      ['the asset library', '/assets', '.al-thumb'],
      ['the asset library of a campaign', '/campaigns/' + camp + '/assets', '.al-thumb'],
      // the screen is short by design (a row per product); the history rows are opened, as a person looking at the runs would, so that there is something to scroll
      [
        'generation',
        '/campaigns/' + camp + '/generate',
        '.pb',
        async () => {
          for (let i = 0; i < 6; i++) {
            const closed = page.locator('.gn-hrow button[aria-expanded="false"]').first()
            if ((await closed.count()) === 0) break
            await closed.evaluate((e) => e.click())
          }
        }
      ],
      ['review', '/campaigns/' + camp + '/review', '.rv-cols'],
      ['export', '/campaigns/' + camp + '/export', 'h1']
    ]
    for (const [name, path, ready, prepare] of pages) {
      await page.goto(BASE + path, { waitUntil: 'networkidle' })
      await page.waitForSelector(ready, { timeout: 15000 })
      await page.waitForTimeout(400)
      if (prepare) {
        await prepare()
        await page.waitForTimeout(400)
      }
      const main = await page.evaluate(() => {
        const m = document.querySelector('main.main')
        const r = m.getBoundingClientRect()
        const bar = document.querySelector('.top').getBoundingClientRect()
        return {
          taller: m.scrollHeight > m.clientHeight + 40,
          left: r.left,
          right: r.right,
          vw: window.innerWidth,
          barTop: bar.top
        }
      })
      check(name + ': the content is taller than the window (so the wheel has something to do)', main.taller)
      check(
        name + ': the scrolling element is the screen itself, from the left edge of the window to the right edge',
        main.left === 0 && main.right === main.vw,
        JSON.stringify(main)
      )
      for (const [where, x] of [
        ['the left margin', 60],
        ['the middle', W / 2],
        ['the right margin', W - 40]
      ]) {
        const got = await wheelAt(x)
        check(
          name + ': the wheel over ' + where + ' scrolls the page, and only the page',
          got.length === 1 && got[0].startsWith('main.main='),
          got.join(', ') || 'nothing moved'
        )
      }
      const bars = await page.evaluate(() => ({
        top: document.querySelector('.top').getBoundingClientRect().top,
        guide: document.querySelector('.guide')?.getBoundingClientRect().top ?? null
      }))
      await wheelAt(W / 2)
      const after = await page.evaluate(() => ({
        top: document.querySelector('.top').getBoundingClientRect().top,
        guide: document.querySelector('.guide')?.getBoundingClientRect().top ?? null
      }))
      check(
        name +
          ': the top bar' +
          (bars.guide === null ? '' : ' and the step bar') +
          ' stay where they are while the page scrolls',
        bars.top === after.top && bars.guide === after.guide,
        JSON.stringify([bars, after])
      )
    }

    // the asset library keeps the details of the chosen image beside the list while the page scrolls
    for (const [name, path] of [
      ['the asset library', '/assets'],
      ['the asset library of a campaign', '/campaigns/' + camp + '/assets']
    ]) {
      await page.goto(BASE + path, { waitUntil: 'networkidle' })
      await page.waitForSelector('.al-thumb')
      await page.locator('.al-thumb').first().click()
      await page.waitForTimeout(300)
      const got = await wheelAt(W - 100, 300)
      const sticky = await page.evaluate(() => ({
        detail: document.querySelector('.al-detail').getBoundingClientRect(),
        main: document.querySelector('main.main').getBoundingClientRect()
      }))
      check(
        name +
          ': the wheel over the details of the chosen image scrolls the page or those details, and the details stay in view',
        got.length >= 1 &&
          Math.abs(sticky.detail.top - sticky.main.top) <= 1 &&
          sticky.detail.bottom <= sticky.main.bottom + 1,
        JSON.stringify({
          got,
          top: sticky.detail.top,
          mainTop: sticky.main.top,
          bottom: sticky.detail.bottom,
          mainBottom: sticky.main.bottom
        })
      )
    }

    // the campaign's workspace: two panels, each scrolls under the pointer, each fills its side to the window's edge
    await page.goto(BASE + '/campaigns/' + camp, { waitUntil: 'networkidle' })
    await page.waitForSelector('.bf-product', { state: 'attached' })
    await openAllParts()
    await page.waitForTimeout(400)
    const left = await wheelAt(60)
    const right = await wheelAt(W - 40)
    check(
      'the campaign: the wheel over the brief scrolls the brief',
      left.length === 1 && left[0].startsWith('div.cp-brief'),
      left.join(', ')
    )
    check(
      'the campaign: the wheel over the creatives scrolls the creatives, out to the window edge',
      right.length === 1 && right[0].startsWith('section.cp-side'),
      right.join(', ')
    )
    const edge = await page.evaluate(
      () => document.querySelector('.cp-side').getBoundingClientRect().right === window.innerWidth
    )
    check('the campaign: the creatives panel runs to the right edge of the window', edge)

    // where the scroll position goes: kept on the same screen (another brand kit), fresh on another screen
    await page.goto(BASE + '/brands/migasol', { waitUntil: 'networkidle' })
    await page.waitForSelector('.bk')
    await page.waitForTimeout(300)
    await page.mouse.move(60, 300)
    // The page is scrolled a long way (400 px), and the kit menu is at its top, out of view. Playwright's own click would scroll the
    // page back to the button before it pressed, and "starts at the top" would then be true whatever the app did: so the menu is opened
    // and the kit chosen with the page's own click (no scrolling), and only the app can bring the page back to the top.
    await page.mouse.wheel(0, 400)
    await page.waitForTimeout(300)
    const first = await page.evaluate(() => document.querySelector('main.main').scrollTop)
    await page.getByRole('button', { name: /switch brand kit$/ }).evaluate((el) => el.click())
    await page.getByRole('menuitemradio', { name: 'Larkwell' }).evaluate((el) => el.click())
    await page.waitForTimeout(500)
    const kept = await page.evaluate(() => document.querySelector('main.main').scrollTop)
    check(
      'brand kits: choosing another kit starts it at the top, as it always did (the page was 400 px down)',
      first >= 300 && kept === 0,
      first + ' -> ' + kept
    )
    await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Asset library' }).click()
    await page.waitForSelector('.al-thumb')
    await page.waitForTimeout(400)
    check('another screen starts at the top', (await scrolled()).length === 0, (await scrolled()).join(', '))
    await page.goBack()
    await page.waitForSelector('.bk')
    await page.waitForTimeout(400)
    check(
      'going back to a screen starts it at the top, as before',
      (await scrolled()).length === 0,
      (await scrolled()).join(', ')
    )
    await viewport(2320, 1290)
    await page.goto(BASE + '/brands/migasol', { waitUntil: 'networkidle' })
    await page.waitForSelector('.bk')
    await shot('item3-brands-2320')
  })
} catch (e) {
  check(
    'the drive ran to its end',
    false,
    String(e?.stack ?? e)
      .split('\n')
      .slice(0, 3)
      .join(' | ')
  )
  try {
    await shot('failure')
  } catch {
    /* the page is gone */
  }
} finally {
  await browser.close()
}
process.exit(await finish(pageErrors))
