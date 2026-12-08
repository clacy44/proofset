import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import {
  ConfirmSheetPanel,
  Dialog,
  DialogPanel,
  Disclosure,
  GroupedList,
  ListRow,
  MenuButton,
  MoreMenu,
  RowSwatch,
  SaveBar,
  Switch,
  TokenField
} from '../ui'

const html = (el: React.ReactElement) => renderToStaticMarkup(el)
const none = () => undefined

describe('TokenField', () => {
  it('names the field by its label and each chip by its word', () => {
    const out = html(
      <TokenField label="Words to avoid" values={['garantizado', 'gratis']} onChange={none} placeholder="Add a word" />
    )
    expect(out).toMatch(/<label for="[^"]+">Words to avoid<\/label>/)
    expect(out).toContain('aria-label="Remove garantizado"')
    expect(out).toContain('aria-label="Remove gratis"')
    expect(out.match(/class="tf-chip"/g)).toHaveLength(2)
  })

  it('has no Add button: the only buttons are the remove buttons', () => {
    const out = html(<TokenField label="Tags" values={['a', 'b', 'c']} onChange={none} />)
    expect(out.match(/<button/g)).toHaveLength(3)
    expect(out).not.toMatch(/>Add</)
  })

  it('is a text input, so Enter in a form never reaches a submit button of its own', () => {
    const out = html(<TokenField label="Tags" values={[]} onChange={none} />)
    expect(out).toContain('type="text"')
    expect(out).not.toContain('type="submit"')
  })

  it('shows the placeholder only while there are no chips', () => {
    expect(html(<TokenField label="Tags" values={[]} onChange={none} placeholder="Add a word" />)).toContain(
      'placeholder="Add a word"'
    )
    expect(html(<TokenField label="Tags" values={['a']} onChange={none} placeholder="Add a word" />)).not.toContain(
      'placeholder='
    )
  })

  it('shows a count beside the label when there is a limit, and limits one chip', () => {
    const out = html(<TokenField label="Lines" values={['a', 'b']} onChange={none} max={3} maxLength={24} />)
    expect(out).toContain('2/3')
    // the limit is the model's refusal, said in words: a native maxlength would cut typing without a word
    expect(out).not.toMatch(/maxlength/i)
    expect(html(<TokenField label="Lines" values={['a', 'b', 'c']} onChange={none} max={3} />)).toContain('cnt hot')
  })

  it('describes its chips to a screen reader, before the help text, from the input', () => {
    const out = html(<TokenField label="Words" values={['a', 'b', 'c', 'd']} onChange={none} help="One sentence." />)
    expect(out).toMatch(/aria-describedby="([^"]+)-chips ([^"]+)-help"/)
    expect(out).toMatch(/<span class="sr-only" id="[^"]+-chips">4 words: a, b, c, …and 1 more\.<\/span>/)
    const empty = html(<TokenField label="Words" values={[]} onChange={none} />)
    expect(empty).toMatch(/aria-describedby="[^"]+-chips"/)
    expect(empty).toMatch(/id="[^"]+-chips"><\/span>/)
  })

  it('titles a chip with what describe says', () => {
    const out = html(
      <TokenField label="Tags" values={['sun']} onChange={none} describe={(v) => v + ' means a bright day'} />
    )
    expect(out).toContain('title="sun means a bright day"')
  })

  it('puts the info slot after the label', () => {
    const out = html(<TokenField label="Tags" values={[]} onChange={none} info={<i>Saved</i>} />)
    expect(out.indexOf('Tags</label>')).toBeLessThan(out.indexOf('<i>Saved</i>'))
  })

  it('has a polite status region for what it announces, and disables everything when disabled', () => {
    const out = html(<TokenField label="Tags" values={['a']} onChange={none} disabled />)
    expect(out).toContain('role="status"')
    expect(out).toContain('aria-live="polite"')
    expect(out).toMatch(/<input[^>]*disabled/)
    expect(out).toMatch(/aria-label="Remove a"[^>]*disabled|disabled=""[^>]*aria-label="Remove a"/)
  })
})

