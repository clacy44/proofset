import { describe, expect, it } from 'vitest'
import { mkEntry } from '../activity/testing'
import { producingFor, PRODUCTION_RUNNING_NOTE } from './productionNoteModel'

const entry = (kind: string, status: string, campaignId = 'c1') =>
  mkEntry({ job: { kind, status, campaignId } as never })

describe('the note an export shows while the creatives are being made', () => {
  it('shows while a production of this campaign is running or queued', () => {
    expect(producingFor([entry('produce', 'running')], 'c1')).toBe(true)
    expect(producingFor([entry('produce', 'queued')], 'c1')).toBe(true)
  })
  it('does not show for a production that has ended, for another campaign, or for pictures and designs', () => {
    expect(producingFor([entry('produce', 'succeeded')], 'c1')).toBe(false)
    expect(producingFor([entry('produce', 'running', 'c2')], 'c1')).toBe(false)
    expect(
      producingFor(
        [entry('generateHero', 'running'), entry('designLayout', 'running'), entry('export', 'running')],
        'c1'
      )
    ).toBe(false)
    expect(producingFor([], 'c1')).toBe(false)
  })
  it('says what the export will use, and what to do', () => {
    expect(PRODUCTION_RUNNING_NOTE).toBe(
      'A production of this campaign is running. This export uses the creatives as they are now; export again when it has finished.'
    )
  })
})
