import { afterEach, describe, expect, it, vi } from 'vitest'
import { separateWithPhotoroom } from './photoroom'
import { getCampaign } from './campaigns'
import { jobAccepted, onJobAccepted } from './jobAccepted'
import { json, stubFetch } from './testing'

afterEach(() => vi.unstubAllGlobals())

describe('the answer that says a job exists', () => {
  it('is announced after a start that the studio accepted with 202, and after nothing else', async () => {
    const heard = vi.fn()
    const off = onJobAccepted(heard)
    stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    await separateWithPhotoroom('c', 'p')
    expect(heard).toHaveBeenCalledTimes(1)
    stubFetch(() => json(200, { id: 'c' }))
    await getCampaign('c')
    stubFetch(() => json(409, { error: { code: 'already_separating', message: 'Busy.' } }))
    await separateWithPhotoroom('c', 'p').catch(() => undefined)
    expect(heard).toHaveBeenCalledTimes(1)
    off()
  })

  it('ignores a listener that throws, still calls the others, and does not throw', () => {
    const after = vi.fn()
    const offs = [
      onJobAccepted(() => {
        throw new Error('broken listener')
      }),
      onJobAccepted(after)
    ]
    expect(() => jobAccepted()).not.toThrow()
    expect(after).toHaveBeenCalledTimes(1)
    offs.forEach((off) => off())
  })

  it('stops calling a listener that was removed', () => {
    const heard = vi.fn()
    onJobAccepted(heard)()
    jobAccepted()
    expect(heard).not.toHaveBeenCalled()
  })
})
