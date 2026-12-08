import { describe, expect, it, vi } from 'vitest'
import type { ProviderInfo } from '../api/types'
import { startGenerating } from '../campaign-page/creatives/useCreateProduction'
import { generateRow, providerOfProduction } from './Production'

const provider = (id: string, over: Partial<ProviderInfo> = {}): ProviderInfo => ({
  id,
  available: true,
  usesReference: true,
  isPlaceholder: false,
  note: '',
  ...over
})
const gemini = provider('gemini')
const openai = provider('openai')
const placeholder = provider('placeholder', { isPlaceholder: true })

describe('the row that generates the missing pictures', () => {
  it('is offered with a real provider, in the singular for one product', () => {
    expect(generateRow([gemini, openai, placeholder], 1)).toEqual({
      title: 'Generate it now',
      secondary: 'Made with Gemini'
    })
  })
  it('says them for several products', () => {
    expect(generateRow([gemini, placeholder], 3)?.title).toBe('Generate them now')
  })
  it('names the provider the studio uses when none is named: the first available one that is not the placeholder', () => {
    expect(providerOfProduction([provider('gemini', { available: false }), openai, placeholder])?.id).toBe('openai')
    expect(generateRow([provider('gemini', { available: false }), openai, placeholder], 1)?.secondary).toBe(
      'Made with OpenAI'
    )
  })
  it('is absent when only the placeholder is available, or nothing is', () => {
    expect(
      generateRow([provider('gemini', { available: false }), provider('openai', { available: false }), placeholder], 1)
    ).toBeUndefined()
    expect(generateRow([placeholder], 2)).toBeUndefined()
    expect(generateRow([], 1)).toBeUndefined()
  })
  it('is absent before the providers have been read', () => {
    expect(generateRow(undefined, 1)).toBeUndefined()
  })
})

describe('pressing "Generate it now"', () => {
  it('starts the production with no provider named and no stand-in', () => {
    const start = vi.fn(async () => {})
    const plan = { total: 12, standIns: [] }
    void startGenerating(start, plan)
    expect(start).toHaveBeenCalledTimes(1)
    expect(start).toHaveBeenCalledWith(undefined, plan)
  })
})
