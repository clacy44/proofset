/*
 * Keyboard shortcuts (contract I.4). One listener on the window. It stands aside while a text field, or a control that
 * uses the key itself (a menu's arrows, a slider's arrows), has the focus; every other key reaches the editor wherever
 * the focus is.
 *
 * V select; T text; R rectangle; O ellipse; I image from the library; C crop; ? the sheet of shortcuts;
 * H or Space-drag pan; Ctrl/Cmd+Z undo; Ctrl/Cmd+Shift+Z or Ctrl+Y redo; Ctrl+D duplicate; Delete or
 * Backspace delete; Ctrl+A select all; Ctrl+G group; Ctrl+Shift+G ungroup; Ctrl+] and Ctrl+[ forward and backward;
 * Ctrl+Shift+] and Ctrl+Shift+[ to front and back (the convention of Adobe's tools), Option+Command+] and Option+Command+[
 * on a Mac (Chrome and Safari keep Cmd+Shift+] and Cmd+Shift+[ for switching tabs); both combinations work on every
 * platform, and Ctrl+Alt+] and Ctrl+Alt+[ do too; arrows nudge 1 px, with Shift 10 px;
 * Ctrl+0 fit; Ctrl+1 100 percent; Ctrl+plus and Ctrl+minus zoom; Ctrl+Shift+L lock; Ctrl+Shift+H hide;
 * Esc deselect (or leave a group, or leave crop).
 *
 * A mode that runs for a while and ends with Escape (the crop, a layer being dragged in the layers panel) owns that
 * key while it lasts: it takes the key in the capture phase with claimKey, and the listener below, which stands aside
 * for a key that was already handled, never sees it.
 *
 * The keys are read by what they mean, not where they sit: a letter is the Latin letter the key types, or the key's
 * place on the board when the layout types another script (Cyrillic, Greek); Caps Lock and Shift make no difference to
 * a letter; the keypad's plus, minus and digits work as the main board's.
 */
import { useEffect } from 'react'
import {
  deleteSelection,
  duplicateSelection,
  groupSelection,
  nudgeSelection,
  reorderSelection,
  selectAll,
  toggleSelection,
  ungroupSelection
} from '../session/commands'
import type { Tool } from '../canvas/gestures'
import type { StackOp } from '../layers/ops/order'
import type { EditorSession } from '../session/session'
import type { ViewportController } from '../canvas/useViewport'

/** What a key press asks the editor to do. */
export type ShortcutAction =
  | { type: 'tool'; tool: Tool }
  | { type: 'image' }
  | { type: 'crop' }
  | { type: 'help' }
  | { type: 'pan' }
  | { type: 'undo' }
  | { type: 'redo' }
  | { type: 'duplicate' }
  | { type: 'delete' }
  | { type: 'nudge'; dx: number; dy: number }
  | { type: 'escape' }
  | { type: 'group' }
  | { type: 'ungroup' }
  | { type: 'reorder'; op: StackOp }
  | { type: 'toggle'; key: 'locked' | 'visible' }
  | { type: 'fit' }
  | { type: 'actual' }
  | { type: 'zoom'; dir: 1 | -1 }
  | { type: 'selectAll' }

/** The parts of a keyboard event the shortcuts read. */
export interface KeyLike {
  key: string
  code: string
  ctrlKey: boolean
  metaKey: boolean
  shiftKey: boolean
  altKey: boolean
}

/** The Latin letter a key press stands for: the one it types, else (another script's layout) the one at its place. */
function letterOf(k: KeyLike): string | null {
  if (/^[a-z]$/i.test(k.key)) return k.key.toLowerCase()
  const place = /^Key([A-Z])$/.exec(k.code)
  return place && !k.altKey ? (place[1] as string).toLowerCase() : null
}

/** The digit of a key press, from the main row or the keypad (with Num Lock off the keypad types End, Insert, ...). */
function digitOf(k: KeyLike): string | null {
  if (/^[0-9]$/.test(k.key)) return k.key
  const place = /^(?:Digit|Numpad)([0-9])$/.exec(k.code)
  return place ? (place[1] as string) : null
}

/** Which bracket a key is, by what it types, else by its place (the same key types other signs on other layouts). */
function bracketOf(k: KeyLike): 'left' | 'right' | null {
  if (k.key === ']' || k.key === '}') return 'right'
  if (k.key === '[' || k.key === '{') return 'left'
  if (k.code === 'BracketRight') return 'right'
  if (k.code === 'BracketLeft') return 'left'
  return null
}

