import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { pillOf } from './activityModel'
import { ActivityPill } from './ActivityPill'
import { mkEntry, mkEvent } from './testing'

const html = (entries: Parameters<typeof pillOf>[0], open = false) =>
  renderToStaticMarkup(<ActivityPill pill={pillOf(entries)} open={open} onClick={() => undefined} />)

const running = mkEntry({ job: { id: 'r', kind: 'designLayout' } })
const counting = mkEntry({ job: { id: 'r2', kind: 'designLayout' } }, [
  mkEvent(1, 'creativeDone', { stage: 'composeAndCheck', data: { index: 2, total: 3 } })
])
const readyJob = mkEntry({ job: { id: 'e', status: 'succeeded' }, seen: false })
const failedJob = mkEntry({ job: { id: 'f', status: 'failed' }, seen: false })

describe('the indicator button', () => {
  it('is the quiet word with no mark when idle', () => {
    const s = html([])
    expect(s).toContain('>Activity<')
    expect(s).toContain('aria-label="Activity"')
    expect(s).toContain('data-state="idle"')
    expect(s).not.toContain('act-dot')
    expect(s).not.toContain('class="spin')
  })
  it('turns a ring and says what runs, with the count in the mono face', () => {
    const s = html([counting])
    expect(s).toContain('class="spin')
    expect(s).toContain('Designing')
    expect(s).toContain('<span class="mono">2 of 3</span>')
    expect(s).toContain('aria-label="Activity: Designing, 2 of 3"')
  })
  it('counts several running', () => {
    const s = html([running, counting])
    expect(s).toContain('>2 running<')
    expect(s).toContain('aria-label="Activity: 2 running"')
  })
  it('shows a dot and "ready", or "stopped" in the failure tone', () => {
    const ready = html([readyJob])
    expect(ready).toContain('act-dot')
    expect(ready).toContain('>1 ready<')
    expect(ready).toContain('data-tone="ok"')
    const stopped = html([failedJob])
    expect(stopped).toContain('>1 stopped<')
    expect(stopped).toContain('data-tone="block"')
  })
  it('shows the ring and the dot together', () => {
    const s = html([running, readyJob])
    expect(s).toContain('class="spin')
    expect(s).toContain('act-dot')
    expect(s).toContain('1 running \u00b7 1 ready')
    expect(s).toContain('aria-label="Activity: Designing; 1 ready"')
  })
  it('tells a screen reader whether the list is open', () => {
    expect(html([], false)).toContain('aria-expanded="false"')
    expect(html([], true)).toContain('aria-expanded="true"')
    expect(html([], true)).toContain('aria-haspopup="dialog"')
  })
})
