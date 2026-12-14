import { describe, expect, it } from 'vitest'
import { foldModels } from './modelFold'

describe('a list folded for a kind of model', () => {
  const openai = [
    'chat-latest',
    'gpt-4.1',
    'gpt-4.1-2025-04-14',
    'gpt-4.1-mini',
    'gpt-4.1-mini-2025-04-14',
    'gpt-4o-audio-preview',
    'gpt-4o-mini-tts',
    'gpt-image-1',
    'text-embedding-3-large',
    'whisper-1'
  ]

  it('shows the names that look like the kind and keeps the rest in the order listed', () => {
    const picture = foldModels(openai, 'picture')
    expect(picture.shown).toEqual(['gpt-image-1'])
    expect(picture.rest).toHaveLength(9)
    expect(picture.rest[0]).toBe('chat-latest')
    expect(picture.matched).toBe(1)
  })

  it('folds a dated copy when the same name without the date is listed, and keeps a dated name that stands alone', () => {
    expect(foldModels(openai, 'language').shown).toEqual(['chat-latest', 'gpt-4.1', 'gpt-4.1-mini'])
    const alone = [
      'antigravity-preview-05-2026',
      'gemini-2.5-flash',
      'gemini-2.5-flash-latest',
      'gemini-2.5-flash-preview-09-2025'
    ]
    expect(foldModels(alone, 'language').shown).toEqual(alone)
  })

  it('keeps every name that ends in latest or preview', () => {
    const names = ['gpt-4.1-preview', 'gpt-4.1-latest', 'gpt-4.1']
    expect(foldModels(names, 'language')).toEqual({ shown: names, rest: [], matched: 3 })
  })

  it('folds nothing when no listed name looks like the kind, or when the kind is not known', () => {
    const none = ['gpt-4.1', 'whisper-1']
    expect(foldModels(none, 'picture')).toEqual({ shown: none, rest: [], matched: 0 })
    expect(foldModels(none, undefined)).toEqual({ shown: none, rest: [], matched: 2 })
    expect(foldModels([], 'picture')).toEqual({ shown: [], rest: [], matched: 0 })
  })
})
