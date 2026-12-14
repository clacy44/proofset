import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { CheckOutcome, ReviewResult } from '../api/types'
import { cell } from '../shared/testing'
import { Outcomes } from './Outcomes'
import { buildRows, tallyStates } from './reviewModel'
import {
  blockingCauses,
  CHECK_NAMES,
  checkName,
  flagCount,
  groupByProduct,
  groupCounts,
  groupOutcomes,
  missingNote,
  passedLine,
  reasonLine,
  sharedReasons,
  shortReason,
  tallyResults
} from './outcomeWords'

const out = (check: string, status: CheckOutcome['status'], over: Partial<CheckOutcome> = {}): CheckOutcome => ({
  check,
  status,
  message: check + ' said ' + status + '.',
  ...over
})
const result = (over: Partial<ReviewResult> = {}): ReviewResult => ({
  key: 'pancake/story/en',
  revision: 1,
  reviewedAt: '2026-12-05T06:00:00Z',
  worst: 'pass',
  outcomes: [],
  ...over
})

describe('flagCount', () => {
  const outs = [out('a', 'blocking'), out('b', 'warning'), out('c', 'warning'), out('d', 'pass')]
  it('counts the blocking outcomes of a blocked creative and the warnings of one that warns', () => {
    expect(flagCount('blocked', outs)).toBe(1)
    expect(flagCount('warning', outs)).toBe(2)
  })
  it('counts nothing for any other state', () => {
    for (const s of ['passed', 'approved', 'notReviewed', 'outOfDate', 'notChecked'] as const)
      expect(flagCount(s, outs)).toBe(0)
    expect(flagCount(undefined, outs)).toBe(0)
  })
})

describe('what blocks an approval', () => {
  it('makes one cause of the stand-in picture, one of every layer and one of the rest; a picture or logo that will not load is its layer', () => {
    const causes = blockingCauses([
      out('placeholder_image', 'blocking', { layerId: 'hero' }),
      out('missing_image', 'blocking', { layerId: 'hero' }),
      out('legal_prohibited_word', 'blocking', { layerId: 'headline' }),
      out('text_overflow', 'blocking', { layerId: 'headline' }),
      out('required_content', 'blocking', { layerId: 'legal' }),
      out('something_new', 'blocking'),
      out('text_squeezed', 'warning', { layerId: 'subhead' }),
      out('safe_area', 'pass')
    ])
    expect(causes).toEqual([
      { id: 'picture', kind: 'picture' },
      { id: 'layer:hero', kind: 'layer', layerId: 'hero' },
      { id: 'layer:headline', kind: 'layer', layerId: 'headline' },
      { id: 'layer:legal', kind: 'layer', layerId: 'legal' },
      { id: 'creative', kind: 'creative' }
    ])
  })
  it('sends a missing picture that names no layer to the creative, not to the hero pictures', () => {
    expect(blockingCauses([out('missing_image', 'blocking')])).toEqual([{ id: 'creative', kind: 'creative' }])
    expect(
      blockingCauses([
        out('missing_image', 'blocking', { layerId: 'logo' }),
        out('placeholder_image', 'blocking', { layerId: 'hero' })
      ])
    ).toEqual([
      { id: 'layer:logo', kind: 'layer', layerId: 'logo' },
      { id: 'picture', kind: 'picture' }
    ])
  })
  it('has none for a creative that nothing blocks', () => {
    expect(blockingCauses([out('a', 'warning'), out('b', 'notChecked'), out('c', 'pass')])).toEqual([])
  })
})

