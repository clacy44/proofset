import { describe, expect, it } from 'vitest'
import { mkJob } from '../activity/testing'
import type { ProviderInfo } from '../api/types'
import { GEMINI, OPENAI, PHOTOROOM, saved } from '../settings/testing'
import {
  backdropDrawer,
  cutOutLine,
  destinationsRead,
  PHOTOROOM_WORDS,
  photoroomState,
  photoroomUsable,
  runningSeparations,
  separateLine,
  separateStartable,
  separationLine,
  separationResultOf
} from './photoroomModel'

const provider = (over: Partial<ProviderInfo>): ProviderInfo => ({
  id: 'gemini',
  available: true,
  usesReference: true,
  isPlaceholder: false,
  note: '',
  ...over
})
const gemini = provider({})
const openai = provider({ id: 'openai', usesReference: false })
const placeholder = provider({ id: 'placeholder', usesReference: false, isPlaceholder: true })

describe('where the Photoroom key stands', () => {
  it('is read from the keys the studio reports', () => {
    expect(photoroomState({ keys: [GEMINI, OPENAI, PHOTOROOM] })).toBe('notSetUp')
    expect(photoroomState({ keys: [GEMINI, OPENAI, saved(PHOTOROOM)] })).toBe('ready')
    expect(photoroomState({ keys: [GEMINI, OPENAI, { ...saved(PHOTOROOM), usable: false }] })).toBe('unusable')
    expect(photoroomState({ keys: [saved(GEMINI)] })).toBe('notSetUp')
  })

  it('is not known while the settings could not be read, and the studio is left to refuse', () => {
    expect(photoroomState(undefined)).toBe('unknown')
    expect(['ready', 'unknown', 'notSetUp', 'unusable'].map((s) => photoroomUsable(s as 'ready'))).toEqual([
      true,
      true,
      false,
      false
    ])
  })

  it('lets a photograph be sent only with a key that can be used', () => {
    expect(separateStartable('ready', false, 'known')).toBe(true)
    expect(separateStartable('ready', true, 'known')).toBe(false)
    expect(separateStartable('notSetUp', false, 'known')).toBe(false)
    expect(separateStartable('unusable', false, 'known')).toBe(false)
  })

  it('waits until the keys and the providers are read, and does not leave the studio to refuse', () => {
    expect(separateStartable('ready', false, 'reading')).toBe(false)
    expect(separateStartable('ready', false, 'failed')).toBe(false)
    expect(separateStartable('unknown', false, 'reading')).toBe(false)
    expect(separateStartable('unknown', false, 'failed')).toBe(false)
  })
})

describe('whether the places a photograph goes are read', () => {
  const answered = { data: [], error: undefined, loading: false }
  const running = { data: undefined, error: undefined, loading: true }
  const failed = { data: undefined, error: new Error('down'), loading: false }

  it('is known only when both answers are in', () => {
    expect(destinationsRead(answered, answered)).toBe('known')
  })

  it('is reading while either read runs, even when it holds an older answer', () => {
    expect(destinationsRead(running, answered)).toBe('reading')
    expect(destinationsRead(answered, running)).toBe('reading')
    expect(destinationsRead({ ...answered, loading: true }, answered)).toBe('reading')
    expect(destinationsRead({ ...failed, loading: true }, answered)).toBe('reading')
  })

  it('is failed when the last try of either read failed, also when an older answer is held', () => {
    expect(destinationsRead(failed, answered)).toBe('failed')
    expect(destinationsRead(answered, failed)).toBe('failed')
    expect(destinationsRead({ ...failed, data: [] }, answered)).toBe('failed')
  })

  it('is reading when nothing runs and an answer is still missing', () => {
    expect(destinationsRead({ data: undefined, error: undefined, loading: false }, answered)).toBe('reading')
  })
})

describe('which provider would draw the backdrop', () => {
  it('is the default picture provider when it takes a photograph', () => {
    expect(backdropDrawer([gemini, openai])).toBe('Gemini')
    expect(backdropDrawer([provider({ available: false }), gemini])).toBe('Gemini')
  })

  it('is none when the default provider takes a description only, or is the stand-in, or there is none', () => {
    expect(backdropDrawer([provider({ available: false }), openai])).toBeUndefined()
    expect(backdropDrawer([placeholder])).toBeUndefined()
    expect(backdropDrawer([])).toBeUndefined()
    expect(backdropDrawer(undefined)).toBeUndefined()
  })
})

