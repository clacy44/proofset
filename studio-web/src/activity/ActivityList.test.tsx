import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { ActivityList, EMPTY_WORDS } from './ActivityList'
import { mkEntry, mkEvent } from './testing'
import type { ActivityEntry } from './activityModel'

const NOW = Date.parse('2026-06-12T10:12:00Z')
const html = (entries: ActivityEntry[], cancelling: string[] = []) =>
  renderToStaticMarkup(
    <ActivityList
      entries={entries}
      now={NOW}
      cancelling={cancelling}
      onOpen={() => undefined}
      onCancel={() => undefined}
      onClear={() => undefined}
    />
  )

const running = mkEntry({ job: { id: 'r', kind: 'produce', startedAt: '2026-06-12T10:10:48Z' } }, [
  mkEvent(1, 'creativeDone', { stage: 'composeAndCheck', data: { index: 12, total: 60 } })
])
const ready = mkEntry({
  job: {
    id: 'e',
    kind: 'export',
    status: 'succeeded',
    startedAt: '2026-06-12T10:00:00Z',
    finishedAt: '2026-06-12T10:00:40Z'
  },
  seen: false
})
const stopped = mkEntry({
  job: {
    id: 'f',
    kind: 'designLayout',
    status: 'failed',
    finishedAt: '2026-06-12T10:11:30Z',
    error: 'The model refused.'
  },
  seen: false
})
const gone = mkEntry({ job: { id: 'g', status: 'running' }, campaignName: undefined })

describe('the list', () => {
  it('says what to expect when empty, with no sections and no Clear', () => {
    const s = html([])
    expect(s).toContain(EMPTY_WORDS)
    expect(s).toContain('>Activity<')
    expect(s).not.toContain('Running')
    expect(s).not.toContain('Finished<')
    expect(s).not.toContain('Clear finished')
  })
  it('lists Running before Finished, and offers Clear only when something ended', () => {
    const s = html([running, ready, stopped])
    expect(s.indexOf('>Running<')).toBeGreaterThan(-1)
    expect(s.indexOf('>Running<')).toBeLessThan(s.indexOf('>Finished<'))
    expect(s).toContain('Clear finished')
    expect(html([running])).not.toContain('Clear finished')
    expect(html([running])).not.toContain('>Finished<')
  })
  it('puts Cancel on running rows only', () => {
    expect(html([running]).match(/>Cancel</g)).toHaveLength(1)
    expect(html([ready, stopped])).not.toContain('Cancel')
    expect(html([running], ['r'])).toContain('aria-busy="true"')
  })
  it('shows the real counter and a determinate line for a running job, and the elapsed time', () => {
    const s = html([running])
    expect(s).toContain('Creating creatives')
    expect(s).toContain('<span class="mono">12 of 60</span>')
    expect(s).toContain('aria-valuenow="20"')
    expect(s).toContain('1:12')
  })
  it('shows an indeterminate line when there is no total', () => {
    expect(html([gone])).toContain('prog-indeterminate')
  })
  it('names an ended row by title, context and action, and shows the server sentence of a failure', () => {
    const s = html([ready, stopped])
    expect(s).toContain('aria-label="Export ready, Summer Refresh. Show export"')
    expect(s).toContain('Finished in 0:40')
    expect(s).toContain('aria-label="New designs stopped, New designs \u00b7 Summer Refresh. Open"')
    expect(s).toContain('The model refused.')
  })
  it('marks a job not seen yet with a dot, and not one that was', () => {
    expect(html([ready])).toContain('act-dot')
    expect(html([mkEntry({ job: { id: 'x', status: 'succeeded' }, seen: true })])).not.toContain('act-dot')
  })
  it('lists a running job of a deleted campaign without a way to open it', () => {
    const s = html([gone])
    expect(s).toContain('This campaign was deleted')
    expect(s).toMatch(/class="act-open"[^>]*disabled/)
  })
})
