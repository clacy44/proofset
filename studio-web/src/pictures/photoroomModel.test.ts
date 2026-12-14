import { describe, expect, it } from 'vitest'
import { mkJob } from '../activity/testing'
import type { Asset, JsonObject, Provenance, ProviderInfo } from '../api/types'
import { GEMINI, OPENAI, PHOTOROOM, saved } from '../settings/testing'
import {
  backdropDrawer,
  cutOutAgainOffered,
  cutOutAgainLine,
  cutOutAgainStartable,
  cutOutLine,
  destinationsRead,
  PHOTOROOM_WORDS,
  photoroomState,
  photoroomUsable,
  runningSeparations,
  separateLine,
  separateStartable,
  separationLine,
  separationResultOf,
  separationTitles,
  studioCutOf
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

describe('the line under Cut out again with Photoroom', () => {
  const sends = 'Sends this photograph from this computer to Photoroom and uses one image of the Photoroom account.'
  const replaced = "Proofset's cut-out and backdrop are replaced"
  const kept = 'The old cut-out and backdrop stay in the library'
  const creatives = ', and the creatives are made again and need review again.'

  it('says what is sent, who draws the new backdrop, and what stays, in three sentences', () => {
    expect(cutOutAgainLine('ready', 'Gemini', 'known')).toBe(
      [
        sends,
        replaced + ', and the photograph goes on to Gemini to draw the backdrop without the product.',
        kept + creatives
      ].join(' ')
    )
  })

  it('says the backdrop is a plain color when the brief is not complete, whatever provider is set up', () => {
    expect(cutOutAgainLine('ready', 'Gemini', 'known', 2)).toBe(
      [
        sends,
        replaced + '; the backdrop is then a plain color, because the creative brief is not complete yet.',
        kept + '.'
      ].join(' ')
    )
  })

  it('says the backdrop is a plain color when no provider takes a photograph', () => {
    expect(cutOutAgainLine('ready', undefined, 'known')).toBe(
      [sends, replaced + '; the backdrop is then a plain color.', kept + creatives].join(' ')
    )
  })

  it('has nothing to say when no key is saved, and keeps the usual words for the other states', () => {
    expect(cutOutAgainLine('notSetUp', 'Gemini', 'known')).toBeUndefined()
    expect(cutOutAgainLine('notSetUp', undefined, 'reading')).toBeUndefined()
    expect(cutOutAgainLine('unusable', 'Gemini', 'known')).toBe(PHOTOROOM_WORDS.unusable)
    expect(cutOutAgainLine('unusable', undefined, 'failed')).toBe(PHOTOROOM_WORDS.unusable)
    expect(cutOutAgainLine('ready', 'Gemini', 'reading')).toBe(PHOTOROOM_WORDS.keysNotRead)
    expect(cutOutAgainLine('ready', undefined, 'failed')).toBe(PHOTOROOM_WORDS.keysNotReadable)
  })

  it('can be pressed only with a usable key and every place the photograph goes read', () => {
    expect(cutOutAgainStartable('ready', 'known')).toBe(true)
    expect(cutOutAgainStartable('ready', 'reading')).toBe(false)
    expect(cutOutAgainStartable('ready', 'failed')).toBe(false)
    expect(cutOutAgainStartable('unknown', 'known')).toBe(false)
    expect(cutOutAgainStartable('unusable', 'known')).toBe(false)
    expect(cutOutAgainStartable('notSetUp', 'known')).toBe(false)
  })

  it('names the button and the titles of its job', () => {
    expect(PHOTOROOM_WORDS.cutOutAgain).toBe('Cut out again with Photoroom')
    expect(PHOTOROOM_WORDS.cutOutAgainPrefix + 'Pancake mix').toBe('Cutting out again Pancake mix')
    expect(PHOTOROOM_WORDS.cutOutAgainDone).toBe('Cut out again with Photoroom')
    expect(PHOTOROOM_WORDS.notCutAgain).toBe('Not cut out again')
  })
})

describe('whether a product picture is the studio cut-out of the photograph', () => {
  const stamp = '2026-01-01T00:00:00Z'
  const made = (id: string, over: Partial<Asset>): Asset =>
    ({
      id,
      name: id,
      kind: 'cutout',
      cutout: { canvasWidth: 10, canvasHeight: 10, x: 0, y: 0, ground: '#336699', pieces: 1 },
      provenance: { origin: 'derived', derivedFrom: [], placeholder: false, createdAt: stamp },
      ...over
    }) as Asset
  const uploaded = made('ast_photo', {
    kind: 'hero',
    cutout: undefined,
    provenance: { origin: 'uploaded', derivedFrom: [], placeholder: false, createdAt: stamp }
  })
  const drawn = made('ast_drawn', {
    kind: 'hero',
    cutout: undefined,
    provenance: {
      origin: 'generated',
      derivedFrom: ['ast_ref'],
      prompt: 'A bottle.',
      provider: 'gemini',
      placeholder: false,
      createdAt: stamp
    }
  })

  it('is true for the studio cut-out of an uploaded photograph', () => {
    const cut = made('ast_cut', {
      provenance: { origin: 'derived', derivedFrom: ['ast_photo'], placeholder: false, createdAt: stamp }
    })
    expect(studioCutOf(cut, uploaded)).toBe(true)
  })

  it('is true for the studio cut-out of a generated photograph, which keeps its provenance', () => {
    const cut = made('ast_cut', { provenance: { ...drawn.provenance, note: 'Background removed.' } })
    expect(studioCutOf(cut, drawn)).toBe(true)
  })

  it('is false for a cut-out of Photoroom, which took no ground off', () => {
    const noGround = { canvasWidth: 10, canvasHeight: 10, x: 0, y: 0, pieces: 1 }
    const photoroom: Provenance = {
      origin: 'derived',
      derivedFrom: ['ast_photo'],
      provider: 'photoroom',
      placeholder: false,
      createdAt: stamp
    }
    expect(studioCutOf(made('ast_cut', { provenance: photoroom, cutout: noGround }), uploaded)).toBe(false)
    expect(studioCutOf(made('ast_cut', { provenance: drawn.provenance, cutout: noGround }), drawn)).toBe(false)
  })

  it('is false for a picture that is no cut-out, a cut of another photograph, a cut of a cut-out, or when something is not loaded', () => {
    const cut = made('ast_cut', {
      provenance: { origin: 'derived', derivedFrom: ['ast_photo'], placeholder: false, createdAt: stamp }
    })
    const aloneOfDrawn = made('ast_alone', { kind: 'hero', provenance: drawn.provenance })
    expect(studioCutOf(aloneOfDrawn, drawn)).toBe(false)
    expect(studioCutOf(cut, made('ast_other', { kind: 'hero', provenance: uploaded.provenance }))).toBe(false)
    const largest = made('ast_largest', {
      provenance: { origin: 'derived', derivedFrom: ['ast_cut'], placeholder: false, createdAt: stamp }
    })
    expect(studioCutOf(largest, uploaded)).toBe(false)
    expect(studioCutOf(undefined, uploaded)).toBe(false)
    expect(studioCutOf(cut, undefined)).toBe(false)
  })
})

describe('what a separation that used a kept cut-out says', () => {
  const made = { productAssetId: 'ast_p', backdropAssetId: 'ast_b' }

  it('reads reused from the result only when it is true', () => {
    const result = { ...made, cutBy: 'photoroom', backdrop: 'plain' }
    expect(separationResultOf({ ...result, reused: true })).toEqual({ ...result, reused: true })
    expect(separationResultOf({ ...result, reused: false })).toEqual(result)
    expect(separationResultOf({ ...result, reused: 'yes' })).toEqual(result)
  })

  it('says nothing was sent to Photoroom and no Photoroom image was used', () => {
    expect(separationLine({ ...made, cutBy: 'photoroom', backdrop: 'plain', reused: true })).toBe(
      "Photoroom's earlier cut-out of this photograph is used, so nothing was sent to Photoroom and no Photoroom image was used. The backdrop is a plain color for now."
    )
  })

  it('still says who drew the backdrop, because that provider was sent the photograph', () => {
    const line = separationLine({
      ...made,
      cutBy: 'photoroom',
      backdrop: 'generated',
      backdropBy: 'gemini',
      reused: true
    })
    expect(line).toBe(
      "Photoroom's earlier cut-out of this photograph is used, so nothing was sent to Photoroom and no Photoroom image was used. Gemini drew the backdrop."
    )
  })
})

describe('whether Cut out again with Photoroom is offered', () => {
  const stamp = '2026-01-01T00:00:00Z'
  const asset = (id: string, over: Partial<Asset>): Asset =>
    ({
      id,
      name: id,
      kind: 'hero',
      provenance: { origin: 'uploaded', derivedFrom: [], placeholder: false, createdAt: stamp },
      ...over
    }) as Asset
  const photo = asset('ast_photo', {})
  const cut = asset('ast_cut', {
    kind: 'cutout',
    cutout: { canvasWidth: 10, canvasHeight: 10, x: 0, y: 0, ground: '#336699', pieces: 1 },
    provenance: { origin: 'derived', derivedFrom: ['ast_photo'], placeholder: false, createdAt: stamp }
  })
  const both = { heroAssetId: 'ast_photo', productAssetId: 'ast_cut', backdropAssetId: 'ast_plate' }

  it('is offered for the studio cut-out of an uploaded photograph with both pictures set', () => {
    expect(cutOutAgainOffered(both, cut, photo)).toBe(true)
  })

  it('is not offered while the product has no backdrop, or no product picture', () => {
    expect(cutOutAgainOffered({ ...both, backdropAssetId: undefined }, cut, photo)).toBe(false)
    expect(cutOutAgainOffered({ ...both, productAssetId: undefined }, cut, photo)).toBe(false)
    expect(cutOutAgainOffered(undefined, cut, photo)).toBe(false)
  })

  it('is not offered for a generated photograph, even when its cut-out looks like the studio cut', () => {
    const drawn = asset('ast_drawn', {
      provenance: { origin: 'generated', derivedFrom: [], prompt: 'A bottle.', placeholder: false, createdAt: stamp }
    })
    const ofDrawn = { ...cut, provenance: { ...drawn.provenance, note: 'Background removed.' } }
    expect(studioCutOf(ofDrawn, drawn)).toBe(true)
    expect(cutOutAgainOffered({ ...both, heroAssetId: 'ast_drawn' }, ofDrawn, drawn)).toBe(false)
  })

  it('is not offered for a stand-in, for a picture that is not loaded, or for another picture than the studio cut', () => {
    const standIn = asset('ast_photo', { provenance: { ...photo.provenance, placeholder: true } })
    expect(cutOutAgainOffered(both, cut, standIn)).toBe(false)
    expect(cutOutAgainOffered(both, undefined, photo)).toBe(false)
    expect(cutOutAgainOffered(both, cut, undefined)).toBe(false)
    expect(cutOutAgainOffered(both, { ...cut, cutout: undefined }, photo)).toBe(false)
  })
})

describe('the separations that run say which of them cut a product out again', () => {
  it('carries the flag of the job, and nothing for any other job', () => {
    const job = (id: string, request: JsonObject) => mkJob({ id, kind: 'separate', status: 'running', request })
    expect(runningSeparations([job('j1', { productId: 'p1', again: true }), job('j2', { productId: 'p2' })])).toEqual([
      { productId: 'p1', jobId: 'j1', again: true },
      { productId: 'p2', jobId: 'j2' }
    ])
  })
})

describe('the titles of a separation card', () => {
  it('follow the job: a cut-out again has its own, any other job the usual ones', () => {
    expect(separationTitles(true, 'Pancake mix')).toEqual({
      title: 'Cutting out again Pancake mix',
      endedTitle: 'Cut out again with Photoroom'
    })
    expect(separationTitles(false, 'Pancake mix')).toEqual({ title: 'Separating Pancake mix', endedTitle: 'Separated' })
    expect(separationTitles(undefined, 'Pancake mix')).toEqual(separationTitles(false, 'Pancake mix'))
  })
})