describe('words', () => {
  it('names a check in plain words, and makes an unknown id readable', () => {
    expect(checkName('text_squeezed')).toBe('Text size')
    expect(checkName('copy_spacing')).toBe('Copy spacing')
    expect(checkName('generated_lettering')).toBe('Lettering in generated pictures')
    expect(checkName('placeholder_image')).toBe('Stand-in picture')
    expect(checkName('some_new_check')).toBe('Some new check')
  })

  it('groups outcomes under the words of the vocabulary, worst first, leaving out an empty group', () => {
    const groups = groupOutcomes([
      out('a', 'pass'),
      out('b', 'warning'),
      out('c', 'blocking'),
      out('d', 'notChecked'),
      out('e', 'pass')
    ])
    expect(groups.map((g) => g.title)).toEqual(['To fix', 'To look at', 'Passed'])
    expect(groups[1]?.outcomes.map((o) => o.check)).toEqual(['b', 'd']) // a warning and something not checked are one group, the warning first
    expect(groups[2]?.outcomes).toHaveLength(2)
    expect(groupOutcomes([out('x', 'notChecked'), out('y', 'warning')])[0]?.outcomes.map((o) => o.check)).toEqual([
      'y',
      'x'
    ])
  })

  it("gives one line of reason for each state, from the studio's own sentence", () => {
    const r = result({
      outcomes: [out('x', 'blocking', { message: 'No logo.' }), out('y', 'blocking', { message: 'No headline.' })],
      worst: 'blocking'
    })
    expect(reasonLine({ cell: cell({ worst: 'blocking' }), state: 'blocked', result: r })).toBe('No logo. (and 1 more)')
    expect(reasonLine({ cell: cell(), state: 'notReviewed', result: null })).toBe('Not reviewed yet.')
    expect(
      reasonLine({ cell: cell(), state: 'outOfDate', result: result({ stale: true, staleReason: 'creativeChanged' }) })
    ).toBe('Changed since the review.')
    expect(
      reasonLine({ cell: cell({ worst: 'notChecked', approved: true }), state: 'approved', result: undefined })
    ).toBe('Approved with something not checked.')
    // no outcome to quote, and an approval that went through with a failed check: the states' own words, never "blocking"
    expect(reasonLine({ cell: cell({ worst: 'blocking' }), state: 'blocked', result: undefined })).toBe(
      'A check failed.'
    )
    expect(
      reasonLine({ cell: cell({ worst: 'blocking', approved: true }), state: 'approved', result: undefined })
    ).toBe('Approved with something to fix.')
  })

  it('reports a run in the words of the summary, and what is not created', () => {
    expect(
      tallyResults([
        { worst: 'blocking' },
        { worst: 'warning' },
        { worst: 'warning' },
        { worst: 'notChecked' },
        { worst: 'pass' },
        { worst: 'info' }
      ])
    ).toBe('1 to fix, 3 to look at, 2 ready')
    // zero counts are left out; a warning and a check not made are one count, as in the top bar's tally
    expect(tallyResults([{ worst: 'warning' }, { worst: 'pass' }])).toBe('1 to look at, 1 ready')
    expect(tallyResults([{ worst: 'blocking' }, { worst: 'blocking' }])).toBe('2 to fix')
    expect(tallyResults([])).toBe('')
    // an approval that counts wins over what the checks found: an approved creative is never "ready" or "to look at"
    const approval = { revision: 1, approvedAt: '2026-12-01T10:00:00Z' }
    expect(tallyResults([{ worst: 'pass', approval }, { worst: 'pass' }])).toBe('1 ready, 1 approved')
    expect(tallyResults([{ worst: 'warning', approval }])).toBe('1 approved')
    expect(missingNote(60, 60)).toBeUndefined()
    expect(missingNote(60, 59)).toBe('1 creative is not created yet, so it is not part of the review.')
  })
})

