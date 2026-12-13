import { describe, expect, it } from 'vitest'
import type { CreativeDelivery, DeliveryState, DeliveryView } from '../api/delivery'
import { deliveryNote, lineOf, retryQuestion, runningTitle } from './deliveryModel'

const HOST = 'hook.example.test'

const done = (key: string, host = HOST): CreativeDelivery => ({ key, state: 'delivered', host, receipt: 'r-' + key })
const held = (key: string): CreativeDelivery => ({ key, state: 'held', reason: 'Not approved when it was exported.' })
const other = (key: string, state: DeliveryState, reason?: string): CreativeDelivery => ({ key, state, reason })

const view = (creatives: CreativeDelivery[], over: Partial<DeliveryView> = {}): DeliveryView => ({
  configured: true,
  host: HOST,
  creatives,
  summary: 'waiting',
  ...over
})

const four = ['a', 'b', 'c', 'd']

describe('the note above Export', () => {
  it('names the host while a webhook is set, and says nothing otherwise', () => {
    expect(deliveryNote({ configured: true, host: HOST }, 3)).toBe(
      'Approved creatives in this export will be delivered to ' + HOST + '.'
    )
    expect(deliveryNote({ configured: false, host: undefined }, 3)).toBeUndefined()
    expect(deliveryNote({ configured: true, host: undefined }, 3)).toBeUndefined()
    expect(deliveryNote(undefined, 3)).toBeUndefined()
  })

  it('says nothing when the campaign has no approved creative: an export of All then delivers nothing', () => {
    expect(deliveryNote({ configured: true, host: HOST }, 0)).toBeUndefined()
    expect(deliveryNote({ configured: true, host: HOST }, 1)).toContain(HOST)
  })
})

describe('a delivery that runs', () => {
  it('is its card and nothing else, titled with the host', () => {
    const line = lineOf(
      view(
        four.map((k) => other(k, 'sending')),
        { jobId: 'job_1' }
      )
    )
    expect(line.runningJobId).toBe('job_1')
    expect([line.headline, line.problems, line.held, line.action]).toEqual([undefined, [], undefined, undefined])
    expect(runningTitle(HOST)).toBe('Delivering to ' + HOST)
    expect(runningTitle(undefined)).toBe('Delivering')
  })
})

describe('a delivery that is done', () => {
  const all = view(
    four.map((k) => done(k)),
    { summary: 'delivered' }
  )

  it('says where it went, how many creatives and the summary, with each receipt listed', () => {
    const line = lineOf(all)
    expect(line.headline).toEqual({ tone: 'ok', text: 'Delivered to ' + HOST + ': 4 creatives and the summary.' })
    expect([line.action, line.question, line.off, line.problems]).toEqual([undefined, undefined, false, []])
    expect(line.receipts).toEqual(four.map((k) => ({ key: k, receipt: 'r-' + k })))
  })

  it('says "1 creative" for one, and names the host the creatives went to, not the webhook set now', () => {
    expect(lineOf(view([done('a', 'old.example.test')], { summary: 'delivered', host: HOST })).headline?.text).toBe(
      'Delivered to old.example.test: 1 creative and the summary.'
    )
  })

  it('with the webhook now off: the same states, no button, and says delivery is off', () => {
    const line = lineOf({ ...all, configured: false, host: undefined })
    expect(line.headline?.text).toBe('Delivered to ' + HOST + ': 4 creatives and the summary.')
    expect([line.action, line.off]).toEqual([undefined, true])
  })

  it('counts only the creatives that were not held, and says the held ones in the studio\u2019s words', () => {
    const line = lineOf(view([done('a'), done('b'), held('c'), held('d')], { summary: 'delivered' }))
    expect(line.headline?.text).toBe('Delivered to ' + HOST + ': 2 creatives and the summary.')
    expect(line.held).toBe('2 held back: not approved, blocked by the review, or approval removed.')
  })
})

