import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { LAYOUT_WORDS } from './layoutModel'
import { MakerDialog } from './MakerDialog'

const heading = (title?: string) =>
  renderToStaticMarkup(
    <MakerDialog open={false} titleId="t" returnTo="b" title={title} onClose={() => undefined}>
      <span />
    </MakerDialog>
  )

describe('the title of the maker dialog', () => {
  it("is the maker's own name unless a title is passed in", () => {
    expect(heading()).toContain('<h3 id="t">' + LAYOUT_WORDS.tile + '</h3>')
    expect(heading('Revise Charcoal and Copper')).toContain('<h3 id="t">Revise Charcoal and Copper</h3>')
  })
})
