import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import type { LogoVariant } from '../../api/types'
import { Icon, useToast } from '../../ui'
import { nextItem, typeaheadBuffer, typeaheadIndex } from '../../ui/menuModel'
import { addLogo, addPreset } from '../session/commands'
import { useEditorEnv } from '../context'
import type { Purpose } from '../../pictures/generateModel'
import { ADD_PRESETS, type AddGroup, type AddPresetId } from './newLayers'
import { BACKDROP_BEHIND_WORDS, isMostlyCovered } from './backdrop'

const GROUPS: readonly AddGroup[] = ['Text', 'Button', 'Badge', 'Shape', 'Backdrop']
const GROUP_TITLES: Record<AddGroup, string> = {
  Text: 'Text',
  Button: 'Button',
  Badge: 'Badge',
  Shape: 'Shape',
  Backdrop: 'Background and gradient'
}

const LOGO_WORDS: Record<LogoVariant, string> = {
  primary: 'Primary logo',
  secondary: 'Secondary logo',
  mark: 'Logo mark only',
  light: 'Logo for dark backgrounds',
  dark: 'Logo for light backgrounds'
}

/**
 * The kinds of layer that can be added, grouped as the add menu shows them. `onGenerate` opens the picture generator on Picture or on Backdrop; the focus comes back to the Add button.
 * It is a menu of the keyboard too: opening it puts the focus on its first item (Arrow Up opens it on the last); the arrow keys, Home and End
 * move through the items in reading order, typing a word finds one, Enter or Space chooses, Escape closes and gives the focus back to the button,
 * and Tab closes it and goes on. While it is open none of these keys reaches the editor's own shortcuts (an arrow would move the layer behind it).
 */
