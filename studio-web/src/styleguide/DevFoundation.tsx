import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { CREATIVE_STATE_ORDER, CREATIVE_STATES, creativeStateOfState, type ServerState } from '../shared/creativeState'
import { languageOptions, LANGUAGE_TAGS } from '../shared/languageList'
import { languageName, languageShort } from '../shared/languages'
import { StateBadge } from '../shared/StateBadge'
import { useLeaveGuard } from '../app/useLeaveGuard'
import {
  Button,
  ConfirmSheet,
  ConfirmSheetPanel,
  Disclosure,
  Field,
  GroupedList,
  Icon,
  ListRow,
  MenuButton,
  MoreMenu,
  RowSwatch,
  SaveBar,
  Switch,
  TokenField
} from '../ui'
import { Part, Row } from './parts'

/*
 * The shared pieces of the deeper screens, each in its states: empty, filled, long values, disabled, danger, and in a
 * column 280 px wide (the narrowest place a screen puts them). A box marked data-narrow is what the screenshots take.
 */

const WORDS = ['garantizado', 'mejor del mundo', 'gratis', 'milagroso']
const LONG = [
  'clinically proven to give you the best mornings of your whole life, guaranteed',
  'supercalifragilisticexpialidocious-pancake-mix-with-extra-syrup',
  'a',
  'free'
]

function TokenFieldPart() {
  const [empty, setEmpty] = useState<string[]>([])
  const [words, setWords] = useState<string[]>(WORDS)
  const [long, setLong] = useState<string[]>(LONG)
  const [lines, setLines] = useState<string[]>(['Made with real maize', 'Ready in minutes'])
  const [narrow, setNarrow] = useState<string[]>([
    'garantizado',
    'mejor del mundo',
    'gratis',
    'milagroso',
    'a very long word that wraps'
  ])
  const [submits, setSubmits] = useState(0)
  const [inForm, setInForm] = useState<string[]>(['mango'])
  const [lines2, setLines2] = useState<string[]>(['Fresh, every morning.', 'Ready in minutes, not hours.'])
  const [slow, setSlow] = useState<string[]>(['first'])
  const [saved, setSaved] = useState(false)
  // A parent that answers late: the new words arrive 600 ms after the change, as when a save goes to the server first.
  const slowTimer = useRef<number | undefined>(undefined)
  const changeSlow = (next: string[]) => {
    window.clearTimeout(slowTimer.current)
    slowTimer.current = window.setTimeout(() => setSlow(next), 600)
  }
  useEffect(() => {
    if (!saved) return
    const t = window.setTimeout(() => setSaved(false), 1600)
    return () => window.clearTimeout(t)
  }, [saved])
  const submit = (e: FormEvent) => {
    e.preventDefault()
    setSubmits((n) => n + 1)
  }
  return (
    <Part
      id="tokenfield"
      title="TokenField"
      note="Enter or comma adds; paste a list; Backspace twice removes; no Add button"
    >
      <div className="dev-cols">
        <div>
          <span className="dev-label">Empty</span>
          <TokenField label="Words to avoid" values={empty} onChange={setEmpty} placeholder="Type a word, then Enter" />
          <span className="dev-label">Filled, with an info mark that follows the label</span>
          <TokenField
            label="Words to avoid"
            values={words}
            onChange={(v) => {
              setWords(v)
              setSaved(true)
            }}
            info={
              saved ? (
                <span className="dev-saved">
                  <Icon name="check" size={13} strokeWidth={2.2} />
                  Saved
                </span>
              ) : null
            }
            describe={(v) => 'Flagged in review when a creative says "' + v + '"'}
            placeholder="Type a word, then Enter"
          />
        </div>
        <div>
          <span className="dev-label">Long values wrap and cut; limit of 5 chips, 40 characters</span>
          <TokenField
            label="Approved lines"
            values={long}
            onChange={setLong}
            max={5}
            maxLength={40}
            placeholder="Type a line"
            help="Offered beside the headline."
          />
          <span className="dev-label">Count near its limit</span>
          <TokenField label="Badge lines" values={lines} onChange={setLines} max={3} maxLength={24} />
          <span className="dev-label">Disabled</span>
          <TokenField label="Tags" values={['summer', 'beach']} onChange={() => undefined} disabled />
        </div>
        <div>
          <span className="dev-label">Inside a form: Enter adds, the form does not submit</span>
          <form onSubmit={submit} className="dev-formdemo">
            <Field label="Product name" defaultValue="Hot cake mix" size="small" />
            <TokenField label="Flavours" values={inForm} onChange={setInForm} placeholder="Add a flavour" />
            <div className="dev-formfoot">
              <Button type="submit" variant="secondary" size="sm">
                Submit the form
              </Button>
              <span className="dev-label">Submitted {submits} times</span>
            </div>
          </form>
          <div className="dev-narrow" data-narrow>
            <span className="dev-label">At 280 px</span>
            <TokenField
              label="Words to avoid"
              values={narrow}
              onChange={setNarrow}
              placeholder="Type a word"
              info={<Icon name="safe" size={14} />}
            />
          </div>
          <span className="dev-label">Sentences: a comma is text; only Enter or a line break ends one</span>
          <TokenField
            label="Taglines"
            values={lines2}
            onChange={setLines2}
            splitOnComma={false}
            placeholder="Type a line, then Enter"
            help="Offered beside the headline."
          />
          <span className="dev-label">The parent answers late (600 ms): quick edits still all land</span>
          <TokenField label="Saves first" values={slow} onChange={changeSlow} placeholder="Type a word" />
        </div>
      </div>
    </Part>
  )
}

