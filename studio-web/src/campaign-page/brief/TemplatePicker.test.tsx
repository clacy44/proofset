import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { TemplateInfo } from '../../api/types'
import { TemplatePicker } from './TemplatePicker'

const built = (id: string, name: string): TemplateInfo => ({
  id,
  name,
  description: 'A built-in layout.',
  categories: [],
  source: 'builtIn'
})
const made: TemplateInfo = {
  id: 'made-v8co4768',
  name: 'Split Window',
  description: 'A picture window on one side.',
  categories: [],
  source: 'made'
}
const list = [built('diagonal', 'Diagonal'), built('orbit', 'Orbit'), made]
const html = (props: Partial<Parameters<typeof TemplatePicker>[0]> = {}) =>
  renderToStaticMarkup(
    <TemplatePicker templates={list} value="diagonal" brand={undefined} onChange={() => undefined} {...props} />
  )

const gemini: TemplateInfo = { ...made, id: 'made-gem12345', name: 'Wide Door', provider: 'gemini' }
const tile = (over: Partial<NonNullable<Parameters<typeof TemplatePicker>[0]['newTile']>> = {}) => ({
  label: 'Design now',
  disabled: false,
  open: false,
  controls: 'maker',
  onPress: () => undefined,
  ...over
})

describe('the design picker', () => {
  it('draws a made design with the picture the studio drew, and a spark', () => {
    const out = html({ previewFor: (id) => '/api/campaigns/c/preview.png?templateId=' + id })
    const card = out.slice(out.indexOf('data-template="made-v8co4768"'))
    expect(card).toContain('<img src="/api/campaigns/c/preview.png?templateId=made-v8co4768"')
    expect(card).toContain('aria-label="Imported"')
    expect(card.slice(0, card.indexOf('</button>'))).not.toContain('<svg viewBox="0 0 120 80"')
  })

  it("draws a standard design with the studio's own picture of it on this campaign, and no spark, when the page has an address for one", () => {
    const out = html({ previewFor: (id) => '/api/campaigns/c/preview.png?templateId=' + id })
    const card = out.slice(
      out.indexOf('data-template="diagonal"'),
      out.indexOf('</button>', out.indexOf('data-template="diagonal"'))
    )
    expect(card).toContain('<img src="/api/campaigns/c/preview.png?templateId=diagonal"')
    expect(card).not.toContain('bf-tpl-spark')
    expect(card).not.toContain('<svg')
    expect(out.match(/viewBox="0 0 120 80"/g)).toBeNull()
  })

  it('draws a glyph for a standard design where there is no address (a campaign with nothing saved), and never says "No preview" for one', () => {
    const out = html()
    expect(out.match(/<svg viewBox="0 0 120 80"/g)).toHaveLength(2)
    const std = out.slice(out.indexOf('data-template="diagonal"'))
    expect(std).not.toContain('No preview')
    expect(html({ previewFor: () => undefined }).match(/<svg viewBox="0 0 120 80"/g)).toHaveLength(2)
  })

  it('never draws a stand-in for a made design: with no picture it says so', () => {
    const out = html()
    const card = out.slice(
      out.indexOf('data-template="made-v8co4768"'),
      out.indexOf('</button>', out.indexOf('data-template="made-v8co4768"'))
    )
    expect(card).toContain('No preview')
    expect(card).not.toContain('<img')
    expect(card).not.toContain('viewBox="0 0 120 80"')
  })

  it("does not show a made design's identifier", () => {
    const visible = html({ previewFor: () => undefined }).replace(/ (data-template|id|src)="[^"]*"/g, '')
    expect(visible).not.toContain('made-v8co4768')
  })

  it("ends with the tile that asks for designs, named by its label, disabled with its reason and the studio's own sentence", () => {
    const out = html({
      newTile: {
        label: 'Design now',
        disabled: true,
        note: 'Needs a Gemini key',
        tip: 'Not available: set GEMINI_API_KEY in the .env file and restart the studio.',
        open: false,
        controls: 'x',
        onPress: () => undefined
      }
    })
    expect(out.indexOf('bf-new')).toBeGreaterThan(out.indexOf('role="radiogroup"'))
    expect(out).toContain('disabled=""')
    expect(out).toContain('<b>Design now</b>')
    expect(out).not.toContain('New layout')
    expect(out).toContain('Needs a Gemini key')
    expect(out).toContain('title="Not available: set GEMINI_API_KEY in the .env file and restart the studio."')
    expect(out).not.toContain('aria-expanded')
  })

  it('keeps the tile out of the radio group, so the group holds only designs', () => {
    const out = html({ newTile: tile({ open: true, label: 'New designs' }) })
    const group = out.slice(out.indexOf('role="radiogroup"'), out.indexOf('id="bf-new-layout"'))
    expect(group.match(/role="radio"/g)).toHaveLength(3)
    expect(out).toContain('aria-expanded="true"')
    expect(out).toContain('aria-controls="maker"')
  })

  it("gives a made design's card a menu with Revise and Remove, and the standard designs none", () => {
    const out = html({ madeActions: { onRevise: () => undefined, onRemove: () => undefined } })
    expect(out.match(/More for /g)).toHaveLength(1)
    expect(out).toContain('More for Split Window')
    expect(out).not.toContain('More for Diagonal')
    expect(out).not.toContain('More for Orbit')
  })

  it('gives no card a menu where no actions are offered (a campaign that does not exist yet)', () => {
    expect(html()).not.toContain('More for')
  })

  it('keeps the menu out of the radio: the card stays one button', () => {
    const out = html({ madeActions: { onRevise: () => undefined, onRemove: () => undefined } })
    const from = out.indexOf('data-menu')
    const cell = out.slice(from, out.indexOf('bf-tpl-cap', from))
    expect(cell.match(/role="radio"/g)).toHaveLength(1)
    expect(out.match(/role="radio"/g)).toHaveLength(3)
  })

  it('draws the made designs first and the standard ones second, whatever order the studio listed them in', () => {
    const out = html()
    expect(out.indexOf('data-template="made-v8co4768"')).toBeLessThan(out.indexOf('data-template="diagonal"'))
    expect(out.indexOf('data-template="diagonal"')).toBeLessThan(out.indexOf('data-template="orbit"'))
  })

  it('puts the caption "Standard designs" between the two kinds, aria-hidden, only when both are drawn', () => {
    const out = html()
    expect(out.match(/bf-tpl-cap/g)).toHaveLength(1)
    expect(out).toContain('<span class="bf-tpl-cap" aria-hidden="true">Standard designs</span>')
    expect(out.indexOf('bf-tpl-cap')).toBeGreaterThan(out.indexOf('data-template="made-v8co4768"'))
    expect(out.indexOf('bf-tpl-cap')).toBeLessThan(out.indexOf('data-template="diagonal"'))
    expect(html({ templates: [built('diagonal', 'Diagonal'), built('orbit', 'Orbit')] })).not.toContain('bf-tpl-cap')
    expect(html({ templates: [made] })).not.toContain('bf-tpl-cap')
  })

  it('names the group "Design" and puts the first-field mark on the first card drawn, which is the made one', () => {
    const out = html()
    expect(out).toContain('role="radiogroup" aria-label="Design"')
    expect(out.match(/id="bf-template-first"/g)).toHaveLength(1)
    expect(out.indexOf('id="bf-template-first"')).toBeLessThan(out.indexOf('data-template="made-v8co4768"'))
    expect(out.indexOf('id="bf-template-first"')).toBeGreaterThan(out.indexOf('role="radiogroup"'))
    const std = html({ templates: [built('diagonal', 'Diagonal'), built('orbit', 'Orbit')] })
    expect(std.indexOf('id="bf-template-first"')).toBeLessThan(std.indexOf('data-template="diagonal"'))
  })

  it('draws the made designs only while the standard designs are not shown: no standard radio, no caption', () => {
    const out = html({ showStandard: false })
    expect(out.match(/role="radio"/g)).toHaveLength(1)
    expect(out).toContain('data-template="made-v8co4768"')
    expect(out).not.toContain('data-template="diagonal"')
    expect(out).not.toContain('bf-tpl-cap')
    expect(html({ showStandard: false, templates: [built('diagonal', 'Diagonal')] })).not.toContain('radiogroup')
    expect(html({ showStandard: false, templates: [built('diagonal', 'Diagonal')], newTile: tile() })).toContain(
      'bf-new'
    )
  })

  it('checks nothing when the value is blank (the model designs), and marks the standard cells so they can be told apart', () => {
    const out = html({ value: '' })
    expect(out).not.toContain('aria-checked="true"')
    expect(html()).toContain('aria-checked="true"')
    expect(out.match(/data-std/g)).toHaveLength(2)
    expect(out).not.toContain('data-reveal')
    expect(html({ revealed: true }).match(/data-reveal/g)).toHaveLength(3) // the two standard cells and the caption
  })

  it('names the group with the id the switch points at', () => {
    expect(html({ groupId: 'cards' })).toContain('id="cards" class="bf-tpl-group" role="radiogroup"')
  })

  it('draws no group at all when there is no design to choose', () => {
    expect(html({ templates: [] })).not.toContain('radiogroup')
  })

  it('says who made a design on its spark: a provider gives "Made by Gemini", none gives "Imported"', () => {
    const out = html({ templates: [gemini, made] })
    expect(out).toContain('aria-label="Made by Gemini" title="Made by Gemini"')
    expect(out).toContain('aria-label="Imported" title="Imported"')
  })

  it("does not read the standard designs' drawings out: the card is named by its own name", () => {
    const out = html()
    expect(out).not.toContain('role="img" aria-label="diagonal')
    expect(out.match(/<svg viewBox="0 0 120 80"[^>]*aria-hidden="true"/g)).toHaveLength(2)
    expect(out).not.toContain(' layout"')
  })
})

