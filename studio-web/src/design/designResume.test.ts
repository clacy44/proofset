import { afterEach, describe, expect, it } from 'vitest'
import { DESIGN_RESUME_WAIT_MS, offerDesignResume, takeDesignResume } from './designResume'

afterEach(() => {
  takeDesignResume()
})

describe('the request to open the editor design maker on a job', () => {
  it('is taken once', () => {
    offerDesignResume('d1', 1000)
    expect(takeDesignResume(1001)).toBe('d1')
    expect(takeDesignResume(1002)).toBeUndefined()
  })
  it('is replaced by a newer request', () => {
    offerDesignResume('d1', 1000)
    offerDesignResume('d2', 1001)
    expect(takeDesignResume(1002)).toBe('d2')
  })
  it('is gone when the maker took too long to appear', () => {
    offerDesignResume('d1', 1000)
    expect(takeDesignResume(1000 + DESIGN_RESUME_WAIT_MS + 1)).toBeUndefined()
  })
  it('is nothing before one is left', () => {
    expect(takeDesignResume()).toBeUndefined()
  })
})