describe('the outcome list', () => {
  const layers = new Map([['headline', 'Headline']])
  const html = (props: Partial<Parameters<typeof Outcomes>[0]>) =>
    renderToStaticMarkup(
      <Outcomes outcomes={[]} layers={layers} layerAction="Open in the editor" onLayer={() => undefined} {...props} />
    )

  it("shows the check, the studio's sentence and the layer it names, and not the numbers an engineer measured", () => {
    const markup = html({
      outcomes: [
        out('text_squeezed', 'warning', {
          message: 'The headline was reduced.',
          layerId: 'headline',
          measured: '12.0 px',
          limit: '14.0 px'
        })
      ]
    })
    expect(markup).toContain('Text size')
    expect(markup).toContain('The headline was reduced.')
    expect(markup).not.toContain('Measured')
    expect(markup).not.toContain('12.0 px')
    expect(markup).toContain('Layer: <b>Headline</b>')
    expect(markup).toContain('Open in the editor')
    expect(markup).toContain('Warning')
  })

  it('leaves the button of a blocking outcome to the foot of the panel when asked', () => {
    const blocking = [out('legal_prohibited_word', 'blocking', { layerId: 'headline' })]
    expect(html({ outcomes: blocking })).toContain('Open in the editor')
    expect(html({ outcomes: blocking, actOnBlocking: false })).not.toContain('Open in the editor')
    expect(
      html({ outcomes: [out('text_squeezed', 'warning', { layerId: 'headline' })], actOnBlocking: false })
    ).toContain('Open in the editor')
  })

  it('says so when the layer it names is not in the creative, and offers no button for it', () => {
    const markup = html({ outcomes: [out('text_squeezed', 'warning', { layerId: 'subheadline' })] })
    expect(markup).toContain('a layer this creative does not have')
    expect(markup).not.toContain('Open in the editor')
  })

  it('names an item the layout left out in plain words, with no layer to open and no word of a missing layer', () => {
    const markup = html({
      outcomes: [
        out('layout_dropped', 'info', {
          layerId: 'badge',
          message: 'The badge was left out: too small for its words.'
        }),
        out('layout_dropped', 'info', { layerId: 'rider-2', message: 'The rider-2 layer was left out: no room.' })
      ]
    })
    expect(markup).toContain('Left out: <b>Badge</b>')
    expect(markup).toContain('Left out: <b>Decoration 2</b>')
    expect(markup).toContain('The badge was left out: too small for its words.')
    expect(markup).not.toContain('does not have')
    expect(markup).not.toContain('Open in the editor')
    // control: the same ids under a check that is not about what the layout left out are a real mismatch, as before
    const mismatch = html({ outcomes: [out('text_squeezed', 'warning', { layerId: 'badge' })] })
    expect(mismatch).toContain('a layer this creative does not have')
    expect(mismatch).not.toContain('Left out:')
  })

  it('takes the kind of a rider that was left out from the studio sentence, and keeps "Decoration N" where the sentence does not name one', () => {
    const named = html({
      outcomes: [
        out('layout_dropped', 'info', {
          layerId: 'rider-1',
          message:
            "The rider-1 layer was left out: the seam's band was left out: it would lie over the badge or the logo."
        }),
        out('layout_dropped', 'info', {
          layerId: 'rider-3',
          message:
            "The rider-3 layer was left out: the seam's outline was left out: it has no room clear of the words and the product."
        }),
        out('layout_dropped', 'info', { layerId: 'rider-2', message: 'The rider-2 layer was left out: no room.' })
      ]
    })
    expect(named).toContain('Left out: <b>Seam band</b>')
    expect(named).toContain('Left out: <b>Seam outline</b>')
    expect(named).toContain('Left out: <b>Decoration 2</b>')
    expect(named).not.toContain('Decoration 1')
  })

  it('keeps the layer of a left-out item that the creative does have, with its button', () => {
    const markup = html({ outcomes: [out('layout_dropped', 'info', { layerId: 'headline' })] })
    expect(markup).toContain('Layer: <b>Headline</b>')
    expect(markup).toContain('Open in the editor')
    expect(markup).not.toContain('Left out:')
  })

  it('reads a check the studio could not run as "Not checked", with its own sentence', () => {
    const markup = html({
      outcomes: [out('generated_lettering', 'notChecked', { message: 'Lettering inside it is not checked.' })]
    })
    expect(markup).toContain('Not checked')
    expect(markup).toContain('Lettering inside it is not checked.')
    expect(markup).not.toContain('Passed')
  })
})