function GroupedListPart() {
  const [autosave, setAutosave] = useState(true)
  const [safe, setSafe] = useState(false)
  return (
    <Part
      id="groupedlist"
      title="GroupedList and ListRow"
      note="rows of 48 px or more, one hairline each, never a box in a box"
    >
      <div className="dev-cols">
        <div>
          <GroupedList
            header="Languages"
            footer="Each language has its own button text, legal line and words to avoid."
          >
            <ListRow title="All languages" secondary="Words to avoid" trailing="4" onClick={() => undefined} />
            <ListRow
              title={languageName('en')}
              secondary="Button text, legal line"
              trailing="2 words"
              onClick={() => undefined}
            />
            <ListRow
              title={languageName('es-MX')}
              secondary="Button text, legal line"
              trailing="3 words"
              onClick={() => undefined}
            />
            <ListRow icon="plus" title="Add language" onClick={() => undefined} chevron={false} />
          </GroupedList>
          <div className="dev-gap" />
          <GroupedList header="Kinds of row">
            <ListRow title="Static, with a value" trailing="Outfit" />
            <ListRow
              leading={<RowSwatch color="#f2b13c" label="Brand colour" />}
              title="Brand"
              secondary="Used on the button and rules"
              trailing="#F2B13C"
            />
            <ListRow
              icon="image"
              title="MigaSol"
              secondary="3 colours, 2 logos"
              trailing="Complete"
              onClick={() => undefined}
            />
            <ListRow icon="ext" title="Open the campaign" href="#groupedlist" />
            <ListRow
              icon="ext"
              title="Open Campaigns"
              secondary="A link inside the app: no page load"
              href="/campaigns"
            />
            <ListRow
              title="Autosave"
              trailing={<Switch label="Autosave" hideLabel checked={autosave} onChange={setAutosave} />}
            />
            <ListRow
              title="Safe area"
              secondary="Outlines what apps cover"
              trailing={<Switch label="Safe area" hideLabel checked={safe} onChange={setSafe} />}
            />
          </GroupedList>
        </div>
        <div>
          <GroupedList header="Picture">
            <ListRow title="Download" icon="down" onClick={() => undefined} chevron={false} />
            <ListRow title="Rename" icon="text" onClick={() => undefined} chevron={false} />
            <ListRow title="Delete" icon="trash" tone="danger" onClick={() => undefined} />
          </GroupedList>
          <div className="dev-gap" />
          <GroupedList
            header="Disabled, with its reason"
            footer="A disabled row stays readable and focusable, so the reason can be found."
          >
            <ListRow title="Download" icon="down" onClick={() => undefined} chevron={false} />
            <ListRow
              title="Delete"
              icon="trash"
              tone="danger"
              disabled
              disabledReason="Used in 2 campaigns"
              onClick={() => undefined}
            />
          </GroupedList>
          <div className="dev-gap" />
          <GroupedList header="Long values">
            <ListRow
              thumb={<span className="dev-thumb" />}
              title="hot-cake-mix-pack-front-view-on-a-wooden-table-with-syrup-and-berries.png"
              secondary="Packshot, 1600 by 1600, uploaded by someone with a very long name indeed"
              trailing="1.7 MB"
              onClick={() => undefined}
            />
            <ListRow
              title="Unbreakable-unbreakable-unbreakable-unbreakable-title"
              trailing="A trailing value that is much too long to fit beside the title"
            />
          </GroupedList>
        </div>
        <div>
          <div className="dev-narrow" data-narrow>
            <span className="dev-label">At 280 px</span>
            <GroupedList header="Brand kit" footer="Colours come from the kit.">
              <ListRow
                icon="image"
                title="MigaSol"
                secondary="3 colours, 2 logos"
                trailing="Complete"
                onClick={() => undefined}
              />
              <ListRow leading={<RowSwatch color="#49271a" label="Text" />} title="Text" trailing="#49271A" />
              <ListRow
                title="Words to avoid"
                secondary="garantizado, mejor del mundo"
                trailing="4"
                onClick={() => undefined}
              />
              <ListRow
                title="Delete kit"
                tone="danger"
                disabled
                disabledReason="Used by 3 campaigns"
                onClick={() => undefined}
              />
            </GroupedList>
          </div>
        </div>
      </div>
    </Part>
  )
}

