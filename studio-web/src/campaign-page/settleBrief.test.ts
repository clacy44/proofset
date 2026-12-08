import { describe, expect, it } from 'vitest'
import { saveOutcome } from '../app/leaveGuard'
import { settleAction } from './settleBrief'

const facts = (over: Partial<Parameters<typeof settleAction>[0]> = {}) => ({
  edited: false,
  saving: false,
  conflict: false,
  ...over
})

describe('what happens to an unsaved brief edit before creatives are created', () => {
  it('goes on when nothing is pending', () => {
    expect(settleAction(facts())).toBe('none')
  })

  it('saves first when the person edited and the autosave has not run yet', () => {
    expect(settleAction(facts({ edited: true }))).toBe('save')
  })

  it('waits for a save that is already on its way, whether or not more was typed meanwhile', () => {
    expect(settleAction(facts({ saving: true }))).toBe('wait')
    expect(settleAction(facts({ saving: true, edited: true }))).toBe('wait')
  })

  it('refuses when the studio holds a newer revision: that save cannot succeed', () => {
    expect(settleAction(facts({ conflict: true, edited: true }))).toBe('refuse')
    expect(settleAction(facts({ conflict: true, saving: true }))).toBe('refuse')
  })

  it('reads a save that was refused or cancelled as "do not go on", and a save that worked as "go on"', () => {
    expect(saveOutcome(true)).toBe('proceed')
    expect(saveOutcome(undefined)).toBe('proceed')
    expect(saveOutcome(false)).toBe('notSaved')
    expect(saveOutcome('cancelled')).toBe('stay')
  })
})
