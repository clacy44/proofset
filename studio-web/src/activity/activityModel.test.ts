import { describe, expect, it } from 'vitest'
import {
  actionOf,
  agoText,
  announceOf,
  awayAnnouncement,
  clock,
  contextOf,
  firstLine,
  fullSentenceOf,
  noticeEntries,
  pillOf,
  placeOf,
  runningWord,
  sentenceOf,
  titleOf,
  titlePrefix
} from './activityModel'
import { mkEntry, mkEvent, mkItem } from './testing'

const done = (job: object) => ({
  status: 'succeeded' as const,
  startedAt: '2026-06-12T10:00:00Z',
  finishedAt: '2026-06-12T10:01:48Z',
  ...job
})
const failed = (error?: string) => ({ status: 'failed' as const, finishedAt: '2026-06-12T10:01:00Z', error })

describe('what a running job is called', () => {
  it('says each kind of work in its own words', () => {
    const word = (job: object) => runningWord(mkItem({ job }))
    expect(word({ kind: 'produce' })).toBe('Creating creatives')
    expect(word({ kind: 'designLayout' })).toBe('Designing')
    expect(word({ kind: 'designLayout', request: { fromLayoutId: 'l1' } })).toBe('Revising')
    expect(word({ kind: 'designLayout', request: { fromLayoutId: '' } })).toBe('Designing')
    expect(word({ kind: 'generateHero' })).toBe('Making pictures')
    expect(word({ kind: 'generateHero', request: { purpose: 'hero' } })).toBe('Making pictures')
    expect(word({ kind: 'generateHero', request: { purpose: 'product' } })).toBe('Making the product picture')
    expect(word({ kind: 'generateHero', request: { purpose: 'background' } })).toBe('Making backdrops')
    expect(word({ kind: 'export' })).toBe('Exporting')
    expect(word({ kind: 'deliver' })).toBe('Delivering')
    expect(word({ kind: 'separate' })).toBe('Separating the product')
  })
})