function DisclosurePart() {
  const [open, setOpen] = useState(false)
  return (
    <Part
      id="disclosure"
      title="Disclosure"
      note="aria-expanded, a chevron that points down when closed and up when open, height eased only when motion is allowed"
    >
      <div className="dev-cols">
        <div>
          <GroupedList header="Used by">
            <Disclosure title="Golden Mornings · Hot cake mix" secondary="Product picture, 30 creatives">
              <div className="dev-sizes">
                <GroupedList label="Sizes">
                  <ListRow
                    title="Feed square"
                    secondary="English, Spanish (Mexico)"
                    trailing="1080 x 1080"
                    onClick={() => undefined}
                  />
                  <ListRow title="Story" secondary="English" trailing="1080 x 1920" onClick={() => undefined} />
                </GroupedList>
              </div>
            </Disclosure>
            <Disclosure title="Summer Refresh · Syrup" secondary="In creatives, 8 creatives" defaultOpen>
              <p className="dev-p">Open to start with. The body is inset to where the title starts.</p>
            </Disclosure>
            <ListRow title="Studio adds" secondary="Closed by default" />
          </GroupedList>
        </div>
        <div>
          <span className="dev-label">Plain, on the page</span>
          <Disclosure variant="plain" title="Show steps" secondary="6 steps" open={open} onOpenChange={setOpen}>
            <ol className="dev-steps">
              <li>Read the brief</li>
              <li>Draw each size</li>
              <li>Run the checks</li>
            </ol>
          </Disclosure>
          <div className="dev-gap" />
          <span className="dev-label">
            Open and last in its group: its own rows keep their rules, and only the last has none
          </span>
          <div data-nested>
            <GroupedList header="Sizes">
              <ListRow title="Feed square" secondary="1080 x 1080" onClick={() => undefined} />
              <Disclosure title="More sizes" secondary="3 sizes" icon="image" defaultOpen>
                <ListRow title="Story" secondary="1080 x 1920" onClick={() => undefined} />
                <ListRow title="Leaderboard" secondary="728 x 90" onClick={() => undefined} />
                <ListRow title="Large mobile banner" secondary="320 x 100" onClick={() => undefined} />
              </Disclosure>
            </GroupedList>
          </div>
          <div className="dev-gap" />
          <span className="dev-label">Plain, closed</span>
          <Disclosure variant="plain" title="Studio adds">
            <p className="dev-p">Never seen while closed, and not reachable by keyboard.</p>
          </Disclosure>
        </div>
        <div>
          <div className="dev-narrow" data-narrow>
            <span className="dev-label">At 280 px</span>
            <GroupedList header="Used by">
              <Disclosure
                title="Golden Mornings · Hot cake mix with extra long name"
                secondary="Product picture, 30 creatives"
                defaultOpen
              >
                <p className="dev-p">Feed square, Story, Leaderboard</p>
              </Disclosure>
              <Disclosure title="Summer Refresh" secondary="8 creatives">
                <p className="dev-p">Hidden</p>
              </Disclosure>
            </GroupedList>
          </div>
        </div>
      </div>
    </Part>
  )
}

