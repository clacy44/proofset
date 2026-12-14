import { afterEach, describe, expect, it, vi } from 'vitest'
import { mkJob } from '../activity/testing'
import { json, stubFetch } from '../api/testing'
import { separatedNotice, separating, separationStarter, type SeparationSink } from './usePhotoroomSeparation'

afterEach(() => vi.unstubAllGlobals())

const sink = () => {
  const told: string[] = []
  const it: SeparationSink = {
    starting: (id) => told.push('starting ' + id),
    started: (id, jobId) => told.push('started ' + id + ' ' + jobId),
    failed: (id, message) => told.push('failed ' + id + ' ' + message),
    jobsChanged: () => told.push('jobs')
  }
  return { told, it }
}

describe('starting a separation with Photoroom', () => {
  it('sends one POST to the separate route and tells the screen the job', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    const { told, it } = sink()
    await separationStarter('c1', it)('p1')
    expect(calls.map((c) => [c.init.method, c.url])).toEqual([
      ['POST', '/api/campaigns/c1/products/p1/separate/photoroom']
    ])
    expect(told).toEqual(['starting p1', 'started p1 job_abcdefghijkl', 'starting undefined'])
  })

  it('gives the studio sentence of a refusal, and reads the jobs again when one already runs', async () => {
    stubFetch(() =>
      json(409, { error: { code: 'already_separating', message: 'This product is already being separated.' } })
    )
    const { told, it } = sink()
    await separationStarter('c1', it)('p1')
    expect(told).toEqual([
      'starting p1',
      'failed p1 This product is already being separated.',
      'jobs',
      'starting undefined'
    ])
  })

  it('gives the sentence of any other refusal without reading the jobs', async () => {
    stubFetch(() => json(409, { error: { code: 'stand_in', message: 'This picture is a stand-in pattern.' } }))
    const { told, it } = sink()
    await separationStarter('c1', it)('p1')
    expect(told).toEqual(['starting p1', 'failed p1 This picture is a stand-in pattern.', 'starting undefined'])
  })

  it('sends nothing for a second start while one is on its way, and can start again after', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    const start = separationStarter('c1', sink().it)
    await Promise.all([start('p1'), start('p1'), start('p2')])
    expect(calls).toHaveLength(1)
    await start('p2')
    expect(calls).toHaveLength(2)
  })
})

describe('cutting a separated product out again with Photoroom', () => {
  it('sends one POST to the again route and tells the screen the job', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    const { told, it } = sink()
    await separationStarter('c1', it)('p1', true)
    expect(calls.map((c) => [c.init.method, c.url])).toEqual([
      ['POST', '/api/campaigns/c1/products/p1/separate/photoroom/again']
    ])
    expect(told).toEqual(['starting p1', 'started p1 job_abcdefghijkl', 'starting undefined'])
  })

  it('sends nothing for a second request while the first is on its way', async () => {
    const calls = stubFetch(() => json(202, { jobId: 'job_abcdefghijkl' }))
    const start = separationStarter('c1', sink().it)
    await Promise.all([start('p1', true), start('p1', true), start('p2', true), start('p1')])
    expect(calls).toHaveLength(1)
    expect(calls[0]!.url).toBe('/api/campaigns/c1/products/p1/separate/photoroom/again')
  })

  it('gives the studio sentence of a refusal, and sends nothing else', async () => {
    const calls = stubFetch(() =>
      json(409, { error: { code: 'not_studio_cut', message: 'The product picture is not the cut-out Proofset made.' } })
    )
    const { told, it } = sink()
    await separationStarter('c1', it)('p1', true)
    expect(told).toEqual([
      'starting p1',
      'failed p1 The product picture is not the cut-out Proofset made.',
      'starting undefined'
    ])
    expect(calls).toHaveLength(1)
  })
})

describe('the notice of a separation that succeeded', () => {
  const result = { productAssetId: 'ast_p', backdropAssetId: 'ast_b', cutBy: 'photoroom', backdrop: 'plain' }
  const finished = (over: object) =>
    mkJob({ kind: 'separate', status: 'succeeded', request: { productId: 'p1' }, result, ...over })

  it('counts the creatives that use the product picture and says how it was made', async () => {
    const calls = stubFetch(() => json(200, [{ type: 'document' }, { type: 'document' }, { type: 'campaign' }]))
    expect(await separatedNotice(finished({}))).toEqual({
      kind: 'done',
      productId: 'p1',
      creatives: 2,
      line: 'Cut out by Photoroom. The backdrop is a plain color for now.'
    })
    expect(calls.map((c) => c.url)).toEqual(['/api/assets/ast_p/usage'])
  })

  it('has the title of a cut-out again only when the job was one', async () => {
    stubFetch(() => json(200, []))
    expect(await separatedNotice(finished({}))).not.toHaveProperty('title')
    expect(await separatedNotice(finished({ request: { productId: 'p1', again: true } }))).toMatchObject({
      title: 'Cut out again with Photoroom'
    })
  })

  it('says a kept cut-out was used, and that nothing was sent', async () => {
    stubFetch(() => json(200, []))
    const done = await separatedNotice(
      finished({ request: { productId: 'p1', again: true }, result: { ...result, reused: true } })
    )
    expect(done?.line).toBe(
      "Photoroom's earlier cut-out of this photograph is used, so nothing was sent to Photoroom and no Photoroom image was used. The backdrop is a plain color for now."
    )
  })

  it('still says it when the usage cannot be read', async () => {
    stubFetch(() => json(500, { error: { code: 'internal', message: 'x' } }))
    expect((await separatedNotice(finished({})))?.creatives).toBeUndefined()
  })

  it('is nothing for a job that did not succeed, or that reports no result', async () => {
    const calls = stubFetch(() => json(200, []))
    expect(await separatedNotice(finished({ status: 'failed' }))).toBeUndefined()
    expect(await separatedNotice(finished({ result: undefined }))).toBeUndefined()
    expect(calls).toHaveLength(0)
  })
})

describe('a separation card', () => {
  it('holds the product until its job has ended', () => {
    expect(separating(undefined)).toBe(false)
    expect(separating({ jobId: 'j', ended: false })).toBe(true)
    expect(separating({ jobId: 'j', ended: true })).toBe(false)
  })
})