describe('the title, the action and the sentence of an ended job', () => {
  const row = (job: object, subject?: string) => mkItem({ job, subject })
  it('names a production by what it made', () => {
    const item = row(done({ kind: 'produce', result: { built: 12 } }))
    expect(titleOf(item)).toBe('12 creatives created')
    expect(actionOf(item)).toBe('Show creatives')
    expect(sentenceOf(item, 0)).toBe('Finished in 1:48')
  })
  it('says "under a second" for a job that took less than a second, in the list and the notice', () => {
    const quick = row(done({ kind: 'produce', result: { built: 1 }, finishedAt: '2026-06-12T10:00:00.400Z' }))
    expect(sentenceOf(quick, 0)).toBe('Finished in under a second')
    const twice = row(done({ kind: 'produce', result: { built: 1 }, finishedAt: '2026-06-12T10:00:01Z' }))
    expect(sentenceOf(twice, 0)).toBe('Finished in 0:01')
  })
  it('names designs by how many were made', () => {
    const three = row(done({ kind: 'designLayout', result: { layoutIds: ['a', 'b', 'c'] } }))
    expect(titleOf(three)).toBe('3 designs ready')
    expect(actionOf(three)).toBe('Show designs')
    expect(titleOf(row(done({ kind: 'designLayout', result: { layoutIds: ['a'] } })))).toBe('1 design ready')
    const revision = row(done({ kind: 'designLayout', request: { fromLayoutId: 'x' }, result: { layoutIds: ['a'] } }))
    expect(titleOf(revision)).toBe('Revision ready')
    const none = row(done({ kind: 'designLayout', result: { layoutIds: [] } }))
    expect(titleOf(none)).toBe('No designs made')
    expect(actionOf(none)).toBe('Open')
  })
  it('names pictures by purpose and count', () => {
    const made = (purpose: string, n: number) =>
      titleOf(row(done({ kind: 'generateHero', request: { purpose }, result: { assetIds: Array(n).fill('a') } })))
    expect(made('background', 4)).toBe('4 backdrops ready')
    expect(made('hero', 1)).toBe('1 picture ready')
    expect(made('product', 2)).toBe('2 product pictures ready')
    expect(made('background', 0)).toBe('No backdrops made')
    expect(actionOf(row(done({ kind: 'generateHero' })))).toBe('Show pictures')
  })
  it('names a separation, and shows its pictures', () => {
    const item = row(done({ kind: 'separate', result: { cutBy: 'studio' } }))
    expect(titleOf(item)).toBe('Product separated')
    expect(actionOf(item)).toBe('Show pictures')
    expect(titleOf(row({ ...failed('It broke.'), kind: 'separate' }))).toBe('Separation stopped')
    expect(actionOf(row({ ...failed('It broke.'), kind: 'separate' }))).toBe('Open')
    expect(titleOf(row({ status: 'cancelled' as const, kind: 'separate' }))).toBe('Separation cancelled')
  })
  it('tells a cut-out again from a first separation by the flag of the job', () => {
    const again = { kind: 'separate' as const, request: { productId: 'p1', again: true } }
    const word = (job: object) => runningWord(mkItem({ job }))
    expect(word(again)).toBe('Cutting the product out again')
    expect(titleOf(row(done({ ...again, result: { cutBy: 'photoroom' } })))).toBe('Product cut out again')
    expect(titleOf(row({ ...failed('It broke.'), ...again }))).toBe('Cut-out stopped')
    expect(titleOf(row({ status: 'cancelled' as const, ...again }))).toBe('Cut-out cancelled')
    expect(word({ kind: 'separate', request: { productId: 'p1', again: false } })).toBe('Separating the product')
    expect(titleOf(row({ ...failed('It broke.'), kind: 'separate', request: { productId: 'p1' } }))).toBe(
      'Separation stopped'
    )
  })
  it('names an export', () => {
    const item = row(done({ kind: 'export' }))
    expect(titleOf(item)).toBe('Export ready')
    expect(actionOf(item)).toBe('Show export')
  })
  it('names a delivery, and takes the person to the export it was for', () => {
    const item = row(done({ kind: 'deliver', result: { delivered: 4, held: 1 } }))
    expect(titleOf(item)).toBe('Delivered')
    expect(actionOf(item)).toBe('Show export')
    expect(titleOf(row({ ...failed('Delivery stopped.'), kind: 'deliver' }))).toBe('Delivery stopped')
    // a delivery that stopped is read on the export, where Retry is: not "Open"
    expect(actionOf(row({ ...failed('Delivery stopped.'), kind: 'deliver' }))).toBe('Show export')
    expect(actionOf(row({ status: 'cancelled' as const, kind: 'deliver' }))).toBe('Show export')
    expect(titleOf(row({ status: 'cancelled' as const, kind: 'deliver' }))).toBe('Delivery cancelled')
  })
  it('says "<kind> stopped" with the first sentence of the error, and "Open"', () => {
    const stopped = (job: object) => titleOf(row({ ...failed('It broke.'), ...job }))
    expect(stopped({ kind: 'produce' })).toBe('Creating creatives stopped')
    expect(stopped({ kind: 'designLayout' })).toBe('New designs stopped')
    expect(stopped({ kind: 'designLayout', request: { fromLayoutId: 'x' } })).toBe('Revision stopped')
    expect(stopped({ kind: 'generateHero', request: { purpose: 'background' } })).toBe('Backdrops stopped')
    expect(stopped({ kind: 'generateHero', request: { purpose: 'product' } })).toBe('Product pictures stopped')
    expect(stopped({ kind: 'export' })).toBe('Export stopped')
    const item = row({ ...failed('It broke.\nSecond line.'), kind: 'export' })
    expect(sentenceOf(item, 0)).toBe('It broke.')
    expect(actionOf(item)).toBe('Open')
  })
  it('keeps the whole sentence of a stopped job for its title, where the line shows it cut', () => {
    const long = 'Delivery stopped at Tote bag: ' + Array.from({ length: 60 }, (_, i) => 'word' + i).join(' ')
    const item = row({ ...failed(long), kind: 'deliver' })
    expect(sentenceOf(item, 0).endsWith('...')).toBe(true)
    expect(sentenceOf(item, 0).length).toBeLessThan(long.length)
    expect(fullSentenceOf(item, 0)).toBe(long)
    // a job that did not fail, and a failure with no sentence, read as the line does
    expect(fullSentenceOf(row(done({ kind: 'export' })), 0)).toBe(sentenceOf(row(done({ kind: 'export' })), 0))
    expect(fullSentenceOf(row(failed()), 0)).toBe('Stopped with an error')
  })
  it('cuts a long error at a word', () => {
    const words = Array.from({ length: 60 }, (_, i) => 'word' + i).join(' ')
    const cut = firstLine(words)
    expect(cut.endsWith('...')).toBe(true)
    expect(cut.length).toBeLessThanOrEqual(163)
    expect(words.startsWith(cut.slice(0, -3))).toBe(true)
    expect(words.charAt(cut.length - 3)).toBe(' ')
    expect(firstLine('Short.')).toBe('Short.')
    expect(firstLine(undefined)).toBe('Stopped with an error')
  })
  it('keeps a cancelled job apart', () => {
    const item = row({ status: 'cancelled', kind: 'produce' })
    expect(titleOf(item)).toBe('Creating creatives cancelled')
    expect(sentenceOf(item, 0)).toBe('Cancelled')
  })
})

