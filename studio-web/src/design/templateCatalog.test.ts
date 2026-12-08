import { afterEach, describe, expect, it, vi } from 'vitest'
import { campaignCandidates, campaignTemplates, forgetCandidates, forgetTemplates } from './templateCatalog'

const built = (id: string) => ({ id, name: id, description: '', categories: [], source: 'builtIn' })
const made = {
  id: 'made-v8co4768',
  name: 'Split Window',
  description: 'A picture window.',
  categories: [],
  source: 'made'
}

function stubFetch(answer: (url: string) => Response) {
  const urls: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      urls.push(url)
      return answer(url)
    })
  )
  return urls
}
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

afterEach(() => {
  forgetTemplates()
  forgetCandidates()
  vi.unstubAllGlobals()
})

describe('the layouts of a campaign (shared by the editor)', () => {
  it('is asked once per campaign, with the campaign, until a layout is accepted', async () => {
    const urls = stubFetch(() => json([built('diagonal'), made]))
    const a = await campaignTemplates('migasol-golden-mornings')
    await campaignTemplates('migasol-golden-mornings')
    expect(a.map((t) => t.source)).toEqual(['builtIn', 'made'])
    await campaignTemplates('summer-refresh')
    expect(urls).toEqual([
      '/api/templates?campaignId=migasol-golden-mornings',
      '/api/templates?campaignId=summer-refresh'
    ])
    forgetTemplates('migasol-golden-mornings')
    await campaignTemplates('migasol-golden-mornings')
    expect(urls).toHaveLength(3)
  })

  it('forgetTemplates() with no campaign drops every list: the next reader of each campaign asks again', async () => {
    const urls = stubFetch(() => json([built('diagonal'), made]))
    await campaignTemplates('a')
    await campaignTemplates('b')
    expect(urls).toHaveLength(2)
    forgetTemplates()
    await campaignTemplates('a')
    await campaignTemplates('b')
    expect(urls).toEqual([
      '/api/templates?campaignId=a',
      '/api/templates?campaignId=b',
      '/api/templates?campaignId=a',
      '/api/templates?campaignId=b'
    ])
  })

  it('does not keep an answer that failed', async () => {
    let fail = true
    const urls = stubFetch(() =>
      fail ? json({ error: { code: 'internal', message: 'no' } }, 500) : json([built('diagonal')])
    )
    await expect(campaignTemplates('c')).rejects.toThrow('no')
    fail = false
    await expect(campaignTemplates('c')).resolves.toHaveLength(1)
    expect(urls).toHaveLength(2)
  })
})

describe('the designs of a campaign that wait to be used or rejected (what the editor counts)', () => {
  it('is asked once per campaign, as its candidates, until forgotten', async () => {
    const urls = stubFetch(() => json({ items: [{ id: 'made-a' }, { id: 'made-b' }] }))
    expect((await campaignCandidates('c1')).items).toHaveLength(2)
    await campaignCandidates('c1')
    await campaignCandidates('c2')
    expect(urls).toEqual(['/api/layouts?campaignId=c1&status=candidate', '/api/layouts?campaignId=c2&status=candidate'])
    forgetCandidates('c1')
    await campaignCandidates('c1')
    expect(urls).toHaveLength(3)
    forgetCandidates()
    await campaignCandidates('c1')
    await campaignCandidates('c2')
    expect(urls).toHaveLength(5)
  })

  it('does not keep an answer that failed', async () => {
    let fail = true
    const urls = stubFetch(() =>
      fail ? json({ error: { code: 'internal', message: 'no' } }, 500) : json({ items: [] })
    )
    await expect(campaignCandidates('c')).rejects.toThrow('no')
    fail = false
    await expect(campaignCandidates('c')).resolves.toEqual({ items: [] })
    expect(urls).toHaveLength(2)
  })
})
