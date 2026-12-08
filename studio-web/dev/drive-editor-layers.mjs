/*
 * The layers panel: the grip at the left of each row, reordering by mouse (the row lifts into a card, the rows make
 * room, the gap is the preview, one undo step per drop, Escape and the other ways to cancel) and by keyboard, and the
 * row's other controls (select, hide, lock, rename) beside it, in a real browser against a real studio server.
 *
 *   node dev/drive-editor-layers.mjs        (same environment as dev/drive-editor.mjs)
 */
import * as L from './drive-lib.mjs'
import { layerOrder, restoreLayerOrder } from './drive-order.mjs'
const { check, cleanStart } = L

const startOrder = await layerOrder()
let during = {}
const startState = await cleanStart()
check('the creative starts from the template with no overrides', startState.ok, 'status ' + startState.status)
const { browser, page, pageErrors, shot, mark } = await L.openBrowser()
const order = () => page.locator('.ed-row').evaluateAll((rows) => rows.map((r) => r.dataset.rowId))
const names = () => page.locator('.ed-row .ed-row-name').allTextContents()
const row = (id) => page.locator('.ed-row[data-row-id="' + id + '"]')
const grip = (id) => row(id).locator('.ed-row-grip')
const settle = () => page.waitForTimeout(120)
const landed = () => page.waitForTimeout(320) // a drop settles in 180 ms
const undoOff = () => page.locator('.ed-icon-btn[aria-label="Undo"]').isDisabled()
const writes = []
page.on('request', (r) => {
  if (r.method() !== 'GET' && r.url().includes('/documents/')) writes.push(r.method())
})
const card = () => page.locator('.ed-drag-card')
const tops = () =>
  page.evaluate(() =>
    Object.fromEntries(
      [...document.querySelectorAll('.ed-row[data-row-id]')].map((r) => [
        r.dataset.rowId,
        r.getBoundingClientRect().top
      ])
    )
  )
let restTops = {}
let liftedNow = []
/** Presses the grip of a row and moves down by dy in steps (the card lifts after 4 px). */
const pick = async (id, dy = 0, lifted = [id]) => {
  restTops = await tops()
  liftedNow = lifted
  const a = await grip(id).boundingBox()
  const x = a.x + a.width / 2
  const y = a.y + a.height / 2
  await page.mouse.move(x, y)
  await page.mouse.down()
  if (dy) await page.mouse.move(x, y + dy, { steps: 8 })
  return { x, y }
}
/**
 * Moves a held pointer over a row, at a fraction of its height. The list is read with the lifted rows closed up, so
 * that is where the row is for the pointer (the rows below the gap are seen one gap lower than they are read).
 */
const over = async (id, frac, x) => {
  const list = await page.locator('.ed-layer-list').boundingBox()
  const h = restTops[Object.keys(restTops)[1]] - restTops[Object.keys(restTops)[0]]
  const above = liftedNow.filter((l) => restTops[l] < restTops[id]).length
  await page.mouse.move(x ?? list.x + 100, restTops[id] + h * frac - above * h, { steps: 8 })
  await page.waitForTimeout(260)
}

const serverOrder = async () => (await L.serverDoc()).layers.map((l) => l.id).reverse() // the panel lists the top of the stack first
const selected = () =>
  page.locator('.ed-row[aria-selected="true"]').evaluateAll((rows) => rows.map((r) => r.dataset.rowId))
const same = (a, b) => a.length === b.length && a.every((v, i) => v === b[i])
const moved = (list, id, to) => {
  const out = list.filter((x) => x !== id)
  out.splice(to, 0, id)
  return out
}
const key = async (k) => {
  await page.keyboard.press(k)
  await settle()
}
const dragGrip = async (from, to, side = 'before', hold) => {
  const a = await grip(from).boundingBox()
  const b = await row(to).boundingBox()
  const sx = a.x + a.width / 2
  const sy = a.y + a.height / 2
  const ty = side === 'before' ? b.y + 6 : b.y + b.height - 6
  await page.mouse.move(sx, sy)
  await page.mouse.down()
  for (let i = 1; i <= 10; i++) await page.mouse.move(sx, sy + ((ty - sy) * i) / 10)
  if (hold) await hold()
  await page.mouse.up()
  await landed()
}