describe('a delivery that is part way', () => {
  it('says how many were delivered, one line per creative that failed or is not confirmed with its reason, and offers Retry', () => {
    const line = lineOf(
      view([
        done('a'),
        done('b'),
        other('c', 'notConfirmed', 'Not confirmed: no answer within 200 seconds.'),
        other('d', 'failed', 'Not delivered: the webhook answered HTTP 404.')
      ])
    )
    expect(line.headline).toEqual({ tone: 'warn', text: '2 of 4 delivered to ' + HOST + '.' })
    expect(line.problems).toEqual([
      { key: 'c', state: 'notConfirmed', reason: 'Not confirmed: no answer within 200 seconds.' },
      { key: 'd', state: 'failed', reason: 'Not delivered: the webhook answered HTTP 404.' }
    ])
    expect(line.action).toBe('retry')
  })

  it('asks before Retry whenever anything is not confirmed, the summary included, and says what may be in the scenario', () => {
    const failed = lineOf(view([done('a'), other('b', 'failed', 'Not delivered: the webhook answered HTTP 404.')]))
    expect([failed.action, failed.question]).toEqual(['retry', undefined])
    const two = lineOf(view([done('a'), other('b', 'notConfirmed', 'r'), other('c', 'notConfirmed', 'r')]))
    expect(two.question).toBe('2 creatives may already be in the scenario. Retry sends them again.')
    expect(retryQuestion(1)).toBe('1 creative may already be in the scenario. Retry sends it again.')
    expect(retryQuestion(0)).toBeUndefined()
    // the summary alone, and the summary with creatives: a second summary writes a second row at the receiver
    const summary = lineOf(view([done('a'), done('b')], { summary: 'notConfirmed' }))
    expect([summary.action, summary.question]).toEqual([
      'retry',
      'The summary may already be in the scenario. Retry sends it again.'
    ])
    expect(retryQuestion(0, true)).toBe('The summary may already be in the scenario. Retry sends it again.')
    expect(retryQuestion(1, true)).toBe(
      '1 creative and the summary may already be in the scenario. Retry sends them again.'
    )
    expect(retryQuestion(2, true)).toBe(
      '2 creatives and the summary may already be in the scenario. Retry sends them again.'
    )
    // a summary that failed or waits was not filed: no question
    expect(lineOf(view([done('a')], { summary: 'failed' })).question).toBeUndefined()
  })

  it('shows a state it does not know as a failed creative, with its reason, and offers Retry; the summary the same', () => {
    const odd = { key: 'c', state: 'archived' as never, reason: 'The studio says something new.' }
    const line = lineOf(view([done('a'), odd]))
    expect(line.headline?.text).toBe('1 of 2 delivered to ' + HOST + '.')
    expect(line.problems).toEqual([{ key: 'c', state: 'failed', reason: 'The studio says something new.' }])
    expect([line.action, line.question]).toEqual(['retry', undefined])
    const noReason = lineOf(view([done('a'), { key: 'c', state: 'archived' as never }]))
    expect(noReason.problems).toEqual([{ key: 'c', state: 'failed', reason: '' }])
    const summary = lineOf(view([done('a')], { summary: 'archived' as never }))
    expect(summary.summaryProblem).toBe('The summary was not delivered.')
    expect(summary.headline?.tone).toBe('warn')
    // an export of nothing but unknown states is not "never delivered"
    expect(lineOf(view([odd])).problems).toHaveLength(1)
  })

  it('counts a creative that was never reached as not delivered, with no line of its own', () => {
    const line = lineOf(view([done('a'), other('b', 'waiting')]))
    expect(line.headline?.text).toBe('1 of 2 delivered to ' + HOST + '.')
    expect(line.problems).toEqual([])
    expect(line.action).toBe('retry')
  })

  it('says the summary did not go when every creative did', () => {
    const base = view([done('a'), done('b')])
    expect(lineOf({ ...base, summary: 'failed' }).summaryProblem).toBe('The summary was not delivered.')
    expect(lineOf({ ...base, summary: 'notConfirmed' }).summaryProblem).toBe('The summary was not confirmed.')
    expect(lineOf({ ...base, summary: 'waiting' }).summaryProblem).toBe('The summary was not sent.')
    expect(lineOf({ ...base, summary: 'waiting' }).headline?.text).toBe('2 of 2 delivered to ' + HOST + '.')
    // a summary that is waiting while a creative is not delivered is not a problem of its own
    expect(lineOf(view([done('a'), other('b', 'failed', 'r')])).summaryProblem).toBeUndefined()
  })

  it('with the webhook now off: the states, no button, and says delivery is off', () => {
    const line = lineOf(view([done('a'), other('b', 'failed', 'r')], { configured: false, host: undefined }))
    expect([line.headline?.text, line.action, line.question, line.off]).toEqual([
      '1 of 2 delivered to ' + HOST + '.',
      undefined,
      undefined,
      true
    ])
  })

  it('names no host when none was recorded and none is set', () => {
    const line = lineOf(view([other('a', 'failed', 'r')], { host: undefined }))
    expect(line.headline?.text).toBe('0 of 1 delivered.')
  })
})

describe('an export nothing was delivered for', () => {
  it('with a webhook set: "Not delivered." and Deliver, no question', () => {
    const line = lineOf(view(four.map((k) => other(k, 'waiting'))))
    expect(line.headline).toEqual({ tone: 'quiet', text: 'Not delivered.' })
    expect([line.action, line.question]).toEqual(['deliver', undefined])
  })

  it('with no webhook: nothing at all', () => {
    const line = lineOf(
      view(
        four.map((k) => other(k, 'waiting')),
        { configured: false, host: undefined }
      )
    )
    expect([line.headline, line.held, line.action, line.off]).toEqual([undefined, undefined, undefined, false])
  })
})

describe('an export with nothing to deliver', () => {
  it('says only how many were held back, with no button', () => {
    const line = lineOf(view(four.map(held)))
    expect(line.held).toBe('4 held back: not approved, blocked by the review, or approval removed.')
    expect([line.headline, line.action]).toEqual([undefined, undefined])
  })

  it('says nothing for an export with no creatives', () => {
    const line = lineOf(view([]))
    expect([line.headline, line.held, line.action]).toEqual([undefined, undefined, undefined])
  })
})
