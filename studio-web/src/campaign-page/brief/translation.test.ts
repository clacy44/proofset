import { describe, expect, it } from 'vitest'
import type { Campaign, ProviderInfo, TranslateResponse } from '../../api/types'
import type { Writer } from '../../design/designModel'
import { draftFromCampaign, emptyDraft, toCampaign, toCreateRequest, withHeadline, type BriefDraft } from './brief'
import {
  applyWritten,
  snapshotOf,
  confirmed,
  edited,
  fieldsAsked,
  isMarked,
  markedFields,
  problemLine,
  secondsOf,
  sourceWords,
  translateAvailability,
  translateRequest,
  usageLine,
  wordsOf,
  wordsToReplace,
  wroteSentence
} from './translation'

const gemini = (over: Partial<ProviderInfo> = {}): ProviderInfo => ({
  id: 'gemini',
  available: true,
  usesReference: true,
  isPlaceholder: false,
  note: 'Ready.',
  layoutModel: 'gemini-4-hydrogen',
  ...over
})
const ready: Writer = { providers: [gemini()], failed: false }

function draft(over: Partial<BriefDraft> = {}): BriefDraft {
  const d = emptyDraft('migasol', 'arch', ['social-square'])
  return {
    ...d,
    region: 'Mexico',
    locale: 'es-MX',
    audience: 'Adults who like a quick breakfast',
    message: 'Make mornings golden',
    products: [
      { key: 'p1', id: 'cake', name: 'Classic Pancake Mix', description: 'A mix.', idLocked: true },
      { key: 'p2', id: 'syrup', name: ' ', description: 'Syrup.', idLocked: true }
    ],
    copy: {
      en: {
        eyebrow: '',
        subheadline: 'Breakfast, ready in minutes.',
        cta: 'Find a store',
        legal: '',
        badge: ['New', ' ', 'In stores now'],
        legalRequired: false
      }
    },
    ...over
  }
}

const answer = (fields: TranslateResponse['fields'], over: Partial<TranslateResponse> = {}): TranslateResponse => ({
  locale: 'es-MX',
  provider: 'gemini',
  model: 'gemini-4-hydrogen',
  elapsedMs: 3200,
  fields,
  ...over
})

describe('what is asked', () => {
  it("reads the English words as the form holds them: the headline is the brief's message, blank badge lines are left out", () => {
    expect(sourceWords(draft())).toEqual({
      headline: 'Make mornings golden',
      eyebrow: '',
      subheadline: 'Breakfast, ready in minutes.',
      cta: 'Find a store',
      legal: '',
      badge: ['New', 'In stores now']
    })
  })

  it('asks only for the fields that hold words, in the order the form shows them', () => {
    expect(fieldsAsked(draft())).toEqual(['headline', 'subheadline', 'cta', 'badge'])
    expect(fieldsAsked(draft({ message: '  ', copy: {} }))).toEqual([])
  })

  it('sends the brand kit, the language, the market, the audience, the named products and the words', () => {
    const body = translateRequest(draft(), 'es-MX')
    expect(body).toMatchObject({
      brandId: 'migasol',
      targetLocale: 'es-MX',
      region: 'Mexico',
      audience: 'Adults who like a quick breakfast',
      productNames: ['Classic Pancake Mix']
    })
    expect(body.source.headline).toBe('Make mornings golden')
  })

  it('knows which fields writing again would replace', () => {
    const d = draft({
      translations: { 'es-MX': 'Dora tus mañanas' },
      copy: {
        ...draft().copy,
        'es-MX': { eyebrow: 'Nuevo', subheadline: '', cta: ' ', legal: '', badge: [], legalRequired: false }
      }
    })
    expect(wordsToReplace(d, 'es-MX')).toEqual(['headline'])
    expect(wordsToReplace(draft(), 'es-MX')).toEqual([])
    expect(wordsOf(d, 'es-MX', 'headline')).toBe('Dora tus mañanas')
  })
})

