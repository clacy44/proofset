import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { NoticeStackView } from './NoticeStack'
import { mkEntry } from './testing'
import type { ActivityEntry } from './activityModel'

const NOW = Date.parse('2026-06-12T10:12:00Z')
const view = (entries: ActivityEntry[], modalOpen = false) =>
  renderToStaticMarkup(
    <NoticeStackView
      entries={entries}
      now={NOW}
      modalOpen={modalOpen}
      onShow={() => undefined}
      onDismiss={() => undefined}
      onShowAll={() => undefined}
    />
  )

const ended = (id: string, job: object, extra: object = {}) =>
  mkEntry({
    job: {
      id,
      status: 'succeeded',
      startedAt: '2026-06-12T10:00:00Z',
      finishedAt: '2026-06-12T10:02:05Z',
      ...job
    },
    seen: false,
    ...extra
  })

describe('the notices', () => {
  it('say what finished, for which campaign, and give one action', () => {
    const s = view([ended('d', { kind: 'designLayout', result: { layoutIds: ['a', 'b', 'c'] } })])
    expect(s).toContain('3 designs ready')
    expect(s).toContain('New designs \u00b7 Summer Refresh')
    expect(s).not.toContain('Finished in') // the time is in the list only
    expect(s).toContain('title="New designs \u00b7 Summer Refresh"')
    expect(s).toContain('>Show designs<')
    expect(s).toContain('aria-label="Dismiss"')
    expect(s.match(/<button/g)).toHaveLength(2) // the action and the dismiss
  })
  it('lead with the first picture of a picture job', () => {
    const s = view([
      ended(
        'p',
        { kind: 'generateHero', request: { purpose: 'background' }, result: { assetIds: ['asset 1', 'b'] } },
        { subject: 'Larkwell Tonic' }
      )
    ])
    expect(s).toContain('2 backdrops ready')
    expect(s).toContain('Larkwell Tonic \u00b7 Summer Refresh')
    expect(s).toContain('>Show pictures<')
    expect(s).toContain('src="/api/assets/asset%201/thumbnail"')
    expect(s).toContain('alt=""')
  })
  it('use the failure look and the quiet button for a job that stopped, with the server sentence', () => {
    const s = view([ended('x', { kind: 'export', status: 'failed', error: 'Disk full. Free some space.' })])
    expect(s).toContain('Export stopped')
    expect(s).toContain('Disk full. Free some space.')
    expect(s).toContain('title="Disk full. Free some space."')
    expect(s).toContain('is-failed')
    expect(s).toContain('>Open<')
    expect(s).toContain('btn secondary')
    expect(view([ended('y', { kind: 'export' })])).toContain('btn primary')
  })
  it('have no action for a campaign that is gone, only the way to dismiss', () => {
    const s = view([ended('z', { kind: 'export' }, { campaignName: undefined })])
    expect(s).toContain('This campaign was deleted')
    expect(s).not.toContain('Show export')
  })
  it('show three at most, then one line that opens the list', () => {
    const many = ['a', 'b', 'c', 'd', 'e'].map((id) => ended(id, { kind: 'export' }))
    const s = view(many)
    expect(s.match(/<article/g)).toHaveLength(3)
    expect(s).toContain('2 more finished \u00b7 Show all')
    expect(view(many.slice(0, 3))).not.toContain('Show all')
  })
  it('draw nothing while a modal dialog is open, or when there is nothing to say', () => {
    expect(view([ended('a', { kind: 'export' })], true)).toBe('')
    expect(view([])).toBe('')
  })
})