describe('the line that says where the photograph goes', () => {
  const first =
    'Proofset first tries to cut the product out itself. Only if it cannot is this photograph sent to Photoroom'

  it('says the studio goes first, then Photoroom, then the provider that draws the backdrop', () => {
    expect(separateLine('ready', 'Gemini', false, 'known')).toBe(
      first + ', and then to Gemini to draw the backdrop without the product.'
    )
  })

  it('says the backdrop is a plain color because the brief is not complete, whatever provider is set up', () => {
    expect(separateLine('ready', 'Gemini', false, 'known', 2)).toBe(
      first + '; the backdrop is then a plain color, because the creative brief is not complete yet.'
    )
    expect(separateLine('ready', 'Gemini', false, 'known', 0)).toBe(
      first + ', and then to Gemini to draw the backdrop without the product.'
    )
    expect(separateLine('ready', undefined, false, 'known', 2)).toBe(first + '; the backdrop is then a plain color.')
  })

  it('says the backdrop is a plain color when no provider takes a photograph', () => {
    expect(separateLine('ready', undefined, false, 'known')).toBe(first + '; the backdrop is then a plain color.')
  })

  it('says plainly that the keys are not read yet, or could not be read, instead of guessing the backdrop', () => {
    expect(separateLine('unknown', undefined, false, 'reading')).toBe(
      'Proofset has not read your keys yet, so it cannot say where this photograph would go.'
    )
    expect(separateLine('ready', undefined, false, 'reading')).toBe(PHOTOROOM_WORDS.keysNotRead)
    expect(separateLine('unknown', undefined, false, 'failed')).toBe(
      'Proofset could not read your keys, so it cannot say where this photograph would go.'
    )
    expect(separateLine('ready', 'Gemini', false, 'failed')).toBe(PHOTOROOM_WORDS.keysNotReadable)
  })

  it('keeps the sentences of a key that is not usable and of a stand-in ahead of the read', () => {
    expect(separateLine('notSetUp', undefined, false, 'reading')).toBe(PHOTOROOM_WORDS.notSetUp)
    expect(separateLine('unusable', undefined, false, 'failed')).toBe(PHOTOROOM_WORDS.unusable)
    expect(separateLine('ready', undefined, true, 'reading')).toBe(PHOTOROOM_WORDS.standIn)
  })

  it('says why the button is off', () => {
    expect(separateLine('notSetUp', 'Gemini', false, 'known')).toBe('Not set up: add a Photoroom key in Settings.')
    expect(separateLine('unusable', 'Gemini', false, 'known')).toBe(
      'Not available: the saved Photoroom key cannot be used. Replace it in Settings.'
    )
    expect(separateLine('ready', 'Gemini', true, 'known')).toBe('A stand-in is not sent to Photoroom.')
  })

  it('puts the key before the stand-in, as the studio does', () => {
    expect(separateLine('notSetUp', undefined, true, 'known')).toBe(PHOTOROOM_WORDS.notSetUp)
  })

  it('says beside a refusal that only the click sends the photograph', () => {
    expect(cutOutLine('ready')).toBe(
      'Only this click sends the photograph to Photoroom, which removes its background and uses one image of the Photoroom account.'
    )
    expect(cutOutLine('unknown')).toBe(cutOutLine('ready'))
    expect(cutOutLine('notSetUp')).toBe('Not set up: add a Photoroom key in Settings.')
    expect(cutOutLine('unusable')).toBe(
      'Not available: the saved Photoroom key cannot be used. Replace it in Settings.'
    )
  })

  it('names the two buttons', () => {
    expect(PHOTOROOM_WORDS.separate).toBe('Separate with Photoroom')
    expect(PHOTOROOM_WORDS.cutOut).toBe('Cut out with Photoroom')
  })
})

describe('what a finished separation says', () => {
  const made = { productAssetId: 'ast_p', backdropAssetId: 'ast_b' }

  it('says the studio cut it out itself and sent nothing, then where the backdrop came from', () => {
    expect(separationLine({ ...made, cutBy: 'studio', backdrop: 'photo' })).toBe(
      "Proofset cut it out itself; nothing was sent to Photoroom. The backdrop is the photograph's own ground."
    )
  })

  it('says Photoroom cut it out, and who drew the backdrop', () => {
    expect(separationLine({ ...made, cutBy: 'photoroom', backdrop: 'generated', backdropBy: 'gemini' })).toBe(
      'Cut out by Photoroom. Gemini drew the backdrop.'
    )
    expect(separationLine({ ...made, cutBy: 'photoroom', backdrop: 'generated', backdropBy: 'openai' })).toBe(
      'Cut out by Photoroom. OpenAI drew the backdrop.'
    )
  })

  it('says the backdrop is a plain color', () => {
    expect(separationLine({ ...made, cutBy: 'photoroom', backdrop: 'plain' })).toBe(
      'Cut out by Photoroom. The backdrop is a plain color for now.'
    )
  })

  it('reads a result the job reports, and nothing else', () => {
    const result = { ...made, cutBy: 'photoroom', backdrop: 'generated', backdropBy: 'gemini' }
    expect(separationResultOf(result)).toEqual(result)
    expect(separationResultOf({ ...made, cutBy: 'studio', backdrop: 'plain' })).toEqual({
      ...made,
      cutBy: 'studio',
      backdrop: 'plain'
    })
    expect(separationResultOf(undefined)).toBeUndefined()
    expect(separationResultOf({ ...made, cutBy: 'somebody', backdrop: 'plain' })).toBeUndefined()
    expect(separationResultOf({ ...made, cutBy: 'studio', backdrop: 'painted' })).toBeUndefined()
    expect(separationResultOf({ cutBy: 'studio', backdrop: 'plain' })).toBeUndefined()
  })
})

describe('the separations that run', () => {
  const job = (id: string, over: object) => mkJob({ id, kind: 'separate', request: { productId: 'p1' }, ...over })

  it('are the separation jobs not yet ended, with their products', () => {
    const jobs = [
      job('s1', { status: 'running' }),
      job('s2', { status: 'queued', request: { productId: 'p2' } }),
      job('s3', { status: 'succeeded' }),
      job('s4', { status: 'failed' }),
      mkJob({ id: 'g1', kind: 'generateHero', status: 'running', request: { productId: 'p3' } }),
      job('s5', { status: 'running', request: {} })
    ]
    expect(runningSeparations(jobs)).toEqual([
      { productId: 'p1', jobId: 's1' },
      { productId: 'p2', jobId: 's2' }
    ])
    expect(runningSeparations(undefined)).toEqual([])
  })
})
