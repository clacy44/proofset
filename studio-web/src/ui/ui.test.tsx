import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import {
  aspectRatio,
  BADGE_STATUSES,
  Breadcrumb,
  buttonClass,
  campaignLead,
  Field,
  GuideBand,
  HowItWorks,
  SectionHeading,
  HOW_IT_WORKS_STEPS,
  ListRow,
  Panel,
  PageHeader,
  FRAME_PAD,
  ProofFrame,
  sectionOfPath,
  type Choice,
  nextSegment,
  SegmentedControl,
  segmentIndex,
  Stamp,
  STAMP_STATUS,
  StatusBadge,
  statusBadgeLabel,
  STATUS_GLYPHS,
  STATUS_LABELS,
  StatusMark,
  Stepper,
  stepStateWord,
  stepTabLabel,
  stepValue,
  Switch,
  TopBar,
  wasDismissed,
  type StepInfo
} from '../ui'
import { MenuRow } from './MenuRow'

const html = (el: React.ReactElement) => renderToStaticMarkup(el)

describe('design system pieces', () => {
  it('shows a plain step number only where order matters', () => {
    const numbered = html(<SectionHeading index={2} title="Brand kit" />)
    expect(numbered).toContain('>2<')
    expect(numbered).toContain('Brand kit')
    const plain = html(<SectionHeading index={2} numeral="roman" title="Creatives" />)
    expect(plain).not.toContain('sechead-n')
  })

  it('renders a deprecated Stamp as a status badge with the plain words', () => {
    expect(html(<Stamp kind="ready" />)).toContain('Ready to export')
    expect(html(<Stamp kind="review" />)).toContain('In review')
    expect(html(<Stamp kind="hold" />)).toContain('To fix')
    expect(html(<Stamp kind="hold" />)).toContain('sb-blocked')
    expect(html(<Stamp kind="hold" size="lg" />)).toContain('sbadge-lg')
    expect(html(<Stamp kind="draft">Brouillon</Stamp>)).toContain('Brouillon')
    expect(STAMP_STATUS.hold).toBe('blocked')
  })

  it('turns the field count vermilion near the limit', () => {
    const near = html(<Field label="Headline" maxLength={40} value={'x'.repeat(36)} onChange={() => undefined} />)
    expect(near).toContain('36/40')
    expect(near).toContain('cnt hot')
    const far = html(<Field label="Headline" maxLength={40} value="Make mornings golden" onChange={() => undefined} />)
    expect(far).toContain('20/40')
    expect(far).not.toContain('cnt hot')
  })

  it('shows an error in place of the help line', () => {
    const out = html(<Field label="Audience" help="Who it is for." error="Add an audience." defaultValue="" />)
    expect(out).toContain('Add an audience.')
    expect(out).not.toContain('Who it is for.')
    expect(out).toContain('aria-invalid="true"')
  })

  it('builds button classes for every variant', () => {
    expect(buttonClass({ variant: 'primary' })).toBe('btn primary')
    expect(buttonClass({ variant: 'attention', size: 'lg' })).toBe('btn attention lg')
    expect(buttonClass({ variant: 'danger' })).toBe('btn danger')
    expect(buttonClass({ variant: 'secondary', size: 'sm' })).toBe('btn secondary sm')
    expect(buttonClass({ variant: 'quiet', danger: true })).toBe('linkbtn danger')
  })

  it('holds a preview at its true aspect ratio, with no crop marks', () => {
    expect(aspectRatio({ width: 1200, height: 628 })).toBeCloseTo(1.9108, 3)
    expect(aspectRatio(1.5)).toBe(1.5)
    const out = html(
      <ProofFrame aspect={{ width: 728, height: 90 }} artWidth={300} marks>
        <span />
      </ProofFrame>
    )
    expect(out).toContain('aspect-ratio:8.0888')
    expect(out).toContain('width:' + (300 + 2 * FRAME_PAD) + 'px')
    expect(out).not.toContain('class="cm')
  })

  it('makes a selectable proof a button that reports its state', () => {
    const out = html(<ProofFrame aspect={1} selected onSelect={() => undefined} label="Story" />)
    expect(out).toContain('role="button"')
    expect(out).toContain('aria-pressed="true"')
    expect(out).toContain('aria-label="Story"')
  })

  it('draws a ghost proof with its label and no artwork', () => {
    const out = html(
      <ProofFrame aspect={3.2} ghost ghostLabel="Not created">
        <img alt="never" />
      </ProofFrame>
    )
    expect(out).toContain('Not created')
    expect(out).not.toContain('never')
  })

  it('tells status by shape and word', () => {
    expect(html(<StatusMark tone="blocking">1 blocked</StatusMark>)).toContain('class="sq"')
    expect(html(<StatusMark tone="pending">In review</StatusMark>)).toContain('class="ring"')
    expect(html(<StatusMark tone="pass">3 checks passed</StatusMark>)).toContain('3 checks passed')
  })
})

