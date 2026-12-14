import { readFileSync } from 'node:fs'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { Asset } from '../api/types'
import { ToastProvider } from '../ui'
import { rememberAsset } from '../assets/useAssets'
import { Logos } from './Logos'
import { LOGO_VARIANTS } from './model/colors'
import type { BrandDraft } from './model/draft'

const asset = (id: string, hasAlpha: boolean): Asset => ({
  id,
  name: id + '.png',
  kind: 'logo',
  brandId: 'copper-wren',
  tags: [],
  description: '',
  status: 'active',
  file: { name: id + '.png', mediaType: 'image/png', width: 1200, height: 562, bytes: 1, sha256: id, hasAlpha },
  provenance: { origin: 'uploaded', derivedFrom: [], placeholder: false, createdAt: '2026-01-01T00:00:00Z' },
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z'
})
const pictures = {
  primary: asset('ast_primary', true),
  secondary: asset('ast_secondary', true),
  mark: asset('ast_mark', false),
  light: asset('ast_light', true),
  dark: asset('ast_dark', true)
}
Object.values(pictures).forEach(rememberAsset)

/** The tiles of the markup, one string each, with the row of buttons last. */
const tiles = (variants: readonly (keyof typeof pictures)[], missing: readonly string[] = []) => {
  const logoAssets: Record<string, string> = {}
  for (const v of variants) logoAssets[v] = pictures[v].id
  for (const m of missing) logoAssets[m] = 'ast_gone'
  const draft = { meta: { logoAssets } } as unknown as BrandDraft
  const html = renderToStaticMarkup(
    <ToastProvider>
      <Logos draft={draft} brandId="copper-wren" onChange={() => undefined} />
    </ToastProvider>
  )
  return html.split('<div class="bk-logo">').slice(1)
}
const picture = (tile: string) => tile.slice(0, tile.indexOf('<b>'))
const buttons = (tile: string) =>
  [...tile.slice(tile.indexOf('class="bk-logo-a"')).matchAll(/<button[^>]*>(.*?)<\/button>/g)].map((m) => m[1])

describe('the logo tiles of a brand kit', () => {
  it('draws every version through the same box, picture holder and image, whichever it is and whatever the picture', () => {
    const all = tiles(['primary', 'secondary', 'mark', 'light', 'dark'])
    expect(all).toHaveLength(LOGO_VARIANTS.length)
    for (const tile of all)
      expect(picture(tile)).toMatch(
        /^<div class="bk-logo-img( bk-logo-img-dark)?"><span class="athumb( athumb-alpha)?( athumb-clear)?"><img [^>]*\/><\/span><\/div>$/
      )
  })

  it('draws a picture with transparency clear, from the original, and one without it from the thumbnail', () => {
    const all = tiles(['primary', 'secondary', 'mark', 'light', 'dark'])
    expect(picture(all[0]!)).toContain('src="/api/assets/ast_primary/original"')
    expect(picture(all[3]!)).toContain('src="/api/assets/ast_light/original"')
    expect(picture(all[2]!)).toContain('src="/api/assets/ast_mark/thumbnail"')
    expect(picture(all[2]!)).not.toContain('athumb-alpha')
    expect(picture(all[2]!)).not.toContain('athumb-clear')
  })

  it('puts the version made for dark backgrounds on the dark ground and no other version', () => {
    const all = tiles(['primary', 'secondary', 'mark', 'light', 'dark'])
    const dark = all.map((t) => picture(t).includes('bk-logo-img-dark'))
    expect(dark).toEqual(LOGO_VARIANTS.map((v) => v.variant === 'light'))
    expect(LOGO_VARIANTS.filter((v) => v.onDark).map((v) => v.help)).toEqual(['On dark'])
  })

  it('leaves a tile without a picture on the plain ground, whatever its version', () => {
    const only = tiles(['primary'])
    expect(only.map((t) => picture(t))).toEqual([
      expect.stringContaining('athumb'),
      '<div class="bk-logo-img"><span>None</span></div>',
      '<div class="bk-logo-img"><span>None</span></div>',
      '<div class="bk-logo-img"><span>None</span></div>',
      '<div class="bk-logo-img"><span>None</span></div>'
    ])
    expect(picture(tiles(['primary'], ['light'])[3]!)).toBe('<div class="bk-logo-img"><span>Missing</span></div>')
  })

  it('offers Remove on every picture but the required one, which is why the buttons of one tile are wider than the rest', () => {
    const all = tiles(['primary', 'secondary', 'mark', 'light', 'dark'])
    expect(all.map(buttons)).toEqual([
      ['Replace'],
      ['Replace', 'Remove'],
      ['Replace', 'Remove'],
      ['Replace', 'Remove'],
      ['Replace', 'Remove']
    ])
    expect(tiles(['primary']).map(buttons)).toEqual([['Replace'], ['Add'], ['Add'], ['Add'], ['Add']])
  })
})

describe('the logo tiles in the page styles', () => {
  const css = readFileSync(new URL('./brand.css', import.meta.url), 'utf8')
  const rule = (selector: string) => {
    const at = css.indexOf('\n' + selector + ' {')
    expect(at, selector).toBeGreaterThanOrEqual(0)
    return css.slice(at, css.indexOf('}', at))
  }

  it('keeps the column of a tile inside the tile, so the picture cannot be made wider by what is under it', () => {
    expect(rule('.bk-logo')).toContain('grid-template-columns: minmax(0, 1fr)')
  })

  it('lets the buttons of a tile wrap instead of running into the next tile', () => {
    expect(rule('.bk-logo-a')).toContain('flex-wrap: wrap')
  })

  it('has a ground for a logo made for dark backgrounds', () => {
    expect(rule('.bk-logo-img-dark')).toContain('background: var(--ink)')
  })
})
