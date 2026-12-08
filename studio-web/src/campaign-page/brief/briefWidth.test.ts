import { describe, expect, it } from 'vitest'
import { currentWidth, limitsFor } from '../../ui'
import {
  BRIEF_SPLIT,
  BRIEF_SPLIT_EARLY,
  BRIEF_WIDTH_EARLY_KEY,
  BRIEF_WIDTH_KEY,
  defaultBriefWidth,
  earlyBriefWidth
} from './briefWidth'

describe('the width of the brief sidebar', () => {
  it('is remembered under one key for a campaign with creatives and another for one without', () => {
    expect(BRIEF_WIDTH_EARLY_KEY).not.toBe(BRIEF_WIDTH_KEY)
  })

  it('keeps the width it has always had: a quarter of the window between 360 and 450', () => {
    expect(defaultBriefWidth(2320)).toBe(450)
    expect(defaultBriefWidth(1440)).toBe(403)
    expect(defaultBriefWidth(1100)).toBe(360)
    expect(defaultBriefWidth(800)).toBe(360)
  })

  it('may be a little narrower than that, and up to half the window', () => {
    expect(limitsFor(BRIEF_SPLIT, 2320)).toEqual({ min: 320, max: 1160 })
    expect(limitsFor(BRIEF_SPLIT, 1440)).toEqual({ min: 320, max: 720 })
    expect(currentWidth(undefined, BRIEF_SPLIT, 2320)).toBe(450)
    expect(currentWidth(1000, BRIEF_SPLIT, 1440)).toBe(720)
  })

  it('opens wider while the campaign has no creatives, between 360 and 640, and keeps a width the person chose', () => {
    expect(earlyBriefWidth(2320)).toBe(640)
    expect(earlyBriefWidth(1440)).toBe(605)
    expect(earlyBriefWidth(1100)).toBe(462)
    expect(earlyBriefWidth(800)).toBe(360)
    expect(currentWidth(undefined, BRIEF_SPLIT_EARLY, 2320)).toBe(640)
    expect(currentWidth(500, BRIEF_SPLIT_EARLY, 2320)).toBe(500)
    expect(limitsFor(BRIEF_SPLIT_EARLY, 1440)).toEqual(limitsFor(BRIEF_SPLIT, 1440))
  })
})