export function AddMenu({
  onImage,
  onGenerate
}: {
  onImage: () => void
  onGenerate: (purpose: Purpose, opener: HTMLElement | null) => void
}) {
  const { session, brand } = useEditorEnv()
  const toast = useToast()
  const [open, setOpen] = useState(false)
  const box = useRef<HTMLDivElement>(null)
  const menu = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)

  const typed = useRef({ word: '', at: 0 })
  /** Where the focus goes when the menu opens: the first item, or the last when it was opened with Arrow Up. */
  const entry = useRef<'first' | 'last'>('first')
  const items = () => Array.from(menu.current?.querySelectorAll<HTMLElement>('[role="menuitem"]') ?? [])

  useLayoutEffect(() => {
    if (!open) return
    const all = items()
    all[entry.current === 'last' ? all.length - 1 : 0]?.focus()
    entry.current = 'first'
  }, [open])

  useEffect(() => {
    if (!open) return
    const away = (e: PointerEvent) => {
      if (box.current && !box.current.contains(e.target as Node)) setOpen(false)
    }
    // In the capture phase, so that the editor's own shortcuts (which would move the layer behind the menu) never see these keys.
    const key = (e: KeyboardEvent) => {
      if (e.isComposing || e.ctrlKey || e.metaKey || e.altKey) return
      if (e.key === 'Escape') {
        e.preventDefault()
        e.stopPropagation()
        setOpen(false)
        trigger.current?.focus()
        return
      }
      if (e.key === 'Tab') {
        // The menu closes and the focus goes on from the button, so Tab neither strands it nor walks the whole menu.
        setOpen(false)
        trigger.current?.focus()
        return
      }
      if (e.target === trigger.current && e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return
      const all = items()
      const current = all.findIndex((el) => el === document.activeElement)
      const to = nextItem(all.length, current, e.key)
      if (to !== undefined) {
        e.preventDefault()
        e.stopPropagation()
        all[to]?.focus()
        return
      }
      if (e.key === 'Enter' && e.repeat) {
        e.preventDefault() // the key that opened the menu, still held, must not choose its first item
        e.stopPropagation()
        return
      }
      // Typing a word finds an item (a space is part of a word once one has begun); the letters are not tool shortcuts while the menu is open.
      if (e.key.length === 1 && (e.key !== ' ' || typed.current.word !== '')) {
        const now = Date.now()
        typed.current = { word: typeaheadBuffer(typed.current.word, e.key, now - typed.current.at), at: now }
        const found = typeaheadIndex(
          all.map((el) => el.textContent?.replace(/\s+/g, ' ').trim() ?? ''),
          current,
          typed.current.word
        )
        if (found !== undefined) all[found]?.focus()
        e.preventDefault()
        e.stopPropagation()
      }
    }
    document.addEventListener('pointerdown', away)
    document.addEventListener('keydown', key, true)
    return () => {
      document.removeEventListener('pointerdown', away)
      document.removeEventListener('keydown', key, true)
    }
  }, [open])

  const logos = useMemo(() => {
    const have = brand?.meta.logoAssets
    const order: LogoVariant[] = ['primary', 'secondary', 'mark', 'light', 'dark']
    return have ? order.filter((v) => Boolean(have[v])) : []
  }, [brand])

  const choose = (fn: () => void) => {
    setOpen(false)
    // A choice made by keyboard puts the focus back on the button before the action runs, so a sheet it opens gives the focus back here;
    // one made by mouse leaves it to the page, so that Space still pans and Enter does not open the menu again.
    const active = document.activeElement
    if (active instanceof HTMLElement && active.matches(':focus-visible')) trigger.current?.focus()
    fn()
  }
  const onTriggerKey = (e: React.KeyboardEvent) => {
    if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return
    e.preventDefault() // not a nudge of the selected layer
    entry.current = e.key === 'ArrowUp' ? 'last' : 'first'
    setOpen(true)
  }
  const add = (preset: AddPresetId) => {
    const before = session.doc
    const id = addPreset(session, preset, undefined, brand?.tokens)
    if (preset !== 'background' && preset !== 'gradient') return
    // "Background color" and "Gradient" change the background's fill: when it already is that, nothing happened and the person is told.
    if (session.doc === before) {
      toast.show({ tone: 'info', message: 'The background already has this fill.' })
      return
    }
    // A change that the layers above hide is not left to be mistaken for a control that did nothing (a layout whose picture fills the artboard).
    if (id !== null && isMostlyCovered(session.doc, id)) {
      toast.show({
        tone: 'info',
        message:
          session.doc.layers.length > before.layers.length
            ? BACKDROP_BEHIND_WORDS
            : 'Background changed behind the picture.'
      })
    }
  }
  const generate = (purpose: Purpose) => choose(() => onGenerate(purpose, trigger.current))
  const generated = (purpose: Purpose, label: string) => (
    <button type="button" role="menuitem" className="ed-menu-item" onClick={() => generate(purpose)}>
      {label}
    </button>
  )
  return (
    <div className="ed-addwrap" ref={box}>
      <button
        ref={trigger}
        type="button"
        className="ed-tool ed-tool-add"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label="Add"
        title="Add a layer"
        onClick={() => setOpen((o) => !o)}
        onKeyDown={onTriggerKey}
      >
        <Icon name="plus" size={20} />
      </button>
      {open ? (
        <div ref={menu} className="ed-menu scroll-thin" role="menu" aria-label="Add a layer">
          {GROUPS.map((g) => (
            <div key={g} className="ed-menu-group" role="group" aria-label={GROUP_TITLES[g]}>
              <h4>{GROUP_TITLES[g]}</h4>
              {ADD_PRESETS.filter((p) => p.group === g).map((p) => (
                <button
                  key={p.id}
                  type="button"
                  role="menuitem"
                  className="ed-menu-item"
                  onClick={() => choose(() => add(p.id as AddPresetId))}
                >
                  {p.label}
                </button>
              ))}
              {g === 'Backdrop' ? generated('background', 'Generated backdrop\u2026') : null}
            </div>
          ))}
          <div className="ed-menu-group" role="group" aria-label="Picture">
            <h4>Picture</h4>
            <button type="button" role="menuitem" className="ed-menu-item" onClick={() => choose(onImage)}>
              From the library <kbd>I</kbd>
            </button>
            {generated('hero', 'Generate\u2026')}
          </div>
          {logos.length > 0 ? (
            <div className="ed-menu-group" role="group" aria-label="Logo">
              <h4>Logo</h4>
              {logos.map((v) => (
                <button
                  key={v}
                  type="button"
                  role="menuitem"
                  className="ed-menu-item"
                  onClick={() => choose(() => addLogo(session, v))}
                >
                  {LOGO_WORDS[v]}
                </button>
              ))}
            </div>
          ) : null}
        </div>
      ) : null}
    </div>
  )
}