describe('twelve standard designs', () => {
  const twelve = [
    'diagonal',
    'orbit',
    'arch',
    'fullbleed',
    'quiet-arcs',
    'swiss-grid',
    'poster-type',
    'gallery-mat',
    'mid-band',
    'quarter-disc',
    'ticket-stub',
    'bottom-shelf'
  ].map((id) => built(id, id))
  const cards = (out: string) => [...out.matchAll(/data-template="([^"]+)"/g)].map((m) => m[1])

  it('draws two rows (the page measures three columns until it has a width) and holds the rest behind "Show all 12 standard designs"', () => {
    const out = html({ templates: twelve })
    expect(cards(out)).toEqual(['diagonal', 'orbit', 'arch', 'fullbleed', 'quiet-arcs', 'swiss-grid'])
    expect(out).toContain('aria-expanded="false"')
    expect(out).toContain('>Show all 12 standard designs</button>')
    expect(out.indexOf('bf-tpl-fold')).toBeGreaterThan(out.indexOf('data-template="swiss-grid"'))
  })

  it('keeps the made designs first and all of them, whatever the fold hides', () => {
    const many = [
      made,
      { ...made, id: 'made-two22222', name: 'Two' },
      { ...made, id: 'made-three333', name: 'Three' },
      ...twelve
    ]
    const out = html({ templates: many, value: 'diagonal' })
    expect(cards(out).slice(0, 3)).toEqual(['made-v8co4768', 'made-two22222', 'made-three333'])
    expect(cards(out)).toHaveLength(3 + 6)
    expect(out.match(/role="radio"/g)).toHaveLength(9)
  })

  it('never hides the chosen design: one past the fold draws all twelve and offers no way to fold them', () => {
    const out = html({ templates: twelve, value: 'ticket-stub' })
    expect(cards(out)).toHaveLength(12)
    expect(out).toContain('aria-checked="true"')
    expect(out).not.toContain('bf-tpl-fold')
  })

  it('draws a short list whole and offers nothing (the four it came with, or any list that would hide less than a row)', () => {
    expect(html({ templates: twelve.slice(0, 4) })).not.toContain('bf-tpl-fold')
    expect(cards(html({ templates: twelve.slice(0, 8) }))).toHaveLength(8)
    expect(html({ templates: twelve.slice(0, 8) })).not.toContain('bf-tpl-fold')
  })

  it('points the control at the group, so the one that shows the standard designs and the one that shows the rest both name it', () => {
    expect(html({ templates: twelve, groupId: 'cards' })).toContain('aria-controls="cards"')
  })

  it('draws every one of the twelve as a glyph when there is no campaign, each different from the others', () => {
    const out = html({ templates: twelve, value: 'ticket-stub' })
    const svgs = [...out.matchAll(/<svg viewBox="0 0 120 80"[^>]*>(.*?)<\/svg>/g)].map((m) => m[1])
    expect(svgs).toHaveLength(12)
    expect(new Set(svgs).size).toBe(12)
  })
})
