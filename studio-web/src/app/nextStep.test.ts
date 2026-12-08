import { describe, expect, it } from 'vitest'
import { nextStep } from './nextStep'
import { stepAddress, type StepKey } from './steps'
import { cell, counts, matrix, view } from '../shared/testing'

describe('nextStep', () => {
  it("names the brief first, with the pipeline's own message as the reason", () => {
    const v = view({ problems: ['at least two products are required, but the brief has 1'] })
    expect(nextStep({ view: v, exportCount: 0 })).toMatchObject({
      step: 1,
      title: 'Complete the brief',
      why: 'at least two products are required, but the brief has 1',
      action: { label: 'Open the brief', hereLabel: 'Show me', to: '/campaigns/golden?focus=problem', here: true },
      page: '/campaigns/golden'
    })
  })

  it('offers "Show me" on the brief itself, where the button keeps working (ruling G2), and "Open the brief" elsewhere', () => {
    const action = nextStep({ view: view({ problems: ['x'] }), exportCount: 0 })?.action
    expect(action).toMatchObject({
      label: 'Open the brief',
      hereLabel: 'Show me',
      here: true,
      to: '/campaigns/golden?focus=problem'
    })
    // no other action says "here": every other button leaves the page it is on
    const others = [
      view({ heroes: { pancake: 'none', syrup: 'photo' } }),
      view({ counts: counts({ documents: 0 }) }),
      view({ counts: counts({ reviewed: 0 }) }),
      view({ counts: counts({ approved: 8, reviewed: 8 }) })
    ]
    for (const v of others) expect(nextStep({ view: v, exportCount: 0 })?.action?.here).toBeUndefined()
  })

  it('opens the brief at its first problem', () => {
    expect(nextStep({ view: view({ problems: ['x'] }), exportCount: 0 })?.action?.to).toBe(
      '/campaigns/golden?focus=problem'
    )
  })

  it('asks for a picture by product name and opens that product on the Hero pictures screen', () => {
    const one = view({ heroes: { pancake: 'photo', syrup: 'none' } })
    expect(nextStep({ view: one, exportCount: 0 })).toMatchObject({
      step: 2,
      title: 'Add a picture for Syrup',
      action: { label: 'Add picture', to: '/campaigns/golden/generate?product=syrup' },
      page: '/campaigns/golden/generate'
    })
    const none = view({ heroes: { pancake: 'none', syrup: 'none' } })
    expect(nextStep({ view: none, exportCount: 0 })).toMatchObject({
      title: 'Add pictures for 2 products',
      action: { label: 'Add pictures', to: '/campaigns/golden/generate' }
    })
  })

  it('cuts a long product name, not the sentence around it', () => {
    const long = 'Zone Iced Tea with a really very long name indeed'
    const v = view({
      campaign: {
        brief: {
          ...view().campaign.brief,
          products: [
            { id: 'z', name: long, description: '' },
            { id: 'p', name: 'Pancake Mix', description: '' }
          ]
        }
      },
      heroes: { z: 'none', p: 'photo' }
    })
    const title = nextStep({ view: v, exportCount: 0 })?.title ?? ''
    expect(title).toBe('Add a picture for Zone Iced Tea with a re\u2026')
  })

  it('asks for a stand-in to be replaced before anything after it, and opens that product', () => {
    const v = view({ heroes: { pancake: 'standIn', syrup: 'photo' }, counts: counts({ reviewed: 8, approved: 0 }) })
    expect(nextStep({ view: v, exportCount: 0 })).toMatchObject({
      step: 2,
      title: 'Replace stand-in picture for Pancake Mix',
      action: { label: 'Replace picture', to: '/campaigns/golden/generate?product=pancake' },
      page: '/campaigns/golden/generate'
    })
    const both = view({ heroes: { pancake: 'standIn', syrup: 'standIn' } })
    expect(nextStep({ view: both, exportCount: 0 })).toMatchObject({
      title: 'Replace 2 stand-in pictures',
      action: { label: 'Replace pictures', to: '/campaigns/golden/generate' }
    })
    // with no creative yet a stand-in the person chose is a picture: the next step is to create them (W2.3)
    const none = view({ heroes: { pancake: 'standIn', syrup: 'standIn' }, counts: counts({ documents: 0 }) })
    expect(nextStep({ view: none, exportCount: 0 })).toMatchObject({
      step: 3,
      title: 'Create the 8 creatives',
      action: { label: 'Create creatives', run: 'create' },
      page: '/campaigns/golden'
    })
    expect(
      nextStep({
        view: view({ heroes: { pancake: 'standIn', syrup: 'photo' }, counts: counts({ documents: 0 }) }),
        exportCount: 0
      })?.action?.label
    ).toBe('Create creatives')
    // a missing hero is asked for before a stand-in is replaced
    const mixed = view({ heroes: { pancake: 'standIn', syrup: 'none' } })
    expect(nextStep({ view: mixed, exportCount: 0 })?.title).toBe('Add a picture for Syrup')
  })

  it('points the Assets step at Hero pictures, every other step at its own screen', () => {
    expect(['brief', 'assets', 'design', 'review', 'export'].map((k) => stepAddress('golden', k as StepKey))).toEqual([
      '/campaigns/golden',
      '/campaigns/golden/generate',
      '/campaigns/golden',
      '/campaigns/golden/review',
      '/campaigns/golden/export'
    ])
  })

  it('offers to create the creatives that do not exist yet (what the button does is createDoes: see createFlow.test.ts)', () => {
    const v = view({ counts: counts({ documents: 0 }) })
    expect(nextStep({ view: v, exportCount: 0 })).toMatchObject({
      step: 3,
      title: 'Create the 8 creatives',
      action: { label: 'Create creatives', run: 'create' },
      page: '/campaigns/golden'
    })
    const some = view({ counts: counts({ documents: 5 }) })
    expect(nextStep({ view: some, exportCount: 0 })).toMatchObject({
      title: 'Create the 3 missing creatives',
      action: { label: 'Create missing', run: 'create' }
    })
  })

  it('does not offer to create creatives that failed; it names the failure', () => {
    const v = view({ counts: counts({ documents: 7, failed: 1 }) })
    const failure = {
      templateId: 'arch',
      formatId: 'story',
      productId: 'pancake',
      locale: 'en',
      slot: 'headline',
      reason: 'the headline needs 3 lines; this column allows 2'
    }
    const m = matrix([cell({ exists: false, failure })])
    expect(nextStep({ view: v, matrix: m, exportCount: 0 })).toMatchObject({
      step: 3,
      title: '1 creative could not be laid out',
      why: 'the headline needs 3 lines; this column allows 2',
      action: { label: 'See what does not fit', to: '/campaigns/golden' }
    })
    expect(JSON.stringify(nextStep({ view: v, matrix: m, exportCount: 0 }))).not.toMatch(/matrix/i)
  })

  it('puts blocking issues before approvals and says why export waits', () => {
    const v = view({ counts: counts({ blocking: 2, approved: 3, reviewed: 8 }) })
    expect(nextStep({ view: v, exportCount: 0 })).toMatchObject({
      step: 4,
      title: 'Fix 2 creatives in Review',
      action: { to: '/campaigns/golden/review' },
      page: '/campaigns/golden/review'
    })
  })

  it("asks for a first review only when nothing has been reviewed (the studio's count, not the matrix)", () => {
    expect(nextStep({ view: view({ counts: counts({ reviewed: 0 }) }), exportCount: 0 })?.title).toBe(
      'Review the 8 creatives'
    )
    expect(nextStep({ view: view({ counts: counts({ reviewed: 8 }) }), exportCount: 0 })?.title).toBe(
      'Approve the 8 creatives'
    )
  })

  it('asks for a new review of creatives edited since their last one, naming the action', () => {
    const v = view({ counts: counts({ documents: 3, expected: 3, reviewed: 1 }) })
    expect(nextStep({ view: v, exportCount: 0 })).toMatchObject({
      step: 4,
      title: 'Review 2 creatives again',
      action: { label: 'Review creatives', to: '/campaigns/golden/review' }
    })
    expect(
      nextStep({ view: view({ counts: counts({ blocking: 1, reviewed: 8 }) }), exportCount: 0 })?.action?.label
    ).toBe('Fix in review')
  })

  it('mentions warnings only when there are some', () => {
    const v = view({ counts: counts({ approved: 5, warnings: 1, reviewed: 8 }) })
    expect(nextStep({ view: v, exportCount: 0 })).toMatchObject({
      title: 'Approve the remaining 3 creatives',
      why: '1 creative has a warning to read first.'
    })
    const clean = view({ counts: counts({ approved: 5, reviewed: 8 }) })
    expect(nextStep({ view: clean, exportCount: 0 })?.why).toBeUndefined()
  })

  it('says "Fix 1 creative in Review", never "blocking issue" (W2.4)', () => {
    const one = nextStep({ view: view({ counts: counts({ blocking: 1, reviewed: 8 }) }), exportCount: 0 })
    expect(one).toMatchObject({
      title: 'Fix 1 creative in Review',
      why: 'A creative that is to fix cannot be approved yet.'
    })
    expect(JSON.stringify(one)).not.toMatch(/block/i)
  })

  it('moves to export, then reports the path as done', () => {
    const v = view({ counts: counts({ approved: 8, reviewed: 8 }) })
    expect(nextStep({ view: v, exportCount: 0 })).toMatchObject({
      step: 5,
      title: 'Export the 8 approved creatives',
      action: { to: '/campaigns/golden/export' }
    })
    expect(nextStep({ view: v, exportCount: 1 })).toMatchObject({ done: true })
  })

  it("says on which screen each step's work is done, so the band can drop its button there", () => {
    const at = (v: ReturnType<typeof view>) => nextStep({ view: v, exportCount: 0 })?.page
    expect(at(view({ counts: counts({ reviewed: 0 }) }))).toBe('/campaigns/golden/review')
    expect(at(view({ counts: counts({ documents: 0 }) }))).toBe('/campaigns/golden')
    expect(at(view({ counts: counts({ approved: 8, reviewed: 8 }) }))).toBe('/campaigns/golden/export')
  })
})