describe('one line of why, and what is said once', () => {
  const blocked = (message: string) =>
    result({
      worst: 'blocking',
      outcomes: [out('placeholder_image', 'blocking', { message, layerId: 'backdrop' }), out('safe_area', 'pass')]
    })
  const rowOf = (
    key: string,
    productId: string,
    state: Parameters<typeof reasonLine>[0]['state'],
    r: ReturnType<typeof result> | null | undefined,
    over: Parameters<typeof cell>[0] = {}
  ) => ({ cell: { ...cell({ key, productId, ...over }), revision: 1 }, state, result: r })

  it('names the check that decides the state, and how many more there are, never the whole sentence', () => {
    expect(shortReason(rowOf('a/s/en', 'a', 'blocked', blocked('"Backdrop" is a stand-in.')))).toBe('Stand-in picture')
    const two = result({
      worst: 'blocking',
      outcomes: [out('placeholder_image', 'blocking'), out('legal_prohibited_word', 'blocking')]
    })
    expect(shortReason(rowOf('a/s/en', 'a', 'blocked', two))).toBe('Stand-in picture and 1 more')
    expect(
      shortReason(
        rowOf('a/s/en', 'a', 'warning', result({ worst: 'warning', outcomes: [out('text_squeezed', 'warning')] }))
      )
    ).toBe('Text size')
    expect(
      shortReason(
        rowOf(
          'a/s/en',
          'a',
          'notChecked',
          result({ worst: 'notChecked', outcomes: [out('generated_lettering', 'notChecked')] })
        )
      )
    ).toBe('Lettering in generated pictures not checked')
  })

  it("says why a creative needs a review in a few words, with the studio's reason, and makes none up", () => {
    expect(
      shortReason(rowOf('a/s/en', 'a', 'outOfDate', result({ stale: true, staleReason: 'creativeChanged' })))
    ).toBe('Changed since the review')
    expect(
      shortReason(rowOf('a/s/en', 'a', 'outOfDate', result({ stale: true, staleReason: 'brandKitChanged' })))
    ).toBe('Brand kit changed')
    expect(shortReason(rowOf('a/s/en', 'a', 'outOfDate', result({ stale: true })))).toBe('Needs a new review')
    expect(shortReason(rowOf('a/s/en', 'a', 'notReviewed', null))).toBe('Not reviewed yet')
  })

  it('has nothing to say for a creative whose state says it all, and falls back to plain words when no outcome is at hand', () => {
    expect(shortReason(rowOf('a/s/en', 'a', 'passed', result(), { worst: 'pass' }))).toBe('')
    expect(shortReason(rowOf('a/s/en', 'a', 'approved', undefined, { worst: 'pass', approved: true }))).toBe('')
    expect(shortReason(rowOf('a/s/en', 'a', 'approved', undefined, { worst: 'warning', approved: true }))).toBe(
      'Approved with a warning'
    )
    expect(shortReason(rowOf('a/s/en', 'a', 'blocked', undefined))).toBe('A check failed')
    expect(shortReason(rowOf('a/s/en', 'a', 'unknown', undefined))).toBe('')
  })

  it('says a reason that two or more rows share once, with the count, and the sentence when it is the same on all of them', () => {
    const rows = [
      rowOf('a/s/en', 'a', 'blocked', blocked('"Backdrop" is a stand-in.')),
      rowOf('a/t/en', 'a', 'blocked', blocked('"Backdrop" is a stand-in.')),
      rowOf('b/s/en', 'b', 'blocked', blocked('"Hero" is a stand-in.')),
      rowOf('b/t/en', 'b', 'outOfDate', result({ stale: true, staleReason: 'creativeChanged' })),
      rowOf('c/s/en', 'c', 'passed', result(), { worst: 'pass' })
    ]
    expect(sharedReasons(rows)).toEqual([{ words: 'Stand-in picture', count: 3, state: 'toFix' }])
    expect(sharedReasons(rows.slice(0, 2))).toEqual([
      { words: 'Stand-in picture', count: 2, state: 'toFix', sentence: '"Backdrop" is a stand-in.' }
    ])
  })

  it('shares nothing when every reason differs, when one row is shown, or when the state says it all', () => {
    expect(sharedReasons([])).toEqual([])
    expect(sharedReasons([rowOf('a/s/en', 'a', 'blocked', blocked('x'))])).toEqual([])
    expect(
      sharedReasons([
        rowOf('a/s/en', 'a', 'passed', result(), { worst: 'pass' }),
        rowOf('b/s/en', 'b', 'passed', result(), { worst: 'pass' })
      ])
    ).toEqual([])
  })
})

