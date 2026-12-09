/*
 * Drives the press-and-drag on the editor canvas in a real browser against a real studio server (no mock): a press on the
 * product picture moves the product and nothing else, though a full-box polygon (the accent stripe) is drawn above it; the
 * same press-and-drag on the visible backdrop picture and on the painted part of the slanted colour panel moves that layer
 * alone; undo puts each back. Every check prints PASS or FAIL; the exit code is 1 when any failed.
 *
 *   node dev/drive-drag.mjs
 *
 * Needs: the development server (studio-web/dev/README.md) with the seeded workspace and its creatives built, on BASE
 * (default http://127.0.0.1:7070). Environment: BASE, CAMPAIGN and CREATIVE (product/format/locale; by default the diagonal
 * design of Summer Refresh), SHOTS (folder for the
 * screenshots drag-product.png, drag-backdrop.png and drag-panel.png), CHROME_PATH.
 *
 * Where to press is worked out here from the saved document, with a small drawn-area test of its own (a rectangle, an oval,
 * a polygon, an arch, turned or not), not from the editor's code: the layer topmost at the point must be the one under test.
 * When the creative has no full-box polygon above its product (the seeded diagonal design has two: the panel and the stripe),
 * one is added through the API and taken away again at the end.
 */
// The seeded Summer Refresh campaign is the diagonal design: a slanted color panel and an accent stripe, each with a box as big as the
// artboard, above the product picture (the owner's case). The library reads these at import, so they are set before it is loaded.
process.env.CAMPAIGN ??= 'summer-refresh'
process.env.CREATIVE ??= 'citrus-sparkling-water/social-square/en'
const L = await import('./drive-lib.mjs')
const { check, api, serverDoc, docUrl, editorUrl, cleanStart } = L

/** Whether the point is on what the layer draws. */
function drawn(l, p) {
  if (!l.visible || l.locked || l.type === 'group') return false
  let { x, y } = p
  if (l.rotation) {
    const r = (-l.rotation * Math.PI) / 180
    const cx = l.x + l.width / 2
    const cy = l.y + l.height / 2
    ;[x, y] = [
      cx + (x - cx) * Math.cos(r) - (y - cy) * Math.sin(r),
      cy + (x - cx) * Math.sin(r) + (y - cy) * Math.cos(r)
    ]
  }
  if (x < l.x || y < l.y || x > l.x + l.width || y > l.y + l.height) return false
  const outline = l.type === 'shape' ? l : l.type === 'image' ? l.mask : undefined
  if (!outline) return true
  const u = (x - l.x) / l.width
  const v = (y - l.y) / l.height
  if (outline.shape === 'ellipse') return (2 * u - 1) ** 2 + (2 * v - 1) ** 2 <= 1
  if (outline.shape === 'arch') {
    const rx = l.width / 2
    const ry = Math.min(rx, l.height)
    return v * l.height >= ry || ((u * l.width - rx) / rx) ** 2 + ((v * l.height - ry) / ry) ** 2 <= 1
  }
  if (outline.shape === 'polygon' && outline.points.length >= 3) {
    let inside = false
    const pts = outline.points
    for (let i = 0, j = pts.length - 1; i < pts.length; j = i++)
      if (
        pts[i].y > v !== pts[j].y > v &&
        u < ((pts[j].x - pts[i].x) * (v - pts[i].y)) / (pts[j].y - pts[i].y) + pts[i].x
      )
        inside = !inside
    return inside
  }
  return true
}
/** The topmost layer drawn at the point (the stack is bottom first). */
const topAt = (doc, p) => [...doc.layers].reverse().find((l) => drawn(l, p))?.id
const fullBox = (doc, l) => l.width * l.height >= doc.artboard.width * doc.artboard.height * 0.9

/** A point where this layer is the topmost drawn, as far from the edges of its drawn area as a coarse search finds: the best of a grid. */
function pointOn(doc, id) {
  const l = doc.layers.find((x) => x.id === id)
  let best
  let bestRoom = -1
  for (let i = 1; i < 40; i++)
    for (let j = 1; j < 40; j++) {
      const p = { x: l.x + (l.width * i) / 40, y: l.y + (l.height * j) / 40 }
      if (topAt(doc, p) !== id) continue
      // Room: how far (in a ring of eight directions) the layer stays the topmost.
      let room = 0
      for (; room < 60; room += 5)
        if (
          ![0, 1, 2, 3, 4, 5, 6, 7].every(
            (k) => topAt(doc, { x: p.x + room * Math.cos(k * 0.785), y: p.y + room * Math.sin(k * 0.785) }) === id
          )
        )
          break
      if (room > bestRoom) [best, bestRoom] = [p, room]
    }
  return best && bestRoom >= 15 ? best : undefined
}

