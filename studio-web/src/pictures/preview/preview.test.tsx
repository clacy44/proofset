import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, describe, expect, it } from 'vitest'
import type { ReactElement } from 'react'
import { CandidatePicture } from './CandidatePicture'
import { PreviewFrame } from './LayoutFrame'
import { PicturePreviewProvider } from './PreviewContext'
import { PreviewFocus } from './PreviewFocus'
import { PreviewSwitch } from './PreviewSwitch'
import type { LayoutPreview } from './useLayoutPreview'
import { createPreviewStore, type PreviewStore } from './previewLoad'
import { previewKey, NO_LAYOUT, type PreviewSetup } from './previewModel'
import { HALF_PAGE, LANDSCAPE, SQUARE, candidate, everySetup } from './testing'

const asset = candidate('cand-1')
const noop = () => undefined

/** A store that already holds what a tile of the setup would ask for. */
const seeded = (
  setup: PreviewSetup,
  assetId: string,
  url: string,
  shows: 'candidate' | 'own' = 'candidate'
): PreviewStore => {
  const store = createPreviewStore()
  if (setup.format) store.cache.set(previewKey(setup.target, assetId, setup.format, 0.5), { url, shows })
  return store
}

const render = (setup: PreviewSetup, node: ReactElement, store?: PreviewStore) =>
  renderToStaticMarkup(
    <PicturePreviewProvider setup={setup} store={store}>
      {node}
    </PicturePreviewProvider>
  )

afterEach(() => undefined)

describe('the switch', () => {
  it('is not there when the sheet offers no preview', () => {
    expect(renderToStaticMarkup(<PreviewSwitch />)).toBe('')
  })

  it('offers the picture alone and the layout, with the layout chosen first', () => {
    const out = render(everySetup(), <PreviewSwitch />)
    expect(out).toContain('aria-label="How to show the pictures"')
    expect(out).toContain('>Show<')
    expect(out).toMatch(/data-value="alone"[^>]*>Picture</)
    expect(out).toMatch(/data-value="layout"[^>]*>In the layout</)
    expect(out).toMatch(/aria-pressed="true"[^>]*data-value="layout"/)
  })

  it('says where the layout is drawn, and that nothing is saved', () => {
    const out = render(everySetup(), <PreviewSwitch />)
    expect(out).toContain('In Social square 1080 \u00d7 1080. Nothing is saved until you use one.')
  })

  it('says the plain backdrop the studio makes, for a product without a backdrop', () => {
    const out = render(everySetup({ plainBackdrop: true }), <PreviewSwitch />)
    expect(out).toContain('No backdrop yet: shown on the plain backdrop the studio makes when you use it.')
    expect(render(everySetup(), <PreviewSwitch />)).not.toContain('No backdrop yet')
  })

  it('disables the layout, and says why, when the brief is not complete', () => {
    const out = render(everySetup({ format: undefined, noLayout: NO_LAYOUT }), <PreviewSwitch />)
    expect(out).toMatch(/<button[^>]*data-value="layout"[^>]*disabled/)
    expect(out).toContain('The layout can be shown once the brief is complete.')
    expect(out).toMatch(/aria-pressed="true"[^>]*data-value="alone"/)
  })

  it('says there are no creatives yet before the first production', () => {
    const out = render(everySetup({ creatives: false }), <PreviewSwitch />)
    expect(out).toContain('No creatives yet. Shown in the layout the campaign uses, built from the brief now.')
    expect(out).not.toContain('Nothing is saved until you use one.')
  })

  it('draws no caption of the layout while the pictures are shown alone', () => {
    const out = render(everySetup({ format: undefined, noLayout: NO_LAYOUT }), <PreviewSwitch />)
    expect(out).not.toContain('Nothing is saved')
  })
})

