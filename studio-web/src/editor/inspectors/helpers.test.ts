import { describe, expect, it, vi } from 'vitest'
import type { TextLayer } from '../../api/types'
import { changer } from './helpers'

describe('changer', () => {
  it('commits a discrete change with no options', () => {
    const commit = vi.fn()
    changer<TextLayer>(commit)({ align: 'center' })
    expect(commit).toHaveBeenCalledWith({ align: 'center' })
  })
  it('joins a run under the given key, or under the changed property names', () => {
    const commit = vi.fn()
    const set = changer<TextLayer>(commit)
    set({ fontSize: 40 }, 'size')
    set({ fontSize: 41, lineHeight: 1 }, true)
    expect(commit).toHaveBeenNthCalledWith(1, { fontSize: 40 }, { coalesce: 'size' })
    expect(commit).toHaveBeenNthCalledWith(2, { fontSize: 41, lineHeight: 1 }, { coalesce: 'fontSize+lineHeight' })
  })
})
