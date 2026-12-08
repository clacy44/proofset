import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/http'
import type { CreativeDocument, DocumentView, SaveDocumentRequest } from '../../api/types'
import { moveLayers, patchLayers } from '../layers/ops/basics'
import { EditorSession, mergeDocument, revertedOverrides, type SessionApi } from './session'
import { doc, shape, text } from '../testing'

const ref = { campaignId: 'c', productId: 'p', formatId: 'f', locale: 'en' }

function view(d: CreativeDocument): DocumentView {
  return { key: 'p/f/en', document: d, metrics: {}, brandRevision: 0, notShown: [] }
}

function makeApi(opts: { fail?: (n: number) => unknown } = {}) {
  const saves: SaveDocumentRequest[] = []
  let server: CreativeDocument | null = null
  const api: SessionApi = {
    get: async () => view(server as CreativeDocument),
    rebuild: async () => view(server as CreativeDocument),
    save: async (_r, body) => {
      saves.push(body)
      const f = opts.fail?.(saves.length)
      if (f) throw f
      server = { ...body.document, revision: body.baseRevision + 1 }
      return view(server)
    }
  }
  return {
    api,
    saves,
    setServer: (d: CreativeDocument) => (server = d)
  }
}

const start = () =>
  doc([
    shape('bg', 0, 0, 1000, 1000),
    text('h', 100, 100, 300, 100, { slot: 'headline', link: 'headline' }),
    shape('s', 600, 600, 100, 100, { slot: 'sun' })
  ])

