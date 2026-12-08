import { describe, expect, it } from 'vitest'
import { saveCancelled, saveOutcome, savedOk, shouldStopMove } from './leaveGuard'

const here = { pathname: '/brands/migasol', search: '' }

describe('which moves the guard stops', () => {
  it('stops nothing while nothing is unsaved', () => {
    expect(shouldStopMove(false, here, { pathname: '/campaigns', search: '' })).toBe(false)
  })

  it('stops a move to another page', () => {
    expect(shouldStopMove(true, here, { pathname: '/campaigns', search: '' })).toBe(true)
  })

  it('stops a switch of kit, which is a change of path', () => {
    expect(shouldStopMove(true, here, { pathname: '/brands/larkwell', search: '' })).toBe(true)
  })

  it('lets a change of the query string alone go by default, and stops it when asked not to ignore it', () => {
    const to = { pathname: '/brands/migasol', search: '?tab=voice' }
    expect(shouldStopMove(true, here, to)).toBe(false)
    expect(shouldStopMove(true, here, to, true)).toBe(false)
    expect(shouldStopMove(true, here, to, false)).toBe(true)
  })

  it('does not stop a move that stays where it is, or changes only the hash', () => {
    expect(shouldStopMove(true, here, { ...here })).toBe(false)
    expect(shouldStopMove(true, { ...here, hash: '' }, { ...here, hash: '#words' })).toBe(false)
  })

  it('still stops a change of path when the query string is ignored', () => {
    expect(shouldStopMove(true, here, { pathname: '/assets', search: '' }, true)).toBe(true)
    expect(shouldStopMove(true, here, { pathname: '/assets', search: '?x=1' })).toBe(true)
  })
})

describe('what a save reports', () => {
  it('is saved unless it says false', () => {
    expect(savedOk(undefined)).toBe(true)
    expect(savedOk(true)).toBe(true)
    expect(savedOk(false)).toBe(false)
  })

  it('is not saved when the person cancelled the question the save asked, and that is not a failure', () => {
    expect(savedOk('cancelled')).toBe(false)
    expect(saveCancelled('cancelled')).toBe(true)
    expect(saveCancelled(false)).toBe(false)
    expect(saveCancelled(true)).toBe(false)
    expect(saveCancelled(undefined)).toBe(false)
  })

  it('decides what the guard does: go on, stay as it is, or say Not saved', () => {
    expect(saveOutcome(true)).toBe('proceed')
    expect(saveOutcome(undefined)).toBe('proceed')
    expect(saveOutcome(false)).toBe('notSaved')
    expect(saveOutcome('cancelled')).toBe('stay')
  })
})