describe('status badges', () => {
  it('has a word and a shape for every status', () => {
    expect(BADGE_STATUSES).toHaveLength(8)
    for (const s of BADGE_STATUSES) {
      expect(STATUS_LABELS[s].length).toBeGreaterThan(0)
      expect(STATUS_GLYPHS[s]).toBeTruthy()
    }
    expect(new Set(BADGE_STATUSES.map((s) => STATUS_LABELS[s])).size).toBe(8)
  })

  it('maps each status to its plain word', () => {
    expect(STATUS_LABELS).toEqual({
      approved: 'Approved',
      inReview: 'In review',
      warning: 'Warning',
      blocked: 'To fix',
      draft: 'Draft',
      ready: 'Ready to export',
      archived: 'Archived',
      processing: 'Processing'
    })
    expect(STATUS_GLYPHS.approved).toBe('check')
    expect(STATUS_GLYPHS.warning).toBe('triangle')
    expect(STATUS_GLYPHS.blocked).toBe('square')
    expect(STATUS_GLYPHS.processing).toBe('spinner')
  })

  it('uses the callers own words only when they are not blank', () => {
    expect(statusBadgeLabel('blocked')).toBe('To fix')
    expect(statusBadgeLabel('blocked', '2 to fix')).toBe('2 to fix')
    expect(statusBadgeLabel('blocked', '   ')).toBe('To fix')
    expect(html(<StatusBadge status="warning" label="1 warning" />)).toContain('1 warning')
    expect(html(<StatusBadge status="processing" />)).toContain('Processing')
  })
})