/** What a key press means to the editor, or null when it means nothing to it (the browser then does what it does). */
export function resolveShortcut(k: KeyLike): ShortcutAction | null {
  const mod = k.ctrlKey || k.metaKey
  const letter = letterOf(k)
  if (mod) {
    // The zoom keys come before the brackets: on some layouts the plus key sits where the right bracket does.
    if (!k.altKey && (k.key === '=' || k.key === '+' || k.code === 'NumpadAdd')) return { type: 'zoom', dir: 1 }
    if (!k.altKey && (k.key === '-' || k.key === '_' || k.code === 'NumpadSubtract')) return { type: 'zoom', dir: -1 }
    const side = bracketOf(k)
    if (side)
      return {
        type: 'reorder',
        op:
          side === 'right'
            ? k.shiftKey || k.altKey
              ? 'front'
              : 'forward'
            : k.shiftKey || k.altKey
              ? 'back'
              : 'backward'
      }
    if (k.altKey) return null
    const digit = digitOf(k)
    if (digit === '0') return { type: 'fit' }
    if (digit === '1') return { type: 'actual' }
    if (letter === 'z') return { type: k.shiftKey ? 'redo' : 'undo' }
    if (letter === 'y') return { type: 'redo' }
    if (letter === 'd') return { type: 'duplicate' }
    if (letter === 'g') return { type: k.shiftKey ? 'ungroup' : 'group' }
    if (letter === 'l' && k.shiftKey) return { type: 'toggle', key: 'locked' }
    if (letter === 'h' && k.shiftKey) return { type: 'toggle', key: 'visible' }
    if (letter === 'a') return { type: 'selectAll' }
    return null
  }
  const name = k.key.toLowerCase()
  if (name === 'delete' || name === 'backspace') return { type: 'delete' }
  const step = k.shiftKey ? 10 : 1
  if (name === 'arrowleft') return { type: 'nudge', dx: -step, dy: 0 }
  if (name === 'arrowright') return { type: 'nudge', dx: step, dy: 0 }
  if (name === 'arrowup') return { type: 'nudge', dx: 0, dy: -step }
  if (name === 'arrowdown') return { type: 'nudge', dx: 0, dy: step }
  if (name === 'escape') return { type: 'escape' }
  if (k.key === '?') return { type: 'help' }
  if (k.code === 'Space' && !k.altKey) return { type: 'pan' }
  if (k.altKey) return null
  // Shift does not matter to a tool letter: Caps Lock and a held Shift both make the letter upper-case.
  if (letter === 'v') return { type: 'tool', tool: 'select' }
  if (letter === 'h') return { type: 'tool', tool: 'hand' }
  if (letter === 't') return { type: 'tool', tool: 'text' }
  if (letter === 'r') return { type: 'tool', tool: 'rect' }
  if (letter === 'o') return { type: 'tool', tool: 'ellipse' }
  if (letter === 'i') return { type: 'image' }
  if (letter === 'c') return { type: 'crop' }
  return null
}

/** The facts about a focused element that decide who owns a key (so that the rule can be tested without a page). */
export interface KeyTarget {
  tag: string
  /** The type of an input. */
  type?: string
  editable?: boolean
}

export function targetOf(t: EventTarget | null): KeyTarget | null {
  if (!(t instanceof HTMLElement)) return null
  return { tag: t.tagName, type: t instanceof HTMLInputElement ? t.type : undefined, editable: t.isContentEditable }
}

const NOT_TEXT = ['checkbox', 'radio', 'button', 'range', 'color', 'file', 'image', 'reset', 'submit']
const MOVES = ['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home', 'End', 'PageUp', 'PageDown']

/** True when the element takes typed text: every key belongs to it. */
export function takesText(t: KeyTarget | null): boolean {
  if (!t) return false
  if (t.editable || t.tag === 'TEXTAREA') return true
  return t.tag === 'INPUT' && !NOT_TEXT.includes(t.type ?? 'text')
}

/**
 * True when the focused control uses this key itself, so the editor leaves it alone: a text field uses every key;
 * a menu or a slider uses the arrow keys, Home, End and the page keys; a button, a menu, a switch and a checkbox use
 * Space and Enter. Every other key goes to the editor, whatever has the focus.
 */
export function ownsKey(t: KeyTarget | null, key: string): boolean {
  if (!t) return false
  if (takesText(t)) return true
  const activates = key === ' ' || key === 'Enter'
  if (t.tag === 'SELECT') return activates || MOVES.includes(key)
  if (t.tag === 'INPUT' && t.type === 'range') return MOVES.includes(key)
  if (t.tag === 'BUTTON' || t.tag === 'INPUT' || t.tag === 'SUMMARY') return activates
  return false
}

/**
 * A click on a button, a switch or a slider leaves the focus on it, and then Space presses it again instead of
 * panning and the arrow keys of a row of choices change the choice instead of nudging. As a click on the canvas
 * does, a click on one of these gives the keyboard back to the editor. A control reached with the keyboard keeps
 * its focus (and its ring): only focus that came from the pointer is let go.
 */
function releasePointerFocus(): void {
  const el = document.activeElement
  // (a dialog, and a panel that closes on Escape and marks itself data-keeps-focus, are not let go: Escape reaches them through the focus)
  if (!(el instanceof HTMLElement) || !el.closest('.ed') || el.closest('dialog, [data-keeps-focus]')) return
  const kind = el instanceof HTMLInputElement ? el.type : el.tagName === 'BUTTON' ? 'button' : ''
  if (!['button', 'range', 'checkbox', 'radio'].includes(kind) || el.matches(':focus-visible')) return
  el.blur()
}

