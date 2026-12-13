import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { MadeLayoutView } from '../api/types'
import { ArrangementNote } from './ArrangementNote'
import { CandidateCard } from './LayoutMaker'

const NOTE =
  'Crisp Trail Split has the same arrangement as Full Trail Poster at 9 of the 17 sizes: the photograph and the words stand in the same places there.'

const layout = (over: Partial<MadeLayoutView> = {}): MadeLayoutView => ({
  id: 'made-abcd1234',
  name: 'Crisp Trail Split',
  idea: '',
  status: 'accepted',
  source: 'model',
  campaignId: 'c1',
  createdAt: '2026-12-13T10:00:00Z',
  attempts: 1,
  proof: { sizes: 17, notes: [] },
  ...over
})

const card = (l: MadeLayoutView) =>
  renderToStaticMarkup(
    <CandidateCard
      layout={l}
      subject={undefined}
      formats={[]}
      actions={[]}
      busy={undefined}
      problem={undefined}
      reviseOff={undefined}
      onUse={() => undefined}
      onRevise={() => undefined}
      onReject={() => undefined}
    />
  )

describe("a design card's sentence on what it shares with another design", () => {
  it('shows the sentence on the card as one plain line when the studio sent it', () => {
    const out = card(layout({ arrangementNote: NOTE }))
    expect(out).toContain('<p class="lm-arrange" data-arrangement="">' + NOTE + '</p>')
    // information, not a fault: no alert and no warning class
    expect(out.match(/<p class="lm-arrange"[^>]*>/)?.[0]).not.toMatch(/hint|warn|error|alert/)
  })

  it('renders nothing when the design has none', () => {
    const out = card(layout())
    expect(out).not.toContain('lm-arrange')
    expect(out).toContain('Crisp Trail Split')
  })

  it('renders nothing for an empty or blank note', () => {
    expect(renderToStaticMarkup(<ArrangementNote note={undefined} />)).toBe('')
    expect(renderToStaticMarkup(<ArrangementNote note="" />)).toBe('')
    expect(renderToStaticMarkup(<ArrangementNote note="  " />)).toBe('')
  })
})
