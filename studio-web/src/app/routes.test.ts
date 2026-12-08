import { createMemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import { startRequested } from '../jobs/createFlow'
import { routes } from './routes'

/** Opens an address in a router built from the application's own routes and says where it ended up. */
async function openAt(address: string, state?: unknown): Promise<{ pathname: string; search: string }> {
  const router = createMemoryRouter(routes, { initialEntries: [{ pathname: address, state }] })
  await new Promise<void>((done) => {
    if (router.state.initialized) done()
    else router.subscribe((s) => s.initialized && done())
  })
  const { pathname, search } = router.state.location
  router.dispose()
  return { pathname, search }
}

describe('the address the creatives page used to have', () => {
  it('opens the campaign page, so an old link does not land on nothing', async () => {
    expect(await openAt('/campaigns/golden/matrix')).toEqual({ pathname: '/campaigns/golden', search: '' })
  })

  it('keeps an identifier that needs escaping in one piece', async () => {
    expect((await openAt('/campaigns/a%20b%2Fc/matrix')).pathname).toBe('/campaigns/a%20b%2Fc')
  })

  it('carries no request to start a production: a link that is opened later never starts one', async () => {
    const router = createMemoryRouter(routes, {
      initialEntries: [{ pathname: '/campaigns/golden/matrix', state: { startProduction: true } }]
    })
    await new Promise<void>((done) =>
      router.state.initialized ? done() : router.subscribe((s) => s.initialized && done())
    )
    expect(startRequested(router.state.location.state)).toBe(false)
    router.dispose()
  })
})
