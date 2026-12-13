import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/http'
import { startOutcome, type StartDelivery } from './deliveryFlow'

const refuse =
  (
    status: number,
    code: 'confirm_needed' | 'delivery_record_unreadable' | 'delivery_running' | 'busy',
    message: string
  ): StartDelivery =>
  async () =>
    Promise.reject(new ApiError({ status, code, message }))

describe('what an answer of a start asks of the screen', () => {
  it('a 202 starts: the job is followed, nothing is asked', async () => {
    const calls: [string, string, boolean][] = []
    const start: StartDelivery = async (c, e, confirmed) => {
      calls.push([c, e, confirmed])
      return { jobId: 'job_1' }
    }
    expect(await startOutcome(start, 'c1', 'exp_1', false)).toEqual({ kind: 'started' })
    expect(await startOutcome(start, 'c1', 'exp_1', true)).toEqual({ kind: 'started' })
    // the flag goes only as it was given: a plain Deliver is never sent as confirmed
    expect(calls.map((c) => c[2])).toEqual([false, true])
  })

  it('confirm_needed asks the sheet with the studio\u2019s sentence', async () => {
    const sentence = '2 creatives may already be in the scenario. Choose Retry to send them again.'
    expect(await startOutcome(refuse(409, 'confirm_needed', sentence), 'c1', 'exp_1', false)).toEqual({
      kind: 'ask',
      sentence
    })
  })

  it('an unreadable record is a notice with the studio\u2019s sentence', async () => {
    const sentence = 'The record cannot be read, so nothing was sent.'
    expect(await startOutcome(refuse(409, 'delivery_record_unreadable', sentence), 'c1', 'exp_1', true)).toEqual({
      kind: 'unreadable',
      sentence
    })
  })

  it('every other refusal is the studio\u2019s sentence for a toast, and the studio not reached says so', async () => {
    expect(await startOutcome(refuse(409, 'delivery_running', 'It runs.'), 'c1', 'exp_1', false)).toEqual({
      kind: 'refused',
      sentence: 'It runs.'
    })
    expect(await startOutcome(refuse(429, 'busy', 'Busy.'), 'c1', 'exp_1', false)).toEqual({
      kind: 'refused',
      sentence: 'Busy.'
    })
    const down: StartDelivery = async () => Promise.reject(new Error('The studio server could not be reached.'))
    expect(await startOutcome(down, 'c1', 'exp_1', false)).toEqual({
      kind: 'refused',
      sentence: 'The studio server could not be reached.'
    })
  })
})
