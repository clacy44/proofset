import { describe, expect, it } from 'vitest'
import {
  adopt,
  beginGesture,
  canRedo,
  canUndo,
  commit,
  createHistory,
  endGesture,
  MAX_HISTORY,
  preview,
  redo,
  undo
} from './history'

describe('history', () => {
  it('commits one entry and undoes and redoes it', () => {
    let h = createHistory(0)
    h = commit(h, 1)
    h = commit(h, 2)
    expect(h.present).toBe(2)
    h = undo(h)
    expect(h.present).toBe(1)
    h = undo(h)
    expect(h.present).toBe(0)
    expect(canUndo(h)).toBe(false)
    h = redo(h)
    expect(h.present).toBe(1)
    expect(canRedo(h)).toBe(true)
  })

  it('a new commit clears redo', () => {
    let h = commit(commit(createHistory(0), 1), 2)
    h = undo(h)
    h = commit(h, 9)
    expect(canRedo(h)).toBe(false)
    expect(h.past).toEqual([0, 1])
  })

  it('a commit of the same state makes no entry', () => {
    const o = { a: 1 }
    const h = commit(createHistory(o), o)
    expect(h.past).toEqual([])
  })

  it('a gesture of many previews becomes one entry', () => {
    let h = createHistory(0)
    h = beginGesture(h)
    for (let i = 1; i <= 30; i++) h = preview(h, i)
    expect(h.past).toEqual([])
    h = endGesture(h)
    expect(h.past).toEqual([0])
    expect(h.present).toBe(30)
    h = undo(h)
    expect(h.present).toBe(0)
  })

  it('a gesture that ends where it began makes no entry', () => {
    let h = beginGesture(createHistory(5))
    h = preview(h, 6)
    h = preview(h, 5)
    h = endGesture(h)
    expect(h.past).toEqual([])
    expect(canUndo(h)).toBe(false)
  })

  it('undo while a gesture is open closes it first', () => {
    let h = beginGesture(createHistory(0))
    h = preview(h, 4)
    expect(canUndo(h)).toBe(true)
    h = undo(h)
    expect(h.present).toBe(0)
    expect(h.gesture).toBeNull()
    expect(h.future).toEqual([4])
  })

  it('a second begin keeps the first start', () => {
    let h = beginGesture(createHistory(0))
    h = preview(h, 1)
    h = beginGesture(h)
    h = preview(h, 2)
    h = endGesture(h)
    expect(h.past).toEqual([0])
  })

  it('keeps at most 100 entries, dropping the oldest', () => {
    let h = createHistory(0)
    for (let i = 1; i <= 130; i++) h = commit(h, i)
    expect(h.past.length).toBe(MAX_HISTORY)
    expect(h.past[0]).toBe(30)
    for (let i = 0; i < 200; i++) h = undo(h)
    expect(h.present).toBe(30)
  })

  it('adopt replaces the present state without an entry', () => {
    let h = commit(createHistory(0), 1)
    h = adopt(h, 1.5)
    expect(h.present).toBe(1.5)
    expect(h.past).toEqual([0])
  })
})
