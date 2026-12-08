import { describe, expect, it } from 'vitest'
import { SHORTCUT_GROUPS, shortcutGroups } from './ShortcutsSheet'
import { cropKey } from '../canvas/crop/crop'
import {
  claimKey,
  ownsKey,
  resolveShortcut,
  sheetHasKeys,
  takesText,
  type KeyLike,
  type ShortcutAction
} from './shortcuts'

/** A key press as the browser reports it: what it types, where it sits, and the modifiers held. */
function press(
  key: string,
  code: string,
  mods: Partial<Pick<KeyLike, 'ctrlKey' | 'metaKey' | 'shiftKey' | 'altKey'>> = {}
): KeyLike {
  return { key, code, ctrlKey: false, metaKey: false, shiftKey: false, altKey: false, ...mods }
}
const ctrl = { ctrlKey: true }
const cmd = { metaKey: true }
const shift = { shiftKey: true }

const act = (k: KeyLike): ShortcutAction | null => resolveShortcut(k)

describe('resolveShortcut: the documented keys', () => {
  it('chooses the tools', () => {
    expect(act(press('v', 'KeyV'))).toEqual({ type: 'tool', tool: 'select' })
    expect(act(press('t', 'KeyT'))).toEqual({ type: 'tool', tool: 'text' })
    expect(act(press('r', 'KeyR'))).toEqual({ type: 'tool', tool: 'rect' })
    expect(act(press('o', 'KeyO'))).toEqual({ type: 'tool', tool: 'ellipse' })
    expect(act(press('h', 'KeyH'))).toEqual({ type: 'tool', tool: 'hand' })
    expect(act(press('i', 'KeyI'))).toEqual({ type: 'image' })
    expect(act(press('c', 'KeyC'))).toEqual({ type: 'crop' })
    expect(act(press('?', 'Slash', shift))).toEqual({ type: 'help' })
    expect(act(press(' ', 'Space'))).toEqual({ type: 'pan' })
  })

  it('edits, with Ctrl and with Cmd alike', () => {
    for (const m of [ctrl, cmd]) {
      expect(act(press('z', 'KeyZ', m))).toEqual({ type: 'undo' })
      expect(act(press('Z', 'KeyZ', { ...m, ...shift }))).toEqual({ type: 'redo' })
      expect(act(press('d', 'KeyD', m))).toEqual({ type: 'duplicate' })
      expect(act(press('g', 'KeyG', m))).toEqual({ type: 'group' })
      expect(act(press('G', 'KeyG', { ...m, ...shift }))).toEqual({ type: 'ungroup' })
      expect(act(press('a', 'KeyA', m))).toEqual({ type: 'selectAll' })
      expect(act(press('L', 'KeyL', { ...m, ...shift }))).toEqual({ type: 'toggle', key: 'locked' })
      expect(act(press('H', 'KeyH', { ...m, ...shift }))).toEqual({ type: 'toggle', key: 'visible' })
    }
    expect(act(press('y', 'KeyY', ctrl))).toEqual({ type: 'redo' })
    expect(act(press('Delete', 'Delete'))).toEqual({ type: 'delete' })
    expect(act(press('Backspace', 'Backspace'))).toEqual({ type: 'delete' })
    expect(act(press('Escape', 'Escape'))).toEqual({ type: 'escape' })
  })

  it('nudges by 1 px, by 10 with Shift', () => {
    expect(act(press('ArrowLeft', 'ArrowLeft'))).toEqual({ type: 'nudge', dx: -1, dy: 0 })
    expect(act(press('ArrowDown', 'ArrowDown', shift))).toEqual({ type: 'nudge', dx: 0, dy: 10 })
  })

  it('moves a layer in the stack: one step with the brackets, to the end with Alt or Shift added', () => {
    expect(act(press(']', 'BracketRight', ctrl))).toEqual({ type: 'reorder', op: 'forward' })
    expect(act(press('[', 'BracketLeft', ctrl))).toEqual({ type: 'reorder', op: 'backward' })
    expect(act(press('}', 'BracketRight', { ...ctrl, ...shift }))).toEqual({ type: 'reorder', op: 'front' })
    expect(act(press('{', 'BracketLeft', { ...ctrl, ...shift }))).toEqual({ type: 'reorder', op: 'back' })
    // Cmd+Alt+] on a Mac: Option changes what the key types, the place of the key does not change
    expect(act(press('‘', 'BracketRight', { ...cmd, altKey: true }))).toEqual({ type: 'reorder', op: 'front' })
    expect(act(press('“', 'BracketLeft', { ...cmd, altKey: true }))).toEqual({ type: 'reorder', op: 'back' })
    expect(act(press(']', 'BracketRight', { ...ctrl, altKey: true }))).toEqual({ type: 'reorder', op: 'front' })
  })

  it('zooms', () => {
    expect(act(press('0', 'Digit0', ctrl))).toEqual({ type: 'fit' })
    expect(act(press('1', 'Digit1', cmd))).toEqual({ type: 'actual' })
    expect(act(press('=', 'Equal', ctrl))).toEqual({ type: 'zoom', dir: 1 })
    expect(act(press('+', 'Equal', { ...ctrl, ...shift }))).toEqual({ type: 'zoom', dir: 1 })
    expect(act(press('-', 'Minus', ctrl))).toEqual({ type: 'zoom', dir: -1 })
  })
})

