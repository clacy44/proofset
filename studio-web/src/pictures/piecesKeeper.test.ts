import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, stubFetch } from '../api/testing'
import type { Asset } from '../api/types'
import { createKeeper } from './piecesKeeper'

afterEach(() => vi.unstubAllGlobals())

const source = { id: 'ast_a' } as Asset
const other = { id: 'ast_b' } as Asset
const made = { id: 'ast_new' } as Asset

/** A server that makes the cut-out on the route and finds it afterwards, unless [gone] says it is no longer in the library. */
const server = (gone = false) =>
  stubFetch((_url, init) => {
    if (init.method === 'POST') return json(201, made)
    return gone ? json(404, { error: { code: 'not_found', message: 'There is no asset ast_new.' } }) : json(200, made)
  })

const posts = (calls: { url: string; init: RequestInit }[]) =>
  calls.filter((c) => c.init.method === 'POST').map((c) => c.url)

const keeper = () => {
  const readied: Asset[] = []
  const remembered: Asset[] = []
  return {
    readied,
    remembered,
    it: createKeeper(
      (a) => remembered.push(a),
      (a) => readied.push(a)
    )
  }
}

describe('making the cut-out of the largest thing once per picture', () => {
  it('makes it with one request, remembers it and tells what the press has to set', async () => {
    const calls = server()
    const { it, readied, remembered } = keeper()
    expect(await it.prepare(source)).toEqual(made)
    expect(posts(calls)).toEqual(['/api/assets/ast_a/cutout/largest'])
    expect(remembered).toEqual([made])
    expect(readied).toEqual([made])
  })

  it('answers the same cut-out to a second press and makes no second request', async () => {
    const calls = server()
    const { it, readied } = keeper()
    await it.prepare(source)
    expect(await it.prepare(source)).toEqual(made)
    expect(posts(calls)).toHaveLength(1)
    expect(readied).toEqual([made, made])
  })

  it('makes one request in all when the earlier picture is put back and the button is pressed again', async () => {
    const calls = server()
    const { it } = keeper()
    await it.prepare(source)
    await it.prepare(other)
    await it.prepare(source)
    expect(posts(calls)).toEqual(['/api/assets/ast_a/cutout/largest', '/api/assets/ast_b/cutout/largest'])
  })

  it('makes a new one when the remembered cut-out is no longer in the library', async () => {
    const calls = server(true)
    const { it, remembered } = keeper()
    await it.prepare(source)
    await it.prepare(source)
    expect(posts(calls)).toHaveLength(2)
    expect(remembered).toHaveLength(2)
  })

  it('does not make a new one when the look at the remembered cut-out fails for another reason', async () => {
    const calls = stubFetch((_url, init) =>
      init.method === 'POST'
        ? json(201, made)
        : json(500, { error: { code: 'internal', message: 'The studio failed.' } })
    )
    const { it } = keeper()
    await it.prepare(source)
    await expect(it.prepare(source)).rejects.toThrow('The studio failed.')
    expect(posts(calls)).toHaveLength(1)
  })

  it('keeps nothing when the route refuses, so the next press asks again', async () => {
    const calls = stubFetch(() => json(422, { error: { code: 'cannot_cut_out', message: 'Only one thing.' } }))
    const { it, readied } = keeper()
    await expect(it.prepare(source)).rejects.toThrow('Only one thing.')
    await expect(it.prepare(source)).rejects.toThrow('Only one thing.')
    expect(calls).toHaveLength(2)
    expect(readied).toEqual([])
  })
})
