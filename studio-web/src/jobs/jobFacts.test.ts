import { describe, expect, it } from 'vitest'
import type { JobEvent } from '../api/types'
import { foldFacts, heroLine, requestsText, tokensText, workLines } from './jobFacts'

let seq = 0
const ev = (type: string, data: JobEvent['data'], stage?: string): JobEvent => ({
  seq: ++seq,
  at: '2026-12-07T15:10:40Z',
  type,
  stage,
  message: '',
  data
})

const model = (kind: string, ms: number, extra: JobEvent['data'] = {}) =>
  ev('providerCall', {
    provider: 'gemini',
    model: 'm',
    purpose: 'layout',
    index: 1,
    attempt: 1,
    ms,
    ok: true,
    kind,
    pictures: 0,
    ...extra
  })

describe('foldFacts', () => {
  it('counts model requests by kind, with the longest and the total of their measured time', () => {
    const f = foldFacts([
      model('compose', 12000),
      model('compose', 8000),
      model('repair', 5000),
      model('look', 3000),
      model('locate', 1000)
    ])
    expect(f.requests).toEqual({ plan: 2, repair: 1, look: 1, locate: 1 })
    expect(f.totalMs).toBe(29000)
    expect(f.longestMs).toBe(12000)
    expect(requestsText(f.requests)).toBe('2 plans, 1 repair, 1 look, 1 product search')
  })

  it('counts a picture call (no kind) as a picture and a failed call as failed', () => {
    const f = foldFacts([
      ev('providerCall', {
        provider: 'gemini',
        model: 'img',
        shape: '1:1',
        ms: 9000,
        withReference: false,
        placeholder: false,
        ok: true
      }),
      model('compose', 100, { ok: false })
    ])
    expect(f.requests).toEqual({ picture: 1, plan: 1 })
    expect(f.failed).toBe(1)
  })

  it('names the placeholder calls as stand-ins and leaves them out of the requests and the time', () => {
    const f = foldFacts([
      ev('providerCall', {
        provider: 'placeholder',
        shape: '1:1',
        ms: 56,
        withReference: false,
        placeholder: true,
        ok: true
      }),
      ev('providerCall', {
        provider: 'placeholder',
        shape: '1:1',
        ms: 57,
        withReference: false,
        placeholder: true,
        ok: true
      })
    ])
    expect(f.requests).toEqual({})
    expect(f.standIns).toBe(2)
    expect(f.totalMs).toBeUndefined()
    expect(workLines(f)).toEqual(['2 stand-in pictures were drawn here with no model called.'])
  })

  it('sums the tokens that calls reported and says nothing of tokens none reported', () => {
    const f = foldFacts([
      model('compose', 1, { inputTokens: 1000, outputTokens: 200, thoughtTokens: 50, totalTokens: 1250 }),
      model('look', 1, { inputTokens: 500, outputTokens: 20, totalTokens: 520 })
    ])
    expect(f.tokens).toEqual({ input: 1500, output: 220, thought: 50, total: 1770 })
    expect(tokensText(f.tokens)).toBe('1,500 in, 220 out, 50 thinking')
    expect(tokensText(foldFacts([model('compose', 1)]).tokens)).toBeUndefined()
    expect(tokensText({ total: 900 })).toBe('900 in all')
  })

  it('says that a picture went to Photoroom, which is not a model, and counts it as no request', () => {
    const call = (extra: JobEvent['data'] = {}) =>
      ev('providerCall', { provider: 'photoroom', shape: '1:1', ms: 2000, ok: true, ...extra })
    const f = foldFacts([call()])
    expect(f.requests).toEqual({})
    expect(f.totalMs).toBeUndefined()
    expect(workLines(f)).toEqual(['Sent 1 picture to Photoroom.'])
    expect(workLines(foldFacts([call(), call(), call({ ok: false })]))).toEqual([
      'Sent 3 pictures to Photoroom; 1 of them failed.'
    ])
    expect(workLines(foldFacts([call(), model('compose', 1000)]))).toEqual([
      'Asked the model for 1 plan. The calls took 1 s added together, the longest 1 s.',
      'Sent 1 picture to Photoroom.'
    ])
  })

  it('reads each event once, whatever the repeats', () => {
    const one = model('compose', 100)
    expect(foldFacts([one, one]).requests).toEqual({ plan: 1 })
  })

  it('tells the card line in plain words', () => {
    const f = foldFacts([model('compose', 12500, { inputTokens: 2000, outputTokens: 300 }), model('look', 2500)])
    expect(workLines(f)).toEqual([
      'Asked the model for 1 plan, 1 look. The calls took 15 s added together, the longest 13 s. Tokens, from 1 of 2 requests: 2,000 in, 300 out.'
    ])
  })

  it('drops the "from N of M" when every request reported tokens', () => {
    const f = foldFacts([
      model('compose', 1000, { inputTokens: 10, outputTokens: 5 }),
      model('look', 1000, { totalTokens: 7 })
    ])
    expect(f.tokenCalls).toBe(2)
    expect(workLines(f)[0]).toContain('. Tokens: 10 in, 5 out.')
  })

  it('says a failed plan with an ok look as its own clause', () => {
    const f = foldFacts([model('compose', 1000, { ok: false }), model('compose', 1000), model('look', 1000)])
    expect(workLines(f)[0]).toBe(
      'Asked the model for 2 plans, 1 look; 1 of them failed. The calls took 3 s added together, the longest 1 s.'
    )
  })

  it('counts a layout call of an unknown kind as another request, not a picture', () => {
    const f = foldFacts([
      model('critique', 100),
      ev('providerCall', { provider: 'gemini', model: 'm', purpose: 'layout', ms: 100, ok: true })
    ])
    expect(f.requests).toEqual({ other: 2 })
    expect(requestsText(f.requests)).toBe('2 other requests')
  })
})

describe('hero facts', () => {
  const hero = (productId: string, source: string) =>
    ev('heroResolved', { productId, shape: '1:1', source, fromReference: false, ms: 5 }, 'resolveHeroes')

  it('counts supplied and earlier pictures as reused and new ones as generated, one per product and shape', () => {
    const f = foldFacts([
      hero('a', 'supplied'),
      hero('b', 'generatedEarlier'),
      hero('c', 'generatedNow'),
      hero('c', 'generatedNow')
    ])
    expect(f.heroes).toEqual({ reused: 2, generated: 1, standIns: 0 })
    expect(heroLine(f.heroes)).toBe('Product pictures: reused 2, generated 1.')
  })

  it('never counts a stand-in as generated', () => {
    const f = foldFacts([hero('a', 'placeholder'), hero('b', 'supplied')])
    expect(heroLine(f.heroes)).toBe('Product pictures: reused 1, generated 0, 1 drawn as a stand-in.')
  })

  it('has no line before a picture was settled', () => {
    expect(
      heroLine(foldFacts([ev('heroStarted', { productId: 'a', shape: '1:1' }, 'resolveHeroes')]).heroes)
    ).toBeUndefined()
  })
})