const startState = await cleanStart()
check('the creative starts from the template with no overrides', startState.ok, 'status ' + startState.status)
const start = startState.doc
const art = start.artboard
let setup = null // the layer this script added, when the design had no polygon above its product

const productIx = start.layers.findIndex((l) => l.id === 'product')
check('(set-up) the creative has a product picture', productIx >= 0 && start.layers[productIx].type === 'image')
const isPolygon = (l) => l.type === 'shape' && l.shape === 'polygon' && l.points.length >= 3 && fullBox(start, l)
if (!start.layers.slice(productIx + 1).some(isPolygon)) {
  const added = JSON.parse(
    JSON.stringify(start.layers.find((l) => l.type === 'shape' && l.shape === 'rect') ?? start.layers[0])
  )
  Object.assign(added, {
    type: 'shape',
    id: 'drag-stripe',
    name: 'Drag stripe',
    slot: undefined,
    link: undefined,
    groupId: undefined,
    overrides: [],
    x: 0,
    y: 0,
    width: art.width,
    height: art.height,
    rotation: 0,
    shape: 'polygon',
    cornerRadius: 0,
    points: [
      { x: 0.9, y: 0 },
      { x: 1, y: 0 },
      { x: 0.1, y: 1 },
      { x: 0, y: 1 }
    ],
    fill: { type: 'solid', color: '#FF0000' }
  })
  const layers = [...start.layers]
  layers.splice(productIx + 1, 0, added)
  const put = await api('PUT', docUrl, { baseRevision: start.revision, document: { ...start, layers } })
  setup = put.status === 200 ? added.id : null
  check('(set-up) a full-box polygon was added above the product', put.status === 200, 'status ' + put.status)
}
const before = await serverDoc()
const stripes = before.layers.slice(before.layers.findIndex((l) => l.id === 'product') + 1).filter(isPolygon)
check(
  '(set-up) a full-box polygon is drawn above the product: ' + stripes.map((l) => l.name).join(', '),
  stripes.length > 0
)
const nameOf = (id) => before.layers.find((l) => l.id === id)?.name
const panel =
  before.layers.find(
    (l) =>
      l.type === 'shape' &&
      l.shape === 'polygon' &&
      fullBox(before, l) &&
      l.id !== setup &&
      /colou?r panel|panel/i.test(l.name)
  ) ??
  before.layers.find((l) => isPolygon(l) && l.id !== setup && !stripes.includes(l)) ??
  before.layers.find((l) => l.id === setup)
const backdropId = before.layers.find((l) => l.id === 'backdrop')?.id

const { browser, page, pageErrors } = await L.openBrowser()
const rectOf = (id) => L.rectOf(page, id)
const num = (label) => L.num(page, label)
const selectedRows = () =>
  page.locator('.ed-layer-list .ed-row[data-selected]').evaluateAll((rows) => rows.map((r) => r.dataset.rowId))
const inspectorTitle = async () => ((await page.locator('.ed-insp-head h2').first().textContent()) ?? '').trim()
const positions = (doc) => Object.fromEntries(doc.layers.map((l) => [l.id, l.x + ',' + l.y]))
const diffIds = (a, b) => Object.keys(a).filter((k) => a[k] !== b[k])