describe('the context line', () => {
  it('is the campaign, with the kind of design or the product before it', () => {
    expect(contextOf(mkItem({ job: { kind: 'produce' } }))).toBe('Summer Refresh')
    expect(contextOf(mkItem({ job: { kind: 'designLayout' } }))).toBe('New designs \u00b7 Summer Refresh')
    expect(contextOf(mkItem({ job: { kind: 'designLayout', request: { fromLayoutId: 'x' } } }))).toBe(
      'Revise \u00b7 Summer Refresh'
    )
    expect(contextOf(mkItem({ job: { kind: 'generateHero' }, subject: 'Larkwell Tonic' }))).toBe(
      'Larkwell Tonic \u00b7 Summer Refresh'
    )
    expect(contextOf(mkItem({ job: { kind: 'generateHero' } }))).toBe('Summer Refresh')
    expect(contextOf(mkItem({ job: { kind: 'separate' }, subject: 'Larkwell Tonic' }))).toBe(
      'Larkwell Tonic \u00b7 Summer Refresh'
    )
  })
  it('says so when the campaign is gone', () => {
    expect(contextOf(mkItem({ campaignName: undefined }))).toBe('This campaign was deleted')
  })
})

describe('where a notice takes the person', () => {
  const origin = (surface: string, path: string, more: object = {}) => ({ surface, path, ...more }) as never
  it('uses the recorded origin of each of the eight surfaces, with the intent for the surface there', () => {
    const cases: [string, string, object][] = [
      ['campaignCreatives', '/campaigns/c1', {}],
      ['briefDesign', '/campaigns/c1?focus=design', {}],
      ['matrixDesign', '/campaigns/c1', {}],
      ['editorDesign', '/campaigns/c1/editor/p/f/en', {}],
      ['picturesSheet', '/campaigns/c1/generate?product=p&well=backdrop', { purpose: 'background', well: 'backdrop' }],
      ['editorReplace', '/campaigns/c1/editor/p/f/en?layer=L1', { layerId: 'L1', purpose: 'hero' }],
      ['editorAdd', '/campaigns/c1/editor/p/f/en', { purpose: 'product' }],
      ['exportPage', '/campaigns/c1/export', {}]
    ]
    for (const [surface, path, more] of cases) {
      const place = placeOf(mkItem({ origin: origin(surface, path, more) }))
      expect(place?.path).toBe(path)
      expect(place?.state?.resumeJob).toEqual({ jobId: 'job1', surface, ...more })
    }
  })
  it('prefers the origin this page saw start the job', () => {
    const local = origin('exportPage', '/campaigns/c1/export')
    const place = placeOf(mkItem({ origin: origin('matrixDesign', '/campaigns/c1') }), local)
    expect(place?.path).toBe('/campaigns/c1/export')
  })
  it('works out the place from the job when no origin was recorded', () => {
    const at = (job: object) => placeOf(mkItem({ job }))
    expect(at({ kind: 'produce' })).toEqual({
      path: '/campaigns/c1',
      state: { resumeJob: { jobId: 'job1', surface: 'campaignCreatives' } }
    })
    expect(at({ kind: 'designLayout' })?.state?.resumeJob.surface).toBe('matrixDesign')
    expect(at({ kind: 'export' })?.path).toBe('/campaigns/c1/export')
    expect(at({ kind: 'deliver' })?.path).toBe('/campaigns/c1/export')
    expect(at({ kind: 'separate', request: { productId: 'tonic' } })).toEqual({ path: '/campaigns/c1/generate' })
    const backdrop = at({ kind: 'generateHero', request: { purpose: 'background', productId: 'tonic' } })
    expect(backdrop?.path).toBe('/campaigns/c1/generate?product=tonic&well=backdrop')
    expect(backdrop?.state?.resumeJob).toEqual({
      jobId: 'job1',
      surface: 'picturesSheet',
      purpose: 'background',
      well: 'backdrop'
    })
    expect(at({ kind: 'generateHero', request: { purpose: 'product', productId: 'tonic' } })?.path).toBe(
      '/campaigns/c1/generate?product=tonic&well=product'
    )
    // a hero picture has no sheet of its own: the Product pictures screen, with nothing to take up
    expect(at({ kind: 'generateHero' })).toEqual({ path: '/campaigns/c1/generate' })
  })
  it('has no place for a campaign that is gone', () => {
    expect(placeOf(mkItem({ campaignName: undefined }))).toBeUndefined()
  })
})