try {
  await L.openEditor(page)
  const start = await order()
  const rowCount = start.length

  mark('before: the grips')
  // ---- the grip
  check(
    'every row has a grip',
    (await page.locator('.ed-row .ed-row-grip').count()) === rowCount && rowCount > 5,
    rowCount + ' rows'
  )
  const label = await grip(start[4]).getAttribute('aria-label')
  const layerName = (await names())[4]
  check('a grip is named "Reorder" and the layer name', label === 'Reorder ' + layerName, label ?? 'no label')
  await grip(start[4]).focus()
  check(
    'a grip takes the keyboard focus',
    (await page.evaluate(() => document.activeElement?.className)) === 'ed-row-grip'
  )
  await page.evaluate(() => document.activeElement.blur())
  const op = async (id) => {
    await page.waitForTimeout(350) // the fade
    return grip(id).evaluate((g) => Number(getComputedStyle(g).opacity))
  }
  const rest = await op(start[8])
  await row(start[7]).hover()
  const rowHover = await op(start[7])
  await grip(start[7]).hover()
  const gripHover = await op(start[7])
  check(
    'the grip is quiet at rest and clearer on hover',
    rest < rowHover && rowHover < gripHover && gripHover === 1,
    'rest ' + rest + ', row hovered ' + rowHover + ', grip hovered ' + gripHover
  )
  check('the grip has a grab cursor', (await grip(start[7]).evaluate((g) => getComputedStyle(g).cursor)) === 'grab')
  check(
    'the grip draws six dots, three rows of two',
    await grip(start[7]).evaluate((g) =>
      /^M9 6h\.01M15 6h\.01M9 12h\.01M15 12h\.01M9 18h\.01M15 18h\.01$/.test(
        g.querySelector('path')?.getAttribute('d') ?? ''
      )
    )
  )
  await page.mouse.move(5, 5)
  await shot('20-layers-grips')

  mark('before: lift')
  // ---- the lift: after 4 px the pressed row becomes a card that follows the pointer; nothing of the document changes yet
  const id = 'headline'
  const target = start[0]
  const home = await tops()
  restTops = home
  liftedNow = [id]
  const H = home[start[1]] - home[start[0]]
  await L.waitSaved(page)
  const writesBefore = writes.length
  await row('product').locator('.ed-row-name').click()
  check(
    'a row is selected before the drag (so that the press can select another one at the lift)',
    same(await selected(), ['product'])
  )
  const gp = await grip(id).boundingBox()
  const gx = gp.x + gp.width / 2
  const gy = gp.y + gp.height / 2
  await page.mouse.move(gx, gy)
  await page.mouse.down()
  await page.mouse.move(gx, gy + 3)
  check(
    '3 px from the press: nothing has lifted yet',
    (await card().count()) === 0 && same(await selected(), ['product'])
  )
  await page.mouse.move(gx, gy + 12, { steps: 3 })
  await page.waitForTimeout(80)
  check('after 4 px the row lifts into a card', (await card().count()) === 1)
  check(
    'the pressed row is selected at the lift, so the canvas shows which layer is moving',
    same(await selected(), [id])
  )
  const cardW = await card().evaluate((c) => c.getBoundingClientRect().width)
  const rowW = (await row(id).boundingBox()).width
  check(
    'the card has the width of its row (scaled by about 1.02)',
    cardW > rowW && cardW < rowW * 1.04,
    cardW + ' against ' + rowW
  )
  const look = await page.evaluate(() => {
    const list = document.querySelector('.ed-layer-list')
    const c = document.querySelector('.ed-drag-card')
    const cs = getComputedStyle(c)
    return {
      phase: list.dataset.drag,
      cursor: getComputedStyle(list).cursor,
      gripCursor: getComputedStyle(document.querySelector('.ed-row-grip')).cursor,
      scale: cs.scale,
      shadow: cs.boxShadow,
      line: document.querySelectorAll('.ed-row[data-drop]').length,
      before: getComputedStyle(document.querySelector('.ed-row[data-row-id="eyebrow"]'), '::before').content,
      aria: c.getAttribute('aria-hidden'),
      text: c.textContent,
      lifted: document.querySelector('.ed-row[data-row-id="headline"]').dataset.lifted
    }
  })
  check(
    'while dragging: a grabbing cursor on the list and the grip',
    look.phase === 'drag' && look.cursor === 'grabbing' && look.gripCursor === 'grabbing',
    JSON.stringify(look)
  )
  check(
    'the card is raised: a scale of about 1.02 and a shadow in two parts',
    Math.abs(Number(look.scale) - 1.02) < 0.001 && (look.shadow.match(/rgba?\(/g) ?? []).length >= 3,
    look.scale + ' / ' + look.shadow
  )
  check(
    'the card holds the row own content, is hidden from the accessibility tree, and its row has left the flow of sight',
    look.text.includes('Headline') && look.aria === 'true' && look.lifted === 'true'
  )
  check(
    'there is no insertion line any more',
    look.line === 0 && (look.before === 'none' || look.before === 'normal'),
    JSON.stringify(look)
  )
  const at = async (y, x = gx + 10) => {
    await page.mouse.move(x, y, { steps: 6 })
    await page.waitForTimeout(60)
    return card().evaluate((c) => ({ top: c.getBoundingClientRect().top, left: c.getBoundingClientRect().left }))
  }
  const q1 = await at(gy + 20)
  const q2 = await at(gy + 80, gx + 40)
  check(
    'the card follows the pointer vertically from where it was grabbed (two positions)',
    Math.abs(q2.top - q1.top - 60) < 1.5,
    q1.top + ' -> ' + q2.top
  )
  check(
    'sideways it gives only a little: damped and clamped to a few pixels',
    Math.abs(q2.left - q1.left) > 0.1 && Math.abs(q2.left - q1.left) < 7,
    q1.left + ' -> ' + q2.left
  )
  const far = await at(gy + 120, gx + 200)
  check(
    'and never more than that, however far the pointer goes',
    Math.abs(far.left - q1.left) <= 12,
    String(far.left - q1.left)
  )
  await over(target, 0.25, gx + 10)
  const moving = await tops()
  check(
    'the row under the pointer has moved down by one row height: the gap opens above it',
    Math.abs(moving[target] - home[target] - H) < 1.5,
    moving[target] - home[target] + ' against ' + H
  )
  check(
    'the rows between the gap and the lifted row moved too, and the others stayed',
    start.slice(0, 4).every((x) => Math.abs(moving[x] - home[x] - H) < 1.5) &&
      start.slice(5).every((x) => Math.abs(moving[x] - home[x]) < 1.5),
    JSON.stringify(start.map((x) => Math.round(moving[x] - home[x])))
  )
  const gapLook = await page.evaluate(() => {
    const g = document.querySelector('.ed-gap')
    const r = g.getBoundingClientRect()
    const t = document.querySelector('.ed-row[data-row-id="badge"]').getBoundingClientRect()
    return {
      top: r.top,
      height: r.height,
      left: r.left,
      rowLeft: t.left,
      bg: getComputedStyle(g).backgroundColor,
      count: document.querySelectorAll('.ed-gap').length
    }
  })
  check(
    'the gap is a place the height of a row, at the top of the list, at the left edge of a top-level row',
    gapLook.count === 1 &&
      Math.abs(gapLook.height - H) < 1.5 &&
      Math.abs(gapLook.top - home[target]) < 1.5 &&
      Math.abs(gapLook.left - gapLook.rowLeft) < 1.5,
    JSON.stringify(gapLook)
  )
  check(
    'no change has been sent to the server while the card is held',
    writes.length === writesBefore && same(await serverOrder(), start)
  )
  check('and the undo stays unavailable: the document has not changed', await undoOff())

  mark('before: escape')
  // ---- Escape during the drag: the card glides home, nothing changes, and the selection survives the key
  await page.keyboard.press('Escape')
  await landed()
  check(
    'Escape cancels the drag: the card is gone and the order is unchanged',
    (await card().count()) === 0 && same(await order(), start)
  )
  check('the same Escape did not deselect: only the drag was cancelled', same(await selected(), [id]))
  check('nothing was sent and there is nothing to undo', writes.length === writesBefore && (await undoOff()))
  check(
    'the rows are back at their places (no transform is left behind)',
    (await page.evaluate(() =>
      [...document.querySelectorAll('.ed-row[data-row-id]')].every((r) => !r.style.transform && !r.dataset.lifted)
    )) &&
      (await page.evaluate(
        () =>
          !document.querySelector('.ed-layer-list').dataset.drag &&
          !document.documentElement.hasAttribute('data-reordering')
      ))
  )
  await page.mouse.up()
  await settle()
  check(
    'releasing the button after the cancel does nothing (and no click is taken for a selection)',
    same(await order(), start) && same(await selected(), [id])
  )
  await page.keyboard.press('Escape')
  await settle()
  check('Escape with no drag is still what it was: it deselects', (await selected()).length === 0)

  mark('before: drop')
  // ---- a drop: ONE session.apply (one undo step), the moved layer stays selected, the click after the drag is swallowed
  await dragGrip(id, target, 'before', async () => {
    during = await page.evaluate(() => ({
      ring: document.querySelectorAll('.ed-row[data-ring]').length,
      gap: document.querySelectorAll('.ed-gap').length
    }))
  })
  check(
    'a drop opens a gap and takes no ring on a plain row',
    during.gap === 1 && during.ring === 0,
    JSON.stringify(during)
  )
  check(
    'dragging the grip moves the layer',
    same(await order(), moved(start, id, 0)),
    (await order()).slice(0, 3).join(',')
  )
  check(
    'the moved layer is the one that is selected, and the click that follows the drag selected nothing else',
    same(await selected(), [id])
  )
  check(
    'the card is gone after the settle, and no row is left hidden',
    (await card().count()) === 0 && (await page.locator('.ed-row[data-lifted]').count()) === 0
  )
  check(
    'the drop is announced the way the keyboard move is',
    /^Headline, 1 of \d+$/.test((await page.locator('.ed-layers [role="status"]').textContent()) ?? ''),
    (await page.locator('.ed-layers [role="status"]').textContent()) ?? ''
  )
  await L.waitSaved(page)
  check('the new order is stored on the server', same(await serverOrder(), moved(start, id, 0)))
  await key('Control+z')
  check('one undo puts the layer back: the drop was one step', same(await order(), start) && (await undoOff()))
  await L.waitSaved(page)
  check('the stored order is back too', same(await serverOrder(), start))
  await key('Control+Shift+z')
  check('and one redo puts it there again', same(await order(), moved(start, id, 0)))
  await key('Control+z')
  await dragGrip('legal', start[start.length - 1], 'after')
  check(
    'a layer can be dragged to the bottom, below the Background',
    same(await order(), moved(start, 'legal', start.length - 1))
  )
  await key('Control+z')
  check('and that was one step as well', same(await order(), start) && (await undoOff()))

  mark('before: release in place')
  // ---- a release where nothing would change commits nothing
  await L.waitSaved(page)
  const wInPlace = writes.length
  const gA = await pick('cta', 30)
  check('lifted and moved over other rows', (await card().count()) === 1)
  await page.mouse.move(gA.x + 3, gA.y + 2, { steps: 6 })
  await page.waitForTimeout(200)
  check(
    'back over its own place the gap is at home: no row is moved',
    Object.entries(await tops()).every(([k, v]) => Math.abs(v - home[k]) < 1.5)
  )
  await page.mouse.up()
  await landed()
  check(
    'a release in place changes nothing, sends nothing and leaves no undo step',
    same(await order(), start) && (await undoOff()) && writes.length === wInPlace
  )
  const gB = await pick('cta', 0)
  await page.mouse.move(gB.x, gB.y - 90, { steps: 4 })
  await page.mouse.move(gB.x + 5, gB.y + 15, { steps: 6 })
  await page.waitForTimeout(200)
  await page.mouse.up()
  await landed()
  check(
    'moving away and back to the lower part of its own place is a release in place as well',
    same(await order(), start) && (await undoOff()) && writes.length === wInPlace
  )

  mark('before: other ways to cancel')
  // ---- a lost pointer, the window losing the focus, a second mouse button
  const cancelWith = async (name, how) => {
    await L.waitSaved(page)
    const w0 = writes.length
    const pt = await pick('eyebrow', 0)
    await page.mouse.move(pt.x, pt.y - 90, { steps: 8 })
    await page.waitForTimeout(200)
    const was = (await card().count()) === 1
    await how()
    await landed()
    check(
      name + ': the card glides home and nothing changes',
      was && (await card().count()) === 0 && same(await order(), start) && writes.length === w0 && (await undoOff())
    )
    await page.mouse.up({ button: 'left' }).catch(() => undefined)
    await settle()
  }
  await cancelWith('a lost pointer (pointercancel)', () =>
    page.evaluate(() => window.dispatchEvent(new PointerEvent('pointercancel', { bubbles: true })))
  )
  await cancelWith('the window losing the focus', () => page.evaluate(() => window.dispatchEvent(new Event('blur'))))
  await cancelWith('a second mouse button', async () => {
    await page.mouse.down({ button: 'right' })
    await page.mouse.up({ button: 'right' })
  })

  mark('before: pointer away')
  // ---- a release away from the list is a cancel; over the list again it is a place
  const pa = await pick('eyebrow', 0)
  await page.mouse.move(700, 300, { steps: 10 })
  await page.waitForTimeout(260)
  const away = await page.evaluate(() => ({
    refused: document.querySelector('.ed-drag-card')?.hasAttribute('data-refused'),
    gaps: document.querySelectorAll('.ed-gap').length,
    gapTop: document.querySelector('.ed-gap')?.getBoundingClientRect().top,
    opacity: Number(getComputedStyle(document.querySelector('.ed-drag-card .ed-row-name')).opacity)
  }))
  check(
    'away from the list the gap stays at home (no row moves) and the card dims a little (its face, not the card)',
    away.refused === true &&
      away.gaps === 1 &&
      Math.abs(away.gapTop - home.eyebrow) < 1.5 &&
      Object.entries(await tops()).every(([k, v]) => Math.abs(v - home[k]) < 1.5) &&
      away.opacity < 0.9 &&
      away.opacity > 0.3,
    JSON.stringify(away)
  )
  await page.mouse.up()
  await landed()
  check(
    'releasing there is a cancel: nothing changes',
    same(await order(), start) && (await undoOff()) && (await card().count()) === 0
  )

  mark('before: glide')
  // ---- every other reorder glides: Alt+Up on the grip, undo and redo (a FLIP: sampled frame by frame, no frame at the new place first)
  const sampled = async (rowId, act) => {
    await page.evaluate((i) => {
      const el = document.querySelector('.ed-row[data-row-id="' + i + '"]')
      window.__frames = []
      let n = 0
      const f = () => {
        window.__frames.push(Math.round(el.getBoundingClientRect().top * 10) / 10)
        if (++n < 40) requestAnimationFrame(f)
      }
      requestAnimationFrame(f)
    }, rowId)
    await page.waitForTimeout(60)
    await act()
    await page.waitForTimeout(700)
    return page.evaluate(() => window.__frames)
  }
  const glides = (f) => {
    const from = f[0]
    const to = f[f.length - 1]
    const first = f.find((v) => v !== from)
    const mid = f.filter((v) => Math.min(from, to) < v && v < Math.max(from, to))
    return (
      Math.abs(to - from) > 20 &&
      first !== undefined &&
      Math.abs(first - from) < Math.abs(to - from) * 0.9 &&
      mid.length >= 3
    )
  }
  await grip('cta').focus()
  const f1 = await sampled('cta', () => page.keyboard.press('Alt+ArrowUp'))
  check(
    'Alt+Up glides the row to its new place: it is seen on the way, and the first frame is not at the new place',
    glides(f1),
    f1.slice(0, 22).join(' ')
  )
  check(
    'and the grip keeps the focus through the glide',
    (await page.evaluate(() => document.activeElement?.closest('.ed-row')?.dataset.rowId)) === 'cta'
  )
  await page.evaluate(() => document.activeElement.blur())
  const f2 = await sampled('cta', () => page.keyboard.press('Control+z'))
  check('undo glides the row back, with no frame at the old place first', glides(f2), f2.slice(0, 22).join(' '))
  const f3 = await sampled('cta', () => page.keyboard.press('Control+Shift+z'))
  check('redo glides the row as well', glides(f3), f3.slice(0, 22).join(' '))
  await key('Control+z')
  await page.waitForTimeout(300)
  const leftover = await page.evaluate(() =>
    document
      .getAnimations()
      .map(
        (a) =>
          a.constructor.name +
          ' ' +
          a.playState +
          ' ' +
          JSON.stringify(a.effect?.getKeyframes?.()?.map((k) => k.transform ?? k.opacity)) +
          ' on ' +
          (a.effect?.target?.dataset?.rowId ?? a.effect?.target?.className ?? '')
      )
  )
  check(
    'the rows are at rest after the glides: no animation left',
    same(await order(), start) && leftover.length === 0,
    leftover.join(' | ')
  )

  mark('before: groups')
  // ---- into a group, before it and after it, a collapsed group that opens while held, a group that cannot go into a group
  const undoAll = async () => {
    for (let i = 0; i < 14 && !(await undoOff()); i++) await key('Control+z')
  }
  await row('sun').locator('.ed-row-name').click()
  await row('sun-halo')
    .locator('.ed-row-name')
    .click({ modifiers: ['Control'] })
  await key('Control+g')
  const withG1 = await order()
  const g1 = withG1.find((x) => !start.includes(x))
  check(
    'the editor own Group command makes a group of two layers',
    !!g1 && withG1.length === start.length + 1 && (await row(g1).locator('.ed-row-fold').count()) === 1,
    g1 ?? 'none'
  )
  await row('headline').locator('.ed-row-name').click()
  await row('subheadline')
    .locator('.ed-row-name')
    .click({ modifiers: ['Control'] })
  await key('Control+g')
  const o0 = await order()
  const g2 = o0.find((x) => !start.includes(x) && x !== g1)
  check('and a second group', !!g2 && o0.length === start.length + 2, g2 ?? 'none')
  const depthOf = (id) => row(id).getAttribute('data-depth')
  const gapIndent = () => page.evaluate(() => getComputedStyle(document.querySelector('.ed-gap')).marginLeft)
  const memberOf = async (id) => (await L.serverLayer(id))?.groupId
  await L.waitSaved(page)
  const savedGroups = writes.length

  // over the middle band of a group: the group takes a ring, no gap opens
  await pick('badge', 20)
  await over(g1, 0.5)
  const ringed = await page.evaluate((gid) => {
    const c = document.querySelector('.ed-drag-card')
    const a = getComputedStyle(c, '::after')
    return {
      ring: [...document.querySelectorAll('.ed-row[data-ring]')].map((r) => r.dataset.rowId),
      gaps: document.querySelectorAll('.ed-gap').length,
      stray: document.querySelectorAll('.ed-ring').length,
      into: c.hasAttribute('data-into'),
      shadow: a.boxShadow,
      inset: a.position === 'absolute' && a.top === '0px' && a.left === '0px',
      label: c.querySelector('.ed-drag-into')?.textContent,
      buttons: c.querySelectorAll('.ed-row-btn').length,
      name: document.querySelector('.ed-row[data-row-id="' + gid + '"] .ed-row-name')?.firstChild?.textContent
    }
  }, g1)
  check(
    'over the middle of a group row the card rings itself in the accent, says which group it joins, and no gap opens',
    same(ringed.ring, [g1]) &&
      ringed.gaps === 0 &&
      ringed.stray === 0 &&
      ringed.into &&
      ringed.inset &&
      /rgb\(228, 65, 43\)/.test(ringed.shadow) &&
      /inset/.test(ringed.shadow) &&
      !!ringed.name &&
      ringed.label === 'Into ' + ringed.name &&
      ringed.buttons === 0,
    JSON.stringify(ringed)
  )
  await page.mouse.up()
  await landed()
  await L.waitSaved(page)
  check(
    'released over the middle of a group, the layer goes into the group',
    (await memberOf('badge')) === g1 && (await depthOf('badge')) === '1',
    String(await memberOf('badge'))
  )
  await key('Control+z')
  await L.waitSaved(page)
  check('and it was one undo step', (await memberOf('badge')) === undefined && same(await order(), o0))

  // before the group: a gap at the indent of the top level
  await pick('legal', 20)
  await over(g1, 0.1)
  check(
    'over the upper band of a group the gap opens above it, at the top-level indent',
    (await gapIndent()) === '0px' && (await page.locator('.ed-row[data-ring]').count()) === 0
  )
  await page.mouse.up()
  await landed()
  const beforeG1 = o0.filter((x) => x !== 'legal')
  beforeG1.splice(beforeG1.indexOf(g1), 0, 'legal')
  check(
    'released there, the layer is above the group and not in it',
    same(await order(), beforeG1) && (await depthOf('legal')) === '0'
  )
  await key('Control+z')

  // after an open group: inside it, at the indent of its members; below its last member: out of it
  await pick('legal', 20)
  await over(g1, 0.9)
  const inside = await gapIndent()
  await over('sun', 0.7)
  const insideMember = await gapIndent()
  await over('sun-halo', 0.9)
  const afterLast = await gapIndent()
  await over('background', 0.2)
  const outside = await gapIndent()
  check(
    'landing inside an open group reads differently from landing after it: the gap is indented only inside',
    inside === '20px' && insideMember === '20px' && afterLast === '20px' && outside === '0px',
    [inside, insideMember, afterLast, outside].join(' ')
  )
  await over(g1, 0.9)
  await page.mouse.up()
  await landed()
  await L.waitSaved(page)
  check(
    'released after the open group row the layer is its first member',
    (await memberOf('legal')) === g1 && (await depthOf('legal')) === '1'
  )
  const inOrder = await order()
  const legalName = await row('legal')
    .locator('.ed-row-name')
    .evaluate((n) => n.firstChild?.textContent)
  const legalSaid = (await page.locator('.ed-layers [role="status"]').textContent()) ?? ''
  check(
    'and the drop is announced with the row of the layer, not the row of its group',
    legalSaid === legalName + ', ' + (inOrder.indexOf('legal') + 1) + ' of ' + inOrder.length &&
      inOrder.indexOf('legal') === inOrder.indexOf(g1) + 1,
    legalSaid + ' / ' + inOrder.indexOf('legal') + ' under ' + inOrder.indexOf(g1)
  )
  await key('Control+z')
  await L.waitSaved(page)
  check('one undo takes it out again', (await memberOf('legal')) === undefined && same(await order(), o0))

  // a collapsed group opens after being held over
  await row(g1).locator('.ed-row-fold').click()
  const closedCount = await page.locator('.ed-row[data-row-id]').count()
  check(
    'a collapsed group hides its members',
    closedCount === o0.length - 2 && (await row(g1).locator('.ed-row-fold').getAttribute('aria-expanded')) === 'false'
  )
  // released over a collapsed group before it opens: the layer is a member, and the card sinks into the group row
  const errorsBefore = pageErrors.length
  await pick('badge', 20)
  await over(g1, 0.5)
  const sinking = await page.evaluate(() => ({
    into: document.querySelector('.ed-drag-card')?.hasAttribute('data-into'),
    label: document.querySelector('.ed-drag-card .ed-drag-into')?.textContent,
    open: document.querySelectorAll('.ed-row[data-row-id]').length
  }))
  await page.mouse.up()
  await page.waitForTimeout(40)
  const settling = await page.evaluate(() => {
    const c = document.querySelector('.ed-drag-card')
    return c ? { settle: c.hasAttribute('data-settle'), into: c.hasAttribute('data-into') } : null
  })
  await landed()
  await L.waitSaved(page)
  check(
    'released over a collapsed group in under 600 ms: the layer is a member, the card settled into the group and is gone, nothing is left hidden, no error',
    sinking.into === true &&
      sinking.open === closedCount &&
      (await memberOf('badge')) === g1 &&
      settling?.settle === true &&
      settling?.into === true &&
      (await card().count()) === 0 &&
      (await page.locator('.ed-row[data-lifted]').count()) === 0 &&
      (await page.evaluate(() => !document.documentElement.hasAttribute('data-reordering'))) &&
      pageErrors.length === errorsBefore,
    JSON.stringify({ sinking, settling, errors: pageErrors.length - errorsBefore })
  )
  await key('Control+z')
  await L.waitSaved(page)
  check('and that drop was one undo step', (await memberOf('badge')) === undefined)
  await pick('badge', 20)
  await over(g1, 0.5)
  await page.waitForTimeout(250)
  const early = await row(g1).locator('.ed-row-fold').getAttribute('aria-expanded')
  await page.waitForTimeout(700)
  const late = await row(g1).locator('.ed-row-fold').getAttribute('aria-expanded')
  const opened = await page.evaluate(() => ({
    rows: document.querySelectorAll('.ed-row[data-row-id]').length,
    ring: document.querySelector('.ed-row[data-ring]')?.dataset.rowId
  }))
  check(
    'held over the middle of a collapsed group it stays shut for a moment and then opens, keeping its ring',
    early === 'false' && late === 'true' && opened.rows === o0.length && opened.ring === g1,
    early + ' ' + late + ' ' + JSON.stringify(opened)
  )
  await over(g1, 0.9)
  check(
    'and the layers can then be put among its members: the gap opens at the indent of the members',
    (await gapIndent()) === '20px'
  )
  await page.mouse.up()
  await landed()
  await L.waitSaved(page)
  check('released among the members of the group that opened, the layer is a member', (await memberOf('badge')) === g1)
  await key('Control+z')
  await L.waitSaved(page)

  // where a drop is not possible: no gap, the card dims, a release is a cancel
  await L.waitSaved(page)
  const wRefused = writes.length
  await pick(g1, 20)
  await over(g2, 0.5)
  const nope = await page.evaluate(() => ({
    refused: document.querySelector('.ed-drag-card')?.hasAttribute('data-refused'),
    gaps: document.querySelectorAll('.ed-gap').length,
    gapTop: document.querySelector('.ed-gap')?.getBoundingClientRect().top,
    rings: document.querySelectorAll('.ed-row[data-ring]').length,
    into: document.querySelector('.ed-drag-card')?.hasAttribute('data-into')
  }))
  const nowTops = await tops()
  check(
    'a group over the middle of another group: the gap stays at home (no row moves), no ring, the card is dimmed',
    nope.refused === true &&
      nope.gaps === 1 &&
      Math.abs(nope.gapTop - restTops[g1]) < 1.5 &&
      Object.keys(nowTops).every((k) => Math.abs(nowTops[k] - restTops[k]) < 1.5) &&
      nope.rings === 0 &&
      nope.into === false,
    JSON.stringify(nope)
  )
  await page.mouse.up()
  await landed()
  check(
    'and releasing there is a cancel: the order is the same and nothing was sent',
    same(await order(), o0) && writes.length === wRefused
  )

  // several rows together
  await row('badge').locator('.ed-row-name').click()
  await row('cta')
    .locator('.ed-row-name')
    .click({ modifiers: ['Control'] })
  check('two rows are selected', same(await selected(), ['badge', 'cta']))
  await pick('cta', 20, ['badge', 'cta'])
  await over('product', 0.5)
  const pile = await page.evaluate(() => ({
    chip: document.querySelector('.ed-drag-count')?.textContent,
    text: document.querySelector('.ed-drag-card')?.textContent,
    gap: document.querySelector('.ed-gap')?.getBoundingClientRect().height,
    lifted: document.querySelectorAll('.ed-row[data-lifted]').length,
    sel: [...document.querySelectorAll('.ed-row[aria-selected="true"]')].length
  }))
  check(
    'several rows travel as one card: the pressed row content with a count',
    pile.chip === '2' && pile.text.startsWith('Button') && pile.lifted === 2,
    JSON.stringify(pile)
  )
  check('and the gap is as tall as all of them', Math.abs(pile.gap - 2 * H) < 1.5, String(pile.gap))
  await page.mouse.up()
  await landed()
  await L.waitSaved(page)
  const productAt = (await order()).indexOf('product')
  check(
    'released, they land together in their own order, in the place of the product picture (which gives way)',
    same((await order()).slice(productAt - 2, productAt), ['badge', 'cta']) && same(await selected(), ['badge', 'cta'])
  )
  check(
    'the drop of several rows is announced',
    /^Button and 1 more, \d+ of \d+$/.test((await page.locator('.ed-layers [role="status"]').textContent()) ?? ''),
    (await page.locator('.ed-layers [role="status"]').textContent()) ?? ''
  )
  await key('Control+z')
  check('and it was one undo step', same(await order(), o0))
  await undoAll()
  check('the groups are undone and the creative is back as it was', same(await order(), start) && (await undoOff()))
  await L.waitSaved(page)

  mark('before: cancelling several rows that are not together')
  // ---- cancelling a drag of rows that are not next to each other: they glide back and never lie over one another
  await row('badge').locator('.ed-row-name').click()
  await row('cta')
    .locator('.ed-row-name')
    .click({ modifiers: ['Control'] })
  const apart = Math.abs(start.indexOf('badge') - start.indexOf('cta'))
  check(
    'two rows that are not next to each other are selected',
    apart > 1 && same(await selected(), ['badge', 'cta']),
    'distance ' + apart
  )
  const wApart = writes.length
  const pc = await pick('cta', 0, ['badge', 'cta'])
  await page.mouse.move(pc.x, pc.y + 2 * H + 8, { steps: 10 })
  await page.waitForTimeout(260)
  await page
    .waitForFunction(
      () =>
        document.querySelectorAll('.ed-drag-card').length === 1 && document.querySelectorAll('.ed-gap').length === 1,
      null,
      { timeout: 3000 }
    )
    .catch(() => undefined) // a slow machine draws the card late
  check(
    'moved two rows down: the card is held and the gap has left home',
    (await card().count()) === 1 && (await page.locator('.ed-gap').count()) === 1
  )
  await page.evaluate(() => {
    const overlap = (a, b) => Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top)
    window.__worst = { overlap: 0, frames: 0, between: '', phases: new Set() }
    const t0 = performance.now()
    window.__sampled = new Promise((done) => {
      const f = () => {
        const shown = [...document.querySelectorAll('.ed-row[data-row-id]:not([data-lifted])')].map((r) => ({
          id: r.dataset.rowId,
          box: r.getBoundingClientRect()
        }))
        window.__worst.frames++
        window.__worst.phases.add(document.querySelector('.ed-layer-list').dataset.drag ?? 'none')
        for (let i = 0; i < shown.length; i++)
          for (let j = i + 1; j < shown.length; j++) {
            const o = overlap(shown[i].box, shown[j].box)
            if (o > window.__worst.overlap)
              window.__worst = { ...window.__worst, overlap: o, between: shown[i].id + '/' + shown[j].id }
          }
        if (performance.now() - t0 < 300) requestAnimationFrame(f)
        else done(true)
      }
      requestAnimationFrame(f)
    })
  })
  await page.keyboard.press('Escape')
  await page.evaluate(() => window.__sampled)
  const worst = await page.evaluate(() => ({
    overlap: Math.round(window.__worst.overlap * 10) / 10,
    between: window.__worst.between,
    frames: window.__worst.frames,
    phases: [...window.__worst.phases]
  }))
  check(
    'cancelling them: no two rows overlap by more than 1 px on any frame while they glide back',
    worst.overlap <= 1 && worst.frames > 8 && worst.phases.includes('cancel'),
    JSON.stringify(worst)
  )
  await landed()
  const restAfter = await page.evaluate(() => ({
    styled: [...document.querySelectorAll('.ed-row[data-row-id]')].filter(
      (r) => r.style.transform || r.dataset.lifted || r.dataset.reveal
    ).length,
    anims: document.getAnimations().length,
    gap: document.querySelectorAll('.ed-gap').length,
    drag: document.querySelector('.ed-layer-list').dataset.drag ?? null
  }))
  check(
    'afterwards no row has a transform or an animation, the gap is gone and the order is the same',
    restAfter.styled === 0 &&
      restAfter.anims === 0 &&
      restAfter.gap === 0 &&
      restAfter.drag === null &&
      same(await order(), start) &&
      (await card().count()) === 0 &&
      writes.length === wApart,
    JSON.stringify(restAfter)
  )
  await page.mouse.up()
  await settle()
  await page.keyboard.press('Escape')
  await settle()

  mark('before: the layer leaves the document during a drag')
  // ---- the dragged layer is taken away from under the pointer (undo of the duplicate it is): the drag ends, nothing is stuck
  await row('badge').locator('.ed-row-name').click()
  await page.keyboard.press('Control+d')
  await page.waitForTimeout(400)
  const withCopy = await order()
  const copyId = withCopy.find((x) => !start.includes(x))
  check('Ctrl+D makes a copy of the badge', !!copyId && withCopy.length === start.length + 1, copyId ?? 'none')
  if (copyId) {
    await L.waitSaved(page)
    const pd = await pick(copyId, 20)
    await page.mouse.move(pd.x, pd.y + 40, { steps: 6 })
    check(
      'the copy is lifted',
      (await card().count()) === 1 &&
        (await page.evaluate(() => document.documentElement.hasAttribute('data-reordering')))
    )
    await page.keyboard.press('Control+z')
    await page.mouse.up()
    let ended = null
    for (const t0 = Date.now(); Date.now() - t0 < 500;) {
      ended = await page.evaluate(() => ({
        reordering: document.documentElement.hasAttribute('data-reordering'),
        card: document.querySelectorAll('.ed-drag-card').length,
        drag: document.querySelector('.ed-layer-list').dataset.drag ?? null
      }))
      if (!ended.reordering && !ended.card) break
      await page.waitForTimeout(25)
    }
    check(
      'undoing the duplicate mid-drag ends the drag within 500 ms: no grabbing cursor, no card, no state left on the list',
      !!ended && !ended.reordering && ended.card === 0 && ended.drag === null,
      JSON.stringify(ended)
    )
    check(
      'and the order is what it was before the duplicate',
      same(await order(), start) && (await undoOff()),
      (await order()).join(',')
    )
    const cursor = await page.evaluate(() => getComputedStyle(document.body).cursor)
    check('the page has its own cursor again', cursor !== 'grabbing', cursor)
  }
  await L.waitSaved(page)

  mark('before: edges')
  // ---- near the lower or upper edge of the list it scrolls by itself, and the target keeps updating
  await row('badge').locator('.ed-row-name').click()
  for (let i = 0; i < 12; i++) await page.keyboard.press('Control+d')
  await page.waitForTimeout(400)
  const size = await page.evaluate(() => {
    const l = document.querySelector('.ed-layer-list')
    return { scroll: l.scrollHeight, client: l.clientHeight }
  })
  check(
    'in a short window the list holds more rows than it shows',
    size.scroll > size.client + 40,
    JSON.stringify(size)
  )
  const withCopies = await order()
  const lb = await page.locator('.ed-layer-list').boundingBox()
  const pe = await pick('badge', 20)
  const read = () =>
    page.evaluate(() => ({
      top: document.querySelector('.ed-layer-list').scrollTop,
      gap: parseFloat(document.querySelector('.ed-gap')?.style.getPropertyValue('--gap-y'))
    }))
  await page.mouse.move(pe.x, lb.y + lb.height - 12, { steps: 8 })
  const samples = []
  for (let i = 0; i < 10; i++) {
    samples.push(await read())
    await page.waitForTimeout(40)
  }
  const s1 = samples[0]
  const s2 = samples[samples.length - 1]
  check(
    'resting the pointer near the lower edge scrolls the list by itself',
    s2.top > s1.top && s2.top > 20,
    s1.top + ' -> ' + s2.top
  )
  check(
    'and the target keeps updating while it scrolls: the gap moves down the list',
    s2.gap > s1.gap && samples.every((s, i) => i === 0 || s.gap >= samples[i - 1].gap),
    samples.map((s) => s.top + '/' + s.gap).join(' ')
  )
  await page.waitForTimeout(900)
  const s3 = await page.evaluate(() => ({
    top: document.querySelector('.ed-layer-list').scrollTop,
    max: document.querySelector('.ed-layer-list').scrollHeight - document.querySelector('.ed-layer-list').clientHeight
  }))
  check('it stops at the end of the list', Math.abs(s3.top - s3.max) <= 1, JSON.stringify(s3))
  await page.mouse.move(pe.x, lb.y + 6, { steps: 8 })
  await page.waitForTimeout(1500)
  const s4 = await page.evaluate(() => document.querySelector('.ed-layer-list').scrollTop)
  check('and near the upper edge it scrolls back up', s4 < s3.top - 20, s3.top + ' -> ' + s4)
  await page.keyboard.press('Escape')
  await landed()
  check(
    'Escape cancels it with the list scrolled: nothing changes',
    same(await order(), withCopies) && (await card().count()) === 0
  )
  await page.mouse.up()
  await undoAll()
  await L.waitSaved(page)
  check('the copies made for the long list are undone', same(await order(), start))

  mark('before: reduced motion')
  // ---- reduced motion: the card, the gap and the ring still appear; nothing glides or scales
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await pick('headline', 20)
  await over(start[0], 0.25)
  const calm = await page.evaluate(() => ({
    card: !!document.querySelector('.ed-drag-card'),
    gap: !!document.querySelector('.ed-gap'),
    scale: getComputedStyle(document.querySelector('.ed-drag-card')).scale,
    anims: document.getAnimations().length,
    t: getComputedStyle(document.querySelector('.ed-row[data-row-id="badge"]')).transitionDuration,
    moved: Math.round(document.querySelector('.ed-row[data-row-id="badge"]').getBoundingClientRect().top)
  }))
  check(
    'under reduced motion the card and the gap still appear, with no scale and no animation running',
    calm.card && calm.gap && (calm.scale === 'none' || calm.scale === '1') && calm.anims === 0,
    JSON.stringify(calm)
  )
  check(
    'the rows make room at once: no transition on them',
    /^0s(, 0s)*$/.test(calm.t) && calm.moved > home.badge + 30,
    JSON.stringify(calm) + ' ' + home.badge
  )
  await page.mouse.up()
  await page.waitForTimeout(60)
  const calmDone = await page.evaluate(() => ({
    card: !!document.querySelector('.ed-drag-card'),
    anims: document.getAnimations().length
  }))
  check(
    'the order still changes, at once, and nothing is left running',
    same(await order(), moved(start, 'headline', 0)) && !calmDone.card && calmDone.anims === 0,
    JSON.stringify(calmDone)
  )
  await key('Control+z')
  const fr = await sampled('cta', async () => {
    await grip('cta').focus()
    await page.keyboard.press('Alt+ArrowUp')
  })
  check(
    'and a keyboard move changes places at once, without gliding',
    new Set(fr.filter((v, i) => i > 0 && v !== fr[0])).size <= 1,
    fr.slice(0, 12).join(' ')
  )
  await key('Control+z')
  await page.emulateMedia({ reducedMotion: 'no-preference' })
  check('the order is back after the reduced-motion drive', same(await order(), start) && (await undoOff()))

  mark('before: touch')
  // ---- touch: the grip takes no page scroll; the rest of a row lifts after a hold, so the list can still be scrolled
  check(
    'the grip has touch-action none and the row lets a finger scroll the list',
    (await grip('cta').evaluate((g) => getComputedStyle(g).touchAction)) === 'none' &&
      (await row('cta').evaluate((r) => getComputedStyle(r).touchAction)) === 'pan-y'
  )
  const cdp = await page.context().newCDPSession(page)
  const touch = (type, x, y) =>
    cdp.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x, y, id: 1 }] })
  const nm = await row('cta').locator('.ed-row-name').boundingBox()
  const nx = nm.x + 20
  const ny = nm.y + nm.height / 2
  await touch('touchStart', nx, ny)
  await page.waitForTimeout(80)
  await touch('touchMove', nx, ny + 3)
  const early2 = await card().count()
  await page.waitForTimeout(260)
  const held = await card().count()
  check(
    'a finger on the row itself does not lift it at once, only after a hold of about 200 ms',
    early2 === 0 && held === 1,
    early2 + ' then ' + held
  )
  const t2 = await row(start[start.indexOf('cta') + 3]).boundingBox()
  await touch('touchMove', nx, t2.y + t2.height * 0.8)
  await page.waitForTimeout(200)
  await touch('touchMove', nx, t2.y + t2.height * 0.85)
  await touch('touchEnd')
  await landed()
  check(
    'and then it moves like a mouse drag: the layer is dropped',
    !same(await order(), start) && (await card().count()) === 0,
    (await order()).join(',')
  )
  await key('Control+z')
  await touch('touchStart', nx, ny)
  await touch('touchMove', nx, ny + 4)
  await touch('touchMove', nx, ny + 40)
  await page.waitForTimeout(350)
  check('a finger that moves before the hold is a scroll: no card', (await card().count()) === 0)
  await touch('touchEnd')
  await settle()
  const gb = await grip('cta').boundingBox()
  await touch('touchStart', gb.x + 8, gb.y + 14)
  await touch('touchMove', gb.x + 8, gb.y + 24)
  await page.waitForTimeout(80)
  check('a finger on the grip lifts the row after the same 4 px as a mouse', (await card().count()) === 1)
  await touch('touchMove', gb.x + 8, gb.y + 120)
  await page.keyboard.press('Escape')
  await landed()
  await touch('touchEnd')
  await landed()
  check('and a cancel puts it back', same(await order(), start) && (await card().count()) === 0 && (await undoOff()))
  await L.waitSaved(page)

  mark('before: click and the other controls')
  // ---- a click on the grip or the row selects; the eye, the lock and the name keep working
  await grip('eyebrow').click()
  check(
    'a click on the grip selects the row and moves nothing',
    same(await selected(), ['eyebrow']) && same(await order(), start)
  )
  await row('product').locator('.ed-row-name').click()
  check('a click on the row selects it', same(await selected(), ['product']))
  await page.getByRole('button', { name: 'Hide Logo lockup' }).click()
  check(
    'the eye still hides the layer',
    (await page.getByRole('button', { name: 'Show Logo lockup' }).count()) === 1 && same(await selected(), ['product'])
  )
  await page.getByRole('button', { name: 'Lock Sun disc' }).click()
  check('the lock still locks the layer', (await page.getByRole('button', { name: 'Unlock Sun disc' }).count()) === 1)
  await row('legal').locator('.ed-row-name').dblclick()
  await page.getByLabel('Layer name', { exact: true }).fill('Fine print')
  await key('Enter')
  check('a double click still renames the layer', (await names()).includes('Fine print'))
  check('the row of the grip can be told apart from the name: renaming did not move it', same(await order(), start))
  await L.waitSaved(page)

  mark('before: keyboard')
  // ---- from the keyboard: Alt+Up and Alt+Down on the grip
  await key('Control+z') // the rename
  await key('Control+z') // the lock
  await key('Control+z') // the eye
  await L.waitSaved(page)
  await L.openEditor(page)

  mark('before: the name shown for the button layer')
  // ---- the studio names the button layer "CTA"; the product says "Button" wherever it shows a layer's name, and renaming still works on the stored name
  {
    const shown = () =>
      row('cta')
        .locator('.ed-row-name')
        .evaluate((n) => n.firstChild?.textContent)
    const w0 = writes.length
    check(
      'the studio stores the button layer as "CTA" and the layers list says "Button"',
      (await L.serverLayer('cta')).name === 'CTA' && (await shown()) === 'Button',
      (await L.serverLayer('cta')).name + ' / ' + (await shown())
    )
    const tip = await row('cta').locator('.ed-row-name').getAttribute('title')
    check(
      'its tooltip, the grip, the eye and the lock say Button, and nothing in the list says CTA',
      tip === 'Button' &&
        (await row('cta').getByRole('button', { name: 'Reorder Button' }).count()) === 1 &&
        (await row('cta').getByRole('button', { name: 'Hide Button' }).count()) === 1 &&
        (await row('cta').getByRole('button', { name: 'Lock Button' }).count()) === 1 &&
        (await page.locator('.ed-layers [aria-label*="CTA"], .ed-layers [title*="CTA"]').count()) === 0,
      String(tip)
    )
    await row('cta').locator('.ed-row-name').click()
    check(
      "the inspector's heading says Button, with its tooltip",
      (await page.locator('.ed-insp-head h2').textContent()) === 'Button' &&
        (await page.locator('.ed-insp-head h2').getAttribute('title')) === 'Button'
    )
    await row('cta').locator('.ed-row-name').dblclick()
    check(
      'renaming starts from the name that is shown, "Button", not from the stored "CTA"',
      (await page.getByLabel('Layer name', { exact: true }).inputValue()) === 'Button',
      await page.getByLabel('Layer name', { exact: true }).inputValue()
    )
    await page.keyboard.press('Escape')
    await page.waitForTimeout(400)
    check(
      "and leaving it with Escape writes nothing: the studio's name stays and the list still says Button",
      writes.length === w0 && (await L.serverLayer('cta')).name === 'CTA' && (await shown()) === 'Button',
      writes.length - w0 + ' writes'
    )
    // committing the field as it started writes nothing, by Enter and by leaving the field: "Button" is not written over the studio's "CTA"
    await row('cta').locator('.ed-row-name').dblclick()
    await key('Enter')
    await page.waitForTimeout(500)
    check(
      'committing it unchanged with Enter writes nothing: the studio keeps "CTA", the list says Button, and there is nothing to undo',
      writes.length === w0 &&
        (await L.serverLayer('cta')).name === 'CTA' &&
        (await shown()) === 'Button' &&
        (await undoOff()),
      writes.length - w0 + ' writes, stored ' + (await L.serverLayer('cta')).name
    )
    await row('cta').locator('.ed-row-name').dblclick()
    await page.getByLabel('Layer name', { exact: true }).blur()
    await page.waitForTimeout(500)
    check(
      'and so does leaving the field unchanged',
      writes.length === w0 &&
        (await L.serverLayer('cta')).name === 'CTA' &&
        (await shown()) === 'Button' &&
        (await undoOff()),
      writes.length - w0 + ' writes'
    )
    await row('cta').locator('.ed-row-name').dblclick()
    await page.getByLabel('Layer name', { exact: true }).fill('  ')
    await key('Enter')
    await page.waitForTimeout(400)
    check(
      'a blank name writes nothing either',
      writes.length === w0 && (await L.serverLayer('cta')).name === 'CTA' && (await shown()) === 'Button'
    )
    await row('cta').locator('.ed-row-name').dblclick()
    await page.getByLabel('Layer name', { exact: true }).fill('Shop button')
    await key('Enter')
    await L.waitSaved(page)
    check(
      'a name the person gave is shown and stored as given, in the list, the heading and the labels',
      (await shown()) === 'Shop button' &&
        (await L.serverLayer('cta')).name === 'Shop button' &&
        (await page.locator('.ed-insp-head h2').textContent()) === 'Shop button' &&
        (await row('cta').getByRole('button', { name: 'Hide Shop button' }).count()) === 1
    )
    await key('Control+z')
    await L.waitSaved(page)
    check(
      'undoing the name brings back the studio\'s "CTA", shown again as Button',
      (await L.serverLayer('cta')).name === 'CTA' && (await shown()) === 'Button',
      (await L.serverLayer('cta')).name + ' / ' + (await shown())
    )
    await shot('int-layers-button-name')
  }

  mark('before: the names shown for the supporting line and the badge')
  // ---- the studio names them "Subheadline" and "Promotional badge"; the product says "Supporting line" and "Badge" (the words of the brief), and a name a person gave stays
  {
    const shownOf = (id) =>
      row(id)
        .locator('.ed-row-name')
        .evaluate((n) => n.firstChild?.textContent)
    const w0 = writes.length
    const sub = await L.serverLayer('subheadline')
    const badge = await L.serverLayer('badge')
    check(
      'the studio stores "Subheadline" and "Promotional badge"; the layers list says "Supporting line" and "Badge"',
      sub.name === 'Subheadline' &&
        badge.name === 'Promotional badge' &&
        (await shownOf('subheadline')) === 'Supporting line' &&
        (await shownOf('badge')) === 'Badge',
      sub.name + ' / ' + badge.name + ' / ' + (await shownOf('subheadline')) + ' / ' + (await shownOf('badge'))
    )
    check(
      'and so do their tooltips and the grip, eye and lock',
      (await row('subheadline').locator('.ed-row-name').getAttribute('title')) === 'Supporting line' &&
        (await row('subheadline').getByRole('button', { name: 'Hide Supporting line' }).count()) === 1 &&
        (await row('badge').getByRole('button', { name: 'Lock Badge' }).count()) === 1 &&
        (await page.locator('.ed-layers').innerText()).search(/Subheadline|Promotional badge/) === -1
    )
    await row('subheadline').locator('.ed-row-name').click()
    check(
      "the inspector's heading says Supporting line",
      (await page.locator('.ed-insp-head h2').textContent()) === 'Supporting line'
    )
    await row('subheadline').locator('.ed-row-name').dblclick()
    check(
      'its rename field starts from the shown name',
      (await page.getByLabel('Layer name', { exact: true }).inputValue()) === 'Supporting line'
    )
    await key('Enter')
    await page.waitForTimeout(500)
    check(
      'committing it unchanged writes nothing',
      writes.length === w0 && (await L.serverLayer('subheadline')).name === 'Subheadline' && (await undoOff()),
      writes.length - w0 + ' writes'
    )
    await row('subheadline').locator('.ed-row-name').dblclick()
    await page.getByLabel('Layer name', { exact: true }).fill('Strapline')
    await key('Enter')
    await L.waitSaved(page)
    check(
      'a name the person gave is stored and shown as given',
      (await L.serverLayer('subheadline')).name === 'Strapline' &&
        (await shownOf('subheadline')) === 'Strapline' &&
        (await page.locator('.ed-insp-head h2').textContent()) === 'Strapline'
    )
    await row('subheadline').locator('.ed-row-name').dblclick()
    check(
      'and renaming it again starts from that name',
      (await page.getByLabel('Layer name', { exact: true }).inputValue()) === 'Strapline'
    )
    await key('Escape')
    await key('Control+z')
    await L.waitSaved(page)
    check(
      'undoing it brings back the studio\'s "Subheadline", shown again as Supporting line',
      (await L.serverLayer('subheadline')).name === 'Subheadline' &&
        (await shownOf('subheadline')) === 'Supporting line'
    )
    await shot('int-layers-brief-names')
  }

  const base = await order()
  const chosen = await selected()
  await grip('cta').focus()
  await key('Alt+ArrowUp')
  check(
    'Alt+Up on the grip moves the row one place up',
    same(await order(), moved(base, 'cta', base.indexOf('cta') - 1)),
    (await order()).slice(0, 4).join(',')
  )
  check(
    'the grip keeps the focus after the move',
    (await page.evaluate(() => document.activeElement?.closest('.ed-row')?.dataset.rowId)) === 'cta'
  )
  check(
    'the move is said to a screen reader',
    /Button, 2 of \d+/.test((await page.locator('.ed-layers [role="status"]').textContent()) ?? ''),
    (await page.locator('.ed-layers [role="status"]').textContent()) ?? ''
  )
  await key('Alt+ArrowUp')
  check('and again', same(await order(), moved(base, 'cta', 0)))
  await key('Alt+ArrowUp')
  check('Alt+Up on the top row changes nothing', same(await order(), moved(base, 'cta', 0)))
  await key('Alt+ArrowDown')
  check('Alt+Down moves the row one place down', same(await order(), moved(base, 'cta', 1)))
  await key('Control+z')
  check('one undo takes back one keyboard move', same(await order(), moved(base, 'cta', 0)))
  await key('Control+z')
  await key('Control+z')
  check('and the undos after it the moves before', same(await order(), base))
  await L.waitSaved(page)
  check('a keyboard move leaves the selection alone', same(await selected(), chosen))
  await key('Alt+ArrowUp')
  check(
    'the editor keeps its own keys: Alt+Up did not nudge or deselect',
    same(await order(), moved(base, 'cta', base.indexOf('cta') - 1))
  )
  await key('Control+z')

  // ---- the limits: a locked layer, a hidden layer and the Background can all be moved
  const step = async (id, k, by) => {
    const before = await order()
    await grip(id).focus()
    await key(k)
    return same(await order(), moved(before, id, before.indexOf(id) + by))
  }
  await page.getByRole('button', { name: 'Lock Eyebrow' }).click()
  check('a locked layer can be moved with the keyboard', await step('eyebrow', 'Alt+ArrowUp', -1))
  await dragGrip('eyebrow', (await order())[0], 'before')
  check('and by dragging', (await order())[0] === 'eyebrow')
  await page.getByRole('button', { name: 'Hide Logo lockup' }).click()
  check('a hidden layer can be moved', await step('logo', 'Alt+ArrowDown', 1))
  const bottom = (await order()).indexOf('background') === rowCount - 1
  check(
    'the Background is an ordinary layer: it moves up one place',
    bottom && (await step('background', 'Alt+ArrowUp', -1))
  )
  await page.getByRole('button', { name: 'Unlock Eyebrow' }).click() // the lock and the eye are put back (the studio keeps them: a rebuild does not reset them)
  await page.getByRole('button', { name: 'Show Logo lockup' }).click()
  await L.waitSaved(page)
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
await L.waitSaved(page, 15000).catch(() => undefined)
await browser.close()
const final = await cleanStart()
check(
  'the creative is left clean again, its layers in the order they were found',
  final.ok && (await restoreLayerOrder(startOrder))
)
process.exit(await L.finish(pageErrors))