describe('EditorSession', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  it('commits a command as one entry, undoes and redoes it', () => {
    const { api } = makeApi()
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    expect(s.getState().doc.layers[2]?.x).toBe(610)
    expect(s.getState().canUndo).toBe(true)
    s.undo()
    expect(s.getState().doc.layers[2]?.x).toBe(600)
    expect(s.getState().canRedo).toBe(true)
    s.redo()
    expect(s.getState().doc.layers[2]?.x).toBe(610)
  })

  it('a drag of many steps is one entry and does not save until it ends', async () => {
    const { api, saves, setServer } = makeApi()
    setServer(start())
    const s = new EditorSession(ref, view(start()), api)
    s.beginGesture()
    for (let i = 1; i <= 20; i++) s.previewChange((d) => moveLayers(d, ['s'], 1, 0))
    await vi.advanceTimersByTimeAsync(2000)
    expect(saves.length).toBe(0)
    s.endGesture()
    expect(s.getState().save.status).toBe('unsaved')
    s.undo()
    expect(s.getState().doc.layers[2]?.x).toBe(600)
    s.redo()
    expect(s.getState().doc.layers[2]?.x).toBe(620)
  })

  it('the indicator says Unsaved changes at once, during a drag and during typing, and nothing is sent until they end', async () => {
    const { api, saves, setServer } = makeApi()
    setServer(start())
    const s = new EditorSession(ref, view(start()), api)
    s.applyCoalesced('text:h', (d) => patchLayers(d, ['h'], () => ({ text: 'Hi' }) as never))
    expect(s.getState().save.status).toBe('unsaved')
    await vi.advanceTimersByTimeAsync(300)
    expect(saves.length).toBe(0)
    s.endCoalesce()
    await vi.advanceTimersByTimeAsync(1000)
    expect(saves.length).toBe(1)
    s.beginGesture()
    s.previewChange((d) => moveLayers(d, ['s'], 5, 0))
    expect(s.getState().save.status).toBe('unsaved')
    await vi.advanceTimersByTimeAsync(2000)
    expect(saves.length).toBe(1)
  })

  it('typing is one entry per 600 ms pause', () => {
    const { api } = makeApi()
    const s = new EditorSession(ref, view(start()), api)
    const type = (t: string) => s.applyCoalesced('text:h', (d) => patchLayers(d, ['h'], () => ({ text: t }) as never))
    type('A')
    vi.advanceTimersByTime(300)
    type('AB')
    vi.advanceTimersByTime(300)
    type('ABC')
    vi.advanceTimersByTime(700)
    type('ABCD')
    s.endCoalesce()
    s.undo()
    expect((s.getState().doc.layers[1] as { text: string }).text).toBe('ABC')
    s.undo()
    expect((s.getState().doc.layers[1] as { text: string }).text).toBe('Hello')
    expect(s.getState().canUndo).toBe(false)
  })

  it('autosaves 800 ms after the last commit with the revision it knows, and shows Saved', async () => {
    const { api, saves } = makeApi()
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    expect(s.getState().save.status).toBe('unsaved')
    await vi.advanceTimersByTimeAsync(799)
    expect(saves.length).toBe(0)
    await vi.advanceTimersByTimeAsync(5)
    expect(saves.length).toBe(1)
    expect(saves[0]?.baseRevision).toBe(1)
    expect(s.getState().save.status).toBe('saved')
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    expect(saves[1]?.baseRevision).toBe(2)
  })

  it('takes the server copy as the truth after a save without disturbing an edit made meanwhile', async () => {
    let release: () => void = () => undefined
    const gate = new Promise<void>((r) => (release = r))
    const saves: SaveDocumentRequest[] = []
    const api: SessionApi = {
      get: async () => view(start()),
      rebuild: async () => view(start()),
      save: async (_r, body) => {
        saves.push(body)
        await gate
        const normalised = patchLayers(body.document, ['s'], () => ({ width: 120 }))
        return view({ ...normalised, revision: body.baseRevision + 1 })
      }
    }
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(800)
    expect(s.getState().save.status).toBe('saving')
    s.apply((d) => moveLayers(d, ['h'], 5, 0)) // an edit while the request is in flight
    release()
    await vi.advanceTimersByTimeAsync(0)
    // Our newer edit is still there, and another save is due.
    expect(s.getState().doc.layers[1]?.x).toBe(105)
    expect(s.getState().save.status).toBe('unsaved')
  })

  it('adopts the server normalisation when nothing was edited meanwhile', async () => {
    const api: SessionApi = {
      get: async () => view(start()),
      rebuild: async () => view(start()),
      save: async (_r, body) =>
        view({
          ...patchLayers(body.document, ['s'], () => ({ width: 120, overrides: ['x'] })),
          revision: body.baseRevision + 1
        })
    }
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    const l = s.getState().doc.layers[2]!
    expect(l.width).toBe(120)
    expect(l.overrides).toEqual(['x'])
    // The server copy did not make an undo step of its own.
    s.undo()
    expect(s.getState().doc.layers[2]?.x).toBe(600)
    expect(s.getState().canUndo).toBe(false)
  })

  it('a 409 reloads the server document, clears the history and says why', async () => {
    const server = { ...start(), revision: 7 }
    const conflict = new ApiError({
      status: 409,
      code: 'revision_conflict',
      message: 'x',
      details: { currentRevision: 7 }
    })
    const { api, saves, setServer } = makeApi({ fail: (n) => (n === 1 ? conflict : undefined) })
    setServer(server)
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    expect(saves.length).toBe(1)
    expect(s.getState().doc.revision).toBe(7)
    expect(s.getState().doc.layers[2]?.x).toBe(600)
    expect(s.getState().canUndo).toBe(false)
    expect(s.getState().notice?.text).toMatch(/updated elsewhere/)
    expect(s.getState().save.status).toBe('saved')
  })

  it('a 422 keeps the local state and lists the problems', async () => {
    const invalid = new ApiError({
      status: 422,
      code: 'invalid',
      message: 'invalid',
      details: { problems: ['layer h: text is empty'] }
    })
    const { api } = makeApi({ fail: () => invalid })
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    expect(s.getState().doc.layers[2]?.x).toBe(610)
    expect(s.getState().save.status).toBe('failed')
    expect(s.getState().save.kind).toBe('invalid')
    expect(s.getState().notice?.problems).toEqual(['layer h: text is empty'])
  })

  it('a lost connection says why once, and its retries do not raise it again after a dismiss', async () => {
    const { api, saves } = makeApi({ fail: () => new ApiError({ status: 0, code: 'network', message: 'offline' }) })
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    expect(s.getState().notice?.tone).toBe('error')
    expect(s.getState().notice?.text).toMatch(/could not be reached/)
    s.setNotice(null)
    const before = saves.length
    await vi.advanceTimersByTimeAsync(5100)
    expect(saves.length).toBeGreaterThan(before)
    expect(s.getState().notice).toBeNull()
  })

  it('a save that comes through after a lost connection takes its notice down', async () => {
    const { api } = makeApi({
      fail: (n) => (n === 1 ? new ApiError({ status: 0, code: 'network', message: 'offline' }) : undefined)
    })
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    expect(s.getState().notice).not.toBeNull()
    await vi.advanceTimersByTimeAsync(5100)
    expect(s.getState().notice).toBeNull()
    expect(s.getState().save.status).toBe('saved')
  })

  it("any other refusal says the studio's sentence", async () => {
    const { api } = makeApi({ fail: () => new ApiError({ status: 500, code: 'unknown', message: 'Disk full.' }) })
    const s = new EditorSession(ref, view(start()), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    expect(s.getState().notice?.text).toBe('The creative was not saved: Disk full.')
    expect(s.getState().save.kind).toBe('other')
  })

  it('sends a reset for a property that was edited and then undone back to its first value', async () => {
    const opened = start()
    const serverAfter: CreativeDocument = { ...patchLayers(opened, ['s'], () => ({ overrides: ['x'] })), revision: 2 }
    const baseline = opened
    expect(revertedOverrides(baseline, opened, serverAfter)).toEqual([{ layerId: 's', properties: ['x'] }])
    // Still moved: no reset.
    expect(revertedOverrides(baseline, moveLayers(opened, ['s'], 5, 0), serverAfter)).toEqual([])
    // A layer the user added has no slot: nothing to reset.
    const free = doc([shape('n', 0, 0, 10, 10)])
    expect(revertedOverrides(free, free, free)).toEqual([])
  })

  it('autosave includes the reset after a move is undone', async () => {
    const opened = start()
    const saves: SaveDocumentRequest[] = []
    const api: SessionApi = {
      get: async () => view(opened),
      rebuild: async () => view(opened),
      save: async (_r, body) => {
        saves.push(body)
        const hasMove = body.document.layers[2]?.x !== 600
        const out = patchLayers(body.document, ['s'], () => ({ overrides: hasMove ? ['x'] : [] }))
        return view({ ...out, revision: body.baseRevision + 1 })
      }
    }
    const s = new EditorSession(ref, view(opened), api)
    s.apply((d) => moveLayers(d, ['s'], 10, 0))
    await vi.advanceTimersByTimeAsync(900)
    expect(saves[0]?.reset).toBeUndefined()
    s.undo()
    await vi.advanceTimersByTimeAsync(900)
    expect(saves[1]?.reset).toEqual([{ layerId: 's', properties: ['x'] }])
  })

  it('Use campaign copy sends a reset at once and keeps it undoable', async () => {
    const opened = start()
    const saves: SaveDocumentRequest[] = []
    const api: SessionApi = {
      get: async () => view(opened),
      rebuild: async () => view(opened),
      save: async (_r, body) => {
        saves.push(body)
        const reset = body.reset?.some((r) => r.layerId === 'h')
        const out = reset
          ? patchLayers(body.document, ['h'], () => ({ text: 'Campaign copy' }) as never)
          : body.document
        return view({ ...out, revision: body.baseRevision + 1 })
      }
    }
    const s = new EditorSession(ref, view(opened), api)
    s.applyCoalesced('text:h', (d) => patchLayers(d, ['h'], () => ({ text: 'My words' }) as never))
    s.endCoalesce()
    s.resetToCampaign('h', ['text'])
    await vi.advanceTimersByTimeAsync(0)
    await vi.advanceTimersByTimeAsync(10)
    const sent = saves.find((b) => b.reset)
    expect(sent?.reset).toEqual([{ layerId: 'h', properties: ['text'] }])
    expect((s.getState().doc.layers[1] as { text: string }).text).toBe('Campaign copy')
    s.undo()
    expect((s.getState().doc.layers[1] as { text: string }).text).toBe('My words')
  })

  it('keeps the selection to layers that still exist', () => {
    const { api } = makeApi()
    const s = new EditorSession(ref, view(start()), api)
    s.select(['s', 'h'])
    expect(s.getState().selection).toEqual(['h', 's'])
    s.apply((d) => patchLayers(d, ['s'], () => ({ x: 1 })))
    s.apply((d) => ({ ...d, layers: d.layers.filter((l) => l.id !== 's') }))
    expect(s.getState().selection).toEqual(['h'])
  })
})