describe('GroupedList and ListRow', () => {
  it('groups rows in a named list with a header and a footer', () => {
    const out = html(
      <GroupedList header="Languages" footer="Each language has its own words.">
        <ListRow title="English" />
        <ListRow title="Spanish (Mexico)" />
      </GroupedList>
    )
    expect(out).toContain('Languages')
    expect(out).toContain('Each language has its own words.')
    expect(out).toContain('role="list"')
    expect(out).toContain('aria-label="Languages"')
    expect(out.match(/role="listitem"/g)).toHaveLength(2)
  })

  it('makes a static row, a button row and a link row, with a chevron on the last two', () => {
    const out = html(
      <GroupedList label="Rows">
        <ListRow title="Static" trailing="3" />
        <ListRow title="Button" onClick={none} />
        <ListRow title="Link" href="/brands" />
      </GroupedList>
    )
    expect(out.match(/<button/g)).toHaveLength(1)
    expect(out.match(/<a /g)).toHaveLength(1)
    expect(out).toContain('href="/brands"')
    expect(out.match(/lrow-chev/g)).toHaveLength(2)
  })

  it('shows a chevron on a static row only when asked, and never by default on a danger row', () => {
    expect(html(<ListRow title="Plain" chevron />)).toContain('lrow-chev')
    expect(html(<ListRow title="Delete" tone="danger" onClick={none} />)).not.toContain('lrow-chev')
    expect(html(<ListRow title="Delete" tone="danger" onClick={none} />)).toContain('lrow-danger')
  })

  it('carries a leading slot, a secondary line and a trailing value', () => {
    const out = html(
      <ListRow
        leading={<RowSwatch color="#f2b13c" label="Brand" />}
        title="Brand"
        secondary="Used on buttons"
        trailing="#F2B13C"
      />
    )
    expect(out).toContain('lrow-swatch')
    expect(out).toContain('--swatch:#f2b13c')
    expect(out).toContain('Used on buttons')
    expect(out).toContain('class="lrow-value"')
  })

  it('still takes the old detail, icon and thumb props', () => {
    const out = html(<ListRow icon="image" title="MigaSol" detail="3 colours" />)
    expect(out).toContain('lrow-icon')
    expect(out).toContain('3 colours')
    expect(html(<ListRow thumb={<img alt="" src="x.png" />} title="Photo" />)).toContain('lrow-thumb')
  })

  it('shows the reason of a disabled row in place of its secondary line, and keeps it focusable', () => {
    const out = html(
      <ListRow
        title="Delete"
        tone="danger"
        onClick={none}
        secondary="Removes it"
        disabled
        disabledReason="Used in 2 campaigns"
      />
    )
    expect(out).toContain('Used in 2 campaigns')
    expect(out).not.toContain('Removes it')
    expect(out).toContain('aria-disabled="true"')
    expect(out).not.toMatch(/<button[^>]*\sdisabled/)
    expect(out).toMatch(/aria-describedby="[^"]+"/)
  })

  it('leaves a trailing switch usable on a static row', () => {
    const out = html(
      <ListRow title="Autosave" trailing={<Switch label="Autosave" hideLabel checked onChange={none} />} />
    )
    expect(out).toContain('role="switch"')
    expect(out).not.toMatch(/<button[^>]*class="lrow/)
  })
})

describe('Disclosure', () => {
  it('is a button that says whether it is open, and controls its body', () => {
    const closed = html(<Disclosure title="Show steps">Steps</Disclosure>)
    expect(closed).toContain('aria-expanded="false"')
    expect(closed).toMatch(/aria-controls="([^"]+)"[\s\S]*id="\1"/)
    expect(closed).toContain('inert')
    const open = html(
      <Disclosure title="Show steps" defaultOpen>
        Steps
      </Disclosure>
    )
    expect(open).toContain('aria-expanded="true"')
    expect(open).toContain('is-open')
    expect(open).not.toContain('inert')
  })

  it('can be controlled', () => {
    expect(
      html(
        <Disclosure title="Sizes" open onOpenChange={none}>
          x
        </Disclosure>
      )
    ).toContain('aria-expanded="true"')
  })

  it('names its body by its header, and starts with the chevron pointing down', () => {
    const out = html(<Disclosure title="Show steps">Steps</Disclosure>)
    const head = out.match(/<button[^>]*id="([^"]+)"/)
    expect(head).not.toBeNull()
    expect(out).toContain('role="region"')
    expect(out).toContain('aria-labelledby="' + head![1] + '"')
  })

  it('has a row variant for a list and a plain one for the page', () => {
    expect(
      html(
        <GroupedList label="x">
          <Disclosure title="Sizes" secondary="12 sizes">
            x
          </Disclosure>
        </GroupedList>
      )
    ).toContain('lrow lrow-i disc-head')
    expect(
      html(
        <Disclosure title="Show steps" variant="plain">
          x
        </Disclosure>
      )
    ).toContain('disc-plain')
  })
})