function MoreMenuPart() {
  const [said, setSaid] = useState('Nothing chosen yet')
  const [brand, setBrand] = useState('MigaSol')
  const brands = ['MigaSol', 'Larkwell', 'Sunny Days'].map((b) => ({
    label: b,
    checked: b === brand,
    onSelect: () => {
      setBrand(b)
      setSaid('Brand: ' + b)
    }
  }))
  const markets = languageOptions(['en'])
    .slice(0, 6)
    .map((o) => ({ label: o.name, onSelect: () => setSaid('Added ' + o.name) }))
  const pick = (what: string) => () => setSaid('Chose: ' + what)
  const full = [
    { label: 'Rename', icon: 'text' as const, onSelect: pick('Rename') },
    { label: 'Duplicate', icon: 'copy' as const, onSelect: pick('Duplicate') },
    { label: 'Download', icon: 'down' as const, onSelect: pick('Download') },
    { label: 'Delete', icon: 'trash' as const, tone: 'danger' as const, onSelect: pick('Delete') },
    {
      label: 'Archive',
      icon: 'archive' as const,
      disabled: true,
      reason: 'Used in 2 campaigns',
      onSelect: pick('Archive')
    }
  ]
  return (
    <Part
      id="moremenu"
      title="MoreMenu and MenuButton"
      note="one menu, three triggers (three dots, a labelled button, a row); arrows, Home, End, a typed word, Escape back to the trigger"
    >
      <div className="dev-cols">
        <div>
          <GroupedList header="Brand kits">
            <ListRow
              icon="image"
              title="MigaSol"
              secondary="Used by 3 campaigns"
              trailing={<MoreMenu label="More for MigaSol" items={full} />}
            />
            <ListRow
              icon="image"
              title="Larkwell"
              secondary="Not used yet"
              trailing={<MoreMenu label="More for Larkwell" items={full.slice(0, 3)} />}
            />
            <ListRow
              icon="image"
              title="Sunny Days"
              secondary="Archived"
              trailing={<MoreMenu label="More for Sunny Days" items={full} disabled />}
            />
          </GroupedList>
          <p className="dev-said" role="status">
            {said}
          </p>
          <div className="dev-gap" />
          <GroupedList header="Languages">
            <ListRow
              title={languageName('en-US')}
              secondary="Button text, legal line"
              trailing="2 words"
              onClick={() => undefined}
            />
            <ListRow
              title={languageName('es-MX')}
              secondary="Button text, legal line"
              trailing="3 words"
              onClick={() => undefined}
            />
            <MenuButton trigger="row" label="Add language" icon="plus" items={markets}>
              Add language
            </MenuButton>
          </GroupedList>
        </div>
        <div>
          <span className="dev-label">A labelled button, with a choice (one item checked)</span>
          <MenuButton trigger="button" label={'Brand: ' + brand} items={brands}>
            {brand}
          </MenuButton>
          <div className="dev-gap" />
          <span className="dev-label">On a card</span>
          <div className="dev-card-edge">
            <b>Golden Mornings</b>
            <MoreMenu label="More for Golden Mornings" items={full.slice(0, 4)} />
          </div>
        </div>
        <div>
          <div className="dev-narrow" data-narrow>
            <span className="dev-label">At 280 px</span>
            <GroupedList header="Product">
              <ListRow
                title="Hot cake mix with a very long name"
                secondary="4 sizes"
                trailing={<MoreMenu label="More for Hot cake mix" items={full} />}
              />
            </GroupedList>
          </div>
        </div>
      </div>
    </Part>
  )
}