describe('mergeDocument', () => {
  it('reuses unchanged layers and the whole document when nothing differs', () => {
    const a = start()
    const b = JSON.parse(JSON.stringify(a)) as CreativeDocument
    expect(mergeDocument(a, b)).toBe(a)
    b.layers[2] = { ...b.layers[2]!, x: 1 } as never
    const m = mergeDocument(a, b)
    expect(m).not.toBe(a)
    expect(m.layers[0]).toBe(a.layers[0])
    expect(m.layers[1]).toBe(a.layers[1])
    expect(m.layers[2]).not.toBe(a.layers[2])
  })
})

describe('EditorSession: the slots with no layer', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  const gone = [{ slot: 'legal', kind: 'noRoom' as const, reason: 'not enough room at 169 x 88 px' }]

  it('holds the list the studio sent with the document', () => {
    const { api } = makeApi()
    const s = new EditorSession(ref, { ...view(start()), notShown: gone }, api)
    expect(s.getState().notShown).toEqual(gone)
  })

  it("a rebuild resolves to the studio's answer, says per slot whether it is back, and replaces the list", async () => {
    const { api } = makeApi()
    const answer: DocumentView = {
      ...view(start()),
      notShown: gone,
      restored: [{ slot: 'legal', shown: false, kind: 'noRoom' }]
    }
    const s = new EditorSession(
      ref,
      { ...view(start()), notShown: [{ slot: 'legal', kind: 'deleted' }] },
      { ...api, rebuild: async () => answer }
    )
    const got = await s.rebuild({ restoreSlots: ['legal'] })
    expect(got.restored).toEqual([{ slot: 'legal', shown: false, kind: 'noRoom' }])
    expect(s.getState().notShown).toEqual(gone)
  })

  it('keeps the very same list when the studio says the same again (a screen reading it does not redraw)', async () => {
    const { api } = makeApi()
    const first = [...gone]
    const s = new EditorSession(
      ref,
      { ...view(start()), notShown: first },
      { ...api, rebuild: async () => ({ ...view(start()), notShown: [{ ...gone[0]! }] }) }
    )
    await s.rebuild({})
    expect(s.getState().notShown).toBe(first)
  })
})
