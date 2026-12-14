import { readdirSync, readFileSync } from 'node:fs'
import { describe, expect, it, vi } from 'vitest'
import { keysChanged, keysVersion, subscribeKeys } from './keysVersion'

describe('the change count of the provider keys', () => {
  it('tells every subscriber once for each change, and the count goes up by one', () => {
    const a = vi.fn()
    const b = vi.fn()
    const offA = subscribeKeys(a)
    const offB = subscribeKeys(b)
    const before = keysVersion()
    keysChanged()
    expect([a.mock.calls.length, b.mock.calls.length, keysVersion() - before]).toEqual([1, 1, 1])
    offA()
    keysChanged()
    expect([a.mock.calls.length, b.mock.calls.length, keysVersion() - before]).toEqual([1, 2, 2])
    offB()
  })

  it('does not tell a subscriber that has taken itself away', () => {
    const l = vi.fn()
    subscribeKeys(l)()
    keysChanged()
    expect(l).not.toHaveBeenCalled()
  })
})

describe('every screen that reads the providers', () => {
  const readers: [string, RegExp][] = [
    [
      '../design/useMakerAvailability.ts',
      /listProviders\(\{ signal \}\), \[keys\]\)[\s\S]*listProviders\(\{ signal \}\)\), \[i\.writer === undefined, keys\]\)/
    ],
    ['../pictures/GeneratePanel.tsx', /listProviders\(\{ signal \}\), \[keys\]\)/],
    ['../pictures/usePhotoroom.ts', /listProviders\(\{ signal \}\), \[keys\]\)/],
    ['../design/MatrixDesign.tsx', /getCampaignDesign\(campaignId, \{ signal \}\), \[[^\]]*, keys\]\)/],
    ['../campaign-page/creatives/useCreateProduction.ts', /listProviders\(\{ signal \}\), \[keys\]\)/]
  ]

  it('has the change count among the dependencies of its read, so a saved or removed key is read at once without a reload', () => {
    for (const [path, pattern] of readers) {
      const code = readFileSync(new URL(path, import.meta.url), 'utf8')
      expect(code, path).toContain('useKeysVersion()')
      expect(code, path).toMatch(pattern)
    }
  })

  it('covers every use of the providers list and of the design view', () => {
    const users = readers.map(([path]) => path)
    const found = ['listProviders(', 'getCampaignDesign(']
    // the files of the app that read either; a new reader must be added above
    const src = new URL('..', import.meta.url)
    const all = (dir: URL): URL[] => {
      const out: URL[] = []
      for (const e of readdirSync(dir, { withFileTypes: true })) {
        const u = new URL(e.name + (e.isDirectory() ? '/' : ''), dir)
        if (e.isDirectory()) out.push(...all(u))
        else if (/\.tsx?$/.test(e.name) && !/\.test\.|^testing\./.test(e.name)) out.push(u)
      }
      return out
    }
    const reading = all(src)
      .filter((u) => !u.pathname.includes('/api/') && found.some((f) => readFileSync(u, 'utf8').includes(f)))
      .map((u) => '..' + u.pathname.slice(src.pathname.length - 1))
      .sort()
    expect(reading).toEqual([...users].sort())
  })
})
