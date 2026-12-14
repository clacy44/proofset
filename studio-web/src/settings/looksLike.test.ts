import { describe, expect, it } from 'vitest'
import { looksLike, withoutDate } from './looksLike'

const OPENAI_PICTURE = [
  'gpt-image-1',
  'gpt-image-1-mini',
  'gpt-image-1.5',
  'gpt-image-2.5-sunburst',
  'chatgpt-image-latest',
  'dall-e-3',
  'dall-e-2'
]
const GEMINI_PICTURE = [
  'gemini-2.5-flash-image',
  'gemini-3-pro-image-preview',
  'imagen-4.0-generate-001',
  'imagen-4.0-ultra-generate-001',
  'nano-banana-pro-preview',
  'gemini-nano-banana-2.1'
]
const CHAT = [
  'chat-latest',
  'gpt-4.1',
  'gpt-4.1-2025-04-14',
  'gpt-4.1-mini',
  'gpt-4o',
  'gpt-4o-mini',
  'gpt-5',
  'o3',
  'antigravity-preview-05-2026',
  'antigravity-preview-latest',
  'gemini-2.5-flash',
  'gemini-2.5-flash-lite',
  'gemini-2.5-pro',
  'gemini-4-hydrogen',
  'gemma-3-27b-it'
]
const SOUND = [
  'gpt-4o-audio-preview',
  'gpt-4o-mini-tts',
  'gpt-4o-transcribe',
  'gpt-4o-realtime-preview',
  'tts-1',
  'whisper-1',
  'gemini-2.5-flash-preview-tts',
  'gemini-2.5-flash-native-audio-preview-09-2025',
  'gemini-2.0-flash-live-001'
]
const OTHER = [
  'text-embedding-3-large',
  'gemini-embedding-001',
  'omni-moderation-latest',
  'sora-2',
  'veo-3.0-generate-001',
  'lyria-realtime-exp',
  'gemini-robotics-er-1.5-preview',
  'gemini-2.5-computer-use-preview-10-2025',
  'deep-research-preview-04-2026',
  'deep-research-max-preview-04-2026',
  'davinci-002',
  'gpt-3.5-turbo-instruct'
]

describe('a name that looks like a picture model', () => {
  it('holds a picture word', () => {
    for (const name of [...OPENAI_PICTURE, ...GEMINI_PICTURE]) expect(looksLike(name, 'picture'), name).toBe(true)
  })

  it('holds none in a chat, a sound, an embedding, a moderation, a video or a music name', () => {
    for (const name of [...CHAT, ...SOUND, ...OTHER]) expect(looksLike(name, 'picture'), name).toBe(false)
  })
})

describe('a name that looks like a language model', () => {
  it('holds no word of another kind', () => {
    for (const name of CHAT) expect(looksLike(name, 'language'), name).toBe(true)
  })

  it('is not a picture, sound, embedding, moderation, video, music, robotics, computer-use or deep-research name', () => {
    for (const name of [...OPENAI_PICTURE, ...GEMINI_PICTURE, ...SOUND, ...OTHER]) {
      expect(looksLike(name, 'language'), name).toBe(false)
    }
  })

  it('finds a word at the start of a part of the name, not inside a word', () => {
    expect(looksLike('gpt-live', 'language')).toBe(false)
    expect(looksLike('gpt-delivery-5', 'language')).toBe(true)
    expect(looksLike('proofset-imagery-1', 'picture')).toBe(true)
  })
})

describe('the date that ends a name', () => {
  it('is taken off a year-month-day, a month-year, a day stamp and a month-day stamp', () => {
    expect(withoutDate('gpt-4.1-2025-04-14')).toBe('gpt-4.1')
    expect(withoutDate('antigravity-preview-05-2026')).toBe('antigravity-preview')
    expect(withoutDate('gemini-2.5-computer-use-preview-10-2025')).toBe('gemini-2.5-computer-use-preview')
    expect(withoutDate('gpt-4o-20240806')).toBe('gpt-4o')
    expect(withoutDate('gpt-4-0613')).toBe('gpt-4')
  })

  it('is not found in a name that has none, or whose version is not a date', () => {
    expect(withoutDate('gpt-4.1-mini')).toBeUndefined()
    expect(withoutDate('gemini-2.5-flash-lite')).toBeUndefined()
    expect(withoutDate('imagen-4.0-generate-001')).toBeUndefined()
    expect(withoutDate('chat-latest')).toBeUndefined()
    expect(withoutDate('gpt-4o-mini-2024-07-18-preview')).toBeUndefined()
  })
})