describe('resolveShortcut: keys that arrive in another form', () => {
  it('reads a tool letter the same with Caps Lock on or Shift held', () => {
    for (const [letter, tool] of [
      ['V', 'select'],
      ['T', 'text'],
      ['R', 'rect'],
      ['O', 'ellipse'],
      ['H', 'hand']
    ] as const) {
      expect(act(press(letter, 'Key' + letter))).toEqual({ type: 'tool', tool }) // Caps Lock: upper-case, no Shift
      expect(act(press(letter, 'Key' + letter, shift))).toEqual({ type: 'tool', tool }) // Shift held
    }
    expect(act(press('I', 'KeyI', shift))).toEqual({ type: 'image' })
    expect(act(press('C', 'KeyC', shift))).toEqual({ type: 'crop' })
  })

  it('reads Ctrl+Z with Caps Lock on, and Ctrl+Shift+Z with both', () => {
    expect(act(press('Z', 'KeyZ', ctrl))).toEqual({ type: 'undo' })
    expect(act(press('z', 'KeyZ', { ...ctrl, ...shift }))).toEqual({ type: 'redo' }) // Caps Lock turns Shift+z into z
  })

  it('reads the keypad as the main board', () => {
    expect(act(press('0', 'Numpad0', ctrl))).toEqual({ type: 'fit' })
    expect(act(press('1', 'Numpad1', ctrl))).toEqual({ type: 'actual' })
    expect(act(press('+', 'NumpadAdd', ctrl))).toEqual({ type: 'zoom', dir: 1 })
    expect(act(press('-', 'NumpadSubtract', ctrl))).toEqual({ type: 'zoom', dir: -1 })
    // Num Lock off: the keypad's keys type Insert and End
    expect(act(press('Insert', 'Numpad0', ctrl))).toEqual({ type: 'fit' })
    expect(act(press('End', 'Numpad1', ctrl))).toEqual({ type: 'actual' })
    expect(act(press('Delete', 'NumpadDecimal'))).toEqual({ type: 'delete' })
    expect(act(press('ArrowLeft', 'Numpad4'))).toEqual({ type: 'nudge', dx: -1, dy: 0 })
  })

  it('reads a letter by its place on a layout that types another script', () => {
    expect(act(press('я', 'KeyZ', ctrl))).toEqual({ type: 'undo' }) // Russian: the key at Z types ya
    expect(act(press('м', 'KeyV'))).toEqual({ type: 'tool', tool: 'select' })
    expect(act(press('ζ', 'KeyZ', ctrl))).toEqual({ type: 'undo' }) // Greek
  })

  it('keeps the plus key a zoom where it sits at the right bracket (German and Nordic layouts)', () => {
    expect(act(press('+', 'BracketRight', ctrl))).toEqual({ type: 'zoom', dir: 1 })
    expect(act(press('å', 'BracketLeft', ctrl))).toEqual({ type: 'reorder', op: 'backward' })
  })

  it('leaves alone what is not a shortcut', () => {
    expect(act(press('v', 'KeyV', { altKey: true }))).toBeNull()
    expect(act(press('Ω', 'KeyZ', { ...cmd, altKey: true }))).toBeNull() // Option+Z on a Mac types a sign
    expect(act(press('s', 'KeyS', ctrl))).toBeNull()
    expect(act(press('w', 'KeyW'))).toBeNull()
    expect(act(press(' ', 'Space', ctrl))).toBeNull()
    expect(act(press('Tab', 'Tab'))).toBeNull()
  })
})