/** Presses at a point of the document, drags 60 screen pixels to the right in 12 steps, and checks what moved and what is selected. */
async function pressAndDrag(label, id, doc, shotName) {
  const at = pointOn(doc, id)
  check(
    label + ': (set-up) a point where it is the topmost layer drawn',
    !!at,
    at ? Math.round(at.x) + ', ' + Math.round(at.y) : 'none'
  )
  if (!at) return
  const r = await rectOf(id)
  const layer = doc.layers.find((l) => l.id === id)
  const scale = r.w / layer.width
  const from = { x: r.x + (at.x - layer.x) * scale, y: r.y + (at.y - layer.y) * scale }
  // Nothing is selected to begin with: a press in the empty stage beside the artboard.
  const stage = await page.locator('.ed-stage').boundingBox()
  await page.mouse.click(stage.x + 6, stage.y + stage.height / 2)
  check(label + ': (set-up) nothing is selected', (await selectedRows()).length === 0)
  const x0 = layer.x
  await L.drag(page, from, { x: from.x + 60, y: from.y })
  const moved = (await num('From left')) - Math.round(x0)
  const expected = 60 / scale
  // Snapping may pull the layer up to six screen pixels to an edge or a guide.
  check(
    label + ': the position changed by the drag, in artboard pixels',
    Math.abs(moved - expected) <= 6 / scale + 1,
    'moved ' +
      moved +
      ', dragged ' +
      expected.toFixed(1) +
      ' (60 screen px at ' +
      (scale * 100).toFixed(1) +
      ' percent)'
  )
  const title = await inspectorTitle()
  check(
    label + ': the inspector names ' + nameOf(id) + ', not a selection of layers',
    title === nameOf(id) && !/layers/.test(title),
    '"' + title + '"'
  )
  const rows = await selectedRows()
  check(
    label + ': the layers panel highlights ' + id + ' alone',
    rows.length === 1 && rows[0] === id,
    JSON.stringify(rows)
  )
  await page.screenshot({ path: L.SHOTS + '/' + shotName })
  await L.waitSaved(page)
  const after = await serverDoc()
  check(
    label + ': saved, and no other layer moved',
    JSON.stringify(diffIds(positions(doc), positions(after))) === JSON.stringify([id]),
    'changed: ' + diffIds(positions(doc), positions(after)).join(', ')
  )
  await page.getByRole('button', { name: 'Undo' }).click()
  await L.waitSaved(page)
  const undone = await serverDoc()
  check(
    label + ': undo puts it back',
    diffIds(positions(doc), positions(undone)).length === 0 && (await num('From left')) === Math.round(x0),
    'x ' + (await num('From left')) + ' of ' + Math.round(x0)
  )
}

try {
  await page.goto(editorUrl)
  await page.waitForSelector('.ed-artboard[data-ready]', { timeout: 15000 })
  check('the editor opens the creative', (await page.locator('.ed-layer').count()) === before.layers.length)

  // The topmost box over the product is the polygon's: the case the owner met.
  const prodPoint = pointOn(before, 'product')
  const boxesOver = before.layers.filter(
    (l) =>
      l.type !== 'group' &&
      l.x <= prodPoint?.x &&
      prodPoint?.x <= l.x + l.width &&
      l.y <= prodPoint?.y &&
      prodPoint?.y <= l.y + l.height
  )
  check(
    '(set-up) over the product the topmost box is not the product: ' +
      boxesOver
        .map((l) => l.name)
        .slice(-3)
        .join(', '),
    boxesOver.at(-1)?.id !== 'product'
  )

  await pressAndDrag('the product', 'product', before, 'drag-product.png')
  if (backdropId) await pressAndDrag('the backdrop picture', backdropId, before, 'drag-backdrop.png')
  else check('the creative has a backdrop picture', false)
  if (panel) await pressAndDrag('the slanted panel (' + panel.name + ')', panel.id, before, 'drag-panel.png')
  else check('the creative has a colour panel', false)

  // A click with no drag on the product selects the product; a second press on it, selected, still moves it.
  const at = pointOn(before, 'product')
  const r = await rectOf('product')
  const scale = r.w / before.layers.find((l) => l.id === 'product').width
  const p = {
    x: r.x + (at.x - before.layers.find((l) => l.id === 'product').x) * scale,
    y: r.y + (at.y - before.layers.find((l) => l.id === 'product').y) * scale
  }
  await page.mouse.click(p.x, p.y)
  check(
    'a click on the product selects the product',
    (await selectedRows()).join() === 'product',
    (await selectedRows()).join()
  )
  const x1 = await num('From left')
  await L.drag(page, p, { x: p.x + 60, y: p.y })
  check(
    'with the product selected, a press on it moves it',
    (await num('From left')) - x1 > 40 / scale,
    'moved ' + ((await num('From left')) - x1)
  )
  await L.waitSaved(page)
  await page.getByRole('button', { name: 'Undo' }).click()
  await L.waitSaved(page)
} catch (e) {
  check('the drive ran to the end', false, String(e?.message ?? e).split('\n')[0])
  await page.screenshot({ path: L.SHOTS + '/drag-failure.png' }).catch(() => undefined)
}

await L.quiet(page).catch(() => undefined)
await browser.close()
if (setup) {
  // The polygon this script added goes away again.
  const cur = (await api('GET', docUrl)).json.document
  await api('PUT', docUrl, {
    baseRevision: cur.revision,
    document: { ...cur, layers: cur.layers.filter((l) => l.id !== setup) }
  })
}
await cleanStart() // the run moved layers: put the creative back to its template
process.exit(await L.finish(pageErrors))
