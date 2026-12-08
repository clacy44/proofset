import { describe, expect, it } from 'vitest'
import { languagesLine } from './CampaignCard'

describe('languagesLine', () => {
  it('says "English only" for one language', () => {
    expect(languagesLine(['en'])).toBe('English only')
  })

  it('names two languages in words, with no locale code', () => {
    expect(languagesLine(['en', 'es-MX'])).toBe('English and Spanish (Mexico)')
    expect(languagesLine(['en', 'es-MX'])).not.toMatch(/es-MX|EN\b/)
  })

  it('joins three with commas and "and"', () => {
    expect(languagesLine(['en', 'es-MX', 'fr-FR'])).toBe('English, Spanish (Mexico) and French (France)')
  })

  it('says nothing for none, and never an upper-case code', () => {
    expect(languagesLine([])).toBe('')
    expect(languagesLine(['es-MX'])).toBe('Spanish (Mexico) only')
  })
})