/** What the page says about sheets at the moment of a key press (kept apart from the rule so that it can be tested without a page). */
export interface SheetFacts {
  /** The key's target is inside a dialog. */
  targetInDialog: boolean
  /** A modal dialog is open anywhere on the page, the target of the key being the body or any control behind it. */
  modalOpen: boolean
}

/**
 * True when an open sheet has the key and the editor's global keys stand aside. A modal dialog makes the page behind it
 * inert, but a key press whose focus has fallen to the body (a click on the sheet's blank part, a focused control that
 * went away) has the body as its target, not the dialog: looking at the target alone let Escape deselect and Delete remove
 * the selected layer under the sheet, and Escape's preventDefault then kept the sheet from closing. The rule is the page's
 * state, not where the focus happens to be.
 */
export function sheetHasKeys(f: SheetFacts): boolean {
  return f.targetInDialog || f.modalOpen
}

export function sheetFacts(target: EventTarget | null, doc: Document = document): SheetFacts {
  let modalOpen: boolean
  try {
    modalOpen = doc.querySelector('dialog:modal') !== null
  } catch {
    modalOpen = doc.querySelector('dialog[open]') !== null // a browser without :modal: every sheet of this product is opened modal
  }
  return { targetInDialog: target instanceof Element && target.closest('dialog') !== null, modalOpen }
}

/** Takes a key press for the mode that owns it: nothing else, the editor's own shortcuts included, acts on it. */
export function claimKey(e: Pick<KeyboardEvent, 'preventDefault' | 'stopImmediatePropagation'>): void {
  e.preventDefault()
  e.stopImmediatePropagation()
}

export interface ShortcutEnv {
  session: EditorSession
  vpc: ViewportController
  setTool: (t: Tool) => void
  setSpace: (held: boolean) => void
  /** I: choose an image from the library and add it. */
  onImage?: () => void
  /** C: crop the selected image (the crop mode of the image inspector). */
  onCrop?: () => void
  /** ?: the sheet of shortcuts. */
  onShortcuts?: () => void
  /** Extra keys. Return true when the key was handled. */
  extra?: (e: KeyboardEvent) => boolean
}

export function useShortcuts(env: ShortcutEnv): void {
  const { session, vpc, setTool, setSpace, extra, onImage, onCrop, onShortcuts } = env
  useEffect(() => {
    const run = (a: ShortcutAction) => {
      switch (a.type) {
        case 'tool':
          return setTool(a.tool)
        case 'image':
          return onImage?.()
        case 'crop':
          return onCrop?.()
        case 'help':
          return onShortcuts?.()
        case 'pan':
          return setSpace(true)
        case 'undo':
          return session.undo()
        case 'redo':
          return session.redo()
        case 'duplicate':
          return duplicateSelection(session)
        case 'delete':
          return deleteSelection(session)
        case 'nudge':
          return nudgeSelection(session, a.dx, a.dy)
        case 'escape':
          if (session.getState().enteredGroup) session.enterGroup(null)
          else session.select([])
          return setTool('select')
        case 'group':
          return groupSelection(session)
        case 'ungroup':
          return ungroupSelection(session)
        case 'reorder':
          return reorderSelection(session, a.op)
        case 'toggle':
          return toggleSelection(session, a.key)
        case 'fit':
          return vpc.fit()
        case 'actual':
          return vpc.actual()
        case 'zoom':
          return vpc.zoomStep(a.dir)
        case 'selectAll':
          return selectAll(session)
      }
    }
    const down = (e: KeyboardEvent) => {
      if (e.defaultPrevented || e.isComposing) return
      if (sheetHasKeys(sheetFacts(e.target))) return // an open sheet has its own keys (Escape closes it), wherever the focus is
      if (ownsKey(targetOf(e.target), e.key)) return
      if (!(e.ctrlKey || e.metaKey) && extra?.(e)) return
      const action = resolveShortcut(e)
      if (!action) return
      e.preventDefault()
      run(action)
    }
    const up = (e: KeyboardEvent) => {
      if (e.code === 'Space') setSpace(false)
    }
    const lost = () => setSpace(false) // the key-up of a Space held while the window loses the focus never arrives
    window.addEventListener('keydown', down)
    window.addEventListener('keyup', up)
    window.addEventListener('blur', lost)
    document.addEventListener('pointerup', releasePointerFocus, true)
    return () => {
      window.removeEventListener('keydown', down)
      window.removeEventListener('keyup', up)
      window.removeEventListener('blur', lost)
      document.removeEventListener('pointerup', releasePointerFocus, true)
    }
  }, [session, vpc, setTool, setSpace, extra, onImage, onCrop, onShortcuts])
}