describe('the indicator', () => {
  const running = (counter = false) =>
    mkEntry(
      { job: { id: 'r' + Math.random(), kind: 'designLayout' } },
      counter
        ? [
            mkEvent(1, 'started'),
            mkEvent(2, 'creativeDone', { stage: 'composeAndCheck', data: { index: 2, total: 3 } })
          ]
        : []
    )
  const ended = (status: 'succeeded' | 'failed', seen = false) =>
    mkEntry({ job: { id: 'e' + Math.random(), status }, seen })

  it('is the quiet word when nothing runs and nothing is new', () => {
    expect(pillOf([])).toMatchObject({ state: 'idle', text: 'Activity', ariaLabel: 'Activity' })
    expect(pillOf([ended('succeeded', true)]).state).toBe('idle')
  })
  it('says what the one running job is, with its count only when the events carry a total', () => {
    expect(pillOf([running()])).toMatchObject({ state: 'running', text: 'Designing', ariaLabel: 'Activity: Designing' })
    expect(pillOf([running(true)])).toMatchObject({
      text: 'Designing \u00b7 2 of 3',
      lead: 'Designing',
      count: '2 of 3',
      ariaLabel: 'Activity: Designing, 2 of 3'
    })
  })
  it('counts several', () => {
    expect(pillOf([running(), running()])).toMatchObject({ text: '2 running', ariaLabel: 'Activity: 2 running' })
  })
  it('says ready, stopped or finished by what is waiting to be seen', () => {
    expect(pillOf([ended('succeeded')])).toMatchObject({ state: 'ready', text: '1 ready', tone: 'ok' })
    expect(pillOf([ended('failed'), ended('failed')])).toMatchObject({ text: '2 stopped', tone: 'block' })
    expect(pillOf([ended('failed'), ended('succeeded'), ended('succeeded')])).toMatchObject({
      text: '3 finished',
      tone: 'ok',
      ariaLabel: 'Activity: 3 finished'
    })
  })
  it('counts a cancelled job in neither', () => {
    expect(pillOf([mkEntry({ job: { status: 'cancelled' }, seen: false })]).state).toBe('idle')
  })
  it('tells both', () => {
    expect(pillOf([running(), ended('succeeded')])).toMatchObject({
      state: 'both',
      text: '1 running \u00b7 1 ready',
      ariaLabel: 'Activity: Designing; 1 ready'
    })
  })
})

describe('small words', () => {
  it('prefixes the window title', () => {
    expect(titlePrefix(0)).toBe('')
    expect(titlePrefix(3)).toBe('(3) ')
  })
  it('announces a notice and the work found on arrival', () => {
    const item = mkItem({ job: done({ kind: 'export' }) })
    expect(announceOf(item)).toBe('Export ready for Summer Refresh.')
    expect(announceOf({ ...item, campaignName: undefined })).toBe('Export ready.')
    expect(awayAnnouncement(2)).toBe('2 finished while you were away.')
  })
  it('reads clocks and ages', () => {
    expect(clock(72_000)).toBe('1:12')
    expect(clock(3_725_000)).toBe('1:02:05')
    const at = Date.parse('2026-06-12T12:00:00Z')
    expect(agoText('2026-06-12T11:59:40Z', at)).toBe('Just now')
    expect(agoText('2026-06-12T11:48:00Z', at)).toBe('12 min ago')
    expect(agoText('2026-06-12T09:30:00Z', at)).toMatch(/\d{2}:\d{2}$/)
    expect(agoText(undefined, at)).toBe('')
  })
  it('orders the notices newest finished first', () => {
    const a = mkEntry({ job: { id: 'a', status: 'succeeded', finishedAt: '2026-06-12T10:00:00Z' }, seen: false })
    const b = mkEntry({ job: { id: 'b', status: 'failed', finishedAt: '2026-06-12T11:00:00Z' }, seen: false })
    const c = mkEntry({ job: { id: 'c', status: 'succeeded', finishedAt: '2026-06-12T12:00:00Z' }, seen: false })
    expect(noticeEntries([a, b, c], ['a', 'b']).map((e) => e.item.job.id)).toEqual(['b', 'a'])
  })
})