describe('ownsKey: who the key belongs to', () => {
  const field = { tag: 'INPUT', type: 'text' }
  const area = { tag: 'TEXTAREA' }
  const menu = { tag: 'SELECT' }
  const slider = { tag: 'INPUT', type: 'range' }
  const button = { tag: 'BUTTON' }
  const box = { tag: 'INPUT', type: 'checkbox' }

  it('gives a text field every key', () => {
    for (const t of [field, area, { tag: 'DIV', editable: true }, { tag: 'INPUT', type: 'number' }]) {
      for (const key of ['v', 'Delete', 'Backspace', 'ArrowLeft', 'z', 'Escape', ' '])
        expect(ownsKey(t, key)).toBe(true)
    }
    expect(takesText(slider)).toBe(false)
    expect(takesText(box)).toBe(false)
    expect(takesText({ tag: 'INPUT', type: 'color' })).toBe(false)
  })

  it('gives a menu and a slider only the keys they move with', () => {
    for (const key of ['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home', 'End']) {
      expect(ownsKey(menu, key)).toBe(true)
      expect(ownsKey(slider, key)).toBe(true)
    }
    for (const key of ['v', 't', 'Delete', 'Backspace', 'z', 'Escape', '?', 'Control']) {
      expect(ownsKey(menu, key)).toBe(false)
      expect(ownsKey(slider, key)).toBe(false)
    }
    expect(ownsKey(menu, ' ')).toBe(true)
    expect(ownsKey(slider, ' ')).toBe(false)
  })

  it('gives a button, a switch and a checkbox Space and Enter, and nothing else', () => {
    for (const t of [button, box]) {
      expect(ownsKey(t, ' ')).toBe(true)
      expect(ownsKey(t, 'Enter')).toBe(true)
      for (const key of ['v', 'Delete', 'ArrowLeft', 'Escape', 'z']) expect(ownsKey(t, key)).toBe(false)
    }
  })

  it('gives the page itself nothing', () => {
    for (const key of ['v', 'Delete', ' ', 'ArrowLeft']) {
      expect(ownsKey(null, key)).toBe(false)
      expect(ownsKey({ tag: 'BODY' }, key)).toBe(false)
      expect(ownsKey({ tag: 'DIV' }, key)).toBe(false)
    }
  })
})

