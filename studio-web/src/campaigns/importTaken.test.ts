import { describe, expect, it } from 'vitest'
import { idTakenOf, isCampaignId, nameOfId } from './importTaken'

describe('idTakenOf', () => {
  it('reads the details of the 409 of an import', () => {
    expect(idTakenOf({ existingId: 'larkwell', existingName: 'Larkwell', suggestedId: 'larkwell-2' })).toEqual({
      existingId: 'larkwell',
      existingName: 'Larkwell',
      suggestedId: 'larkwell-2'
    })
  })
  it('is undefined for any other conflict', () => {
    expect(idTakenOf(undefined)).toBeUndefined()
    expect(idTakenOf({ campaignIds: ['a'] })).toBeUndefined()
  })
})

describe('the new id', () => {
  it('accepts what the server accepts and refuses the rest', () => {
    expect(isCampaignId('larkwell-2')).toBe(true)
    expect(isCampaignId('Larkwell')).toBe(false)
    expect(isCampaignId('larkwell-')).toBe(false)
    expect(isCampaignId('')).toBe(false)
    expect(isCampaignId('a'.repeat(65))).toBe(false)
  })
  it('refuses the names Windows reserves, as the server does', () => {
    expect(isCampaignId('con')).toBe(false)
    expect(isCampaignId('com1')).toBe(false)
    expect(isCampaignId('lpt9')).toBe(false)
    expect(isCampaignId('console')).toBe(true)
  })
  it('names the campaign as the server does', () => {
    expect(nameOfId('larkwell-2')).toBe('Larkwell 2')
  })
})
