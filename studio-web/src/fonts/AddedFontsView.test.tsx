import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { AddedFont } from '../api/types'
import { AddedFontsView, type AddedFontsViewProps } from './AddedFontsView'
import { addedSentence, changedSentence, FONT_WORDS, inOrder, removeSentence } from './fontsModel'

const none = () => undefined
const font = (over: Partial<AddedFont>): AddedFont => ({
  id: 'font_aaaaaaaaaaaa',
  family: 'Fraunces',
  weight: 700,
  italic: false,
  sha256: 'a'.repeat(64),
  bytes: 1000,
  addedAt: '2026-01-01T00:00:00Z',
  rightsConfirmed: true,
  state: 'ready',
  ...over
})
const html = (over: Partial<AddedFontsViewProps> = {}) =>
  renderToStaticMarkup(
    <AddedFontsView
      fonts={{ data: [] }}
      onRetry={none}
      confirmed={false}
      adding={false}
      onChoose={none}
      onConfirm={none}
      onAdd={none}
      onCancel={none}
      onRemove={none}
      {...over}
    />
  )
const buttons = (out: string) =>
  [...out.matchAll(/<button([^>]*)>(.*?)<\/button>/g)].map((m) => [m[1]!, m[2]!] as const)

describe('the fonts a person added, while they are read', () => {
  it('says it is reading', () => {
    const out = html({ fonts: {} })
    expect(out).toContain('Reading the fonts')
    expect(out).not.toContain('Add font')
  })

  it('says the read failed, with the studio sentence and a way to try again', () => {
    const out = html({ fonts: { error: new Error('Proofset could not be reached.') } })
    expect(out).toContain('The fonts could not be read. Proofset could not be reached.')
    expect(out).toContain('>Try again<')
  })
})

describe('the list', () => {
  it('says so when no font is added, and offers Add font', () => {
    const out = html()
    expect(out).toContain('No fonts added yet.')
    expect(out).toContain('>Add font<')
    expect(out).toContain('accept=".ttf,font/ttf"')
  })

  it('lists each font with its weight in words and a Remove that names it', () => {
    const out = html({ fonts: { data: [font({}), font({ id: 'font_bbbbbbbbbbbb', family: 'Alpha', weight: 400 })] } })
    expect(out.indexOf('Alpha')).toBeLessThan(out.indexOf('Fraunces'))
    expect(out).toContain('>Regular<')
    expect(out).toContain('>Bold<')
    expect(out).toContain('aria-label="Remove Fraunces Bold"')
    expect(out).not.toContain('No fonts added yet.')
  })

  it('says in one line that the file of a missing font is gone, and still lets it be removed', () => {
    const out = html({ fonts: { data: [font({ state: 'missing' })] } })
    expect(out).toContain('Its file is gone from the workspace.')
    expect(out).toContain('data-state="missing"')
    expect(out).toContain('aria-label="Remove Fraunces Bold"')
  })
})

describe('adding a font', () => {
  const picked = new File([new Uint8Array(4)], 'Fraunces-Bold.ttf')

  it('shows the file and the confirmation, and keeps Add font off until the box is ticked', () => {
    const out = html({ file: picked })
    expect(out).toContain('Fraunces-Bold.ttf')
    expect(out).toContain(FONT_WORDS.rights)
    expect(out).toMatch(/<input type="checkbox"(?![^>]*checked)/)
    const add = buttons(out).find(([, label]) => label === 'Add font')
    expect(add?.[0]).toContain('disabled')
    expect(buttons(out).some(([, label]) => label === 'Cancel')).toBe(true)
  })

  it('turns Add font on once the box is ticked', () => {
    const out = html({ file: picked, confirmed: true })
    const add = buttons(out).find(([, label]) => label.includes('Add font'))
    expect(add?.[0]).not.toContain('disabled')
  })

  it('has no upload control but the one that picks a file', () => {
    expect(html({ file: picked })).not.toContain('Choose a font file</button>')
  })
})

describe('the words', () => {
  it('names the font that was added, and where', () => {
    expect(addedSentence({ family: 'Fraunces', weight: 700 }, false)).toBe('Fraunces Bold is added.')
    expect(addedSentence({ family: 'Fraunces', weight: 700 }, true)).toBe(
      'Fraunces Bold is added to this brand kit. Choose it under Headlines or Body text.'
    )
  })

  describe('what an add did to creatives already made', () => {
    const f = { family: 'Fraunces', weight: 700 }
    const kit = (name: string, creatives: number) => ({ brandId: name.toLowerCase(), name, creatives })

    it('says nothing when no creative changed, and when the studio does not say', () => {
      expect(changedSentence(f, [])).toBe('')
      expect(changedSentence(f, undefined)).toBe('')
      expect(addedSentence(f, false, [])).toBe('Fraunces Bold is added.')
      expect(addedSentence(f, false, undefined)).toBe('Fraunces Bold is added.')
    })

    it('says "it" for one creative of one kit', () => {
      expect(changedSentence(f, [kit('Larkwell', 1)])).toBe(
        '1 creative of Larkwell now draws in Fraunces Bold, so it needs to be reviewed and approved again.'
      )
    })

    it('counts the creatives of one kit', () => {
      expect(changedSentence(f, [kit('Larkwell', 3)])).toBe(
        '3 creatives of Larkwell now draw in Fraunces Bold, so they need to be reviewed and approved again.'
      )
    })

    it('adds up two kits and joins them with "and"', () => {
      expect(changedSentence(f, [kit('Larkwell', 3), kit('Migasol', 2)])).toBe(
        '5 creatives of Larkwell and Migasol now draw in Fraunces Bold, so they need to be reviewed and approved again.'
      )
    })

    it('joins three kits with commas and "and"', () => {
      expect(changedSentence(f, [kit('Larkwell', 1), kit('Migasol', 1), kit('North Star', 4)])).toBe(
        '6 creatives of Larkwell, Migasol and North Star now draw in Fraunces Bold, so they need to be reviewed and approved again.'
      )
    })

    it('comes right after the "is added" sentence, in the studio and in a kit', () => {
      const changed = [kit('Larkwell', 3)]
      expect(addedSentence(f, false, changed)).toBe(
        'Fraunces Bold is added. 3 creatives of Larkwell now draw in Fraunces Bold, so they need to be reviewed and approved again.'
      )
      expect(addedSentence(f, true, changed)).toBe(
        'Fraunces Bold is added to this brand kit. 3 creatives of Larkwell now draw in Fraunces Bold, so they need to be reviewed and approved again. Choose it under Headlines or Body text.'
      )
    })
  })

  it('says who stops offering a removed font', () => {
    expect(removeSentence(false)).toBe('Brand kits will no longer offer it.')
    expect(removeSentence(true)).toBe('This brand kit will no longer offer it.')
  })

  it('orders by family, then by weight', () => {
    const list = inOrder([
      font({ family: 'B', weight: 400 }),
      font({ family: 'A', weight: 700 }),
      font({ family: 'A', weight: 400 })
    ])
    expect(list.map((f) => f.family + f.weight)).toEqual(['A400', 'A700', 'B400'])
  })
})
