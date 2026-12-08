import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { CREATIVE_STATE_ORDER, CREATIVE_STATES } from './creativeState'
import { BadgeGlyphMark } from '../ui/StatusBadge'
import { StatusMark } from '../ui/Proof'

const html = (el: React.ReactElement) => renderToStaticMarkup(el)

describe('a StatusMark that carries a creative state', () => {
  it('draws, for every state, the very glyph the state badge draws', () => {
    for (const key of CREATIVE_STATE_ORDER) {
      const mark = html(
        <StatusMark tone="pass" state={key}>
          {CREATIVE_STATES[key].label}
        </StatusMark>
      )
      expect(mark).toContain(html(<BadgeGlyphMark glyph={CREATIVE_STATES[key].icon} />))
      expect(mark).toContain('mark-' + CREATIVE_STATES[key].tone)
      expect(mark).toContain('data-state="' + key + '"')
      expect(mark).toContain(CREATIVE_STATES[key].label)
    }
  })

  it('gives Ready a ring, Approved a tick and Needs review a dot, so no two states share a mark', () => {
    const glyphs = CREATIVE_STATE_ORDER.map((k) => CREATIVE_STATES[k].icon)
    expect(new Set(glyphs).size).toBe(glyphs.length)
    expect(
      html(
        <StatusMark tone="pass" state="ready">
          Ready
        </StatusMark>
      )
    ).toContain('sb-ring')
    expect(
      html(
        <StatusMark tone="pass" state="needsReview">
          Needs review
        </StatusMark>
      )
    ).toContain('sb-dot')
    expect(
      html(
        <StatusMark tone="pass" state="approved">
          Approved
        </StatusMark>
      )
    ).toContain('<svg')
  })

  it('leaves a mark with no state as it was', () => {
    expect(html(<StatusMark tone="pass">3 checks passed</StatusMark>)).not.toContain('mark-state')
  })
})
