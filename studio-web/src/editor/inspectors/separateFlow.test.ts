import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, stubFetch } from '../../api/testing'
import { startPhotoroomSeparation, unsavedWhy, type SeparateSession } from './separateFlow'

afterEach(() => vi.unstubAllGlobals())

const session = (over: { save?: object; hasUnsaved?: boolean } = {}) => {
  const flush = vi.fn(async () => undefined)
  const held = {
    flush,
    getState: () => ({ save: { status: 'saved', editedWhileSaving: false, ...over.save } }),
    hasUnsaved: over.hasUnsaved ?? false
  }
  return { flush, session: held as unknown as SeparateSession }
}

describe('saving the creative before it is separated', () => {
  it('lets a saved creative go on', async () => {
    const held = session()
    expect(await unsavedWhy(held.session)).toBeUndefined()
    expect(held.flush).toHaveBeenCalledOnce()
  })

  it('says the last change could not be saved, with the reason', async () => {
    const held = session({ save: { status: 'failed', reason: 'The studio is not answering.' } })
    expect(await unsavedWhy(held.session)).toEqual({
      kind: 'failed',
      stale: false,
      message: 'Nothing was separated, because your last change could not be saved: The studio is not answering.'
    })
  })

  it('says it is not saved yet when a change is still open', async () => {
    const held = session({ hasUnsaved: true })
    expect(await unsavedWhy(held.session)).toEqual({
      kind: 'failed',
      stale: false,
      message: 'Nothing was separated, because your last change is not saved yet. Finish it, then try again.'
    })
  })
})

describe('separating a product with Photoroom from the editor', () => {
  it('sends nothing when the creative cannot be saved first', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    const held = session({ save: { status: 'failed' } })
    const out = await startPhotoroomSeparation(held.session, 'c1', 'p1')
    expect(calls).toHaveLength(0)
    expect(out).toEqual({
      why: {
        kind: 'failed',
        stale: false,
        message: 'Nothing was separated, because your last change could not be saved.'
      }
    })
  })

  it('sends nothing while a change is still open', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    const out = await startPhotoroomSeparation(session({ hasUnsaved: true }).session, 'c1', 'p1')
    expect(calls).toHaveLength(0)
    expect(out).toMatchObject({ why: { kind: 'failed' } })
  })

  it('sends one POST to the separate route once all is saved, and answers the job', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    const out = await startPhotoroomSeparation(session().session, 'c1', 'p1')
    expect(calls.map((c) => [c.init.method, c.url])).toEqual([
      ['POST', '/api/campaigns/c1/products/p1/separate/photoroom']
    ])
    expect(out).toEqual({ jobId: 'job_abcdefghijkl' })
  })

  it('gives the studio sentence when it refuses to start', async () => {
    stubFetch(() =>
      json(409, { error: { code: 'already_separating', message: 'This product is already being separated.' } })
    )
    expect(await startPhotoroomSeparation(session().session, 'c1', 'p1')).toEqual({
      why: { kind: 'failed', stale: false, message: 'This product is already being separated.' }
    })
  })

  it('marks a creative that is out of date when the product is already separate', async () => {
    stubFetch(() =>
      json(409, {
        error: { code: 'already_separate', message: 'This product is already shown as a product and a backdrop.' }
      })
    )
    expect(await startPhotoroomSeparation(session().session, 'c1', 'p1')).toEqual({
      why: { kind: 'failed', stale: true, message: 'This product is already shown as a product and a backdrop.' }
    })
  })
})