describe('whether Gemini can be asked', () => {
  it('is ready with a key, a brand kit and English words, and names the layout model', () => {
    expect(translateAvailability({ writer: ready, draft: draft(), locale: 'es-MX' })).toEqual({
      ready: true,
      model: 'gemini-4-hydrogen'
    })
  })

  it('says "Needs a Gemini key" with the studio\'s own note, as the layout maker does, and the key comes before every other reason', () => {
    const note = 'Not available: set GEMINI_API_KEY in the .env file and restart the studio.'
    const keyless: Writer = { providers: [gemini({ available: false, note, layoutModel: undefined })], failed: false }
    expect(translateAvailability({ writer: keyless, draft: draft(), locale: 'es-MX' })).toEqual({
      ready: false,
      reason: 'Needs a Gemini key',
      note
    })
    expect(
      translateAvailability({ writer: keyless, draft: draft({ brandId: '', message: '' }), locale: 'es-MX' })
    ).toMatchObject({ reason: 'Needs a Gemini key' })
    expect(
      translateAvailability({ writer: { providers: [], failed: false }, draft: draft(), locale: 'es-MX' })
    ).toMatchObject({ ready: false, reason: 'Needs a Gemini key' })
  })

  it('says nothing while the providers are being read, and lets the studio say no when they could not be read', () => {
    expect(
      translateAvailability({ writer: { providers: undefined, failed: false }, draft: draft(), locale: 'es-MX' })
    ).toEqual({ ready: false, reason: '' })
    expect(
      translateAvailability({ writer: { providers: undefined, failed: true }, draft: draft(), locale: 'es-MX' })
    ).toEqual({ ready: true, model: undefined })
  })

  it('offers nothing for English or an English variant: the studio writes the other languages from English, and refuses it', () => {
    expect(translateAvailability({ writer: ready, draft: draft(), locale: 'en-GB' })).toEqual({
      ready: false,
      reason: ''
    })
    expect(translateAvailability({ writer: ready, draft: draft(), locale: 'en' })).toEqual({ ready: false, reason: '' })
  })

  it('asks for a brand kit and for English words before anything is sent', () => {
    expect(translateAvailability({ writer: ready, draft: draft({ brandId: '' }), locale: 'es-MX' })).toEqual({
      ready: false,
      reason: 'Choose a brand kit first'
    })
    expect(translateAvailability({ writer: ready, draft: draft({ message: '', copy: {} }), locale: 'es-MX' })).toEqual({
      ready: false,
      reason: 'Write the English words first'
    })
  })
})

describe('what the answer does to the form', () => {
  const full = answer({
    headline: { lines: ['Dale un toque dorado a tus mañanas'] },
    subheadline: { lines: [], problem: 'It had 81 characters, and the limit is 80.' },
    cta: { lines: ['Busca tu tienda'] },
    badge: { lines: ['Nuevo', 'Ya en tiendas'] }
  })

  it('fills the language with the lines that passed, marks them, and leaves empty with its reason what failed', () => {
    const applied = applyWritten(draft(), 'es-MX', full)
    expect(applied.draft.translations['es-MX']).toBe('Dale un toque dorado a tus mañanas')
    expect(applied.draft.copy['es-MX']).toMatchObject({
      subheadline: '',
      cta: 'Busca tu tienda',
      badge: ['Nuevo', 'Ya en tiendas'],
      eyebrow: '',
      legal: '',
      machineTranslated: ['headline', 'cta', 'badge']
    })
    expect(applied.problems).toEqual({ subheadline: 'It had 81 characters, and the limit is 80.' })
    expect(applied.lines).toBe(4)
    expect(markedFields(applied.draft, 'es-MX')).toEqual(['headline', 'cta', 'badge'])
  })

  it('does not touch the base language, a field that was not asked for, or the draft it was given', () => {
    const before = draft({
      copy: {
        ...draft().copy,
        'es-MX': { eyebrow: 'Nuevo en México', subheadline: '', cta: '', legal: '', badge: [], legalRequired: true }
      }
    })
    const frozen = JSON.stringify(before)
    const applied = applyWritten(before, 'es-MX', answer({ headline: { lines: ['Hola'] } }))
    expect(JSON.stringify(before)).toBe(frozen)
    expect(applied.draft.copy['es-MX']).toMatchObject({
      eyebrow: 'Nuevo en México',
      legalRequired: true,
      machineTranslated: ['headline']
    })
    expect(applied.draft.copy.en).toEqual(before.copy.en)
    expect(applyWritten(before, 'en', full)).toEqual({ draft: before, problems: {}, lines: 0 })
  })

  it('replaces what is there, so a failed field is left empty and its old mark goes', () => {
    const first = applyWritten(draft(), 'es-MX', full).draft
    const again = applyWritten(
      first,
      'es-MX',
      answer({ headline: { lines: [], problem: 'It was empty.' }, cta: { lines: ['Ir a la tienda'] } })
    )
    expect(again.draft.translations['es-MX']).toBe('')
    expect(markedFields(again.draft, 'es-MX')).toEqual(['cta', 'badge'])
    expect(again.draft.copy['es-MX']!.cta).toBe('Ir a la tienda')
    expect(again.draft.copy['es-MX']!.badge).toEqual(['Nuevo', 'Ya en tiendas'])
    expect(again.problems).toEqual({ headline: 'It was empty.' })
  })

  it('writes nothing and marks nothing when every field failed, and says so', () => {
    const applied = applyWritten(draft(), 'es-MX', answer({ headline: { lines: [], problem: 'It was empty.' } }))
    expect(applied.lines).toBe(0)
    expect(markedFields(applied.draft, 'es-MX')).toEqual([])
    expect(applied.draft.copy['es-MX']?.machineTranslated).toBeUndefined()
  })
})

