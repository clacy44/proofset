import { describe, expect, it } from 'vitest'
import type { BrandInput, ProblemKind } from '../../api/types'
import {
  approvalImpact,
  clientProblems,
  formProblems,
  impactSentence,
  placeProblem,
  problemPage,
  savedImpactSentence
} from './problems'

const brand: BrandInput = {
  name: 'MigaSol',
  textColor: '#FFFFFF',
  accentColor: '#E9A21E',
  imageStyle: '',
  promptTemplate: '',
  prohibitedWords: ['free'],
  prohibitedWordsByLocale: { 'es-MX': ['gratis'] },
  colors: { primary: '#4A2410', secondary: '#E9A21E', surface: '#FBF2E1', ink: '#2B1608', onAccent: '#2B1608' },
  template: 'orbit',
  formats: [],
  adCopy: {}
}

describe('what saving does to approvals', () => {
  it('says nothing for a save that takes none away', () => {
    expect(approvalImpact({ resets: false, campaigns: [] })).toBeNull()
    expect(
      approvalImpact({ resets: true, campaigns: [{ campaignId: 'a', campaignName: 'A', reviewed: 4, approved: 0 }] })
    ).toBeNull()
  })
  it('counts the approved creatives of the campaigns that hold some', () => {
    const impact = approvalImpact({
      resets: true,
      campaigns: [
        { campaignId: 'a', campaignName: 'A', reviewed: 30, approved: 12 },
        { campaignId: 'b', campaignName: 'B', reviewed: 5, approved: 0 },
        { campaignId: 'c', campaignName: 'C', reviewed: 30, approved: 30 }
      ]
    })!
    expect(impact.approved).toBe(42)
    expect(impact.campaigns.map((c) => c.campaignId)).toEqual(['a', 'c'])
    expect(impactSentence(impact)).toBe('42 approved creatives in 2 campaigns will need approving again.')
    expect(impactSentence({ approved: 1, campaigns: [impact.campaigns[0]!] })).toBe(
      '1 approved creative in 1 campaign will need approving again.'
    )
  })
  it('says the toast sentence with the verb that agrees with the number', () => {
    const c = [{ campaignId: 'a', campaignName: 'A', reviewed: 3, approved: 1 }]
    expect(savedImpactSentence({ approved: 1, campaigns: c })).toBe('1 approved creative needs approving again.')
    expect(savedImpactSentence({ approved: 2, campaigns: c })).toBe('2 approved creatives need approving again.')
  })
})

describe('where a refused save is shown', () => {
  const p = (field: string, kind: ProblemKind, extra: { key?: string } = {}) => ({
    field,
    kind,
    message: 'x must not be blank',
    ...extra
  })

  it("puts each problem under its own field, in the page's words", () => {
    expect(placeProblem(p('name', 'blank'))).toEqual({ key: 'name', text: 'Enter a name.' })
    expect(placeProblem(p('imageStyle', 'blank'))).toEqual({ key: 'imageStyle', text: 'Describe the photo style.' })
    expect(placeProblem(p('adCopy.cta', 'blank', { key: 'es-MX' }))).toEqual({
      key: 'cta:es-MX',
      text: 'Enter button text.'
    })
    expect(placeProblem(p('adCopy.legal', 'blank', { key: 'es-MX' }))).toEqual({
      key: 'legal:es-MX',
      text: 'Enter a legal line.'
    })
    expect(placeProblem(p('accentColor', 'invalid'))).toEqual({ key: 'color:accent', text: 'Use a code like #E0A030.' })
    expect(placeProblem(p('textColor', 'invalid'))?.key).toBe('color:text')
    expect(placeProblem(p('colors.surface', 'invalid'))?.key).toBe('color:surface')
    expect(placeProblem(p('typography.display', 'unknown'))?.key).toBe('font:display')
    expect(placeProblem(p('typography.text', 'unknown'))?.key).toBe('font:text')
    expect(placeProblem(p('prohibitedWordsByLocale', 'blank', { key: 'es-MX' }))?.key).toBe('words:es-MX')
    expect(placeProblem(p('logoAssets', 'unknown', { key: 'mark' }))?.key).toBe('logos')
  })

  it("words a problem by its field and its kind: a kind the page has no words for is not given another kind's words", () => {
    const tooLong = placeProblem({
      field: 'name',
      kind: 'tooLong',
      message: 'name is longer than 80 characters',
      limit: 80,
      actual: 91
    })
    expect(tooLong).toEqual({ key: 'name', text: 'Name is longer than 80 characters' })
    expect(tooLong?.text).not.toBe('Enter a name.')
    expect(placeProblem(p('logoAssets', 'tooMany', { key: 'mark' }))).toEqual({
      key: 'logos',
      text: 'X must not be blank'
    })
    expect(placeProblem(p('adCopy.cta', 'tooLong'))).toBeNull()
    expect(formProblems([{ field: 'name', kind: 'tooLong', message: 'name is too long' }]).byKey).toEqual({
      name: 'Name is too long'
    })
  })

  it("keeps the server's sentence only for what the page has no field for", () => {
    const out = formProblems([
      p('name', 'blank'),
      { field: 'promptTemplate', kind: 'unknown', message: 'promptTemplate names a placeholder that does not exist' }
    ])
    expect(out.byKey).toEqual({ name: 'Enter a name.' })
    expect(out.other).toEqual(['PromptTemplate names a placeholder that does not exist'])
    expect(formProblems([p('name', 'blank'), p('name', 'blank')]).byKey).toEqual({ name: 'Enter a name.' })
  })

  it('knows which page of the kit a field is on', () => {
    expect(problemPage('cta:es-MX')).toBe('es-MX')
    expect(problemPage('words:all')).toBe('all')
    expect(problemPage('name')).toBeUndefined()
    expect(problemPage('font:display')).toBeUndefined()
  })

  it('checks the name and the photo style before any request', () => {
    expect(clientProblems({ ...brand, name: '  ', imageStyle: 'warm' })).toEqual({ name: 'Enter a name.' })
    expect(clientProblems({ ...brand, name: 'MigaSol', imageStyle: '' })).toEqual({
      imageStyle: 'Describe the photo style.'
    })
    expect(clientProblems({ ...brand, name: 'MigaSol', imageStyle: 'warm' })).toEqual({})
  })
})