describe('the campaign strip', () => {
  const steps: StepInfo[] = [
    { key: 'brief', label: 'Brief', state: 'done', text: 'Complete' },
    { key: 'assets', label: 'Assets', state: 'current', text: '1/2 pictures', next: true },
    { key: 'design', label: 'Design', state: 'locked', text: 'Waiting', detail: 'Waits for assets' },
    { key: 'review', label: 'Review', state: 'todo', text: '1 blocking' }
  ]

  it('says each stage in one line, with its state in words', () => {
    expect(stepTabLabel({ label: 'Review', text: '1 blocking' })).toBe('Review \u00b7 1 blocking')
    expect(stepTabLabel({ label: 'Brief', text: '  ' })).toBe('Brief')
    expect(stepStateWord('done')).toBe('done')
    expect(stepStateWord('current')).toBe('you are here')
    expect(stepStateWord('locked')).toBe('not available yet')
    expect(stepStateWord('todo')).toBe('to do')
  })

  it('marks exactly the current stage and shows each stage its own state text', () => {
    const out = html(<GuideBand steps={steps} />)
    expect(out.match(/aria-current="step"/g)).toHaveLength(1)
    expect(out).toContain('1/2 pictures')
    expect(out).toContain('Waiting')
    expect(out).toContain('aria-label="Review \u00b7 1 blocking, to do"')
    expect(out).toContain('aria-label="Design \u00b7 Waits for assets, not available yet"')
    expect(out).toContain('stage on next')
    expect(out).toContain('stage lock')
  })

  it('names the next step with its one button, or says it is done', () => {
    const next = html(
      <GuideBand
        step="Step 4 of 5"
        title="Fix 1 creative in Review"
        action={{ label: 'Go to review', onClick: () => undefined }}
      />
    )
    expect(next).toContain('Next:')
    expect(next).toContain('Fix 1 creative in Review')
    expect(next).toContain('btn attention')
    expect(next).toContain('step 4 of 5')
    expect(html(<GuideBand title="Exported" done />)).toContain('Done:')
  })

  it('shows no next step when it has no sentence', () => {
    expect(html(<GuideBand steps={steps} />)).not.toContain('Next:')
  })

  it('shows only the campaign name at the left of the strip', () => {
    const lead = html(<>{campaignLead({ campaign: { name: 'Golden Mornings' } })}</>)
    expect(lead).toContain('Golden Mornings')
    expect(lead).not.toContain('Campaigns')
    expect(lead).not.toContain('Breadcrumb')
  })

  it('keeps the check on a finished stage that is the current screen, and marks only the next stage in vermilion', () => {
    const out = html(
      <GuideBand
        steps={[
          { key: 'brief', label: 'Brief', state: 'current', done: true, text: 'Complete' },
          { key: 'assets', label: 'Assets', state: 'todo', text: '1/2 pictures', next: true }
        ]}
      />
    )
    expect(out).toContain('stage done on')
    expect(out.match(/stage[^"]* next/g)).toHaveLength(1)
  })

  it('does not let a locked stage be opened, and gives it a reason a keyboard user can read', () => {
    const out = html(
      <GuideBand
        steps={[
          { key: 'brief', label: 'Brief', state: 'current', text: '1 to fix' },
          { key: 'design', label: 'Design', state: 'locked', text: 'Waiting', reason: 'Finish the brief first' }
        ]}
      />
    )
    const locked = out.slice(out.indexOf('stage lock'))
    expect(locked).toContain('aria-disabled="true"')
    expect(locked).toMatch(/aria-describedby="[^"]+"/)
    expect(locked).toContain('role="tooltip"')
    expect(locked).toContain('Finish the brief first')
    // a stage that can be opened has neither
    const open = out.slice(0, out.indexOf('stage lock'))
    expect(open).not.toContain('aria-disabled')
    expect(open).not.toContain('role="tooltip"')
    // the tooltip carries the reason; the native title is only for a stage that opens
    expect(locked.split('</li>')[0]).not.toContain('title=')
  })

  it('draws an amber state that is not an error', () => {
    const out = html(
      <GuideBand
        steps={[{ key: 'assets', label: 'Assets', state: 'todo', text: '1 stand-in', warn: true, next: true }]}
      />
    )
    expect(out).toContain('stage next warn')
    expect(out).not.toContain('stage done')
  })

  it('says "Now" instead of "Next" on the screen the step belongs to', () => {
    expect(html(<GuideBand title="Approve the 60 creatives" kicker="Now" />)).toContain('Now:')
    expect(html(<GuideBand title="Approve the 60 creatives" kicker="Now" />)).not.toContain('Next:')
    expect(html(<GuideBand title="Approve the 60 creatives" done kicker="Now" />)).toContain('Done:')
  })
})

describe('the top bar', () => {
  it('always offers the three places and marks the current one', () => {
    const out = html(<TopBar wordmark="Proofset" section="brands" />)
    expect(out).toContain('Campaigns')
    expect(out).toContain('Brand kits')
    expect(out).toContain('Asset library')
    expect(out.match(/aria-current="page"/g)).toHaveLength(1)
    expect(out).toContain('pn on')
  })

  it('knows which place a path belongs to', () => {
    expect(sectionOfPath('/campaigns')).toBe('campaigns')
    expect(sectionOfPath('/campaigns/abc/assets')).toBe('campaigns')
    expect(sectionOfPath('/brands/migasol')).toBe('brands')
    expect(sectionOfPath('/assets')).toBe('assets')
    expect(sectionOfPath('/dev/ui')).toBeUndefined()
  })

  it('shows a breadcrumb line only when it says more than the current place', () => {
    const plain = html(<TopBar wordmark="Proofset" section="campaigns" crumb={{ title: 'Campaigns' }} />)
    expect(plain).not.toContain('top-sub')
    const more = html(
      <TopBar wordmark="Proofset" section="campaigns" crumb={{ title: 'Creatives', note: 'Not built yet' }} />
    )
    expect(more).toContain('Creatives')
    expect(more).toContain('Not built yet')
  })

  it('shows the Export button only when given one', () => {
    expect(html(<TopBar wordmark="Proofset" />)).not.toContain('Export')
    expect(html(<TopBar wordmark="Proofset" exportAction={{ onClick: () => undefined }} />)).toContain('Export')
  })

  it('draws what the frame hands it last in the right of the bar, after the Export button', () => {
    const out = html(
      <TopBar wordmark="Proofset" exportAction={{ onClick: () => undefined }} trailing={<button>Settings</button>} />
    )
    const right = out.slice(out.indexOf('class="top-r"'))
    expect(right.indexOf('Export')).toBeGreaterThan(-1)
    expect(right.indexOf('Settings')).toBeGreaterThan(right.indexOf('Export'))
    expect(html(<TopBar wordmark="Proofset" />)).not.toContain('Settings')
  })
})

describe('new controls and layout pieces', () => {
  it('moves a stepper by one and holds it between its limits', () => {
    expect(stepValue(4, 1)).toBe(5)
    expect(stepValue(4, -1)).toBe(3)
    expect(stepValue(1, -1, { min: 1 })).toBe(1)
    expect(stepValue(8, 1, { max: 8 })).toBe(8)
    expect(stepValue(10, 1, { step: 5, max: 12 })).toBe(12)
    const out = html(<Stepper label="Candidates" value={1} min={1} max={8} onChange={() => undefined} />)
    expect(out).toContain('<output')
    expect(out).toMatch(/aria-label="Fewer candidates"[^>]*disabled/)
  })

  it('reports where the chosen segment is, so the thumb can slide to it', () => {
    const opts = [
      { value: 'a', label: 'A' },
      { value: 'b', label: 'B' },
      { value: 'c', label: 'C' }
    ] as const
    expect(segmentIndex(opts, 'c')).toBe(2)
    expect(segmentIndex(opts, 'a')).toBe(0)
  })

  it('has one tab stop, on the chosen segment, and moves with the arrow keys without wrapping', () => {
    const opts: Choice<string>[] = [
      { value: 'a', label: 'A' },
      { value: 'b', label: 'B' },
      { value: 'c', label: 'C', disabled: true }
    ]
    const out = html(<SegmentedControl label="Panel" options={opts} value="b" onChange={() => undefined} />)
    expect(out.match(/tabindex="0"/g)).toHaveLength(1)
    expect(out.match(/tabindex="-1"/g)).toHaveLength(2)
    expect(out).toMatch(/aria-pressed="true"[^>]*tabindex="0"[^>]*data-value="b"/)
    const enabled = opts.filter((o) => !o.disabled)
    expect(nextSegment(enabled, 'a', 'ArrowRight')).toBe('b')
    expect(nextSegment(enabled, 'b', 'ArrowRight')).toBe('b') // the end does not wrap
    expect(nextSegment(enabled, 'b', 'ArrowLeft')).toBe('a')
    expect(nextSegment(enabled, 'a', 'ArrowUp')).toBe('a')
    expect(nextSegment(enabled, 'b', 'Home')).toBe('a')
    expect(nextSegment(enabled, 'a', 'End')).toBe('b')
    expect(nextSegment(enabled, 'a', 'x')).toBeUndefined()
  })

  it('renders a switch with its state', () => {
    const on = html(<Switch label="Autosave" checked onChange={() => undefined} />)
    expect(on).toContain('role="switch"')
    expect(on).toContain('aria-checked="true"')
    expect(html(<Switch label="Autosave" checked={false} hideLabel onChange={() => undefined} />)).toContain(
      'aria-label="Autosave"'
    )
  })

  it('opens a screen with a title, a sentence and the main action', () => {
    const out = html(
      <PageHeader
        title="Campaigns"
        description="Every campaign you have started."
        actions={<button>New campaign</button>}
      />
    )
    expect(out).toContain('<h1>Campaigns</h1>')
    expect(out).toContain('Every campaign you have started.')
    expect(out).toContain('New campaign')
  })

  it('groups rows in a panel and makes a row with an action a button with a chevron', () => {
    const out = html(
      <Panel title="Brand kit" padding="none">
        <ListRow icon="image" title="MigaSol" detail="3 colors" onClick={() => undefined} />
        <ListRow title="Plain row" />
      </Panel>
    )
    expect(out).toContain('Brand kit')
    expect(out).toContain('panel-flush')
    expect(out).toContain('<button')
    expect(out).toContain('lrow-chev')
    expect(out.match(/class="lrow( |")/g)).toHaveLength(2)
  })

  it('draws a breadcrumb whose last item is the current page', () => {
    const out = html(<Breadcrumb items={[{ label: 'Campaigns', href: '/campaigns' }, { label: 'Golden Mornings' }]} />)
    expect(out).toContain('href="/campaigns"')
    expect(out).toContain('aria-current="page"')
    expect(out.match(/aria-current="page"/g)).toHaveLength(1)
  })

  it('shows the how-it-works strip with the five steps, and not once dismissed', () => {
    const out = html(<HowItWorks storageKey="test.how" />)
    for (const s of HOW_IT_WORKS_STEPS) expect(out).toContain(s.label)
    expect(HOW_IT_WORKS_STEPS.map((s) => s.label)).toEqual(['Brief', 'Assets', 'Design', 'Review', 'Export'])
    expect(html(<HowItWorks dismissed />)).toBe('')
  })

  it('reads a dismissal from the store, and survives a store that throws', () => {
    expect(wasDismissed({ getItem: () => '1' }, 'k')).toBe(true)
    expect(wasDismissed({ getItem: () => null }, 'k')).toBe(false)
    expect(
      wasDismissed(
        {
          getItem: () => {
            throw new Error('blocked')
          }
        },
        'k'
      )
    ).toBe(false)
    expect(wasDismissed(undefined, 'k')).toBe(false)
  })
})

describe('a menu row', () => {
  const row = (item: Parameters<typeof MenuRow>[0]['item'], inChoice = false) =>
    html(<MenuRow item={item} inChoice={inChoice} reasonId="r0" rowRef={() => undefined} onChoose={() => undefined} />)

  it('sets its label in the mono face and ends with its note, when it has them', () => {
    const out = row({
      label: 'gemini-4-hydrogen',
      onSelect: () => undefined,
      mono: true,
      note: 'Default',
      checked: true
    })
    expect(out).toContain('<span class="mm-label mm-mono">gemini-4-hydrogen</span>')
    expect(out).toContain('<span class="mm-note">Default</span>')
    expect(out).toContain('role="menuitemradio"')
    expect(out).toContain('aria-checked="true"')
    expect(out.indexOf('mm-note')).toBeGreaterThan(out.indexOf('mm-text'))
  })

  it('is what it was without them', () => {
    const out = row({ label: 'Rename', onSelect: () => undefined })
    expect(out).toContain('<span class="mm-label">Rename</span>')
    expect(out).not.toContain('mm-mono')
    expect(out).not.toContain('mm-note')
    expect(out).toContain('role="menuitem"')
  })

  it('keeps the slot of the check empty for an item that is not chosen, so the labels line up', () => {
    const out = row({ label: 'gemini-4-hydrogen-pro', onSelect: () => undefined, checked: false })
    expect(out).toContain('<span class="mm-icon mm-check" aria-hidden="true"></span>')
    expect(out).toContain('aria-checked="false"')
  })

  it('says why an item is off, and describes itself by that reason', () => {
    const out = row({ label: 'Asking', onSelect: () => undefined, disabled: true, reason: 'Wait.' }, true)
    expect(out).toContain('aria-disabled="true"')
    expect(out).toContain('aria-describedby="r0"')
    expect(out).toContain('<span class="mm-reason" id="r0">Wait.</span>')
  })
})