describe('words typed while Gemini writes', () => {
  const answered = answer({
    headline: { lines: ['Hola'] },
    cta: { lines: ['Ir a la tienda'] },
    badge: { lines: ['Nuevo'] }
  })
  const start = draft({
    translations: { 'es-MX': 'Mi titular' },
    copy: {
      ...draft().copy,
      'es-MX': { eyebrow: '', subheadline: '', cta: '', legal: '', badge: [], legalRequired: false }
    }
  })

  it('takes the words of each field as they are when the call is sent', () => {
    expect(snapshotOf(start, 'es-MX')).toEqual({
      headline: 'Mi titular',
      subheadline: '',
      eyebrow: '',
      cta: '',
      badge: '',
      legal: ''
    })
  })

  it('leaves a field that was edited after the snapshot as it is, unmarked, with the reason, and writes the other fields', () => {
    const sent = snapshotOf(start, 'es-MX')
    const typed = withHeadline(start, 'es-MX', 'Mi titular, mejor')
    const applied = applyWritten(typed, 'es-MX', answered, sent)
    expect(applied.draft.translations['es-MX']).toBe('Mi titular, mejor')
    expect(isMarked(applied.draft, 'es-MX', 'headline')).toBe(false)
    expect(applied.draft.copy['es-MX']).toMatchObject({
      cta: 'Ir a la tienda',
      badge: ['Nuevo'],
      machineTranslated: ['cta', 'badge']
    })
    expect(applied.problems).toEqual({ headline: 'Kept your words: you changed this while Gemini was writing.' })
    expect(applied.lines).toBe(2)
  })

  it('keeps the mark of words Gemini wrote before when a person changes them while it writes again', () => {
    const first = applyWritten(start, 'es-MX', answered).draft
    const sent = snapshotOf(first, 'es-MX')
    const typed = { ...first, copy: { ...first.copy, 'es-MX': { ...first.copy['es-MX']!, cta: 'Mi botón' } } }
    const again = applyWritten(typed, 'es-MX', answer({ cta: { lines: [], problem: 'It was empty.' } }), sent)
    expect(again.draft.copy['es-MX']!.cta).toBe('Mi botón')
    expect(markedFields(again.draft, 'es-MX')).toEqual(['headline', 'cta', 'badge'])
    expect(again.problems).toEqual({ cta: 'Kept your words: you changed this while Gemini was writing.' })
  })

  it('writes every field when nothing was changed since the snapshot', () => {
    const applied = applyWritten(start, 'es-MX', answered, snapshotOf(start, 'es-MX'))
    expect(applied.problems).toEqual({})
    expect(markedFields(applied.draft, 'es-MX')).toEqual(['headline', 'cta', 'badge'])
  })
})

