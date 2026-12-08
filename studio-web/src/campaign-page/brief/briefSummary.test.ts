import { describe, expect, it } from 'vitest'
import { campaign } from '../../shared/testing'
import { addLanguage, draftFromCampaign, emptyDraft } from './brief'
import { copyLanguageLabel, languagesWords, marketWords, partSummary } from './briefSummary'

describe('markets and languages in words', () => {
  it('words a market with its languages, never a tag', () => {
    expect(marketWords('Mexico', ['en', 'es-MX'])).toBe('Mexico \u00b7 Spanish')
    expect(marketWords('United States', ['en'])).toBe('United States \u00b7 English')
    for (const tags of [['en'], ['en', 'es-MX'], ['en', 'ja-JP', 'pt-BR'], ['en', 'en-GB']])
      expect(marketWords('Anywhere', tags)).not.toMatch(/[a-z]{2}-[A-Z]{2}/)
  })

  it('counts the languages once there are more than two, and names a variant of English by its region', () => {
    expect(languagesWords(['en', 'es-MX', 'fr-CA'])).toBe('3 languages')
    expect(languagesWords(['en', 'en-GB'])).toBe('English (United Kingdom)')
    expect(languagesWords(['en', 'es-MX', 'fr', 'de', 'ja'])).toBe('5 languages')
  })

  it('says "not made" for the market language until it has a headline', () => {
    expect(copyLanguageLabel('en', '')).toBe('English')
    expect(copyLanguageLabel('es-MX', '')).toBe('Spanish (Mexico) \u00b7 not\u00a0made')
    expect(copyLanguageLabel('es-MX', '   ')).toBe('Spanish (Mexico) \u00b7 not\u00a0made')
    expect(copyLanguageLabel('es-MX', 'Hola')).toBe('Spanish (Mexico)')
    // a variant of English is a language of its own: it is made when it has a headline
    expect(copyLanguageLabel('en-GB', '')).toBe('English (United Kingdom) \u00b7 not\u00a0made')
    expect(copyLanguageLabel('en-GB', 'Cheers')).toBe('English (United Kingdom)')
  })
})

describe('what a closed part says', () => {
  it('summarizes a filled campaign in one line each', () => {
    const d = draftFromCampaign(campaign())
    expect(partSummary('campaign', d, {}).text).toBe('Mexico \u00b7 Spanish')
    expect(partSummary('campaign', addLanguage(addLanguage(d, 'fr-CA'), 'de'), {}).text).toBe(
      'Mexico \u00b7 4 languages'
    )
    expect(partSummary('brand', d, { brandName: 'MigaSol' })).toEqual({ text: 'MigaSol', empty: false })
    expect(partSummary('products', d, {})).toEqual({ text: '2 products', empty: false })
    expect(partSummary('copy', d, {}).text).toBe(d.message)
    expect(partSummary('template', d, { templateName: 'Arch' }).text).toBe(
      'Arch \u00b7 ' + d.formatIds.length + ' sizes'
    )
  })

  it('says what is missing in an empty brief, without red', () => {
    const d = emptyDraft('', 'arch', [])
    expect(partSummary('campaign', d, {})).toEqual({ text: 'No market yet', empty: true })
    expect(partSummary('campaign', { ...d, region: 'Latin America' }, {})).toEqual({
      text: 'Latin America \u00b7 English',
      empty: false
    })
    expect(partSummary('brand', d, {})).toEqual({ text: 'Choose one', empty: true })
    expect(partSummary('products', d, {})).toEqual({ text: 'None yet', empty: true })
    expect(partSummary('copy', d, {})).toEqual({ text: 'No headline yet', empty: true })
    expect(partSummary('template', d, {})).toEqual({ text: 'No sizes', empty: true })
    expect(
      partSummary(
        'products',
        { ...d, products: [{ id: 'a', name: 'A', description: '', key: 'p1', idLocked: false }] },
        {}
      ).text
    ).toBe('1 product')
  })
})
