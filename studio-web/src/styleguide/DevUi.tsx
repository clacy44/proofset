import { useState } from 'react'
import {
  BADGE_STATUSES,
  Breadcrumb,
  Button,
  campaignLead,
  ButtonLink,
  Chip,
  cx,
  Dialog,
  DialogPanel,
  EmptyState,
  Field,
  FilterPill,
  GuideBand,
  HowItWorks,
  Icon,
  ICON_NAMES,
  ListRow,
  Notice,
  Panel,
  PageHeader,
  ProgressLine,
  ProofFrame,
  SectionHeading,
  SegmentedControl,
  Slug,
  Spinner,
  Stamp,
  StatusBadge,
  StatusMark,
  Stepper,
  Switch,
  Tabs,
  TextArea,
  ToastView,
  TopBar,
  useToast,
  type CampaignChoice,
  type StepInfo
} from '../ui'
import { DevActivity } from './DevActivity'
import { FoundationParts } from './DevFoundation'
import { DeliveryParts } from './DevDelivery'
import { StepBarParts } from './DevStepBar'
import { SettingsParts } from './DevSettings'
import { Part, Row } from './parts'
import './dev.css'

/*
 * /dev/ui: every piece of the design system in its states, with realistic content, so a reviewer can
 * check it against the design system's rules. It is not in the navigation. The sample ads below are drawn in CSS with a
 * sample brand's colors (dev.css); they stand in for the renders the server will produce.
 */

/** A sample ad: cream surface, an accent disc, a headline, a button. Fills its parent. */
function SampleAd({
  tall,
  wide,
  strip,
  headline = 'Make mornings golden'
}: {
  tall?: boolean
  wide?: boolean
  strip?: boolean
  headline?: string
}) {
  return (
    <div className={cx('ad', tall && 'ad-tall', wide && 'ad-wide', strip && 'ad-strip')}>
      <span className="ad-sun" />
      <span className="ad-pack">
        <b>MigaSol</b>
        <i>Hot cakes</i>
      </span>
      <span className="ad-copy">
        {strip ? null : <small>New in Mexico</small>}
        <b>{headline}</b>
        {strip ? null : <span className="ad-cta">Find a store</span>}
      </span>
    </div>
  )
}

const SWATCHES: { name: string; token: string; note: string; tint?: string }[] = [
  { name: 'Paper', token: '--paper', note: 'page background' },
  { name: 'Paper 2', token: '--paper-2', note: 'wells, hover' },
  { name: 'Sheet', token: '--sheet', note: 'cards' },
  { name: 'Sheet 2', token: '--sheet-2', note: 'input fill' },
  { name: 'Ink', token: '--ink', note: 'text, main button' },
  { name: 'Ink 2', token: '--ink-2', note: 'body text' },
  { name: 'Ink 3', token: '--ink-3', note: 'captions, 5.2:1' },
  { name: 'Ink 4', token: '--ink-4', note: 'decoration only' },
  { name: 'Vermilion button', token: '--vm-btn', note: 'next step only' },
  { name: 'Ok', token: '--ok', tint: '--ok-tint', note: 'approved, ready' },
  { name: 'Warn', token: '--warn', tint: '--warn-tint', note: 'warning' },
  { name: 'Block', token: '--block', tint: '--block-tint', note: 'blocked, destructive' }
]

const SPACES = ['--sp-1', '--sp-2', '--sp-3', '--sp-4', '--sp-5', '--sp-6', '--sp-8', '--sp-10', '--sp-14']

const STEPS_MID: StepInfo[] = [
  { key: 'brief', label: 'Brief', state: 'done', text: 'Complete' },
  { key: 'assets', label: 'Assets', state: 'done', text: '2/2 pictures' },
  { key: 'design', label: 'Design', state: 'done', text: '40 creatives' },
  { key: 'review', label: 'Review', state: 'current', text: '1 to fix', attention: true },
  { key: 'export', label: 'Export', state: 'todo', text: '0 approved' }
]