describe('the mark', () => {
  const marked = applyWritten(draft(), 'es-MX', answer({ headline: { lines: ['Hola'] }, cta: { lines: ['Ir'] } })).draft

  it('is set on the words a model wrote and on no others', () => {
    expect(isMarked(marked, 'es-MX', 'headline')).toBe(true)
    expect(isMarked(marked, 'es-MX', 'badge')).toBe(false)
    expect(isMarked(marked, 'fr', 'headline')).toBe(false)
  })

  it('leaves a field when a person edits it, and only that field', () => {
    const next = edited(marked, 'es-MX', 'headline')
    expect(markedFields(next, 'es-MX')).toEqual(['cta'])
    expect(edited(next, 'es-MX', 'badge')).toBe(next)
  })

  it('goes entirely when the words are confirmed, and the key is left out', () => {
    const next = confirmed(marked, 'es-MX')
    expect(markedFields(next, 'es-MX')).toEqual([])
    expect('machineTranslated' in next.copy['es-MX']!).toBe(false)
    expect(next.translations['es-MX']).toBe('Hola')
    expect(confirmed(draft(), 'fr')).toEqual(draft())
  })

  it('is saved with the campaign and read back, and a language without it saves as it always did', () => {
    const base = {
      id: 'c',
      name: 'C',
      brandId: 'migasol',
      revision: 3,
      brief: {
        market: { region: 'Mexico', locale: 'es-MX' },
        audience: 'A',
        message: 'M',
        translations: {},
        products: []
      },
      objective: '',
      templateId: 'arch',
      formatIds: ['social-square'],
      copy: {},
      media: {},
      createdAt: 'x',
      updatedAt: 'x'
    } as unknown as Campaign
    const sent = toCampaign(base, marked)
    expect(sent.copy['es-MX']!.machineTranslated).toEqual(['headline', 'cta'])
    expect(markedFields(draftFromCampaign(sent), 'es-MX')).toEqual(['headline', 'cta'])
    expect(toCreateRequest(marked).copy?.['es-MX']?.machineTranslated).toEqual(['headline', 'cta'])
    expect('machineTranslated' in toCampaign(base, confirmed(marked, 'es-MX')).copy['es-MX']!).toBe(false)
    expect('machineTranslated' in toCampaign(base, draft()).copy.en!).toBe(false)
  })
})

describe('what really happened, in words', () => {
  it('says the lines written and the measured time', () => {
    expect(wroteSentence({ provider: 'gemini', elapsedMs: 3200 }, 5)).toBe('Gemini wrote 5 lines in 3.2 s')
    expect(wroteSentence({ provider: 'gemini', elapsedMs: 900 }, 1)).toBe('Gemini wrote 1 line in 0.9 s')
    expect(wroteSentence({ provider: 'gemini', elapsedMs: 12450 }, 0)).toBe(
      'Gemini answered in 12.5 s, but no line passed the checks'
    )
    expect(secondsOf(0)).toBe('0.0 s')
  })

  it('says only the counts the provider sent, and adds up nothing', () => {
    expect(usageLine({ inputTokens: 420, outputTokens: 80, thoughtTokens: 1234 })).toBe(
      '420 tokens in, 80 out, 1,234 thinking'
    )
    expect(usageLine({ inputTokens: 1, outputTokens: 1 })).toBe('1 token in, 1 out')
    expect(usageLine({ outputTokens: 80 })).toBe('80 tokens out')
    expect(usageLine({ totalTokens: 500 })).toBe('500 tokens in all')
    expect(usageLine({ inputTokens: 420, totalTokens: 500 })).toBe('420 tokens in')
    expect(usageLine({})).toBeUndefined()
    expect(usageLine(undefined)).toBeUndefined()
  })

  it("names a field with the studio's reason", () => {
    expect(problemLine('cta', 'It had 19 characters, and the limit is 18.')).toBe(
      'Button text: It had 19 characters, and the limit is 18.'
    )
  })
})
