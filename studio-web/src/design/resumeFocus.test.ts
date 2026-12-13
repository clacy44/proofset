import { describe, expect, it } from 'vitest'
import { firstMadeCard } from './resumeFocus'

describe('where the cursor goes after the maker shows a job the person was taken back to', () => {
  it('goes to the first design the job made that is still waiting', () => {
    expect(firstMadeCard(['a', 'b', 'c'], ['x', 'b', 'c'], false)).toBe('b')
  })
  it('goes to the one action when none of the designs the job made is waiting any more', () => {
    expect(firstMadeCard(['a', 'b'], ['x'], false)).toBe('action')
    expect(firstMadeCard([], ['x'], false)).toBe('action')
  })
  it('names the first design the job made while the list is still being read, and waits for it', () => {
    expect(firstMadeCard(['a', 'b'], [], true)).toBe('a')
  })
  it('goes to the one action while the list is being read when the job made nothing', () => {
    expect(firstMadeCard([], [], true)).toBe('action')
  })
})
