import { describe, expect, it } from 'vitest'
import { intentOf, resumeOf, resumeState, RESUME_KEY } from './resume'

describe('the intent a navigation carries', () => {
  it('round-trips through the router state', () => {
    const intent = { jobId: 'j1', surface: 'picturesSheet', purpose: 'background', well: 'backdrop' } as const
    expect(resumeOf(resumeState(intent))).toEqual(intent)
  })

  it('keeps a layer id for a replacement', () => {
    expect(resumeOf(resumeState({ jobId: 'j', surface: 'editorReplace', layerId: 'L1', purpose: 'hero' }))).toEqual({
      jobId: 'j',
      surface: 'editorReplace',
      layerId: 'L1',
      purpose: 'hero'
    })
  })

  it('refuses everything that is not an intent', () => {
    for (const state of [
      undefined,
      null,
      'resumeJob',
      42,
      {},
      { [RESUME_KEY]: null },
      { [RESUME_KEY]: 'j1' },
      { [RESUME_KEY]: {} },
      { [RESUME_KEY]: { jobId: '', surface: 'exportPage' } },
      { [RESUME_KEY]: { jobId: 7, surface: 'exportPage' } },
      { [RESUME_KEY]: { jobId: 'j1' } },
      { [RESUME_KEY]: { jobId: 'j1', surface: 'somewhere' } },
      { startProduction: true }
    ])
      expect(resumeOf(state)).toBeUndefined()
  })

  it('drops an optional field of the wrong kind rather than the whole intent', () => {
    expect(
      resumeOf({ [RESUME_KEY]: { jobId: 'j', surface: 'exportPage', purpose: 'banner', well: 3, layerId: '' } })
    ).toEqual({ jobId: 'j', surface: 'exportPage' })
  })

  it('is made from an origin without its path', () => {
    expect(intentOf('j', { surface: 'editorAdd', purpose: 'product' })).toEqual({
      jobId: 'j',
      surface: 'editorAdd',
      purpose: 'product'
    })
  })
})
