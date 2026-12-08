import { describe, expect, it } from 'vitest'
import { STATUS_ORDER } from '../api/types'
import { outcomeBadge } from './outcomeBadge'

describe('outcomeBadge', () => {
  it('reads a failed check as "To fix", the one word for it (never "Blocking")', () => {
    expect(outcomeBadge('blocking')).toEqual({ status: 'blocked', label: 'To fix' })
  })

  it('gives every status a short label of its own', () => {
    const labels = STATUS_ORDER.map((s) => outcomeBadge(s).label)
    expect(labels).toEqual(['Passed', 'Note', 'Not checked', 'Warning', 'To fix'])
    for (const l of labels) expect(l).not.toMatch(/block/i)
  })
})