function SavePanel({ narrow }: { narrow?: boolean }) {
  const [dirty, setDirty] = useState(true)
  const [saving, setSaving] = useState(false)
  const [name, setName] = useState('MigaSol')
  const save = () => {
    setSaving(true)
    window.setTimeout(() => {
      setSaving(false)
      setDirty(false)
    }, 1100)
  }
  return (
    <div className={narrow ? 'dev-narrow' : undefined} data-narrow={narrow ? '' : undefined}>
      <div className="dev-scroll" tabIndex={0} aria-label="A scrolling page">
        <div className="dev-scroll-page">
          <Field
            label="Kit name"
            value={name}
            onChange={(e) => {
              setName(e.target.value)
              setDirty(true)
            }}
          />
          <Field label="Headline font" defaultValue="Outfit" />
          <Field label="Body font" defaultValue="Instrument Sans" />
          <Field label="Voice" defaultValue="Warm, direct, a little playful" />
          <Field label="Guidelines" defaultValue="Always show the pack" />
          <Field label="The last field of the page" defaultValue="Never covered by the bar" />
        </div>
        <SaveBar
          dirty={dirty}
          saving={saving}
          onSave={save}
          onDiscard={() => {
            setName('MigaSol')
            setDirty(false)
          }}
        />
      </div>
      <p className="dev-gap">
        <Button variant="secondary" size="sm" onClick={() => setDirty((d) => !d)} disabled={saving}>
          {dirty ? 'Clear the changes' : 'Make a change'}
        </Button>
      </p>
    </div>
  )
}

function GuardDemo() {
  const [dirty, setDirty] = useState(false)
  const [saved, setSaved] = useState('')
  const [fail, setFail] = useState(false)
  const navigate = useNavigate()
  const guard = useLeaveGuard({
    dirty,
    onSave: () =>
      new Promise<boolean | void>((resolve) =>
        window.setTimeout(() => {
          if (fail) {
            setSaved('Not saved')
            resolve(false)
            return
          }
          setSaved('Saved')
          setDirty(false)
          resolve()
        }, 700)
      ),
    onDiscard: () => {
      setSaved('Discarded')
      setDirty(false)
    }
  })
  return (
    <>
      <div className="dev-guard">
        <span className="dev-label">The leave guard on this page: make a change, then try to leave</span>
        <Row>
          <Switch
            label="This page has unsaved changes"
            checked={dirty}
            onChange={(v) => {
              setDirty(v)
              setSaved('')
            }}
          />
        </Row>
        <Row>
          <Switch label="The next save fails" checked={fail} onChange={setFail} />
        </Row>
        <Row>
          <Button variant="secondary" size="sm" onClick={() => navigate('/campaigns')}>
            Go to Campaigns
          </Button>
          <span className="dev-label" data-guard-state>
            {saved || (dirty ? 'Leaving will ask' : 'Leaving is free')}
          </span>
        </Row>
        <p className="dev-label dev-gap">
          One useLeaveGuard per screen, at the screen root: the router keeps one blocker.
        </p>
        {guard.sheet}
      </div>
      <div className="dev-gap" />
      <GroupedList label="A link out of this page">
        <ListRow icon="ext" title="Open Campaigns" secondary="A link row: the guard holds it too" href="/campaigns" />
      </GroupedList>
    </>
  )
}