describe('the list by product', () => {
  const rows = buildRows(
    [
      cell({ key: 'a/s/en', productId: 'a', worst: 'pass' }),
      cell({ key: 'b/s/en', productId: 'b', worst: 'blocking' }),
      cell({ key: 'a/t/en', productId: 'a', formatId: 't', worst: 'blocking' }),
      cell({ key: 'z/s/en', productId: 'z', worst: 'warning' })
    ].map((c) => ({ ...c, revision: 1 })),
    () => undefined
  )

  it("groups the rows by product in the campaign's own order, each group keeping the most-in-need-first order, and a product it does not name comes last", () => {
    const groups = groupByProduct(rows, ['b', 'a'])
    expect(groups.map((g) => g.productId)).toEqual(['b', 'a', 'z'])
    expect(groups[1]?.rows.map((r) => r.cell.key)).toEqual(['a/t/en', 'a/s/en']) // blocked before passed
    expect(groups.flatMap((g) => g.rows)).toHaveLength(rows.length)
  })

  it('counts what each group is in, worst first, leaving out what nobody is in', () => {
    const [a] = groupByProduct(rows, ['a'])
    expect(groupCounts(a!.tally)).toBe('1 to fix, 1 ready')
    expect(groupCounts(tallyStates([]))).toBe('')
    const review = buildRows([{ ...cell({ key: 'q/s/en', productId: 'q' }), revision: 1 }], () => null)
    expect(groupCounts(tallyStates(review))).toBe('1 needs review')
  })
})

describe('the checks that passed', () => {
  const layers = new Map<string, string>()
  const html = (outcomes: CheckOutcome[]) =>
    renderToStaticMarkup(
      <Outcomes outcomes={outcomes} layers={layers} layerAction="Go to layer" onLayer={() => undefined} />
    )

  it('says them as one line, and says "All" only when nothing else was found', () => {
    expect(passedLine(15, true)).toBe('All 15 checks passed')
    expect(passedLine(14, false)).toBe('14 checks passed')
    expect(passedLine(1, false)).toBe('1 check passed')
  })

  it('keeps them behind one closed line that names the checks and repeats no sentence, also when they are all there is', () => {
    const passed = [
      out('legal_prohibited_word', 'pass', { message: 'No prohibited word appears in the copy.' }),
      out('safe_area', 'pass', { message: 'Everything is inside the safe area.' })
    ]
    for (const markup of [html(passed), html([...passed, out('text_squeezed', 'warning')])]) {
      expect(markup).toContain('<details')
      expect(markup).not.toMatch(/<details[^>]* open/)
      expect(markup).toContain('Legal check')
      expect(markup).toContain('Safe area')
      expect(markup).not.toContain('<p>No prohibited word')
    }
    expect(html(passed)).toContain('All 2 checks passed')
    expect(html([...passed, out('text_squeezed', 'warning')])).toContain('2 checks passed')
    expect(html([...passed, out('text_squeezed', 'warning')])).not.toContain('All 2')
  })

  it('shows what needs a person open, with its sentence', () => {
    const markup = html([
      out('text_squeezed', 'warning', { message: 'The headline was reduced.' }),
      out('safe_area', 'pass')
    ])
    expect(markup).toContain('<p>The headline was reduced.</p>')
    expect(markup).toContain('To look at')
  })
})

describe('machine translation', () => {
  // The server's machine_translated is INFO (pipeline/check/Review.kt): it marks the words until a person checks them and does not block an approval.
  it('is a note, not a cause that stops an approval', () => {
    const note = out('machine_translated', 'info', { layerId: 'headline' })
    expect(blockingCauses([note])).toEqual([])
    expect(groupOutcomes([note]).map((g) => [g.status, g.title])).toEqual([['info', 'Notes']])
    expect(checkName('machine_translated')).toBe('Machine translation')
  })
})

