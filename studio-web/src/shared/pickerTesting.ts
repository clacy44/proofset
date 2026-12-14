/* Builders for the tests of the provider picker. Not imported by any screen, so never part of the build. */
import type { ProviderInfo } from '../api/types'

const base = { usesReference: false, isPlaceholder: false, note: '' }

/** Gemini with a key: it writes designs with `designModel` and makes pictures with `model`. */
export const GEMINI_ON: ProviderInfo = {
  ...base,
  id: 'gemini',
  available: true,
  usesReference: true,
  model: 'gemini-nano-banana-2.1',
  designModel: 'gemini-4-hydrogen',
  layoutModel: 'gemini-4-hydrogen',
  writesLayouts: true
}

/** OpenAI with a key. */
export const OPENAI_ON: ProviderInfo = {
  ...base,
  id: 'openai',
  available: true,
  model: 'gpt-image-2.5-sunburst',
  designModel: 'gpt-6.2-sol'
}

export const GEMINI_OFF: ProviderInfo = {
  ...base,
  id: 'gemini',
  available: false,
  note: 'Not available: set GEMINI_API_KEY in the .env file and restart the studio.',
  writesLayouts: true
}

export const OPENAI_OFF: ProviderInfo = {
  ...base,
  id: 'openai',
  available: false,
  note: 'Not available: set OPENAI_API_KEY in the .env file and restart the studio.'
}

/** The stand-in generator, which is always available. */
export const PLACEHOLDER: ProviderInfo = { ...base, id: 'placeholder', available: true, isPlaceholder: true }
