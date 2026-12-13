import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mkItem } from '../../activity/testing'
import { ApiError } from '../../api/http'
import type { CreativeDocument, DocumentView } from '../../api/types'
import { moveLayers } from '../layers/ops/basics'
import { EditorSession, type SessionApi } from '../session/session'
import { doc, shape } from '../testing'
import { PRODUCTION_UPDATED, refreshAfterJob } from './useProductionRefresh'

const ref = { campaignId: 'c1', productId: 'p', formatId: 'f', locale: 'en' }

const start = () => doc([shape('bg', 0, 0, 1000, 1000), shape('s', 600, 600, 100, 100, { slot: 'sun' })])

const view = (d: CreativeDocument): DocumentView => ({
  key: 'p/f/en',
  document: d,
  metrics: {},
  brandRevision: 0,
  notShown: []
})

/** A studio that holds one creative, counts the reads, and refuses a save made against an older revision. */
function studio(held: CreativeDocument) {
  const state = { server: held, reads: 0, saves: 0 }
  const api: SessionApi = {
    get: async () => {
      state.reads += 1
      return view(state.server)
    },
    rebuild: async () => view(state.server),
    save: async (_r, body) => {
      state.saves += 1
      if (body.baseRevision !== state.server.revision) {
        throw new ApiError({
          status: 409,
          code: 'revision_conflict',
          message: 'x',
          details: { currentRevision: state.server.revision }
        })
      }
      state.server = { ...body.document, revision: body.baseRevision + 1 }
      return view(state.server)
    }
  }
  return { api, state }
}

describe('the open creative after a production', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  it('keeps everything when the studio holds the revision the editor has', async () => {
    const { api, state } = studio(start())
    const session = new EditorSession(ref, view(start()), api)
    session.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    const before = session.getState()
    expect(await session.adoptServer(PRODUCTION_UPDATED)).toBe(false)
    expect(session.getState().notice).toBeNull()
    expect(session.getState().canUndo).toBe(before.canUndo)
    expect(session.getState().doc.layers[1]?.x).toBe(610)
    expect(state.reads).toBe(1)
  })

  it('takes the studio copy of a newer revision, starts the undo history again and says why', async () => {
    const { api, state } = studio({ ...start(), revision: 3 })
    const session = new EditorSession(ref, view(start()), api)
    expect(await session.adoptServer(PRODUCTION_UPDATED)).toBe(true)
    expect(session.getState().doc.revision).toBe(3)
    expect(session.getState().canUndo).toBe(false)
    expect(session.getState().notice).toEqual(PRODUCTION_UPDATED)
    expect(state.saves).toBe(0)
  })

  it('sends a change that is waiting first, and leaves a conflict to the save that already exists', async () => {
    const { api, state } = studio({ ...start(), revision: 3 })
    const session = new EditorSession(ref, view(start()), api)
    session.apply((d) => moveLayers(d, ['s'], 10, 0))
    expect(await session.adoptServer(PRODUCTION_UPDATED)).toBe(false)
    expect(state.saves).toBe(1)
    expect(session.getState().notice?.text).toMatch(/updated elsewhere/)
    expect(session.getState().notice).not.toEqual(PRODUCTION_UPDATED)
    expect(session.getState().doc.revision).toBe(3)
  })

  it('saves a change that is waiting and changes nothing else when the revision is the same', async () => {
    const { api, state } = studio(start())
    const session = new EditorSession(ref, view(start()), api)
    session.apply((d) => moveLayers(d, ['s'], 10, 0))
    expect(await session.adoptServer(PRODUCTION_UPDATED)).toBe(false)
    expect(state.saves).toBe(1)
    expect(state.server.layers[1]?.x).toBe(610)
    expect(session.getState().canUndo).toBe(true)
    expect(session.getState().notice).toBeNull()
  })

  it('does not read the studio while a save has failed, and keeps the change', async () => {
    const { api, state } = studio({ ...start(), revision: 3 })
    const failing: SessionApi = {
      ...api,
      save: async () => {
        throw new ApiError({ status: 422, code: 'invalid', message: 'invalid', details: { problems: ['no'] } })
      }
    }
    const session = new EditorSession(ref, view(start()), failing)
    session.apply((d) => moveLayers(d, ['s'], 10, 0))
    expect(await session.adoptServer(PRODUCTION_UPDATED)).toBe(false)
    expect(state.reads).toBe(0)
    expect(session.getState().doc.layers[1]?.x).toBe(610)
  })
})

describe('which jobs make the editor look again', () => {
  const fake = (result: boolean | Error = true) => {
    const calls: unknown[] = []
    const session = {
      adoptServer: async (notice: unknown) => {
        calls.push(notice)
        if (result instanceof Error) throw result
        return result
      }
    }
    return { calls, session }
  }
  const produced = mkItem({ job: { kind: 'produce', status: 'succeeded', campaignId: 'c1' } })

  it('adopts for a production of its campaign that succeeded, with the notice', async () => {
    const { calls, session } = fake()
    expect(await refreshAfterJob(session, 'c1', produced)).toBe(true)
    expect(calls).toEqual([PRODUCTION_UPDATED])
  })

  it('says nothing was adopted when the session did not take the copy', async () => {
    const { session } = fake(false)
    expect(await refreshAfterJob(session, 'c1', produced)).toBe(false)
  })

  it('ignores another campaign, a production that did not succeed and the jobs that change no creative', async () => {
    const { calls, session } = fake()
    const others = [
      mkItem({ job: { kind: 'produce', status: 'succeeded', campaignId: 'c2' } }),
      mkItem({ job: { kind: 'produce', status: 'failed', campaignId: 'c1' } }),
      mkItem({ job: { kind: 'produce', status: 'cancelled', campaignId: 'c1' } }),
      mkItem({ job: { kind: 'designLayout', status: 'succeeded', campaignId: 'c1' } }),
      mkItem({ job: { kind: 'generateHero', status: 'succeeded', campaignId: 'c1' } }),
      mkItem({ job: { kind: 'export', status: 'succeeded', campaignId: 'c1' } })
    ]
    for (const item of others) expect(await refreshAfterJob(session, 'c1', item)).toBe(false)
    expect(calls).toEqual([])
  })

  it('leaves the next save to find out when the studio cannot be read', async () => {
    const { session } = fake(new Error('offline'))
    expect(await refreshAfterJob(session, 'c1', produced)).toBe(false)
  })
})