describe('every check the studio can report has a name', () => {
  // The ids of every CheckOutcome the studio can emit, read from the Kotlin source: pipeline/check/Review.kt (legal_prohibited_word, placeholder_image, logo_present,
  // machine_translated, product_fidelity, generated_lettering, layout_finished, and the checks it passes on from DocumentChecks.kt), studio/review/SeveralThings.kt (product_pieces), pipeline/check/document/DocumentChecks.kt (required_content, missing_image,
  // missing_glyphs, font_fallback, text_overflow, copy_spacing, safe_area, product_safe_area, logo_min_size, logo_readable, text_contrast, image_resolution, layout_dropped, text_squeezed) and
  // pipeline/check/BrandCheck.kt (logo_present, brand_color_used). When a check is added there, add its id here and a name in CHECK_NAMES.
  const SERVER_CHECK_IDS = [
    'legal_prohibited_word',
    'required_content',
    'missing_image',
    'placeholder_image',
    'missing_glyphs',
    'text_overflow',
    'copy_spacing',
    'safe_area',
    'product_safe_area',
    'logo_present',
    'text_contrast',
    'logo_min_size',
    'logo_readable',
    'brand_color_used',
    'font_fallback',
    'image_resolution',
    'layout_dropped',
    'text_squeezed',
    'layout_finished',
    'machine_translated',
    'product_fidelity',
    'product_pieces',
    'generated_lettering'
  ]

  it('has a plain name for each id, not the id made readable by the fallback', () => {
    const unnamed = SERVER_CHECK_IDS.filter((id) => !(id in CHECK_NAMES))
    expect(unnamed).toEqual([])
    for (const id of SERVER_CHECK_IDS) expect(checkName(id)).toBe(CHECK_NAMES[id])
  })

  it('names no id the studio does not report', () => {
    expect(Object.keys(CHECK_NAMES).filter((id) => !SERVER_CHECK_IDS.includes(id))).toEqual([])
  })
})

describe('a logo that stands on the photograph, and the product against the bands the app covers', () => {
  const LOGO_ON_PHOTO = 'The logo stands on the photograph, where its contrast is not measured: look at it.'
  const html = (outcomes: CheckOutcome[]) =>
    renderToStaticMarkup(
      <Outcomes outcomes={outcomes} layers={new Map()} layerAction="Open in the editor" onLayer={() => undefined} />
    )

  it('puts a logo_readable that was not checked under what a person should look at, with its sentence, and does not count it as passed', () => {
    const outcomes = [
      out('logo_readable', 'notChecked', { message: LOGO_ON_PHOTO }),
      out('text_contrast', 'pass'),
      out('logo_present', 'pass')
    ]
    const groups = groupOutcomes(outcomes)
    expect(groups.map((g) => g.title)).toEqual(['To look at', 'Passed'])
    expect(groups[0]?.outcomes.map((o) => o.check)).toEqual(['logo_readable'])
    expect(groups[1]?.outcomes.map((o) => o.check)).toEqual(['text_contrast', 'logo_present'])
    const markup = html(outcomes)
    expect(markup).toContain('Logo readable')
    expect(markup).toContain(LOGO_ON_PHOTO)
    expect(markup).toContain('Not checked')
    expect(markup).toContain('2 checks passed')
    expect(tallyResults([{ worst: 'notChecked' }])).toBe('1 to look at')
  })

  it('names product_safe_area in plain words for each of its three statuses', () => {
    expect(CHECK_NAMES.product_safe_area).toBe("Product clear of the app's bands")
    expect(checkName('product_safe_area')).toBe("Product clear of the app's bands")

    // pass: a closed line of passed checks, never an open sentence
    const passed = groupOutcomes([
      out('product_safe_area', 'pass', { message: 'The product stands inside the safe area.' })
    ])
    expect(passed.map((g) => g.title)).toEqual(['Passed'])
    expect(html([out('product_safe_area', 'pass')])).toContain('1 check passed')

    // warning: under "To look at" with the studio's sentence and a warning badge
    const warned = html([
      out('product_safe_area', 'warning', {
        message: 'The product runs 38 px under the band the app covers at the top.'
      })
    ])
    expect(warned).toContain('Product clear of the app&#x27;s bands')
    expect(warned).toContain('The product runs 38 px under the band the app covers at the top.')
    expect(warned).toContain('Warning')
    expect(warned).not.toContain('passed')

    // notChecked: under "To look at" with its sentence, not counted as passed
    const unknown = 'The product was not located in this photograph, so its place against the bands is not checked.'
    const unchecked = [out('product_safe_area', 'notChecked', { message: unknown }), out('missing_image', 'pass')]
    expect(groupOutcomes(unchecked).map((g) => g.title)).toEqual(['To look at', 'Passed'])
    const markup = html(unchecked)
    expect(markup).toContain(unknown)
    expect(markup).toContain('Not checked')
    expect(markup).toContain('1 check passed')
  })
})
