import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { ProviderInfo } from '../api/types'
import { NoPictureSheet } from './Production'

const gemini: ProviderInfo = { id: 'gemini', available: true, usesReference: true, isPlaceholder: false, note: '' }
const placeholder: ProviderInfo = {
  id: 'placeholder',
  available: true,
  usesReference: false,
  isPlaceholder: true,
  note: ''
}
const one = [{ id: 'a', name: 'Maple granola' }]
const two = [...one, { id: 'b', name: 'Oat bar' }]

const html = (products: typeof one, providers: ProviderInfo[] | undefined) =>
  renderToStaticMarkup(
    <MemoryRouter>
      <NoPictureSheet
        open
        campaignId="c"
        products={products}
        busy={false}
        providers={providers}
        onGenerate={() => {}}
        onStandIn={() => {}}
        onCancel={() => {}}
      />
    </MemoryRouter>
  )
const classes = (s: string) => [...s.matchAll(/class="[^"]*\b(np-generate|np-standin|np-choose)\b/g)].map((m) => m[1])

describe('the sheet that asks about a product with no picture', () => {
  it('puts "Generate it now" first with a real provider', () => {
    const s = html(one, [gemini, placeholder])
    expect(classes(s)).toEqual(['np-generate', 'np-standin', 'np-choose'])
    expect(s).toContain('Generate it now')
    expect(s).toContain('Made with Gemini')
  })
  it('says "Generate them now" for several products', () => {
    expect(html(two, [gemini])).toContain('Generate them now')
  })
  it('is as it was with no real provider', () => {
    expect(classes(html(one, [placeholder]))).toEqual(['np-standin', 'np-choose'])
  })
  it('does not offer it before the providers have answered', () => {
    expect(classes(html(one, undefined))).toEqual(['np-standin', 'np-choose'])
  })
})