const STEPS_START: StepInfo[] = [
  { key: 'brief', label: 'Brief', state: 'current', text: '2 things to fix', attention: true },
  { key: 'assets', label: 'Assets', state: 'todo', text: '0/2 pictures' },
  { key: 'design', label: 'Design', state: 'locked', text: 'Waits for the brief' },
  { key: 'review', label: 'Review', state: 'locked', text: 'Waits for creatives' },
  { key: 'export', label: 'Export', state: 'locked', text: 'Nothing to export' }
]

const CAMPAIGNS: CampaignChoice[] = [
  {
    id: 'migasol-golden-mornings',
    name: 'Golden Mornings',
    caption: 'MigaSol \u00b7 Mexico \u00b7 40 creatives',
    badge: 'Open',
    badgeAccent: true,
    thumb: <Icon name="image" />
  },
  {
    id: 'summer-refresh',
    name: 'Summer Refresh',
    caption: 'Larkwell \u00b7 Mexico \u00b7 40 creatives',
    badge: 'Ready',
    thumb: <Icon name="image" />
  }
]

export function DevUi() {
  const [fmt, setFmt] = useState<'all' | 'social' | 'display'>('all')
  const [lang, setLang] = useState<'en' | 'es-MX'>('en')
  const [tab, setTab] = useState<'creatives' | 'file'>('creatives')
  const [pills, setPills] = useState({ hero: true, logo: false, reference: false })
  const [picked, setPicked] = useState<string>('story')
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [headline, setHeadline] = useState('Make mornings golden')
  const [autosave, setAutosave] = useState(true)
  const [safe, setSafe] = useState(false)
  const [count, setCount] = useState(4)
  const toast = useToast()

  const confirm = () => {
    setBusy(true)
    window.setTimeout(() => {
      setBusy(false)
      setOpen(false)
      toast.show({ tone: 'success', message: 'Creative removed.', actionLabel: 'Undo', onAction: () => undefined })
    }, 900)
  }

  return (
    <div className="dev">
      <PageHeader
        title="Design system"
        description="Every piece of the interface in its states: buttons, fields, status badges, previews, navigation and messages."
        actions={
          <div className="dev-links">
            {[
              'tokens',
              'controls',
              'forms',
              'panels',
              'status',
              'headings',
              'previews',
              'chrome',
              'orientation',
              'feedback',
              'tokenfield',
              'groupedlist',
              'disclosure',
              'moremenu',
              'savebar',
              'confirmsheet',
              'states',
              'languages',
              'settings'
            ].map((id) => (
              <a key={id} href={'#' + id} className="linkbtn">
                {id}
              </a>
            ))}
          </div>
        }
      />

      <Part id="tokens" title="Colors, type and spacing" note="app/theme.css">
        <div className="dev-swatches">
          {SWATCHES.map((s) => (
            <div key={s.token} className="dev-sw">
              <i
                style={
                  s.tint
                    ? { background: 'var(' + s.tint + ')', color: 'var(' + s.token + ')' }
                    : { background: 'var(' + s.token + ')' }
                }
              >
                {s.tint ? 'Aa' : null}
              </i>
              <b>{s.name}</b>
              <code>{s.token}</code>
              <small>{s.note}</small>
            </div>
          ))}
        </div>
        <div className="dev-type">
          <div>
            <span className="dev-label">Bricolage Grotesque: page titles and campaign names only</span>
            <p className="dev-t1">Campaigns</p>
            <p className="dev-t2">Golden Mornings</p>
          </div>
          <div>
            <span className="dev-label">Instrument Sans: everything else</span>
            <p className="dev-u1">Creative brief, Brand kit, Asset library</p>
            <p className="dev-u2">
              Say who it is for, what to say and in which languages. The creatives are created from that one page.
            </p>
          </div>
          <div>
            <span className="dev-label">Spline Sans Mono: pixel sizes, counts, identifiers, file names</span>
            <p className="dev-m1">1080 x 1080</p>
            <p className="dev-m2">migasol-golden-mornings_hot-cake-mix_social-square_1080x1080_es-MX.png</p>
          </div>
        </div>
        <Row label="Spacing, 4 px grid">
          {SPACES.map((s) => (
            <span key={s} className="dev-space">
              <i style={{ width: 'var(' + s + ')' }} />
              <code>{s.replace('--sp-', '')}</code>
            </span>
          ))}
        </Row>
      </Part>

      <Part id="controls" title="Buttons, segments, tabs, chips" note="one vermilion button per screen at most">
        <Row label="Primary, secondary">
          <Button variant="primary" icon="down">
            Export
          </Button>
          <Button variant="primary" icon="plus">
            New campaign
          </Button>
          <Button variant="secondary">Open</Button>
          <Button variant="secondary" icon="plus">
            Add product
          </Button>
          <Button variant="ghost">Safe area</Button>
          <Button variant="quiet">Duplicate</Button>
        </Row>
        <Row label="Destructive">
          <Button variant="danger" icon="trash">
            Delete campaign
          </Button>
          <Button variant="secondary" danger icon="trash">
            Remove
          </Button>
          <Button variant="quiet" danger>
            Delete
          </Button>
        </Row>
        <Row label="Attention (the next step)">
          <Button variant="attention" size="sm" iconAfter="arrow">
            Go to review
          </Button>
          <Button variant="attention" iconAfter="arrow">
            Open the asset library
          </Button>
        </Row>
        <Row label="Sizes and states">
          <Button variant="primary" size="lg">
            Start a new brief
          </Button>
          <Button variant="primary">Generate</Button>
          <Button variant="primary" size="sm">
            Generate
          </Button>
          <Button variant="primary" loading>
            Generating
          </Button>
          <Button variant="primary" disabled>
            Export
          </Button>
          <Button variant="secondary" disabled>
            Open
          </Button>
          <ButtonLink variant="secondary" href="#controls" iconAfter="ext">
            As a link
          </ButtonLink>
        </Row>
        <Row label="Segmented control">
          <SegmentedControl
            label="Format group"
            value={fmt}
            onChange={setFmt}
            options={[
              { value: 'all', label: 'All sizes' },
              { value: 'social', label: 'Social' },
              { value: 'display', label: 'Display' }
            ]}
          />
          <SegmentedControl
            label="Language"
            value={lang}
            onChange={setLang}
            options={[
              { value: 'en', label: 'EN' },
              { value: 'es-MX', label: 'ES-MX' }
            ]}
          />
          <SegmentedControl
            label="Group"
            size="sm"
            value="all"
            onChange={() => undefined}
            options={[
              { value: 'all', label: 'All creatives' },
              { value: 'one', label: 'One product' }
            ]}
          />
        </Row>
        <Row label="Tabs">
          <Tabs
            label="Campaign"
            value={tab}
            onChange={setTab}
            options={[
              { value: 'creatives', label: 'Creatives', caption: '10 sizes' },
              { value: 'file', label: 'Campaign file' }
            ]}
          />
        </Row>
        <Row label="Switch, stepper">
          <Switch label="Autosave" checked={autosave} onChange={setAutosave} />
          <Switch
            label="Show safe area"
            description="Outlines the part of a story that apps do not cover."
            checked={safe}
            onChange={setSafe}
          />
          <Switch label="Disabled" checked={false} onChange={() => undefined} disabled />
          <Stepper label="Candidates" value={count} min={1} max={8} onChange={setCount} />
        </Row>
        <Row label="Chip, filter pill">
          <Chip>Flat picture</Chip>
          <Chip tone="muted">Brand</Chip>
          <Chip tone="accent">New</Chip>
          <FilterPill pressed={pills.hero} count={12} onChange={(p) => setPills({ ...pills, hero: p })}>
            Flat picture
          </FilterPill>
          <FilterPill pressed={pills.logo} count={3} onChange={(p) => setPills({ ...pills, logo: p })}>
            Logo
          </FilterPill>
          <FilterPill pressed={pills.reference} count={1} onChange={(p) => setPills({ ...pills, reference: p })}>
            Reference
          </FilterPill>
          <FilterPill pressed={false} disabled>
            Archived
          </FilterPill>
        </Row>
        <Row label="Icons">
          {ICON_NAMES.map((n) => (
            <span key={n} className="dev-icon" title={n}>
              <Icon name={n} size={18} />
            </span>
          ))}
        </Row>
      </Part>

      <Part id="forms" title="Fields" note="a box, a label above, the help line below">
        <div className="dev-cols">
          <div>
            <SectionHeading index={1} title="Campaign" />
            <Field label="Campaign name" defaultValue="Golden Mornings" />
            <Field
              label="Identifier"
              meta="set when created"
              icon="lock"
              mono
              readOnly
              defaultValue="migasol-golden-mornings"
            />
            <Field
              label="Objective"
              placeholder="What should this campaign achieve?"
              help="One sentence. It is saved with the campaign and never printed on an ad."
            />
          </div>
          <div>
            <SectionHeading index={4} title="Copy" meta="English" />
            <Field
              label="Headline"
              size="big"
              maxLength={40}
              value={headline}
              onChange={(e) => setHeadline(e.target.value)}
              help="The main line of the ad. Keep it under 40 characters so it still fits a leaderboard."
            />
            <TextArea
              label="Subheadline"
              maxLength={80}
              rows={2}
              defaultValue="Breakfast favorites, ready in minutes, for every table."
              help="One supporting sentence."
            />
          </div>
          <div>
            <SectionHeading
              index={2}
              numeral="roman"
              level={3}
              title="Brand kit"
              action={<Button variant="quiet">Change kit</Button>}
            />
            <Field label="Call to action" defaultValue="Find a store" maxLength={18} />
            <Field
              label="Audience"
              defaultValue="Adults aged 25 to 45"
              error="Add at least one language the audience speaks."
            />
            <Field label="Region" disabled defaultValue="Mexico" />
          </div>
        </div>
      </Part>

      <Part id="panels" title="Panels and rows" note="grouped, inset, one hairline">
        <div className="dev-cols">
          <Panel title="Brand kit" padding="none" footnote="Colors and logos come from the kit.">
            <ListRow
              icon="image"
              title="MigaSol"
              detail="3 colors · 2 logos"
              trailing={<StatusBadge status="approved" label="Complete" />}
              onClick={() => undefined}
            />
            <ListRow icon="text" title="Typeface" detail="Outfit" onClick={() => undefined} />
            <ListRow
              icon="safe"
              title="Prohibited words"
              detail="garantizado, mejor del mundo"
              trailing="2"
              onClick={() => undefined}
            />
          </Panel>
          <Panel title="Settings" padding="none">
            <ListRow
              icon="eye"
              title="Show safe area"
              trailing={<Switch label="Show safe area" hideLabel checked={safe} onChange={setSafe} />}
            />
            <ListRow
              icon="regen"
              title="Autosave"
              trailing={<Switch label="Autosave" hideLabel checked={autosave} onChange={setAutosave} />}
            />
            <ListRow
              icon="layers"
              title="Candidates"
              trailing={<Stepper label="Candidates" value={count} min={1} max={8} onChange={setCount} />}
            />
          </Panel>
          <Panel title="Details">
            <Field label="Search assets" search placeholder="Search" />
            <SegmentedControl
              label="Format group"
              fill
              value={fmt}
              onChange={setFmt}
              options={[
                { value: 'all', label: 'All sizes' },
                { value: 'social', label: 'Social' },
                { value: 'display', label: 'Display' }
              ]}
            />
          </Panel>
        </div>
      </Part>

      <Part id="status" title="Status badges" note="a color, an icon and a word">
        <Row label="Every status">
          {BADGE_STATUSES.map((s) => (
            <StatusBadge key={s} status={s} />
          ))}
        </Row>
        <Row label="With your own words">
          <StatusBadge status="blocked" label="1 to fix" />
          <StatusBadge status="warning" label="2 warnings" />
          <StatusBadge status="approved" label="38 of 40 approved" />
          <StatusBadge status="ready" size="lg" />
          <StatusBadge status="blocked" size="lg" label="1 to fix" />
        </Row>
        <Row label="Stamp (deprecated wrapper)">
          <Stamp kind="review" />
          <Stamp kind="hold" />
          <Stamp kind="archived" />
        </Row>
        <Row label="Check results">
          <StatusMark tone="pass">3 checks passed</StatusMark>
          <StatusMark tone="approved">Approved</StatusMark>
          <StatusMark tone="info">2 notes</StatusMark>
          <StatusMark tone="notChecked">Not checked</StatusMark>
          <StatusMark tone="warning">1 warning</StatusMark>
          <StatusMark tone="blocking">1 to fix</StatusMark>
          <StatusMark tone="pending">In review</StatusMark>
        </Row>
      </Part>

      <Part
        id="headings"
        title="Page header, section headings, breadcrumb"
        note="sentence case; Bricolage Grotesque for page titles only"
      >
        <div className="dev-box">
          <PageHeader
            title="Campaigns"
            description="Every campaign you have started, and what each one needs next."
            actions={
              <Button variant="primary" icon="plus">
                New campaign
              </Button>
            }
          />
        </div>
        <div className="dev-box dev-gap">
          <PageHeader
            title="Golden Mornings"
            status={<StatusBadge status="inReview" size="lg" />}
            description="Say who the campaign is for, what to say and where it will run."
            actions={
              <>
                <Button variant="secondary">Duplicate</Button>
                <Button variant="primary">Save brief</Button>
              </>
            }
          />
        </div>
        <div className="dev-cols dev-gap">
          <div>
            <span className="dev-label">Numbered: the parts of a form</span>
            <SectionHeading index={1} title="Campaign" />
            <SectionHeading index={2} title="Brand kit" meta="2 of 2 with a picture" />
            <SectionHeading index={3} title="Products" />
          </div>
          <div>
            <span className="dev-label">Plain: the cards of a page</span>
            <SectionHeading
              index={1}
              numeral="roman"
              level={3}
              title="Creatives"
              action={<Button variant="quiet">Open review</Button>}
            />
            <SectionHeading index={2} numeral="roman" level={3} title="History" meta="6 entries" />
          </div>
          <div>
            <span className="dev-label">Breadcrumb</span>
            <Breadcrumb items={[{ label: 'Campaigns', href: '#headings' }, { label: 'Golden Mornings' }]} />
            <p className="dev-gap" />
            <Breadcrumb
              items={[
                { label: 'Campaigns', href: '#headings' },
                { label: 'Golden Mornings', href: '#headings' },
                { label: 'Creative review' }
              ]}
            />
          </div>
        </div>
      </Part>

      <Part
        id="previews"
        title="Creative previews"
        note="the artwork under a soft shadow; chosen ones get an ink outline"
      >
        <div className="dev-wall table-grid">
          <ProofFrame
            aspect={{ width: 1080, height: 1080 }}
            artWidth={190}
            slug={
              <Slug name="Feed square" size="1080x1080" status={<StatusMark tone="pass">3 checks passed</StatusMark>} />
            }
          >
            <SampleAd />
          </ProofFrame>
          <ProofFrame
            aspect={{ width: 1200, height: 628 }}
            artWidth={300}
            slug={<Slug name="Link" size="1200x628" status={<StatusMark tone="approved">Approved</StatusMark>} />}
          >
            <SampleAd wide />
          </ProofFrame>
          <ProofFrame
            aspect={{ width: 1080, height: 1080 }}
            artWidth={110}
            slug={<Slug name="Feed square" size="1080x1080" status={<StatusMark tone="pass">Passed</StatusMark>} />}
          >
            <SampleAd />
          </ProofFrame>
          <ProofFrame
            aspect={{ width: 1080, height: 1350 }}
            artWidth={96}
            slug={<Slug name="Feed portrait" size="1080x1350" status={<StatusMark tone="pass">Passed</StatusMark>} />}
          >
            <SampleAd tall />
          </ProofFrame>
          <ProofFrame
            aspect={{ width: 1080, height: 1920 }}
            artWidth={76}
            selected={picked === 'story'}
            onSelect={() => setPicked('story')}
            label="Story, 1080 by 1920"
            slug={<Slug name="Story" size="1080x1920" status={<StatusMark tone="warning">1 warning</StatusMark>} />}
          >
            <SampleAd tall />
          </ProofFrame>
          <ProofFrame
            aspect={{ width: 1200, height: 628 }}
            artWidth={170}
            selected={picked === 'link'}
            onSelect={() => setPicked('link')}
            label="Link, 1200 by 628"
            slug={<Slug name="Link" size="1200x628" status={<StatusMark tone="approved">Approved</StatusMark>} />}
          >
            <SampleAd wide />
          </ProofFrame>
          <ProofFrame
            aspect={{ width: 728, height: 90 }}
            artWidth={240}
            slug={<Slug name="Leaderboard" size="728x90" status={<StatusMark tone="blocking">1 to fix</StatusMark>} />}
          >
            <SampleAd strip />
          </ProofFrame>
          <ProofFrame
            aspect={{ width: 320, height: 100 }}
            artWidth={170}
            ghost
            ghostLabel="Not created yet"
            ghostAction={
              <Button variant="primary" size="sm">
                Create
              </Button>
            }
            slug={<Slug name="Large mobile banner" size="320x100" />}
          />
          <ProofFrame
            aspect={1}
            artWidth={110}
            slug={<Slug variant="file" name="hot-cake-mix-pack.png" note={'Packshot \u00b7 1600x1600 \u00b7 1.7 MB'} />}
          >
            <SampleAd />
          </ProofFrame>
        </div>
      </Part>

      <Part id="chrome" title="Top bar and the campaign strip" note="the application shell">
        <div className="dev-frame">
          <TopBar
            wordmark="Proofset"
            homeHref="#chrome"
            section="campaigns"
            tally={
              <>
                <b>40</b> creatives &middot;{' '}
                <span className="bad">
                  To fix <b>1</b>
                </span>
              </>
            }
            exportAction={{
              onClick: () => undefined,
              disabled: true,
              reason: 'Export stays on hold until the creative to fix is fixed.'
            }}
          />
          <GuideBand
            lead={campaignLead({ campaign: { name: 'Golden Mornings' }, campaigns: CAMPAIGNS })}
            steps={STEPS_MID}
            step="Step 4 of 5"
            title="Fix 1 creative in Review"
            why="A creative that is to fix cannot be approved yet."
            action={{ label: 'Go to review', onClick: () => undefined }}
          />
        </div>
        <div className="dev-frame">
          <TopBar
            wordmark="Proofset"
            homeHref="#chrome"
            section="campaigns"
            tally={
              <>
                <b>0</b> creatives
              </>
            }
            exportAction={{ onClick: () => undefined, disabled: true, reason: 'Nothing to export yet.' }}
          />
          <GuideBand
            lead={campaignLead({ campaign: { name: 'Sunny Days' }, campaigns: CAMPAIGNS })}
            steps={STEPS_START}
            step="Step 1 of 5"
            title="Complete the brief"
            why="Add at least one product."
            action={{ label: 'Go to the brief', onClick: () => undefined }}
          />
        </div>
        <div className="dev-frame">
          <TopBar
            wordmark="Proofset"
            homeHref="#chrome"
            section="brands"
            crumb={{ title: 'Brand kits', note: '2 kits' }}
          />
          <GuideBand
            step="All campaigns"
            title="Golden Mornings has 1 creative to fix"
            why="Sunny Days is waiting for a product picture."
            action={{ label: 'Go to review', onClick: () => undefined }}
          />
          <GuideBand
            done
            title="Every creative is approved and exported"
            action={{ label: 'Export again', icon: 'down', onClick: () => undefined }}
          />
        </div>
      </Part>

      <Part id="orientation" title="First-time orientation" note="shown on the Campaigns screen">
        <HowItWorks storageKey="proofset.dev.how-it-works" />
        <div className="dev-gap">
          <EmptyState
            title="No campaigns yet"
            action={
              <Button variant="primary" icon="plus">
                New campaign
              </Button>
            }
          >
            A campaign turns one brief into every size and language you need. Start with the brief.
          </EmptyState>
        </div>
      </Part>

      <Part id="feedback" title="Dialog, toast, notice, progress">
        <div className="dev-cols">
          <div>
            <span className="dev-label">Confirm with consequences (the panel; the button opens the real dialog)</span>
            <DialogPanel
              inline
              danger
              title="Delete this asset?"
              confirmLabel="Delete asset"
              onConfirm={() => undefined}
              onCancel={() => undefined}
              consequences={[
                { label: 'Used as the product picture of Classic Pancake Mix', detail: 'Golden Mornings' },
                { label: 'Used in 4 creatives', detail: '4 documents' }
              ]}
            >
              It is in use, so it cannot be deleted. Choose another picture first, or archive it to hide it from the
              library.
            </DialogPanel>
            <p className="dev-gap">
              <Button variant="secondary" onClick={() => setOpen(true)}>
                Open the real dialog
              </Button>
            </p>
            <Dialog
              open={open}
              title="Remove this creative?"
              confirmLabel="Remove creative"
              danger
              busy={busy}
              onConfirm={confirm}
              onCancel={() => setOpen(false)}
              consequences={[{ label: 'Its edits and approval', detail: 'hot-cake-mix/story/en' }]}
            >
              The creative can be created again from its design, but your edits to it will be gone.
            </Dialog>
          </div>
          <div>
            <span className="dev-label">Toast</span>
            <div className="dev-toasts">
              <ToastView inline message="Saved." />
              <ToastView
                inline
                tone="success"
                message="Product picture accepted for Classic Pancake Mix."
                actionLabel="Undo"
                onAction={() => undefined}
              />
              <ToastView
                inline
                tone="error"
                message="Not saved: this creative changed elsewhere."
                onDismiss={() => undefined}
              />
              <div>
                <Button
                  variant="secondary"
                  onClick={() => toast.show({ message: 'Copied the headline to every size.' })}
                >
                  Show a toast
                </Button>
              </div>
            </div>
            <span className="dev-label dev-gap">Spinner and progress line</span>
            <Row>
              <Spinner />
              <Spinner size={18} />
              <span className="dev-prog">
                <ProgressLine value={0.4} label="Creating creatives" />
              </span>
              <span className="dev-prog">
                <ProgressLine label="Waiting for the provider" />
              </span>
            </Row>
          </div>
          <div>
            <span className="dev-label">Notice</span>
            <Notice
              tone="hold"
              title="Export is on hold: 1 creative to fix"
              action={
                <Button variant="primary" size="sm">
                  Go to review
                </Button>
              }
            >
              Fix it in Creative review, then come back.
            </Notice>
            <p className="dev-gap" />
            <Notice
              icon="spark"
              title="Suggested from your logo: three colors"
              action={
                <Button variant="secondary" size="sm">
                  Accept
                </Button>
              }
            >
              Nothing changes until you press Accept.
            </Notice>
            <span className="dev-label dev-gap">Empty state</span>
            <EmptyState title="No assets match" action={<Button variant="secondary">Clear filters</Button>}>
              Try another word, or drop a file onto the page to add one.
            </EmptyState>
          </div>
        </div>
      </Part>

      <FoundationParts />
      <SettingsParts />
      <DeliveryParts />
      <StepBarParts />
      <DevActivity />
    </div>
  )
}