function SaveBarPart() {
  return (
    <Part
      id="savebar"
      title="SaveBar and useLeaveGuard"
      note="pinned to the foot of its scroll container; slides in over 160 ms; announced once"
    >
      <div className="dev-cols">
        <div>
          <span className="dev-label">In a scrolling page (scroll down: the last field stays reachable)</span>
          <SavePanel />
        </div>
        <div>
          <GuardDemo />
        </div>
        <div>
          <span className="dev-label">At 280 px</span>
          <SavePanel narrow />
        </div>
      </div>
    </Part>
  )
}

function ConfirmSheetPart() {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const go = () => {
    setBusy(true)
    window.setTimeout(() => {
      setBusy(false)
      setOpen(false)
    }, 900)
  }
  return (
    <Part
      id="confirmsheet"
      title="ConfirmSheet"
      note="a safe default, a destructive action in the danger tone, consequences in numbers"
    >
      <div className="dev-cols">
        <div>
          <span className="dev-label">With consequence rows</span>
          <ConfirmSheetPanel
            inline
            title="Reset approvals?"
            consequences={[
              { label: 'Approved creatives will need approving again', detail: '42' },
              { label: 'Campaigns using this kit', detail: '3' }
            ]}
            safe={{ label: 'Keep approvals', onClick: () => undefined }}
            danger={{ label: 'Reset and save', onClick: () => undefined }}
          >
            <p>Saving changes what MigaSol draws, so reviews and approvals no longer count.</p>
          </ConfirmSheetPanel>
          <p className="dev-gap">
            <Button variant="secondary" size="sm" onClick={() => setOpen(true)}>
              Open the real sheet
            </Button>
          </p>
          <ConfirmSheet
            open={open}
            title="Delete this picture?"
            safe={{ label: 'Keep it', onClick: () => setOpen(false) }}
            danger={{ label: 'Delete picture', onClick: go, busy }}
            busy={busy}
          >
            <p>It is not used anywhere. This cannot be undone.</p>
          </ConfirmSheet>
        </div>
        <div>
          <span className="dev-label">The leave sheet, with an error after a failed save</span>
          <ConfirmSheetPanel
            inline
            title="Unsaved changes"
            safe={{ label: 'Keep editing', onClick: () => undefined }}
            danger={{ label: 'Discard', onClick: () => undefined }}
            primary={{ label: 'Save', onClick: () => undefined }}
            error="Not saved. Fix what needs fixing, then try again."
          />
        </div>
        <div>
          <div className="dev-narrow" data-narrow>
            <span className="dev-label">At 280 px</span>
            <ConfirmSheetPanel
              inline
              title="Unsaved changes"
              safe={{ label: 'Keep editing', onClick: () => undefined }}
              danger={{ label: 'Discard', onClick: () => undefined }}
              primary={{ label: 'Save', onClick: () => undefined, busy: true }}
              busy
            />
          </div>
        </div>
      </div>
    </Part>
  )
}

const SERVER: readonly ServerState[] = [
  'blocked',
  'warning',
  'notChecked',
  'passed',
  'approved',
  'notReviewed',
  'outOfDate'
]

