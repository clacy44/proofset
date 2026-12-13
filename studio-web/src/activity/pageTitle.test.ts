import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

describe('the page title', () => {
  beforeEach(() => {
    vi.resetModules()
    vi.stubGlobal('document', { title: 'Proofset' })
  })
  afterEach(() => vi.unstubAllGlobals())

  it('starts from the title the document had', async () => {
    const { setTitlePrefix } = await import('./pageTitle')
    setTitlePrefix('(1) ')
    expect(document.title).toBe('(1) Proofset')
  })

  it('puts the prefix in front of the screen title and never grows it', async () => {
    const { setPageTitle, setTitlePrefix } = await import('./pageTitle')
    setPageTitle('Summer Refresh \u00b7 Proofset')
    setTitlePrefix('(2) ')
    setPageTitle('Summer Refresh \u00b7 Proofset')
    setPageTitle('Summer Refresh \u00b7 Proofset')
    expect(document.title).toBe('(2) Summer Refresh \u00b7 Proofset')
    setTitlePrefix('')
    expect(document.title).toBe('Summer Refresh \u00b7 Proofset')
  })

  it('does nothing where there is no document', async () => {
    vi.unstubAllGlobals()
    vi.stubGlobal('document', undefined)
    const { setPageTitle } = await import('./pageTitle')
    expect(() => setPageTitle('x')).not.toThrow()
  })
})