describe('a tile', () => {
  it('shows the picture alone, as before, where there is no preview', () => {
    const out = renderToStaticMarkup(<CandidatePicture asset={asset} onLarger={noop} />)
    expect(out).toContain('/api/assets/cand-1/thumbnail')
    expect(out).not.toContain('pv-frame')
    expect(out).not.toContain('Larger')
  })

  it('shows the picture alone when the layout cannot be drawn', () => {
    const out = render(
      everySetup({ format: undefined, noLayout: NO_LAYOUT }),
      <CandidatePicture asset={asset} onLarger={noop} />
    )
    expect(out).not.toContain('pv-frame')
  })

  it('places the picture while the studio draws it, with the words and the picture dimmed behind', () => {
    const out = render(everySetup(), <CandidatePicture asset={asset} onLarger={noop} />)
    expect(out).toContain('data-state="placing"')
    expect(out).toContain('aria-busy="true"')
    expect(out).toContain('Placing it in the layout')
    expect(out).toContain('/api/assets/cand-1/thumbnail')
    expect(out).toContain('--pv-ratio:1')
  })

  it('shows the creative once it is drawn, named by the candidate and the size, with a "Larger" control', () => {
    const setup = everySetup()
    const out = render(setup, <CandidatePicture asset={asset} onLarger={noop} />, seeded(setup, 'cand-1', 'blob:drawn'))
    expect(out).toContain('data-state="ready"')
    expect(out).toContain('src="blob:drawn"')
    expect(out).toContain('alt="Candidate cand-1 in Social square"')
    expect(out).toMatch(/<button[^>]*>Larger<\/button>/)
    expect(out).not.toContain('Placing it in the layout')
  })

  it('has no "Larger" on the Current tile, and draws the picture the product has now', () => {
    const setup = everySetup()
    const out = render(
      setup,
      <CandidatePicture asset={candidate('asset-now')} current />,
      seeded(setup, 'asset-now', 'blob:now')
    )
    expect(out).toContain('src="blob:now"')
    expect(out).not.toContain('Larger')
  })

  it('says when the creative keeps its own picture', () => {
    const setup = everySetup()
    const out = render(setup, <CandidatePicture asset={asset} />, seeded(setup, 'cand-1', 'blob:own', 'own'))
    expect(out).toContain('data-state="own"')
    expect(out).toContain('This creative keeps its own picture.')
  })
})

describe('a frame that was not placed', () => {
  const frame = (preview: Partial<LayoutPreview>) =>
    renderToStaticMarkup(
      <PreviewFrame
        asset={asset}
        format={SQUARE}
        size="tile"
        alt="x"
        preview={{ state: 'failed', retry: noop, ...preview }}
      />
    )

  it('says so in the studio words, with the picture alone behind and a way to try again', () => {
    const out = frame({ message: 'The studio could not be reached.', refused: false })
    expect(out).toContain('data-state="failed"')
    expect(out).toContain('Not placed: The studio could not be reached.')
    expect(out).toContain('Try again')
    expect(out).toContain('/api/assets/cand-1/thumbnail')
    expect(out).not.toContain('aria-busy')
  })

  it('gives only the sentence, and no second try, when the studio refuses the picture for its role', () => {
    const out = frame({ message: 'A backdrop needs the product picture first.', refused: true })
    expect(out).toContain('A backdrop needs the product picture first.')
    expect(out).not.toContain('Not placed:')
    expect(out).not.toContain('Try again')
  })
})

describe('the focus view', () => {
  const view = (setup: PreviewSetup, props: Partial<Parameters<typeof PreviewFocus>[0]> = {}) =>
    render(setup, <PreviewFocus asset={asset} opener={null} onClose={noop} {...props} />)

  it('opens with the creative now beside the creative with this picture, under the name of the picture', () => {
    const out = view(everySetup())
    expect(out).toContain('>Candidate cand-1</h3>')
    expect(out).toContain('>Now<')
    expect(out).toContain('>With this one<')
    expect(out).toContain('aria-labelledby=')
  })

  it('shows the other sizes only when the picture can be used for every format', () => {
    const offered = view(everySetup(), { every: { label: 'Use for every format', run: noop } })
    expect(offered).toContain('Other sizes, if used for every format')
    expect(offered).toContain('Half page 300 \u00d7 600')
    expect(offered).toContain('Social landscape 1200 \u00d7 628')
    expect(view(everySetup(), { here: { label: 'Use in this creative', run: noop } })).not.toContain('Other sizes')
  })

  it('has the tile buttons with the tile words, and Close in the head and at the foot', () => {
    const out = view(everySetup(), {
      here: { label: 'Use in this creative', run: noop },
      every: { label: 'Use for every format', run: noop }
    })
    expect(out).toContain('Use in this creative')
    expect(out).toContain('Use for every format')
    expect(out.match(/>Close</g)).toHaveLength(2)
  })

  it('waits, as the tile does, while another picture is being used', () => {
    const out = view(everySetup(), { here: { label: 'Use in this creative', run: noop }, disabled: true })
    expect(out).toMatch(/<button[^>]*disabled[^>]*>(<[^>]*>)*Use in this creative/)
  })

  it('has nothing to compare with when the product has no picture in this role (every format)', () => {
    expect(view(everySetup({ current: undefined }))).not.toContain('>Now<')
  })

  it('shows nothing where there is no preview', () => {
    expect(renderToStaticMarkup(<PreviewFocus asset={asset} opener={null} onClose={noop} />)).toBe('')
  })
})

describe('the sizes of the fixtures', () => {
  it('are the usual ones', () => {
    expect([SQUARE.id, HALF_PAGE.id, LANDSCAPE.id]).toEqual(['social-square', 'half-page', 'social-landscape'])
  })
})