function StatesPart() {
  return (
    <Part
      id="states"
      title="Creative states"
      note="app/creativeState.ts: one word, one tone, one shape, on every screen"
    >
      <div className="dev-cols">
        <div>
          <Row label="The five">
            {CREATIVE_STATE_ORDER.map((k) => (
              <StateBadge key={k} state={k} />
            ))}
          </Row>
          <Row label="Large">
            <StateBadge state="toFix" size="lg" />
            <StateBadge state="ready" size="lg" />
            <StateBadge state="approved" size="lg" />
          </Row>
          <Row label="With a count">
            <StateBadge state="toFix" count={3} />
            <StateBadge state="toLookAt" count={12} />
          </Row>
          <GroupedList header="What each means">
            {CREATIVE_STATE_ORDER.map((k) => (
              <ListRow key={k} title={<StateBadge state={k} />} secondary={CREATIVE_STATES[k].meaning} />
            ))}
          </GroupedList>
        </div>
        <div>
          <GroupedList header="What the studio says, and what is shown">
            {SERVER.map((s) => (
              <ListRow
                key={s}
                title={<code className="dev-code">{s}</code>}
                trailing={<StateBadge state={creativeStateOfState(s)} />}
              />
            ))}
          </GroupedList>
        </div>
        <div>
          <div className="dev-narrow" data-narrow>
            <span className="dev-label">At 280 px</span>
            <GroupedList header="Hot cake mix">
              <ListRow
                title="Feed square"
                secondary="English"
                trailing={<StateBadge state="toFix" />}
                onClick={() => undefined}
              />
              <ListRow
                title="Story"
                secondary="Spanish (Mexico)"
                trailing={<StateBadge state="toLookAt" />}
                onClick={() => undefined}
              />
              <ListRow
                title="Leaderboard"
                secondary="English"
                trailing={<StateBadge state="needsReview" />}
                onClick={() => undefined}
              />
              <ListRow
                title="Link"
                secondary="English"
                trailing={<StateBadge state="ready" />}
                onClick={() => undefined}
              />
              <ListRow
                title="Large mobile banner"
                secondary="English"
                trailing={<StateBadge state="approved" />}
                onClick={() => undefined}
              />
            </GroupedList>
          </div>
        </div>
      </div>
    </Part>
  )
}

const SAMPLES = ['en', 'en-US', 'es', 'es-MX', 'zh-Hant-TW', 'xx', 'es_MX', 'Not a locale']

function LanguagesPart() {
  return (
    <Part
      id="languages"
      title="Language names"
      note="app/languages.ts: languageName and languageShort, from the platform's names"
    >
      <div className="dev-cols">
        <div>
          <GroupedList header="Languages the brief offers (first nine)">
            {LANGUAGE_TAGS.slice(0, 9).map((t) => (
              <ListRow
                key={t}
                title={languageName(t)}
                secondary={languageShort(t)}
                trailing={<code className="dev-code">{t}</code>}
              />
            ))}
          </GroupedList>
        </div>
        <div>
          <GroupedList header="Anything else">
            {SAMPLES.map((t) => (
              <ListRow
                key={t}
                title={languageName(t)}
                secondary={languageShort(t)}
                trailing={<code className="dev-code">{t}</code>}
              />
            ))}
          </GroupedList>
          <p className="dev-gap dev-label">An unknown or malformed tag is shown unchanged.</p>
        </div>
        <div>
          <div className="dev-narrow" data-narrow>
            <span className="dev-label">At 280 px</span>
            <GroupedList header="Languages">
              <ListRow title={languageName('en')} trailing={<StateBadge state="ready" />} onClick={() => undefined} />
              <ListRow title={languageName('es-MX')} trailing="Not made" onClick={() => undefined} />
              <ListRow title={languageName('pt-BR')} onClick={() => undefined} />
            </GroupedList>
          </div>
        </div>
      </div>
    </Part>
  )
}

export function FoundationParts() {
  return (
    <>
      <TokenFieldPart />
      <GroupedListPart />
      <DisclosurePart />
      <MoreMenuPart />
      <SaveBarPart />
      <ConfirmSheetPart />
      <StatesPart />
      <LanguagesPart />
    </>
  )
}
