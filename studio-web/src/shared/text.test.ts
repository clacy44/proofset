import { describe, expect, it } from 'vitest'
import { dayAndTime, formatBytes, plural, relativeDay, shortName } from './text'

const NOW = new Date(2026, 11, 4, 12, 0, 0)

describe('plural', () => {
  it('counts with the singular for one and the plural for every other number, zero included', () => {
    expect(plural(1, 'creative')).toBe('1 creative')
    expect(plural(0, 'creative')).toBe('0 creatives')
    expect(plural(2, 'creative')).toBe('2 creatives')
  })
  it('takes the plural word when it is not the singular with an s', () => {
    expect(plural(2, 'batch', 'batches')).toBe('2 batches')
    expect(plural(1, 'batch', 'batches')).toBe('1 batch')
    expect(plural(3, 'stand-in picture')).toBe('3 stand-in pictures')
  })
})

describe('formatBytes', () => {
  it('uses B, KB and MB', () => {
    expect(formatBytes(70)).toBe('70 B')
    expect(formatBytes(2048)).toBe('2 KB')
    expect(formatBytes(3.2 * 1024 * 1024)).toBe('3.2 MB')
  })
})

describe('relativeDay', () => {
  it('names today, yesterday and recent days', () => {
    expect(relativeDay(new Date(2026, 11, 4, 1).toISOString(), NOW)).toBe('today')
    expect(relativeDay(new Date(2026, 11, 3, 23).toISOString(), NOW)).toBe('yesterday')
    expect(relativeDay(new Date(2026, 11, 1, 9).toISOString(), NOW)).toBe('3 days ago')
    expect(relativeDay(new Date(2026, 10, 25, 9).toISOString(), NOW)).toBe('last week')
  })
  it('returns an empty string for a bad date', () => {
    expect(relativeDay('nonsense', NOW)).toBe('')
    expect(dayAndTime('nonsense', NOW)).toBe('')
  })
})

describe('dayAndTime', () => {
  it('prefixes today and yesterday', () => {
    expect(dayAndTime(new Date(2026, 11, 4, 10, 42).toISOString(), NOW)).toBe('Today 10:42')
    expect(dayAndTime(new Date(2026, 11, 3, 16, 5).toISOString(), NOW)).toBe('Yesterday 16:05')
  })
})

describe('shortName', () => {
  it('cuts a long name to the length with an ellipsis, and leaves a short one alone', () => {
    expect(shortName('Short')).toBe('Short')
    expect(shortName('x'.repeat(24))).toBe('x'.repeat(24))
    expect(Array.from(shortName('x'.repeat(40))).length).toBe(24)
  })
})