describe('the sheet of shortcuts', () => {
  // Every row of the sheet, by the key press it names (Ctrl stands for the mod key, Alt for Option).
  const PRESSES: Record<string, KeyLike[]> = {
    V: [press('v', 'KeyV')],
    T: [press('t', 'KeyT')],
    R: [press('r', 'KeyR')],
    O: [press('o', 'KeyO')],
    I: [press('i', 'KeyI')],
    C: [press('c', 'KeyC')],
    'H, or Space and drag': [press('h', 'KeyH'), press(' ', 'Space')],
    'Ctrl+Z': [press('z', 'KeyZ', ctrl)],
    'Ctrl+Shift+Z, or Ctrl+Y': [press('Z', 'KeyZ', { ...ctrl, ...shift }), press('y', 'KeyY', ctrl)],
    'Ctrl+D': [press('d', 'KeyD', ctrl)],
    'Ctrl+A': [press('a', 'KeyA', ctrl)],
    'Delete, or Backspace': [press('Delete', 'Delete'), press('Backspace', 'Backspace')],
    Arrows: [
      press('ArrowLeft', 'ArrowLeft'),
      press('ArrowRight', 'ArrowRight'),
      press('ArrowUp', 'ArrowUp'),
      press('ArrowDown', 'ArrowDown')
    ],
    Enter: [press('Enter', 'Enter')],
    Esc: [press('Escape', 'Escape')],
    'Ctrl+G': [press('g', 'KeyG', ctrl)],
    'Ctrl+Shift+G': [press('G', 'KeyG', { ...ctrl, ...shift })],
    'Ctrl+]': [press(']', 'BracketRight', ctrl)],
    'Ctrl+[': [press('[', 'BracketLeft', ctrl)],
    'Ctrl+Shift+]': [press('}', 'BracketRight', { ...ctrl, ...shift })],
    'Ctrl+Shift+[': [press('{', 'BracketLeft', { ...ctrl, ...shift })],
    // Option+Command+] on a Mac: Option changes what the key types, the place of the key does not change
    'Option+Command+]': [press('\u2018', 'BracketRight', { ...cmd, altKey: true })],
    'Option+Command+[': [press('\u201c', 'BracketLeft', { ...cmd, altKey: true })],
    'Ctrl+Shift+L': [press('L', 'KeyL', { ...ctrl, ...shift })],
    'Ctrl+Shift+H': [press('H', 'KeyH', { ...ctrl, ...shift })],
    'Ctrl+0': [press('0', 'Digit0', ctrl)],
    'Ctrl+1': [press('1', 'Digit1', ctrl)],
    'Ctrl+Plus, Ctrl+Minus': [press('=', 'Equal', ctrl), press('-', 'Minus', ctrl)],
    '?': [press('?', 'Slash', shift)]
  }
  // The rows that are not a key press of the keyboard.
  const NOT_KEYS = ['Mouse wheel']
  // Keys that crop mode answers (crop.ts), not the shortcut table: they have no action in resolveShortcut.
  const CROP_KEYS = ['Enter']
  const platforms = [
    { name: 'Windows and Linux', mac: false },
    { name: 'a Mac', mac: true }
  ]

  for (const { name, mac } of platforms) {
    const rows = shortcutGroups(mac).flatMap((g) => g.rows)

    it('names no key that does nothing, and leaves out no row of the table above, on ' + name, () => {
      const keyRows = rows.filter((r) => !NOT_KEYS.includes(r.keys))
      for (const r of keyRows) {
        const presses = PRESSES[mac ? r.keys.replaceAll('Cmd', 'Ctrl') : r.keys]
        expect(presses, 'the sheet shows "' + r.keys + '" and this test does not know it').toBeDefined()
        if (CROP_KEYS.includes(r.keys)) {
          expect(cropKey(null, 'Enter'), r.keys).toBe('commit')
          continue
        }
        for (const p of presses as KeyLike[]) expect(resolveShortcut(p), r.keys).not.toBeNull()
      }
      // the table has one row for each of the rows of a sheet, and the two platforms' rows for front and back are both in it
      expect(keyRows.length).toBe(Object.keys(PRESSES).length - 2)
    })

    it(
      'shows to front and to back as ' +
        (mac ? 'Option+Command+] and Option+Command+[' : 'Ctrl+Shift+] and Ctrl+Shift+['),
      () => {
        const front = rows.find((r) => r.what === 'Bring to front')
        const back = rows.find((r) => r.what === 'Send to back')
        expect(front?.keys).toBe(mac ? 'Option+Command+]' : 'Ctrl+Shift+]')
        expect(back?.keys).toBe(mac ? 'Option+Command+[' : 'Ctrl+Shift+[')
      }
    )

    it('shows no shortcut a browser keeps for itself, on ' + name, () => {
      // Chrome and Safari take Command+Shift+[ and Command+Shift+] to change tabs: a page on a Mac never receives them.
      // On Windows and Linux Ctrl+Shift+[ and Ctrl+Shift+] reach the page, and they are the sheet's to front and to back.
      const keeps = /(?:Cmd|Command)\+Shift\+[[\]]/
      for (const r of rows) expect(r.keys, r.what).not.toMatch(keeps)
    })
  }

  it('does the same for the other combination of to front and to back, on every platform', () => {
    for (const k of [
      press('}', 'BracketRight', { ...ctrl, ...shift }),
      press(']', 'BracketRight', { ...ctrl, altKey: true }),
      press('\u2018', 'BracketRight', { ...cmd, altKey: true })
    ]) {
      expect(act(k)).toEqual({ type: 'reorder', op: 'front' })
    }
    for (const k of [
      press('{', 'BracketLeft', { ...ctrl, ...shift }),
      press('[', 'BracketLeft', { ...ctrl, altKey: true }),
      press('\u201c', 'BracketLeft', { ...cmd, altKey: true })
    ]) {
      expect(act(k)).toEqual({ type: 'reorder', op: 'back' })
    }
    // Command+Shift+] is the browser's, and a Mac page that did receive it (another browser) would still reorder
    expect(act(press('}', 'BracketRight', { ...cmd, ...shift }))).toEqual({ type: 'reorder', op: 'front' })
  })
})

describe('claimKey: a running mode takes its key', () => {
  it('stops the key for every other listener and marks it as handled, which the editor listener stands aside for', () => {
    const calls: string[] = []
    claimKey({ preventDefault: () => calls.push('prevent'), stopImmediatePropagation: () => calls.push('stop') })
    expect(calls).toEqual(['prevent', 'stop'])
  })
})

describe('sheetHasKeys: an open sheet has the keys, wherever the focus is', () => {
  it('stands aside for a key whose target is inside a dialog', () => {
    expect(sheetHasKeys({ targetInDialog: true, modalOpen: true })).toBe(true)
    expect(sheetHasKeys({ targetInDialog: true, modalOpen: false })).toBe(true)
  })

  it('stands aside for a key whose focus fell to the body while a modal dialog is open (Escape and Delete must not reach the layer under it)', () => {
    expect(sheetHasKeys({ targetInDialog: false, modalOpen: true })).toBe(true)
  })

  it('leaves every key to the editor when no dialog is open and the target is on the page', () => {
    expect(sheetHasKeys({ targetInDialog: false, modalOpen: false })).toBe(false)
  })
})

describe('the shortcuts sheet', () => {
  it('lists the tool keys of the editor', () => {
    const keys = SHORTCUT_GROUPS.flatMap((g) => g.rows.map((r) => r.keys))
    for (const k of ['V', 'T', 'R', 'O', 'I', 'C']) expect(keys).toContain(k)
  })
})