describe('MoreMenu', () => {
  it('is a button named by its label, closed until pressed', () => {
    const out = html(<MoreMenu label="More for MigaSol" items={[{ label: 'Rename', onSelect: none }]} />)
    expect(out).toContain('aria-label="More for MigaSol"')
    expect(out).toContain('aria-haspopup="menu"')
    expect(out).toContain('aria-expanded="false"')
    expect(out).not.toContain('role="menu"')
  })

  it('can be disabled', () => {
    expect(html(<MoreMenu label="More" items={[]} disabled />)).toMatch(/<button[^>]*disabled/)
  })
})

describe('MenuButton', () => {
  const items = [{ label: 'English', onSelect: none }]

  it('is the same button as MoreMenu by default: three dots, named by its label', () => {
    const out = html(<MenuButton label="More for MigaSol" items={items} />)
    expect(out).toContain('class="mm-trigger"')
    expect(out).toContain('aria-label="More for MigaSol"')
    expect(html(<MoreMenu label="More for MigaSol" items={items} />)).toBe(out)
  })

  it('can be a small secondary button with its words and a chevron', () => {
    const out = html(
      <MenuButton trigger="button" label="Brand: MigaSol" icon="image" items={items}>
        MigaSol
      </MenuButton>
    )
    expect(out).toContain('btn secondary sm')
    expect(out).toContain('aria-label="Brand: MigaSol"')
    expect(out).toContain('>MigaSol<')
    expect(out).toContain('mm-chev')
    expect(out).toContain('aria-haspopup="menu"')
  })

  it('can be a row of a grouped list, in a list item, with no chevron', () => {
    const out = html(
      <GroupedList label="Languages">
        <MenuButton trigger="row" label="Add language" icon="plus" items={items}>
          Add language
        </MenuButton>
      </GroupedList>
    )
    expect(out).toContain('role="listitem"')
    expect(out).toMatch(/<button[^>]*class="lrow lrow-i mm-row"/)
    expect(out).toContain('lrow-lead')
    expect(out).toContain('lrow-title">Add language<')
    expect(out).not.toContain('lrow-chev')
    expect(out).not.toContain('mm-chev')
  })
})

describe('Dialog (the old name of the confirm sheet)', () => {
  it('still draws its title, consequences, cancel and confirm, in the sheet', () => {
    const out = html(
      <DialogPanel
        title="Delete it?"
        confirmLabel="Delete"
        cancelLabel="Keep"
        danger
        consequences={[{ label: 'Pictures', detail: '3' }]}
        onConfirm={none}
        onCancel={none}
      >
        This cannot be undone.
      </DialogPanel>
    )
    expect(out).toContain('Delete it?')
    expect(out).toContain('<p>This cannot be undone.</p>')
    expect(out).toContain('Pictures')
    expect(out.indexOf('Keep')).toBeLessThan(out.indexOf('>Delete<'))
    expect(out).toContain('btn danger')
    expect(out).toContain('dlg-box')
  })

  it('confirms with the primary button unless it is a danger', () => {
    const out = html(<DialogPanel title="Approve?" confirmLabel="Approve" onConfirm={none} onCancel={none} />)
    expect(out).toContain('btn primary')
    expect(out).not.toContain('btn danger')
    expect(out).toContain('>Cancel<')
  })

  it('shows a running confirmation as busy, with cancel waiting', () => {
    const out = html(<DialogPanel title="Approve?" confirmLabel="Approve" busy onConfirm={none} onCancel={none} />)
    expect(out).toContain('aria-busy="true"')
    expect(out).toMatch(/<button[^>]*disabled[^>]*data-safe/)
  })

  it('is a closed dialog until opened', () => {
    const out = html(<Dialog open={false} title="Delete it?" confirmLabel="Delete" onConfirm={none} onCancel={none} />)
    expect(out).toContain('<dialog')
    expect(out).not.toContain('Delete it?')
  })
})

