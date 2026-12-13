import { describe, expect, it } from 'vitest'
import { resumeOf, resumeState, type ResumeIntent } from '../../activity/resume'
import { placeOf } from '../../activity/activityModel'
import { mkItem } from '../../activity/testing'
import type { CreativeRef } from '../../api/http'
import { carryOut, MISSING_TOAST_MS, type EditorResumeDeps } from './carryOut'
import { LAYER_GONE, resumeAction } from './resumeAction'

const ref: CreativeRef = { campaignId: 'c1', productId: 'p1', formatId: 'f1', locale: 'en' }
const layers = new Set(['img1'])
const act = (intent: ResumeIntent) => resumeAction(intent, ref, (id) => layers.has(id))

/** Deps that write down what was asked of them, in order. */
function fake() {
  const calls: unknown[][] = []
  const deps: EditorResumeDeps = {
    generate: (...a) => calls.push(['generate', ...a]),
    offerReplace: (r) => calls.push(['offerReplace', r]),
    offerDesign: (id) => calls.push(['offerDesign', id]),
    select: (ids) => calls.push(['select', ids]),
    showDesign: () => calls.push(['showDesign']),
    showLayouts: () => calls.push(['showLayouts']),
    toast: (spec) => calls.push(['toast', spec]),
    navigate: (path) => calls.push(['navigate', path])
  }
  return { calls, deps }
}

describe('what the editor does with a job it is taken back to', () => {
  it('opens the Add sheet on the job, with the purpose it was started for', () => {
    const { calls, deps } = fake()
    carryOut(act({ jobId: 'g1', surface: 'editorAdd', purpose: 'background' })!, deps)
    expect(calls).toEqual([['generate', 'background', null, 'g1']])
  })
  it('opens the Add sheet on the Picture part when the purpose is not known', () => {
    expect(act({ jobId: 'g1', surface: 'editorAdd' })).toEqual({ kind: 'add', purpose: 'hero', jobId: 'g1' })
  })
  it('leaves the request for the layer, selects it and shows the Design tab', () => {
    const { calls, deps } = fake()
    carryOut(act({ jobId: 'g2', surface: 'editorReplace', layerId: 'img1', purpose: 'hero' })!, deps)
    expect(calls).toEqual([
      ['offerReplace', { layerId: 'img1', purpose: 'hero', jobId: 'g2' }],
      ['select', ['img1']],
      ['showDesign']
    ])
  })
  it('leaves the request for the maker and shows the designs', () => {
    const { calls, deps } = fake()
    carryOut(act({ jobId: 'd1', surface: 'editorDesign' })!, deps)
    expect(calls).toEqual([['offerDesign', 'd1'], ['showLayouts']])
  })
  it('does nothing for the other surfaces', () => {
    expect(act({ jobId: 'x', surface: 'matrixDesign' })).toBeUndefined()
  })
})

describe('a layer that is not in the creative any more', () => {
  it('offers nothing and says so, with a way to the Product pictures screen of the product alone', () => {
    const { calls, deps } = fake()
    carryOut(act({ jobId: 'g3', surface: 'editorReplace', layerId: 'gone', purpose: 'product' })!, deps)
    expect(calls).toHaveLength(1)
    const [name, spec] = calls[0] as [
      string,
      { message: string; actionLabel: string; onAction: () => void; durationMs: number }
    ]
    expect(name).toBe('toast')
    expect(spec.message).toBe(LAYER_GONE)
    expect(spec.actionLabel).toBe('Open Product pictures')
    expect(spec.durationMs).toBe(MISSING_TOAST_MS)
    spec.onAction()
    expect(calls[1]).toEqual(['navigate', '/campaigns/c1/generate?product=p1&well=product'])
  })
  it('leads to the backdrop sheet for a backdrop and to the screen alone for a hero picture', () => {
    const where = (purpose: 'background' | 'hero') =>
      (act({ jobId: 'g', surface: 'editorReplace', layerId: 'gone', purpose }) as { path: string }).path
    expect(where('background')).toBe('/campaigns/c1/generate?product=p1&well=backdrop')
    expect(where('hero')).toBe('/campaigns/c1/generate')
  })
  it('is the same when the intent names no layer, and a layer that is not a picture does not count', () => {
    expect(act({ jobId: 'g', surface: 'editorReplace' })?.kind).toBe('missing')
    expect(resumeAction({ jobId: 'g', surface: 'editorReplace', layerId: 'txt1' }, ref, () => false)?.kind).toBe(
      'missing'
    )
  })
})

describe('the intent a notice carries to the editor', () => {
  it('names the layer, the purpose and the job of a replacement', () => {
    const item = mkItem({
      job: { id: 'g9', kind: 'generateHero', status: 'succeeded' },
      origin: {
        surface: 'editorReplace',
        path: '/campaigns/c1/editor/p1/f1/en?layer=img1',
        layerId: 'img1',
        purpose: 'background'
      }
    })
    const place = placeOf(item)
    expect(place?.path).toBe('/campaigns/c1/editor/p1/f1/en?layer=img1')
    expect(resumeOf(place?.state)).toEqual({
      jobId: 'g9',
      surface: 'editorReplace',
      layerId: 'img1',
      purpose: 'background'
    })
    expect(resumeOf(resumeState({ jobId: 'g9', surface: 'editorReplace' }))?.layerId).toBeUndefined()
  })
})
