import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { Splitter, useSplitter } from './Splitter'

function Probe() {
  const controller = useSplitter({ storageKey: 'test.width', min: 320, maxShare: 0.5, fallback: () => 400 })
  return <Splitter controller={controller} label="Resize the brief" controls="panel" />
}

describe('Splitter', () => {
  const html = renderToStaticMarkup(<Probe />)

  it('is a focusable vertical separator with a name and its values', () => {
    expect(html).toContain('role="separator"')
    expect(html).toContain('aria-orientation="vertical"')
    expect(html).toContain('aria-label="Resize the brief"')
    expect(html).toContain('aria-controls="panel"')
    expect(html).toContain('tabindex="0"')
    expect(html).toContain('aria-valuenow="400"')
    expect(html).toContain('aria-valuemin="320"')
    // there is no window when this renders on the server: it is taken to be 1440 wide, so half of it is 720
    expect(html).toContain('aria-valuemax="720"')
  })

  it('sits on the inner edge of the panel, one pixel inside its border', () => {
    expect(html).toContain('left:399px')
  })
})