describe('ListRow as a link outside a router', () => {
  it('is a plain anchor with its href: the browser loads it', () => {
    const out = html(<ListRow title="Open" href="/campaigns" />)
    expect(out).toMatch(/<a [^>]*href="\/campaigns"/)
  })
})

describe('SaveBar', () => {
  it('shows nothing but its status region while there is nothing to save', () => {
    const out = html(<SaveBar dirty={false} onSave={none} onDiscard={none} />)
    expect(out).not.toContain('Discard')
    expect(out).not.toContain('Save')
    expect(out).toContain('role="status"')
  })

  it('says "Unsaved changes" by default, with Discard and Save, and announces it once in its status region', () => {
    const out = html(<SaveBar dirty onSave={none} onDiscard={none} />)
    expect(out).toContain('Unsaved changes')
    expect(out).toContain('Discard')
    expect(out).toContain('>Save<')
    expect(out.match(/role="status"/g)).toHaveLength(1)
    expect(out.match(/aria-live=/g)).toHaveLength(1)
    expect(out).toContain('btn primary')
    expect(out).toContain('linkbtn')
  })

  it('takes its own words, and names its group by them', () => {
    const out = html(
      <SaveBar dirty message="2 changes not saved" saveLabel="Save kit" onSave={none} onDiscard={none} />
    )
    expect(out).toContain('Save kit')
    expect(out).toContain('role="group" aria-label="2 changes not saved"')
  })

  it('shows a saving state: Save spins, and both wait', () => {
    const out = html(<SaveBar dirty saving onSave={none} onDiscard={none} />)
    expect(out).toContain('Saving')
    expect(out).toContain('aria-busy="true"')
    expect(out.match(/disabled/g)?.length).toBeGreaterThanOrEqual(2)
  })

  it('disables Save when it cannot be pressed yet', () => {
    expect(html(<SaveBar dirty saveDisabled onSave={none} onDiscard={none} />)).toMatch(
      /<button[^>]*disabled[^>]*>(<[^>]*>)*Save/
    )
  })
})

describe('ConfirmSheetPanel', () => {
  it('has a title, a body with consequence rows, a safe action first and a destructive one in the danger tone', () => {
    const out = html(
      <ConfirmSheetPanel
        title="Reset approvals?"
        consequences={[{ label: 'Approved creatives will need approving again', detail: '42' }]}
        safe={{ label: 'Keep approvals', onClick: none }}
        danger={{ label: 'Reset and save', onClick: none }}
      >
        <p>Saving changes what 3 campaigns draw.</p>
        <p>It cannot be undone.</p>
      </ConfirmSheetPanel>
    )
    expect(out).toContain('Reset approvals?')
    expect(out).toContain('42')
    expect(out).toContain('Approved creatives will need approving again')
    expect(out.indexOf('Keep approvals')).toBeLessThan(out.indexOf('Reset and save'))
    expect(out).toContain('btn danger')
    expect(out).toContain('data-safe')
    expect(out).toContain('<p>It cannot be undone.</p>')
  })

  it('puts a primary action last, and shows an error as an alert', () => {
    const out = html(
      <ConfirmSheetPanel
        title="Unsaved changes"
        safe={{ label: 'Keep editing', onClick: none }}
        danger={{ label: 'Discard', onClick: none }}
        primary={{ label: 'Save', onClick: none }}
        error="Not saved. Try again."
      />
    )
    expect(out.indexOf('Discard')).toBeLessThan(out.indexOf('>Save<'))
    expect(out).toContain('role="alert"')
    expect(out).toContain('Not saved. Try again.')
  })

  it('shows a running action as busy and makes the others wait', () => {
    const out = html(
      <ConfirmSheetPanel
        title="x"
        busy
        safe={{ label: 'Keep', onClick: none }}
        primary={{ label: 'Save', onClick: none, busy: true }}
      />
    )
    expect(out).toContain('aria-busy="true"')
    expect(out).toMatch(/<button[^>]*disabled[^>]*data-safe/)
  })
})
