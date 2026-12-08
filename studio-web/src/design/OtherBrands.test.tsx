import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { ReusableLayout } from '../api/types'
import { OtherBrandsList, ReuseRow, type ReuseList, type RowState } from './OtherBrands'

const split: ReusableLayout = {
  id: 'made-k3j9x0ab',
  name: 'Split Window',
  idea: 'A colour panel carrying the words on the left and a tall window on the right.',
  brandName: 'MigaSol',
  createdAt: '2026-12-07T21:00:00Z',
  provider: 'gemini',
  model: 'gemini-3-pro'
}
const arch: ReusableLayout = {
  id: 'made-q81mzp2c',
  name: 'Arch and Sun',
  idea: '',
  brandName: 'northwind-supply',
  createdAt: '2026-12-06T10:00:00Z'
}
const ready = (...items: ReusableLayout[]): ReuseList => ({ kind: 'ready', items })
const list = (
  l: ReuseList,
  over: { rows?: Record<string, RowState>; taken?: { line: string; removal?: string } } = {}
) =>
  renderToStaticMarkup(
    <OtherBrandsList
      list={l}
      rows={over.rows ?? {}}
      taken={over.taken}
      onUse={() => undefined}
      onRetry={() => undefined}
    />
  )
const row = (item: ReusableLayout, state: RowState = { kind: 'idle' }, locked = false) =>
  renderToStaticMarkup(<ReuseRow item={item} state={state} locked={locked} onUse={() => undefined} />)

describe('the list of designs of other brands', () => {
  it('says it is reading while it reads', () => {
    const out = list({ kind: 'loading' })
    expect(out).toContain('Reading the designs\u2026')
    expect(out).not.toContain('ob-list')
  })

  it('says there is none, in the words asked for, when the studio lists none', () => {
    const out = list(ready())
    expect(out).toContain('No design from another brand has been accepted yet.')
    expect(out).not.toContain('ob-list')
  })

  it("says the studio's sentence when the list could not be read, with a way to try again", () => {
    const out = list({ kind: 'failed', message: 'There is no campaign summer-refresh.' })
    expect(out).toContain('role="alert"')
    expect(out).toContain('There is no campaign summer-refresh.')
    expect(out).toContain('Try again')
  })

  it('lists one row for each design, in the order the studio gave', () => {
    const out = list(ready(split, arch))
    expect(out.match(/<li class="ob-row"/g)).toHaveLength(2)
    expect(out.indexOf('Split Window')).toBeLessThan(out.indexOf('Arch and Sun'))
  })

  it("says the design just taken is the brand's now, and the studio's sentence about a removal under it, as given", () => {
    const removal = 'The oldest unused made design, Old Ribbon, was removed to make room for a new one.'
    const out = list(ready(split), { taken: { line: 'Split Window now belongs to this brand too.', removal } })
    expect(out).toContain('role="status"')
    expect(out).toContain('Split Window now belongs to this brand too.')
    expect(out).toContain('<span class="ob-removed">' + removal + '</span>')
    expect(list(ready(split), { taken: { line: 'X now belongs to this brand too.' } })).not.toContain('ob-removed')
    expect(list(ready(split))).not.toContain('belongs')
  })

  it('locks every button while one design is being checked', () => {
    const out = list(ready(split, arch), { rows: { [split.id]: { kind: 'checking' } } })
    expect(out.match(/disabled=""/g)).toHaveLength(2)
  })
})

describe('a row of that list', () => {
  it("has the design's name, its idea in one line (the whole idea is the tooltip), whose it was and who wrote it, and the button", () => {
    const out = row(split)
    expect(out).toContain('<b class="ob-name">Split Window</b>')
    expect(out).toContain(
      'class="ob-idea" title="A colour panel carrying the words on the left and a tall window on the right."'
    )
    expect(out).toContain('Made for MigaSol \u00b7 Gemini \u00b7 gemini-3-pro')
    expect(out).toContain('>Use here</button>')
    expect(out).not.toContain('disabled')
  })

  it('draws no idea line for a design with none, and no writer for an imported one', () => {
    const out = row(arch)
    expect(out).not.toContain('ob-idea')
    expect(out).toContain('Made for northwind-supply</span>')
    expect(out).not.toContain('Gemini')
  })

  it("does not show the design's identifier", () => {
    expect(row(split).replace(/ data-layout="[^"]*"/, '')).not.toContain('made-k3j9x0ab')
  })

  it('says what it is doing while the studio checks, and is disabled', () => {
    const out = row(split, { kind: 'checking' })
    expect(out).toContain('>Checking it against this campaign\u2026</button>')
    expect(out).toContain('disabled=""')
    expect(out).toContain('aria-busy="true"')
    expect(out).toContain('data-state="checking"')
    expect(out).not.toContain('>Use here<')
  })

  it('is disabled, but still says "Use here", while another design is being checked', () => {
    const out = row(split, { kind: 'idle' }, true)
    expect(out).toContain('disabled=""')
    expect(out).toContain('>Use here</button>')
  })

  it("lists the studio's sentences of a refusal on the row, after the words that say the design does not fit", () => {
    const out = row(split, {
      kind: 'refused',
      lead: 'This design does not fit this campaign:',
      problems: ['Custom 250 x 250 does not leave room.', 'The font Gloock is not one this brand can use.']
    })
    expect(out).toContain('role="alert"')
    expect(out).toContain('<span>This design does not fit this campaign:</span>')
    expect(out).toContain(
      '<ul><li>Custom 250 x 250 does not leave room.</li><li>The font Gloock is not one this brand can use.</li></ul>'
    )
    expect(out).toContain('>Use here</button>')
  })

  it("shows the studio's sentence of a conflict or a missing design as given, on the row", () => {
    const out = row(split, { kind: 'said', message: 'This design is already available to this brand.' })
    expect(out).toContain('This design is already available to this brand.')
    expect(out).toContain('hint-error')
    expect(out).toContain('role="alert"')
  })
})
