import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { Asset } from '../api/types'
import { PiecesLine } from './PiecesLine'
import { ProductPieces } from './ProductPieces'

const none = () => undefined
const openTag = (html: string) => /<button[^>]*>/.exec(html)?.[0] ?? ''
const cutOf = (pieces: number) =>
  ({
    id: 'ast_p',
    kind: 'cutout',
    cutout: { canvasWidth: 10, canvasHeight: 10, x: 0, y: 0, pieces }
  }) as unknown as Asset

describe('the line under a product picture that holds several things', () => {
  it('says how many, with a small button that keeps only the largest', () => {
    const out = renderToStaticMarkup(<PiecesLine pieces={3} productName="Coffee bag" onKeep={none} />)
    expect(out).toContain('Holds 3 separate things.')
    expect(out).toContain('Keep only the largest')
    expect(openTag(out)).not.toContain('disabled')
  })

  it('shows the button at work while the request is on its way', () => {
    const tag = openTag(renderToStaticMarkup(<PiecesLine pieces={3} productName="Coffee bag" busy onKeep={none} />))
    expect(tag).toContain('disabled')
    expect(tag).toContain('aria-busy="true"')
  })
})

describe('the names of the line and the button', () => {
  const out = renderToStaticMarkup(<PiecesLine pieces={3} productName="Coffee bag" onKeep={none} />)
  const attr = (tag: string, name: string) => new RegExp(name + '="([^"]*)"').exec(tag)?.[1]

  it('gives the button the name of the product, and keeps the visible words', () => {
    const tag = openTag(out)
    expect(attr(tag, 'aria-label')).toBe('Keep only the largest thing in the picture of Coffee bag')
    expect(out).toContain('>Keep only the largest</button>')
  })

  it('ties the line to the button, so the button is read with how many things there are', () => {
    const id = attr(openTag(out), 'aria-describedby')
    expect(id).toBeTruthy()
    const line = new RegExp('<span[^>]*id="' + id + '"[^>]*>([^<]*)</span>').exec(out)
    expect(line?.[1]).toBe('Holds 3 separate things.')
  })
})

describe('the product card under its product picture', () => {
  const card = (product: Asset | null | undefined) =>
    renderToStaticMarkup(
      <ProductPieces
        campaignId="c"
        productId="p"
        productName="Coffee bag"
        product={product}
        settled={0}
        onChanged={none}
      />
    )

  it('shows the line and the button when the cut-out holds two or more things', () => {
    const out = card(cutOf(2))
    expect(out).toContain('Holds 2 separate things.')
    expect(out).toContain('Keep only the largest')
  })

  it('shows nothing for a cut-out of one thing, a picture not read yet or one that is gone', () => {
    expect(card(cutOf(1))).toBe('')
    expect(card(undefined)).toBe('')
    expect(card(null)).toBe('')
  })
})
